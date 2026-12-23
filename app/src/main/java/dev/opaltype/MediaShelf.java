// SPDX-License-Identifier: Unlicense
package dev.opaltype;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.BitmapFactory;
import android.graphics.ImageDecoder;
import android.graphics.Bitmap;
import android.graphics.drawable.Drawable;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

final class MediaShelf {
    static final int MAX_BYTES = 18 * 1024 * 1024;
    private static final Object LOCK = new Object();
    static final Map<String,String> TYPES = Map.of("gif","image/gif", "webp","image/webp",
            "png","image/png", "jpg","image/jpeg");

    record Favourite(String id, String title, String file) {}
    record Remote(String id, String title, Uri preview, Map<String, Uri> formats, Uri link) {}
    record Attachment(Uri uri, Uri link, String title, String mime) {}

    private final Context context;
    private final SharedPreferences prefs;

    MediaShelf(Context context) {
        this.context = context.getApplicationContext();
        prefs = context.getSharedPreferences("opaltype", Context.MODE_PRIVATE);
    }

    boolean configured() { return !prefs.getString("klipy", "").isBlank(); }

    List<Remote> search(String query, boolean sticker, boolean french) throws IOException, JSONException {
        if (!configured()) return ReactionCatalogue.search(context, query, sticker);
        var params = api("search").appendQueryParameter("q", query)
                .appendQueryParameter("contentfilter", "high").appendQueryParameter("limit", "18")
                .appendQueryParameter("country", "CA").appendQueryParameter("locale", french ? "fr_CA" : "en_CA")
                .appendQueryParameter("media_filter", "gif,tinygif,webp,tinywebp,png");
        if (sticker) params.appendQueryParameter("searchfilter", "sticker");
        return decode(get(params.build()));
    }

    Map<String, Remote> restore(List<Favourite> items) throws IOException, JSONException {
        var ids = new ArrayList<String>();
        for (var item : items) if (item.file().isEmpty()) ids.add(item.id());
        if (ids.isEmpty() || !configured()) return Map.of();
        var restored = new HashMap<String, Remote>();
        for (int index = 0; index < ids.size(); index += 20) {
            var url = api("posts").appendQueryParameter("ids",
                    String.join(",", ids.subList(index, Math.min(index+20, ids.size()))))
                    .appendQueryParameter("media_filter", "gif,tinygif,webp,tinywebp,png").build();
            for (var remote : decode(get(url))) restored.put(remote.id(), remote);
        }
        return restored;
    }

    Uri resolveMedia(String id, String extension) throws IOException {
        if (ReactionCatalogue.downloadable(id)) {
            Uri asset = ReactionCatalogue.download(id, extension);
            if (asset == null) throw new IOException("Reaction format unavailable");
            return asset;
        }
        if (!configured()) throw new IOException("KLIPY is not configured");
        try {
            var matches = restore(List.of(new Favourite(id, "", "")));
            var match = matches.get(id);
            Uri source = match == null ? null : match.formats().get(extension);
            if (source == null) throw new IOException("Remote media unavailable");
            return source;
        } catch (JSONException error) {
            throw new IOException("Remote media unavailable", error);
        }
    }

    void registerShare(Remote item) throws IOException {
        if (ReactionCatalogue.downloadable(item.id())) return;
        HttpURLConnection connection = connect(api("registershare").appendQueryParameter("id", item.id()).build());
        try {
            int code = connection.getResponseCode();
            if (code < 200 || code >= 300) throw new IOException("Share registration failed");
        } finally {
            connection.disconnect();
        }
    }

    private Uri.Builder api(String path) {
        return new Uri.Builder().scheme("https").authority("api.klipy.com")
                .appendPath("v2").appendPath(path).appendQueryParameter("key", prefs.getString("klipy", ""));
    }

    List<Favourite> favourites() {
        synchronized (LOCK) {
            try {
                var json = new JSONArray(prefs.getString("favourites", "[]"));
                var items = new ArrayList<Favourite>();
                for (int n=0; n<json.length(); n++) {
                    var row = json.getJSONObject(n);
                    items.add(new Favourite(row.getString("id"), row.getString("title"), row.optString("file")));
                }
                return items;
            } catch (JSONException exception) {
                return new ArrayList<>();
            }
        }
    }

    boolean favourite(Remote item) {
        return favourites().stream().anyMatch(favourite -> favourite.id().equals(item.id()));
    }

    void toggle(Remote remote) throws IOException {
        synchronized (LOCK) {
            var list = favourites();
            for (var favourite : list) {
                if (favourite.id().equals(remote.id())) {
                    remove(favourite);
                    return;
                }
            }
            if (list.size() >= 120) throw new IOException("Favourites is full");
            if (!ReactionCatalogue.downloadable(remote.id())) {
                list.add(0, new Favourite(remote.id(), remote.title(), ""));
                save(list);
                return;
            }
        }
        String format = remote.id().endsWith("_gif") ? "gif" : "webp";
        Uri asset = ReactionCatalogue.download(remote.id(), format);
        if (asset == null || !validMediaUrl(asset)) throw new IOException("Reaction unavailable");
        var connection = connect(asset);
        try (var input = connection.getInputStream()) {
            storeImage(input, remote.id(), remote.title());
        } finally {
            connection.disconnect();
        }
    }

    void remove(Favourite removed) {
        synchronized (LOCK) {
            var list = favourites();
            list.removeIf(item -> item.id().equals(removed.id()) && item.file().equals(removed.file()));
            save(list);
            if (!removed.file().isEmpty()) new File(files(context), removed.file()).delete();
        }
    }

    boolean rename(String id, String file, String newTitle) {
        String clean = sanitizeTitle(newTitle);
        if (clean.isEmpty()) return false;
        synchronized (LOCK) {
            var list = favourites();
            for (int i = 0; i < list.size(); i++) {
                var item = list.get(i);
                if (item.id().equals(id) && item.file().equals(file)) {
                    list.set(i, new Favourite(item.id(), clean, item.file()));
                    save(list);
                    return true;
                }
            }
            return false;
        }
    }

    boolean moveToTop(String id, String file) {
        synchronized (LOCK) {
            var list = favourites();
            for (int i = 0; i < list.size(); i++) {
                var item = list.get(i);
                if (item.id().equals(id) && item.file().equals(file)) {
                    if (i == 0) return false;
                    list.remove(i);
                    list.add(0, item);
                    save(list);
                    return true;
                }
            }
            return false;
        }
    }

    static String cleanTitle(String raw, String ext) {
        String base = sanitizeTitle(raw)
                .replaceFirst("(?i)\\.(gif|webp|png|jpe?g)$", "")
                .replaceAll("[_-]+", " ")
                .replaceAll("\\s+", " ")
                .strip();
        if (base.isEmpty()) return "Imported " + ext.toUpperCase(java.util.Locale.ROOT);
        return base.substring(0, Math.min(90, base.length()));
    }

    private static String sanitizeTitle(String raw) {
        if (raw == null) return "";
        String cleaned = raw.replaceAll("[\\p{Cntrl}]", "").strip();
        return cleaned.substring(0, Math.min(90, cleaned.length()));
    }

    Favourite importFile(Uri source) throws IOException {
        String name = "";
        try (var cursor = context.getContentResolver().query(source,
                new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst() && !cursor.isNull(0)) {
                String supplied = cursor.getString(0).replaceAll("[\\p{Cntrl}]", "").strip();
                name = supplied.substring(0, Math.min(90, supplied.length()));
            }
        }
        try (var input = context.getContentResolver().openInputStream(source)) {
            if (input == null) throw new IOException("Could not read the selected image");
            return storeImage(input, UUID.randomUUID().toString(), name);
        }
    }

    private Favourite storeImage(InputStream input, String id, String title) throws IOException {
        File folder = files(context);
        if (!folder.isDirectory() && !folder.mkdirs() && !folder.isDirectory()) {
            throw new IOException("Could not create favourites");
        }
        File temp = File.createTempFile("import-", ".tmp", folder);
        try {
            try (var output = new FileOutputStream(temp)) {
                transfer(input, output, MAX_BYTES);
            }
            var bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(temp.getPath(), bounds);
            String ext = switch (bounds.outMimeType == null ? "" : bounds.outMimeType) {
                case "image/gif" -> "gif";
                case "image/webp" -> "webp";
                case "image/png" -> "png";
                case "image/jpeg" -> "jpg";
                default -> throw new IOException("Choose a GIF, WebP, PNG or JPEG image");
            };
            if (ReactionCatalogue.downloadable(id) && !id.endsWith("_" + ext)) {
                throw new IOException("Reaction did not match the selected format");
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0 ||
                    bounds.outWidth > 4096 || bounds.outHeight > 4096) {
                throw new IOException("Images must be at most 4096 × 4096 pixels");
            }
            String file = UUID.randomUUID() + "." + ext;
            String name = ReactionCatalogue.downloadable(id)
                    ? (title.isEmpty() ? "Reaction" : sanitizeTitle(title))
                    : cleanTitle(title, ext);
            synchronized (LOCK) {
                var list = favourites();
                for (var favourite : list) {
                    if (favourite.id().equals(id)) return favourite;
                }
                if (list.size() >= 120) throw new IOException("Remove a favourite before saving another");
                if (!temp.renameTo(new File(folder, file))) throw new IOException("Could not save image");
                var result = new Favourite(id, name, file);
                list.add(0, result);
                save(list);
                return result;
            }
        } finally {
            temp.delete();
        }
    }

    private void save(List<Favourite> list) {
        var values = new JSONArray();
        for (var item : list) {
            try {
                values.put(new JSONObject().put("id", item.id()).put("file", item.file()).put("title", item.title()));
            } catch (JSONException impossible) {
                throw new IllegalStateException(impossible);
            }
        }
        prefs.edit().putString("favourites", values.toString()).apply();
    }

    Attachment attachment(Favourite local) {
        return new Attachment(MediaProvider.local(local.file()), ReactionCatalogue.sourceLink(local.id()),
                attributedTitle(local.id(), local.title()), mime(local.file()));
    }

    Attachment attachment(Remote remote, java.util.function.Predicate<String> supported) {
        for (String ext : List.of("gif","webp","png","jpg")) {
            var media = remote.formats().get(ext);
            if (media != null && supported.test(TYPES.get(ext))) {
                return new Attachment(MediaProvider.remote(remote.id(), media, ext),
                        remote.link(), attributedTitle(remote.id(), remote.title()), TYPES.get(ext));
            }
        }
        return null;
    }

    private String attributedTitle(String id, String title) {
        return ReactionCatalogue.downloadable(id) ? title + " · " + ReactionCatalogue.CREDIT : title;
    }

    Bitmap preview(Favourite favourite, Remote remote, int pixels) throws IOException {
        var source = previewSource(favourite, remote == null ? null : remote.preview(), 768 * 1024);
        return source == null ? null : ImageDecoder.decodeBitmap(source, previewSize(pixels));
    }

    Drawable animatedPreview(Favourite favourite, Remote remote, int pixels) throws IOException {
        Uri uri = null;
        if (remote != null) uri = remote.formats().getOrDefault("webp", remote.formats().get("gif"));
        var source = previewSource(favourite, uri, MAX_BYTES);
        return source == null ? null : ImageDecoder.decodeDrawable(source, previewSize(pixels));
    }

    private ImageDecoder.Source previewSource(Favourite favourite, Uri remote, int limit) throws IOException {
        if (favourite != null && !favourite.file().isEmpty()) {
            return ImageDecoder.createSource(new File(files(context), favourite.file()));
        }
        if (remote == null) return null;
        var connection = connect(remote);
        try (var input = connection.getInputStream()) {
            byte[] bytes = input.readNBytes(limit + 1);
            if (bytes.length > limit) throw new IOException("Preview is too large");
            return ImageDecoder.createSource(ByteBuffer.wrap(bytes));
        } finally {
            connection.disconnect();
        }
    }

    private static ImageDecoder.OnHeaderDecodedListener previewSize(int pixels) {
        return (decoder, info, source) -> {
            int height = info.getSize().getHeight(), width = info.getSize().getWidth();
            float scale = Math.min(1f, pixels / (float) Math.max(width, height));
            decoder.setTargetSize(Math.max(1, Math.round(width*scale)), Math.max(1, Math.round(height*scale)));
        };
    }

    private static JSONObject get(Uri address) throws IOException, JSONException {
        var connection = connect(address);
        try (var input = connection.getInputStream()) {
            byte[] data = input.readNBytes(1_048_577);
            if (data.length > 1_048_576) throw new IOException("Search response is too large");
            return new JSONObject(new String(data, StandardCharsets.UTF_8));
        } finally {
            connection.disconnect();
        }
    }

    static List<Remote> decode(JSONObject json) {
        var rows = json.optJSONArray("results");
        if (rows == null) return List.of();
        var items = new ArrayList<Remote>();
        for (int i=0; i<rows.length(); i++) {
            var row = rows.optJSONObject(i);
            if (row == null) continue;
            String id = row.optString("id");
            var media = row.optJSONObject("media_formats");
            if (!id.matches("[A-Za-z0-9_-]{1,128}") || ReactionCatalogue.downloadable(id) || media == null) continue;
            var formats = new HashMap<String, Uri>();
            for (String ext : TYPES.keySet()) {
                var file = remoteUrl(media, ext);
                if (file != null) formats.put(ext, file);
            }
            if (formats.isEmpty()) continue;
            Uri preview = remoteUrl(media,"tinygif");
            if (preview == null) preview = remoteUrl(media,"tinywebp");
            if (preview == null) preview = formats.get("png");
            String title = row.optString("content_description", row.optString("title", "GIF"));
            if (title.isBlank()) title = "GIF";
            Uri link = Uri.parse(row.optString("itemurl", row.optString("url")));
            if (!"https".equals(link.getScheme())) link = null;
            items.add(new Remote(id, title, preview, formats, link));
        }
        return items;
    }

    private static Uri remoteUrl(JSONObject media, String key) {
        var format = media.optJSONObject(key);
        if (format == null || format.optLong("size", 0) > MAX_BYTES) return null;
        var uri = Uri.parse(format.optString("url"));
        return secureUrl(uri) && List.of("static.klipy.com", "static1.klipy.com", "static2.klipy.com")
                .contains(uri.getHost()) ? uri : null;
    }

    static boolean validMediaUrl(Uri uri) {
        return secureUrl(uri) && (ReactionCatalogue.validAsset(uri)
                || List.of("static.klipy.com", "static1.klipy.com", "static2.klipy.com").contains(uri.getHost()));
    }

    private static boolean secureUrl(Uri uri) {
        return "https".equals(uri.getScheme()) && uri.getUserInfo() == null && uri.getPort() == -1
                && uri.getHost() != null;
    }

    static HttpURLConnection connect(Uri url) throws IOException {
        var connection = (HttpURLConnection) URI.create(url.toString()).toURL().openConnection();
        connection.setInstanceFollowRedirects(false);
        connection.setConnectTimeout(6000);
        connection.setReadTimeout(8000);
        connection.setUseCaches(false);
        return connection;
    }

    static void transfer(InputStream input, OutputStream output, long limit) throws IOException {
        var buffer = new byte[8192];
        long size = 0;
        for (int length; (length = input.read(buffer)) != -1;) {
            size += length;
            if (size > limit) throw new IOException("Image is larger than 18 MB");
            output.write(buffer, 0, length);
        }
    }

    static File files(Context context) { return new File(context.getFilesDir(), "favourites"); }

    static String mime(String file) {
        return TYPES.get(file.substring(file.lastIndexOf('.')+1));
    }
}
