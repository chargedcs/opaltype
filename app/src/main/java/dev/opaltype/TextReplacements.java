// SPDX-License-Identifier: Unlicense
package dev.opaltype;

import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Manages user-defined text-replacement shortcuts stored in shared preferences.
 */
final class TextReplacements {
    record Entry(String shortcut, String phrase) {}

    static final String PREFIX = "replace:";
    private static final String SEEDED_KEY = "replace_seeded";

    private TextReplacements() {}

    static void ensureDefaults(SharedPreferences prefs) {
        if (prefs.getBoolean(SEEDED_KEY, false)) return;
        var editor = prefs.edit().putBoolean(SEEDED_KEY, true);
        if (!prefs.contains(PREFIX + "omw")) {
            editor.putString(PREFIX + "omw", "On my way!");
        }
        editor.apply();
    }

    static List<Entry> list(SharedPreferences prefs) {
        var result = new ArrayList<Entry>();
        for (Map.Entry<String, ?> item : prefs.getAll().entrySet()) {
            String key = item.getKey();
            if (!key.startsWith(PREFIX) || !(item.getValue() instanceof String phrase)) continue;
            String shortcut = key.substring(PREFIX.length());
            if (!shortcut.isEmpty() && !phrase.isEmpty()) {
                result.add(new Entry(shortcut, phrase));
            }
        }
        result.sort(Comparator.comparing(Entry::shortcut, String.CASE_INSENSITIVE_ORDER));
        return result;
    }

    static int count(SharedPreferences prefs) {
        int total = 0;
        for (Map.Entry<String, ?> item : prefs.getAll().entrySet()) {
            String key = item.getKey();
            if (key.startsWith(PREFIX) && key.length() > PREFIX.length()
                    && item.getValue() instanceof String phrase && !phrase.isEmpty()) {
                total++;
            }
        }
        return total;
    }

    static String normalizeShortcut(String raw) {
        return raw == null ? "" : raw.strip().toLowerCase(Locale.ROOT);
    }

    static boolean isValidShortcut(String shortcut) {
        return shortcut != null && shortcut.matches("[\\p{L}]{1,40}");
    }

    static void save(SharedPreferences prefs, String shortcut, String phrase) {
        String key = PREFIX + normalizeShortcut(shortcut);
        String cleanPhrase = phrase == null ? "" : phrase.strip();
        var editor = prefs.edit().putBoolean(SEEDED_KEY, true);
        if (cleanPhrase.isEmpty()) editor.remove(key);
        else editor.putString(key, cleanPhrase);
        editor.apply();
    }

    static void remove(SharedPreferences prefs, String shortcut) {
        prefs.edit().putBoolean(SEEDED_KEY, true).remove(PREFIX + normalizeShortcut(shortcut)).apply();
    }

    static void clearAll(SharedPreferences prefs) {
        var editor = prefs.edit().putBoolean(SEEDED_KEY, true);
        for (String key : prefs.getAll().keySet()) {
            if (key.startsWith(PREFIX)) editor.remove(key);
        }
        editor.apply();
    }
}
