// SPDX-License-Identifier: Unlicense
package dev.opaltype.engine;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Tracks ignored automatic corrections and promotes repeated spellings to learned words.
 */
public final class LearningStore {
    public static final int DEFAULT_THRESHOLD = 3;

    public record Entry(String language, String word, String ignoredCorrection, long learnedAt) {}

    private static final class Pending {
        String display;
        String lastCorrection;
        int count;

        Pending(String display, String lastCorrection, int count) {
            this.display = display;
            this.lastCorrection = lastCorrection;
            this.count = count;
        }
    }

    private final Map<String, Entry> learned = new HashMap<>();
    private final Map<String, Pending> pending = new HashMap<>();
    private final int threshold;

    public LearningStore() {
        this(DEFAULT_THRESHOLD);
    }

    public LearningStore(int threshold) {
        this.threshold = Math.max(1, threshold);
    }

    public boolean isLearned(String language, String word) {
        String key = key(language, word);
        return key != null && learned.containsKey(key);
    }

    public boolean recordIgnoredCorrection(String language, String rawWord,
                                           String rejectedCorrection, long nowMillis) {
        String cleanLang = cleanToken(language);
        String cleanWord = cleanWord(rawWord);
        if (cleanLang == null || cleanWord == null) return false;
        String cleanRejected = cleanField(rejectedCorrection);
        String k = key(cleanLang, cleanWord);

        Entry existing = learned.get(k);
        if (existing != null) {
            if (!cleanRejected.isEmpty() && !cleanRejected.equals(existing.ignoredCorrection())) {
                learned.put(k, new Entry(existing.language(), existing.word(), cleanRejected, existing.learnedAt()));
            }
            return false;
        }

        Pending state = pending.get(k);
        if (state == null) {
            state = new Pending(cleanWord, cleanRejected, 1);
            pending.put(k, state);
        } else {
            state.display = cleanWord;
            if (!cleanRejected.isEmpty()) state.lastCorrection = cleanRejected;
            state.count++;
        }

        if (state.count >= threshold) {
            learned.put(k, new Entry(cleanLang, state.display, state.lastCorrection, nowMillis));
            pending.remove(k);
            return true;
        }
        return false;
    }

    public void recordAcceptedCorrection(String language, String rawWord) {
        String k = key(language, rawWord);
        if (k == null) return;
        Pending state = pending.get(k);
        if (state == null) return;
        state.count--;
        if (state.count <= 0) pending.remove(k);
    }

    public boolean remove(String language, String word) {
        String k = key(language, word);
        if (k == null) return false;
        boolean removedLearned = learned.remove(k) != null;
        boolean removedPending = pending.remove(k) != null;
        return removedLearned || removedPending;
    }

    public void clearAll() {
        learned.clear();
        pending.clear();
    }

    public int size() {
        return learned.size();
    }

    public List<Entry> entries() {
        var list = new ArrayList<>(learned.values());
        list.sort(Comparator.comparingLong(Entry::learnedAt).reversed()
                .thenComparing(Entry::word, String.CASE_INSENSITIVE_ORDER));
        return List.copyOf(list);
    }

    public Set<String> learnedWordsFor(String language) {
        String lang = cleanToken(language);
        if (lang == null) return Set.of();
        String target = lang.toLowerCase(Locale.ROOT);
        var words = new HashSet<String>();
        for (Entry entry : learned.values()) {
            if (entry.language().toLowerCase(Locale.ROOT).equals(target)) {
                words.add(entry.word().toLowerCase(Locale.ROOT));
            }
        }
        return Set.copyOf(words);
    }

    public List<String> complete(String language, String prefix, int limit) {
        if (limit <= 0) return List.of();
        String lang = cleanToken(language);
        String cleanPrefix = cleanWord(prefix);
        if (lang == null || cleanPrefix == null) return List.of();
        String targetLang = lang.toLowerCase(Locale.ROOT);
        String lowerPrefix = cleanPrefix.toLowerCase(Locale.ROOT);
        String foldedPrefix = Lexicon.fold(lowerPrefix);

        var matches = new ArrayList<Entry>();
        for (Entry entry : learned.values()) {
            if (!entry.language().toLowerCase(Locale.ROOT).equals(targetLang)) continue;
            String lowerWord = entry.word().toLowerCase(Locale.ROOT);
            if (lowerWord.startsWith(lowerPrefix) || Lexicon.fold(lowerWord).startsWith(foldedPrefix)) {
                matches.add(entry);
            }
        }
        matches.sort(Comparator.comparingInt((Entry e) -> e.word().length())
                .thenComparing(Comparator.comparingLong(Entry::learnedAt).reversed())
                .thenComparing(Entry::word, String.CASE_INSENSITIVE_ORDER));

        var result = new ArrayList<String>(Math.min(limit, matches.size()));
        for (int i = 0; i < matches.size() && result.size() < limit; i++) {
            result.add(matches.get(i).word());
        }
        return result;
    }

    public String serialize() {
        var out = new StringBuilder();
        for (Entry entry : entries()) {
            out.append("L\t")
                    .append(entry.language()).append('\t')
                    .append(entry.word()).append('\t')
                    .append(entry.ignoredCorrection()).append('\t')
                    .append(entry.learnedAt()).append('\n');
        }
        for (var mapEntry : pending.entrySet()) {
            int sep = mapEntry.getKey().indexOf(':');
            if (sep <= 0) continue;
            String lang = mapEntry.getKey().substring(0, sep);
            Pending state = mapEntry.getValue();
            out.append("P\t")
                    .append(lang).append('\t')
                    .append(state.display).append('\t')
                    .append(state.lastCorrection).append('\t')
                    .append(state.count).append('\n');
        }
        return out.toString();
    }

    public static LearningStore deserialize(String data) {
        var store = new LearningStore();
        if (data == null || data.isEmpty()) return store;
        for (String line : data.split("\n")) {
            if (line.isEmpty()) continue;
            String[] parts = line.split("\t", -1);
            if (parts.length != 5) continue;
            String type = parts[0];
            String lang = cleanToken(parts[1]);
            String word = cleanWord(parts[2]);
            String ignored = cleanField(parts[3]);
            if (lang == null || word == null) continue;
            String k = key(lang, word);
            if (k == null) continue;
            try {
                if ("L".equals(type)) {
                    long learnedAt = Long.parseLong(parts[4]);
                    store.learned.put(k, new Entry(lang, word, ignored, learnedAt));
                    store.pending.remove(k);
                } else if ("P".equals(type) && !store.learned.containsKey(k)) {
                    int count = Integer.parseInt(parts[4]);
                    if (count > 0 && count < store.threshold) {
                        store.pending.put(k, new Pending(word, ignored, count));
                    }
                }
            } catch (NumberFormatException ignoredLine) {
                // Skip malformed entries rather than discarding valid learned words.
            }
        }
        return store;
    }

    private static String key(String language, String word) {
        String lang = cleanToken(language);
        String clean = cleanWord(word);
        if (lang == null || clean == null) return null;
        return lang.toLowerCase(Locale.ROOT) + ":" + clean.toLowerCase(Locale.ROOT);
    }

    private static String cleanToken(String value) {
        if (value == null) return null;
        String trimmed = value.strip();
        if (trimmed.isEmpty() || trimmed.indexOf('\t') >= 0 || trimmed.indexOf('\n') >= 0
                || trimmed.indexOf('\r') >= 0 || trimmed.indexOf(':') >= 0) {
            return null;
        }
        return trimmed;
    }

    private static String cleanWord(String value) {
        if (value == null) return null;
        String normalized = value.strip().replace('’', '\'');
        if (normalized.isEmpty() || normalized.length() > 40 || normalized.indexOf('\t') >= 0
                || normalized.indexOf('\n') >= 0 || normalized.indexOf('\r') >= 0) {
            return null;
        }
        return normalized;
    }

    private static String cleanField(String value) {
        if (value == null) return "";
        return value.strip().replace('\t', ' ').replace('\n', ' ').replace('\r', ' ');
    }
}
