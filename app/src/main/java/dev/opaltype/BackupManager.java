// SPDX-License-Identifier: Unlicense
package dev.opaltype;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.BitmapFactory;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/** Exports and restores all Opaltype settings, shortcuts, learned words, and saved media files as a ZIP archive. */
final class BackupManager {
    private static final int FORMAT_VERSION = 1;
    private static final int MAX_ENTRIES = 256;
    private static final int MAX_JSON_BYTES = 4 * 1024 * 1024;
    private static final long MAX_TOTAL_BYTES = 256L * 1024L * 1024L;
    private static final String PREFS_MAIN = "opaltype";
    private static final String PREFS_LEARNED = "opaltype_learned";
    private static final String ENTRY_MANIFEST = "manifest.json";
    private static final String ENTRY_PREFS_MAIN = "prefs_opaltype.json";
    private static final String ENTRY_PREFS_LEARNED = "prefs_learned.json";
    private static final String MEDIA_PREFIX = "favourites/";
    private static final String FILE_PATTERN = "[a-f0-9-]{36}\\.(gif|webp|png|jpg)";

    record Summary(int settingsCount, int learnedCount, int favouriteFiles) {}

    private BackupManager() {}

    static Summary exportBackup(Context context, OutputStream output) throws IOException {
        var mainPrefs = context.getSharedPreferences(PREFS_MAIN, Context.MODE_PRIVATE);
        var learnedPrefs = context.getSharedPreferences(PREFS_LEARNED, Context.MODE_PRIVATE);
        var mainJson = encodePrefs(mainPrefs);
        var learnedJson = encodePrefs(learnedPrefs);
        var learnedCount = new LearnedDictionary(context).size();

        File mediaDir = MediaShelf.files(context);
        File[] files = mediaDir.isDirectory() ? mediaDir.listFiles() : null;
        int mediaCount = 0;

        try (var zip = new ZipOutputStream(output)) {
            writeUtf8Entry(zip, ENTRY_PREFS_MAIN, mainJson.toString());
            writeUtf8Entry(zip, ENTRY_PREFS_LEARNED, learnedJson.toString());

            if (files != null) {
                for (File file : files) {
                    if (!file.isFile() || !file.getName().matches(FILE_PATTERN)) continue;
                    zip.putNextEntry(new ZipEntry(MEDIA_PREFIX + file.getName()));
                    try (var input = new FileInputStream(file)) {
                        MediaShelf.transfer(input, zip, MediaShelf.MAX_BYTES);
                    }
                    zip.closeEntry();
                    mediaCount++;
                }
            }

            try {
                var manifest = new JSONObject()
                        .put("format", FORMAT_VERSION)
                        .put("app", "opaltype")
                        .put("exportedAt", Instant.now().toString())
                        .put("settingsCount", mainJson.length())
                        .put("learnedCount", learnedCount)
                        .put("favouriteFiles", mediaCount);
                writeUtf8Entry(zip, ENTRY_MANIFEST, manifest.toString());
            } catch (JSONException error) {
                throw new IOException("Could not write backup manifest", error);
            }
            zip.finish();
        }
        return new Summary(mainJson.length(), learnedCount, mediaCount);
    }

    static Summary restoreBackup(Context context, InputStream input) throws IOException {
        File stage = new File(context.getCacheDir(), "backup-stage-" + UUID.randomUUID());
        File stageMedia = new File(stage, "favourites");
        if (!stageMedia.mkdirs()) throw new IOException("Could not create staging directory");
        try {
            String manifestText = null;
            String mainPrefsText = null;
            String learnedPrefsText = null;
            Set<String> stagedFiles = new HashSet<>();
            long totalBytes = 0L;
            int entries = 0;

            try (var zip = new ZipInputStream(input)) {
                for (ZipEntry entry; (entry = zip.getNextEntry()) != null;) {
                    entries++;
                    if (entries > MAX_ENTRIES) throw new IOException("Backup archive has too many entries");
                    String name = entry.getName();
                    if (name == null || name.isEmpty() || name.startsWith("/") || name.contains("\\") || name.contains("..")) {
                        throw new IOException("Backup archive contains an invalid path");
                    }
                    if (entry.isDirectory()) continue;

                    if (ENTRY_MANIFEST.equals(name)) {
                        byte[] data = readLimited(zip, MAX_JSON_BYTES);
                        totalBytes += data.length;
                        manifestText = new String(data, StandardCharsets.UTF_8);
                    } else if (ENTRY_PREFS_MAIN.equals(name)) {
                        byte[] data = readLimited(zip, MAX_JSON_BYTES);
                        totalBytes += data.length;
                        mainPrefsText = new String(data, StandardCharsets.UTF_8);
                    } else if (ENTRY_PREFS_LEARNED.equals(name)) {
                        byte[] data = readLimited(zip, MAX_JSON_BYTES);
                        totalBytes += data.length;
                        learnedPrefsText = new String(data, StandardCharsets.UTF_8);
                    } else if (name.startsWith(MEDIA_PREFIX)) {
                        String fileName = name.substring(MEDIA_PREFIX.length());
                        if (!fileName.matches(FILE_PATTERN)) {
                            throw new IOException("Backup contains an unexpected media file name");
                        }
                        File target = new File(stageMedia, fileName);
                        if (!target.getCanonicalPath().startsWith(stageMedia.getCanonicalPath() + File.separator)) {
                            throw new IOException("Backup path escaped staging directory");
                        }
                        try (var out = new FileOutputStream(target)) {
                            MediaShelf.transfer(zip, out, MediaShelf.MAX_BYTES);
                        }
                        totalBytes += target.length();
                        validateMediaFile(target, fileName);
                        stagedFiles.add(fileName);
                    } else {
                        throw new IOException("Backup contains an unsupported entry");
                    }
                    if (totalBytes > MAX_TOTAL_BYTES) {
                        throw new IOException("Backup archive exceeds the allowed size");
                    }
                    zip.closeEntry();
                }
            }

            if (manifestText == null || mainPrefsText == null || learnedPrefsText == null) {
                throw new IOException("Backup archive is missing required files");
            }

            final JSONObject manifest;
            final JSONObject mainJson;
            final JSONObject learnedJson;
            try {
                manifest = new JSONObject(manifestText);
                if (manifest.optInt("format", -1) != FORMAT_VERSION || !"opaltype".equals(manifest.optString("app"))) {
                    throw new IOException("Backup format is not supported");
                }
                mainJson = new JSONObject(mainPrefsText);
                learnedJson = new JSONObject(learnedPrefsText);
                sanitizeFavouritesList(mainJson, stagedFiles);
                validatePrefsJson(mainJson);
                validatePrefsJson(learnedJson);
            } catch (JSONException error) {
                throw new IOException("Backup archive contains invalid JSON data", error);
            }

            // Atomically swap favourites directory with rollback on failure.
            File liveDir = MediaShelf.files(context);
            File previousDir = new File(context.getFilesDir(), "favourites-prev-" + UUID.randomUUID());
            boolean hadLiveDir = liveDir.exists();
            if (hadLiveDir && !liveDir.renameTo(previousDir)) {
                throw new IOException("Could not prepare existing favourites for replacement");
            }
            boolean swapped = false;
            try {
                if (!stageMedia.renameTo(liveDir)) {
                    throw new IOException("Could not install restored favourites");
                }
                swapped = true;
                var mainPrefs = context.getSharedPreferences(PREFS_MAIN, Context.MODE_PRIVATE);
                var learnedPrefs = context.getSharedPreferences(PREFS_LEARNED, Context.MODE_PRIVATE);
                if (!applyPrefs(mainPrefs, mainJson) || !applyPrefs(learnedPrefs, learnedJson)) {
                    throw new IOException("Could not write restored preferences");
                }
                if (hadLiveDir) deleteTree(previousDir);
            } catch (IOException | RuntimeException error) {
                if (swapped) deleteTree(liveDir);
                if (hadLiveDir) previousDir.renameTo(liveDir);
                throw error;
            }

            int learnedCount = new LearnedDictionary(context).size();
            return new Summary(mainJson.length(), learnedCount, stagedFiles.size());
        } finally {
            deleteTree(stage);
        }
    }

    private static JSONObject encodePrefs(SharedPreferences prefs) throws IOException {
        var root = new JSONObject();
        try {
            for (Map.Entry<String, ?> entry : prefs.getAll().entrySet()) {
                String key = entry.getKey();
                Object value = entry.getValue();
                if (key == null || value == null) continue;
                var item = new JSONObject();
                if (value instanceof Boolean b) {
                    item.put("t", "b").put("v", b);
                } else if (value instanceof String s) {
                    item.put("t", "s").put("v", s);
                } else if (value instanceof Integer i) {
                    item.put("t", "i").put("v", i);
                } else if (value instanceof Long l) {
                    item.put("t", "l").put("v", l);
                } else if (value instanceof Float f) {
                    item.put("t", "f").put("v", f.doubleValue());
                } else if (value instanceof Set<?> set) {
                    var arr = new JSONArray();
                    for (Object element : set) {
                        if (element instanceof String s) arr.put(s);
                    }
                    item.put("t", "ss").put("v", arr);
                } else {
                    continue;
                }
                root.put(key, item);
            }
        } catch (JSONException error) {
            throw new IOException("Could not encode preferences", error);
        }
        return root;
    }

    private static void validatePrefsJson(JSONObject root) throws JSONException, IOException {
        for (Iterator<String> keys = root.keys(); keys.hasNext();) {
            String key = keys.next();
            var item = root.getJSONObject(key);
            String type = item.getString("t");
            switch (type) {
                case "b", "s", "i", "l", "f", "ss" -> { }
                default -> throw new IOException("Unsupported preference type: " + type);
            }
            if (!item.has("v")) throw new IOException("Missing preference value for " + key);
        }
    }

    private static boolean applyPrefs(SharedPreferences prefs, JSONObject root) throws IOException {
        var editor = prefs.edit().clear();
        try {
            for (Iterator<String> keys = root.keys(); keys.hasNext();) {
                String key = keys.next();
                var item = root.getJSONObject(key);
                switch (item.getString("t")) {
                    case "b" -> editor.putBoolean(key, item.getBoolean("v"));
                    case "s" -> editor.putString(key, item.getString("v"));
                    case "i" -> editor.putInt(key, item.getInt("v"));
                    case "l" -> editor.putLong(key, item.getLong("v"));
                    case "f" -> editor.putFloat(key, (float) item.getDouble("v"));
                    case "ss" -> {
                        var arr = item.getJSONArray("v");
                        var set = new HashSet<String>();
                        for (int i = 0; i < arr.length(); i++) set.add(arr.getString(i));
                        editor.putStringSet(key, set);
                    }
                    default -> throw new IOException("Unsupported preference type");
                }
            }
        } catch (JSONException error) {
            throw new IOException("Could not decode restored preferences", error);
        }
        return editor.commit();
    }

    private static void sanitizeFavouritesList(JSONObject mainJson, Set<String> stagedFiles) throws JSONException {
        var favItem = mainJson.optJSONObject("favourites");
        if (favItem == null || !"s".equals(favItem.optString("t"))) return;
        var source = new JSONArray(favItem.optString("v", "[]"));
        var clean = new JSONArray();
        for (int i = 0; i < source.length() && clean.length() < 120; i++) {
            var row = source.optJSONObject(i);
            if (row == null) continue;
            String id = row.optString("id");
            String title = row.optString("title");
            String file = row.optString("file");
            if (id.isEmpty()) continue;
            if (!file.isEmpty() && !stagedFiles.contains(file)) continue;
            clean.put(new JSONObject().put("id", id).put("title", title).put("file", file));
        }
        favItem.put("v", clean.toString());
    }

    private static void validateMediaFile(File file, String fileName) throws IOException {
        var bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getPath(), bounds);
        String expected = MediaShelf.mime(fileName);
        if (expected == null || !expected.equals(bounds.outMimeType)) {
            throw new IOException("Restored image does not match its file extension");
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0
                || bounds.outWidth > 4096 || bounds.outHeight > 4096) {
            throw new IOException("Restored image dimensions are out of bounds");
        }
    }

    private static void writeUtf8Entry(ZipOutputStream zip, String name, String content) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(content.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

    private static byte[] readLimited(InputStream in, int limit) throws IOException {
        var buffer = new byte[4096];
        var out = new ByteArrayOutputStream();
        int total = 0;
        for (int n; (n = in.read(buffer)) != -1;) {
            total += n;
            if (total > limit) throw new IOException("Backup metadata entry is too large");
            out.write(buffer, 0, n);
        }
        return out.toByteArray();
    }

    private static void deleteTree(File target) {
        if (target == null || !target.exists()) return;
        File[] children = target.listFiles();
        if (children != null) {
            for (File child : children) deleteTree(child);
        }
        target.delete();
    }
}
