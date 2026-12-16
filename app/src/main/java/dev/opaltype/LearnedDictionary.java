// SPDX-License-Identifier: Unlicense
package dev.opaltype;

import android.content.Context;
import android.content.SharedPreferences;

import dev.opaltype.engine.LearningStore;

import java.util.List;
import java.util.Set;

/**
 * Persists user-learned spellings locally in app-private shared preferences.
 */
final class LearnedDictionary {
    private static final String PREFS_NAME = "opaltype_learned";
    private static final String KEY_STORE = "store_v1";

    private final SharedPreferences prefs;
    private LearningStore store;
    private Runnable listener;
    private final SharedPreferences.OnSharedPreferenceChangeListener prefsListener = (shared, key) -> {
        if (!KEY_STORE.equals(key)) return;
        reload();
        if (listener != null) listener.run();
    };

    LearnedDictionary(Context context) {
        prefs = context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        reload();
    }

    synchronized void reload() {
        store = LearningStore.deserialize(prefs.getString(KEY_STORE, ""));
    }

    void registerListener(Runnable onChange) {
        listener = onChange;
        prefs.registerOnSharedPreferenceChangeListener(prefsListener);
    }

    void unregisterListener() {
        prefs.unregisterOnSharedPreferenceChangeListener(prefsListener);
        listener = null;
    }

    synchronized boolean isLearned(String language, String word) {
        return store.isLearned(language, word);
    }

    synchronized boolean recordIgnoredCorrection(String language, String rawWord, String rejectedCorrection) {
        boolean learned = store.recordIgnoredCorrection(language, rawWord, rejectedCorrection,
                System.currentTimeMillis());
        save();
        return learned;
    }

    synchronized void recordAcceptedCorrection(String language, String rawWord) {
        int beforePending = store.serialize().length();
        store.recordAcceptedCorrection(language, rawWord);
        if (store.serialize().length() != beforePending) save();
    }

    synchronized boolean remove(String language, String word) {
        boolean removed = store.remove(language, word);
        if (removed) save();
        return removed;
    }

    synchronized void clearAll() {
        store.clearAll();
        save();
    }

    synchronized int size() {
        return store.size();
    }

    synchronized List<LearningStore.Entry> entries() {
        return store.entries();
    }

    synchronized Set<String> learnedWordsFor(String language) {
        return store.learnedWordsFor(language);
    }

    synchronized List<String> complete(String language, String prefix, int limit) {
        return store.complete(language, prefix, limit);
    }

    private void save() {
        prefs.edit().putString(KEY_STORE, store.serialize()).apply();
    }
}
