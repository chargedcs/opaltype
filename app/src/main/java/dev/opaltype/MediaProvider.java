// SPDX-License-Identifier: Unlicense
package dev.opaltype;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class MediaProvider extends ContentProvider {
    private static final Uri ROOT = Uri.parse("content://dev.opaltype.media");
    private record Stream(Uri uri, long expires) {}
    private static final Map<String, Stream> streams = new ConcurrentHashMap<>();

    static Uri local(String file) { return ROOT.buildUpon().appendPath("local").appendPath(file).build(); }

    static Uri remote(String id, Uri uri, String ext) {
        long now = SystemClock.elapsedRealtime();
        streams.entrySet().removeIf(entry -> entry.getValue().expires() < now);
        String name = id + "." + ext;
        if (streams.size() >= 120) streams.clear();
        streams.put(name, new Stream(uri, now + 120_000));
        return ROOT.buildUpon().appendPath("online").appendPath(name).build();
    }

    @Override public boolean onCreate() { return true; }

    private static String name(Uri uri) {
        var parts = uri.getPathSegments();
        if (parts.size() != 2) throw new IllegalArgumentException("Invalid media URI");
        String kind = parts.get(0);
        String pattern = switch (kind) {
            case "local" -> "[a-f0-9-]{36}";
            case "online" -> "[A-Za-z0-9_-]{1,128}";
            default -> throw new IllegalArgumentException("Invalid media URI");
        };
        if (!parts.get(1).matches(pattern + "\\.(gif|webp|png|jpg)")) {
            throw new IllegalArgumentException("Invalid media URI");
        }
        return parts.get(1);
    }

    @Override public String getType(Uri uri) { return MediaShelf.mime(name(uri)); }

    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (!mode.equals("r")) throw new FileNotFoundException("Read-only media URI");
        String name = name(uri);
        String kind = uri.getPathSegments().get(0);
        if (kind.equals("local")) {
            return ParcelFileDescriptor.open(new File(MediaShelf.files(getContext()), name),
                    ParcelFileDescriptor.MODE_READ_ONLY);
        }
        return openPipeHelper(uri, getType(uri), null, name, (output, location, mime, options, token) -> {
            try (var sink = new ParcelFileDescriptor.AutoCloseOutputStream(output)) {
                var stream = streams.get(token);
                Uri remote;
                if (stream != null && stream.expires() >= SystemClock.elapsedRealtime()) {
                    remote = stream.uri();
                } else {
                    int dot = token.lastIndexOf('.');
                    remote = new MediaShelf(getContext()).resolveMedia(token.substring(0,dot), token.substring(dot+1));
                }
                if (!MediaShelf.validMediaUrl(remote)) throw new IOException("Unrecognized media host");
                var connection = MediaShelf.connect(remote);
                try (var input = connection.getInputStream()) {
                    MediaShelf.transfer(input, sink, MediaShelf.MAX_BYTES);
                } finally {
                    connection.disconnect();
                }
            } catch (IOException ignored) {
                // The host may cancel reading or the remote asset may disappear.
            }
        });
    }

    @Override public Cursor query(Uri uri, String[] projection, String selection, String[] args, String sort) {
        String name = name(uri);
        if (projection == null) projection = new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
        var result = new MatrixCursor(projection);
        var row = result.newRow();
        for (String column : projection) {
            if (column.equals(OpenableColumns.DISPLAY_NAME)) row.add(name);
            else if (column.equals(OpenableColumns.SIZE) && uri.getPathSegments().get(0).equals("local")) {
                row.add(new File(MediaShelf.files(getContext()), name).length());
            } else {
                row.add(null);
            }
        }
        return result;
    }

    @Override public Uri insert(Uri uri, ContentValues values) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri uri, String selection, String[] args) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri uri, ContentValues values, String selection, String[] args) {
        throw new UnsupportedOperationException();
    }
}
