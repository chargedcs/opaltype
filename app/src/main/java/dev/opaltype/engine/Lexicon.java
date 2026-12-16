// SPDX-License-Identifier: Unlicense
package dev.opaltype.engine;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.regex.Pattern;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class Lexicon {
    public record Suggestions(List<String> words, String autoCorrection) {}

    private record Word(String text, String shape, String gesture, int rank, int mask, int freqPenalty) {}
    private record Prefix(String key, Word word) {}
    private record ScoredWord(Word word, int score) {}

    private record CoreResult(List<String> words, String autoCorrection, int bestEdit) {}

    private static final int INF = 1_000_000;
    private static final Pattern MARKS = Pattern.compile("\\p{M}+");
    private static final Pattern NON_LATIN = Pattern.compile("[^a-z]");
    private static final Map<String, String> EN_CONTRACTIONS = buildEnglishContractions();
    private static final Map<String, String> EN_CONTRACTION_SUGGESTIONS = contractions(
            "it's we're we'll I'll she'll I'd let's");
    private static final Map<String, String> FR_CONTRACTIONS = contractions(
            "j'ai j'avais j'aime j'étais j'espère c'est c'était d'accord d'ailleurs n'est "
            + "n'était s'il s'ils qu'il qu'ils qu'elle qu'elles qu'on aujourd'hui");
    private static final Map<String, String> EN_AUTO_PROPER_CASE = buildEnglishProperCase();
    private static final Map<String, String> FR_AUTO_PROPER_CASE = buildFrenchProperCase();
    private static final Set<String> EN_PROPER_NOUN_BASES = buildEnglishProperBases();
    private static final int CORRECTION_RANK = 25_000;
    private static final int MAX_WORD_LEN = 24;
    private static final float[] QWERTY_X = new float[26];
    private static final float[] QWERTY_Y = new float[26];
    static {
        String[] rows = {"qwertyuiop", "asdfghjkl", "zxcvbnm"};
        float[] offsets = {0f, 0.5f, 1.5f};
        for (int row = 0; row < rows.length; row++) {
            for (int i = 0; i < rows[row].length(); i++) {
                int letter = rows[row].charAt(i) - 'a';
                QWERTY_X[letter] = i + offsets[row];
                QWERTY_Y[letter] = row;
            }
        }
    }
    private final Prefix[] sorted;
    private final Map<String, List<String>> prefixes = new HashMap<>();
    private final Word[][] byLength = new Word[MAX_WORD_LEN + 1][];
    private final Map<Integer, List<Word>> endpoints = new HashMap<>();
    private final Set<String> known = new HashSet<>();
    private final float[] startWeights = new float[26];
    private final float[][] bigramWeights = new float[26][26];
    private final Map<String, float[]> prefixNext = new HashMap<>();

    public Lexicon(List<String> ranked) {
        var search = new ArrayList<Prefix>(ranked.size());
        @SuppressWarnings("unchecked")
        List<Word>[] buckets = new List[MAX_WORD_LEN + 1];
        for (int i = 0; i <= MAX_WORD_LEN; i++) buckets[i] = new ArrayList<>();

        for (String text : ranked) {
            if (!known.add(text)) continue;
            String folded = fold(text);
            String shape = NON_LATIN.matcher(folded).replaceAll("");
            if (shape.isEmpty()) continue;
            int rank = known.size();
            var word = new Word(text, shape, squeeze(shape), rank, letterMask(shape),
                    Math.round(145f * (float) Math.log1p(rank)));
            float weight = 1.0f / (12.0f + word.rank);
            startWeights[shape.charAt(0) - 'a'] += weight;
            for (int i = 0; i < shape.length() - 1; i++) {
                bigramWeights[shape.charAt(i) - 'a'][shape.charAt(i + 1) - 'a'] += weight;
            }
            for (int len = 1; len <= 2 && len <= shape.length(); len++) {
                float[] bucket = prefixNext.computeIfAbsent(shape.substring(0, len), k -> new float[27]);
                if (shape.length() == len) bucket[26] += weight;
                else bucket[shape.charAt(len) - 'a'] += weight;
            }
            if (word.rank <= CORRECTION_RANK && shape.length() <= MAX_WORD_LEN
                    && text.codePoints().allMatch(Character::isLetter)) {
                buckets[shape.length()].add(word);
            }
            endpoints.computeIfAbsent(pair(shape.charAt(0), shape.charAt(shape.length()-1)),
                    key -> new ArrayList<>()).add(word);
            addPrefixes(text, text);
            search.add(new Prefix(text,word));
            if (!folded.equals(text)) {
                search.add(new Prefix(folded,word));
                addPrefixes(folded,text);
            }
        }
        for (int i = 0; i <= MAX_WORD_LEN; i++) {
            byLength[i] = buckets[i].toArray(new Word[0]);
        }
        logNormalize(startWeights, 26);
        for (int i = 0; i < 26; i++) logNormalize(bigramWeights[i], 26);
        for (float[] bucket : prefixNext.values()) logNormalize(bucket, 27);
        sorted = search.toArray(new Prefix[0]);
        Arrays.sort(sorted, Comparator.comparing(Prefix::key));
    }

    private static void logNormalize(float[] values, int len) {
        float max = 0f;
        for (int i = 0; i < len; i++) {
            if (values[i] > max) max = values[i];
        }
        if (max <= 0f) return;
        float denom = (float) Math.log1p(100.0);
        float floor = 0.01f * max;
        for (int i = 0; i < len; i++) {
            if (values[i] > 0f) values[i] = (float) (Math.log1p(values[i] / floor) / denom);
        }
    }

    public float nextLetters(String rawPrefix, float[] outWeights) {
        Arrays.fill(outWeights, 0f);
        String prefix = NON_LATIN.matcher(fold(rawPrefix.toLowerCase(Locale.ROOT))).replaceAll("");
        if (prefix.isEmpty()) {
            System.arraycopy(startWeights, 0, outWeights, 0, 26);
            return 0f;
        }
        if (prefix.length() <= 2) {
            float[] bucket = prefixNext.get(prefix);
            if (bucket != null) {
                System.arraycopy(bucket, 0, outWeights, 0, 26);
                return bucket[26];
            }
            float[] bigram = bigramWeights[prefix.charAt(prefix.length() - 1) - 'a'];
            for (int i = 0; i < 26; i++) outWeights[i] = bigram[i] * 0.5f;
            return 0f;
        }
        int lo = 0, hi = sorted.length;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (sorted[mid].key.compareTo(prefix) < 0) lo = mid + 1;
            else hi = mid;
        }
        float endWeight = 0f;
        int scanned = 0;
        for (int i = lo; i < sorted.length && sorted[i].key.startsWith(prefix) && scanned < 256; i++, scanned++) {
            Word next = sorted[i].word;
            if (!sorted[i].key.equals(next.text) && next.text.startsWith(prefix)) continue;
            if (!next.shape.startsWith(prefix)) continue;
            float weight = 1.0f / (12.0f + next.rank);
            if (next.shape.length() == prefix.length()) endWeight += weight;
            else outWeights[next.shape.charAt(prefix.length()) - 'a'] += weight;
        }
        float max = endWeight;
        for (int i = 0; i < 26; i++) {
            if (outWeights[i] > max) max = outWeights[i];
        }
        if (max <= 0f) {
            float[] bigram = bigramWeights[prefix.charAt(prefix.length() - 1) - 'a'];
            for (int i = 0; i < 26; i++) outWeights[i] = bigram[i] * 0.5f;
            return 0f;
        }
        float denom = (float) Math.log1p(100.0);
        float floor = 0.01f * max;
        for (int i = 0; i < 26; i++) {
            if (outWeights[i] > 0f) outWeights[i] = (float) (Math.log1p(outWeights[i] / floor) / denom);
        }
        return endWeight > 0f ? (float) (Math.log1p(endWeight / floor) / denom) : 0f;
    }

    private void addPrefixes(String key, String word) {
        for (int n = 1; n <= Math.min(3, key.length()); n++) {
            var bucket = prefixes.computeIfAbsent(key.substring(0, n), p -> new ArrayList<>(3));
            if (bucket.size() < 3 && !bucket.contains(word)) bucket.add(word);
        }
    }

    public List<String> complete(String input) {
        String key = input.toLowerCase(Locale.ROOT);
        if (key.length() <= 3) return prefixes.getOrDefault(key, List.of());
        int lo = 0, hi = sorted.length;
        while (lo < hi) {
            int mid = (lo+hi) >>> 1;
            if (sorted[mid].key.compareTo(key) < 0) lo = mid+1;
            else hi = mid;
        }
        var best = new ArrayList<Word>(3);
        for (int i=lo; i<sorted.length && sorted[i].key.startsWith(key); i++) {
            Word next = sorted[i].word;
            if (best.contains(next)) continue;
            int rank = 0;
            while (rank < best.size() && best.get(rank).rank < next.rank) rank++;
            if (rank >= 3) continue;
            best.add(rank,next);
            if (best.size() > 3) best.remove(3);
        }
        var result = new ArrayList<String>(best.size());
        for (var word : best) result.add(word.text);
        return result;
    }

    public String correction(String input) {
        return correction(input, null, null, QWERTY_X, QWERTY_Y);
    }

    public String correction(String input, float[] touchX, float[] touchY, float[] keyX, float[] keyY) {
        String auto = suggest(input, touchX, touchY, keyX, keyY, null).autoCorrection();
        return auto != null ? auto : input;
    }

    public Suggestions suggest(String input, float[] touchX, float[] touchY, float[] keyX, float[] keyY,
                               Set<String> personalWords) {
        return suggest(input, touchX, touchY, keyX, keyY, personalWords, false, false);
    }

    public Suggestions suggest(String input, float[] touchX, float[] touchY, float[] keyX, float[] keyY,
                               Set<String> personalWords, boolean properNoun, boolean french) {
        if (input == null || input.isEmpty()) return new Suggestions(List.of(), null);
        String normalized = input.replace('’', '\'');
        if (normalized.length() > 1 && normalized.substring(1).codePoints().anyMatch(Character::isUpperCase)) {
            return new Suggestions(List.of(), null);
        }

        if (!french && normalized.length() >= 3 && normalized.toLowerCase(Locale.ROOT).endsWith("s'")) {
            return new Suggestions(List.of(), null);
        }

        if (!french && normalized.length() >= 4 && normalized.toLowerCase(Locale.ROOT).endsWith("'s")) {
            return suggestPossessive(normalized, touchX, touchY, keyX, keyY, personalWords, properNoun);
        }

        String key = normalized.toLowerCase(Locale.ROOT);
        if (key.length() < 2 || key.length() > MAX_WORD_LEN) return new Suggestions(List.of(), null);
        if (personalWords != null && personalWords.contains(key)) {
            return new Suggestions(List.of(), null);
        }
        if (known.contains(key)) {
            if (!french && properNoun && key.length() >= 4 && key.endsWith("s")) {
                String stem = key.substring(0, key.length() - 1);
                if (EN_PROPER_NOUN_BASES.contains(stem)) {
                    return new Suggestions(List.of(applyProperCase(stem, false) + "'s"), null);
                }
            }
            return new Suggestions(List.of(), null);
        }
        if (!key.codePoints().allMatch(Character::isLetter)) {
            return new Suggestions(List.of(), null);
        }

        if (!french && key.length() >= 4 && key.endsWith("s")) {
            String stem = key.substring(0, key.length() - 1);
            boolean knownStem = known.contains(stem)
                    || (personalWords != null && personalWords.contains(stem))
                    || EN_PROPER_NOUN_BASES.contains(stem);
            if ((properNoun && knownStem) || EN_PROPER_NOUN_BASES.contains(stem)) {
                String canonicalStem = applyProperCase(stem, false);
                String possessive = canonicalStem + "'s";
                return new Suggestions(List.of(possessive, canonicalStem), possessive);
            }
            if (properNoun) {
                float[] sx = touchX != null && touchX.length >= stem.length()
                        ? Arrays.copyOf(touchX, stem.length()) : null;
                float[] sy = sx != null && touchY != null && touchY.length >= stem.length()
                        ? Arrays.copyOf(touchY, stem.length()) : null;
                CoreResult stemRes = suggestCore(stem, sx, sy, keyX, keyY, personalWords, true, false);
                if (stemRes.autoCorrection() != null && stemRes.bestEdit() <= 1350
                        && isProperNounBase(stemRes.autoCorrection(), false)) {
                    String canonical = applyProperCase(stemRes.autoCorrection(), false);
                    String possessive = canonical + "'s";
                    return new Suggestions(List.of(possessive, canonical), possessive);
                }
                return new Suggestions(List.of(stem + "'s"), null);
            }
        }

        CoreResult core = suggestCore(normalized, touchX, touchY, keyX, keyY, personalWords, properNoun, french);
        var words = new ArrayList<String>(core.words().size());
        for (String word : core.words()) {
            String cased = applyProperCase(word, french);
            if (!words.contains(cased)) words.add(cased);
        }
        String auto = core.autoCorrection() != null ? applyProperCase(core.autoCorrection(), french) : null;
        return new Suggestions(List.copyOf(words), auto);
    }

    private Suggestions suggestPossessive(String normalized, float[] touchX, float[] touchY,
                                          float[] keyX, float[] keyY, Set<String> personalWords, boolean properNoun) {
        String base = normalized.substring(0, normalized.length() - 2);
        String baseLower = base.toLowerCase(Locale.ROOT);
        if (base.length() < 2 || base.length() > MAX_WORD_LEN
                || !baseLower.codePoints().allMatch(Character::isLetter)) {
            return new Suggestions(List.of(), null);
        }
        if (personalWords != null && personalWords.contains(baseLower)) {
            return new Suggestions(List.of(), null);
        }
        if (known.contains(baseLower) || isProperNounBase(baseLower, false)) {
            String proper = properCase(base, false);
            if (proper != null) {
                String possessive = proper + "'s";
                return new Suggestions(List.of(possessive), possessive);
            }
            return new Suggestions(List.of(), null);
        }

        float[] bx = touchX != null && touchX.length >= base.length()
                ? Arrays.copyOf(touchX, base.length()) : null;
        float[] by = bx != null && touchY != null && touchY.length >= base.length()
                ? Arrays.copyOf(touchY, base.length()) : null;
        CoreResult baseRes = suggestCore(base, bx, by, keyX, keyY, personalWords, properNoun, false);
        var words = new ArrayList<String>(baseRes.words().size());
        for (String w : baseRes.words()) {
            String possessive = applyProperCase(w, false) + "'s";
            if (!words.contains(possessive)) words.add(possessive);
        }
        String auto = null;
        if (baseRes.autoCorrection() != null) {
            boolean properBase = isProperNounBase(baseRes.autoCorrection(), false);
            boolean allowAuto;
            if (properNoun) {
                allowAuto = properBase && baseRes.bestEdit() <= 1350;
            } else if (Character.isUpperCase(base.charAt(0))) {
                allowAuto = baseRes.bestEdit() <= 1350 && (properBase || baseRes.bestEdit() <= 900);
            } else {
                allowAuto = true;
            }
            if (allowAuto) {
                auto = applyProperCase(baseRes.autoCorrection(), false) + "'s";
            }
        }
        return new Suggestions(List.copyOf(words), auto);
    }

    private CoreResult suggestCore(String input, float[] touchX, float[] touchY, float[] keyX, float[] keyY,
                                   Set<String> personalWords, boolean properNoun, boolean french) {
        String key = input.toLowerCase(Locale.ROOT);
        if (key.length() < 2 || key.length() > MAX_WORD_LEN) return new CoreResult(List.of(), null, INF);
        if (personalWords != null && personalWords.contains(key)) {
            return new CoreResult(List.of(), null, INF);
        }
        if (known.contains(key)) {
            return new CoreResult(List.of(), null, INF);
        }
        if (!key.codePoints().allMatch(Character::isLetter)) {
            return new CoreResult(List.of(), null, INF);
        }
        String query = fold(key);
        if (query.length() != key.length() || !NON_LATIN.matcher(query).replaceAll("").equals(query)) {
            return new CoreResult(List.of(), null, INF);
        }

        float[] kx = keyX != null ? keyX : QWERTY_X;
        float[] ky = keyY != null ? keyY : QWERTY_Y;
        boolean hasCoords = touchX != null && touchY != null && touchX.length >= query.length()
                && touchY.length >= query.length();
        float[] tx = hasCoords ? touchX : null;
        float[] ty = hasCoords ? touchY : null;

        int len = query.length();
        int maxEdits;
        int maxLenDiff;
        int maxEditCost;
        int autoScoreLimit;
        int autoMargin;
        if (len == 2) {
            maxEdits = 1;
            maxLenDiff = 0;
            maxEditCost = 1150;
            autoScoreLimit = -1;
            autoMargin = Integer.MAX_VALUE;
        } else if (len == 3) {
            maxEdits = 1;
            maxLenDiff = 1;
            maxEditCost = 1450;
            autoScoreLimit = 1850;
            autoMargin = 180;
        } else if (len == 4) {
            maxEdits = 2;
            maxLenDiff = 1;
            maxEditCost = 2150;
            autoScoreLimit = 2850;
            autoMargin = 150;
        } else {
            maxEdits = 2;
            maxLenDiff = 2;
            maxEditCost = 2700;
            autoScoreLimit = 3650;
            autoMargin = 120;
        }

        int queryMask = letterMask(query);
        int[] dp0 = new int[MAX_WORD_LEN + 1];
        int[] dp1 = new int[MAX_WORD_LEN + 1];
        int[] dp2 = new int[MAX_WORD_LEN + 1];

        Word best0 = null, best1 = null, best2 = null;
        int score0 = Integer.MAX_VALUE, score1 = Integer.MAX_VALUE, score2 = Integer.MAX_VALUE;
        int best0Edit = INF;

        int minWlen = Math.max(2, len - maxLenDiff);
        int maxWlen = Math.min(MAX_WORD_LEN, len + maxLenDiff);
        for (int wlen = minWlen; wlen <= maxWlen; wlen++) {
            Word[] bucket = byLength[wlen];
            if (bucket == null) continue;
            for (int b = 0; b < bucket.length; b++) {
                Word w = bucket[b];
                if (w.freqPenalty >= score2) continue;
                if (Integer.bitCount(w.mask & ~queryMask) > maxEdits) continue;
                if (Integer.bitCount(queryMask & ~w.mask) > maxEdits) continue;
                int editLimit = Math.min(maxEditCost, score2 - w.freqPenalty - 1);
                if (editLimit < 0) continue;
                int edit = weightedEditCost(query, w.shape, maxEdits, editLimit, tx, ty, kx, ky, dp0, dp1, dp2);
                if (edit < 0) continue;
                if (len == 3 && wlen == 2 && !hasAdjacentDuplicate(query)) {
                    edit += 350;
                    if (edit > editLimit) continue;
                }
                int score = edit + w.freqPenalty;
                if (score < score0) {
                    if (best0 != null && !best0.text.equals(w.text)) {
                        if (best1 != null && !best1.text.equals(w.text)) {
                            best2 = best1;
                            score2 = score1;
                        }
                        best1 = best0;
                        score1 = score0;
                    }
                    best0 = w;
                    score0 = score;
                    best0Edit = edit;
                } else if (score < score1 && (best0 == null || !best0.text.equals(w.text))) {
                    if (best1 != null && !best1.text.equals(w.text)) {
                        best2 = best1;
                        score2 = score1;
                    }
                    best1 = w;
                    score1 = score;
                } else if (score < score2
                        && (best0 == null || !best0.text.equals(w.text))
                        && (best1 == null || !best1.text.equals(w.text))) {
                    best2 = w;
                    score2 = score;
                }
            }
        }

        var suggestions = new ArrayList<String>(3);
        if (best0 != null) suggestions.add(best0.text);
        if (best1 != null) suggestions.add(best1.text);
        if (best2 != null) suggestions.add(best2.text);

        String collapsedAuto = null;
        int collapsedEdit = INF;
        if (hasTripleRepeat(query)) {
            for (int limit = 2; limit >= 1; limit--) {
                String collapsed = collapseRuns(query, limit);
                if (!collapsed.equals(query) && known.contains(collapsed)) {
                    if (!suggestions.contains(collapsed)) {
                        if (suggestions.size() >= 3) suggestions.set(2, collapsed);
                        else suggestions.add(collapsed);
                    }
                    int extra = query.length() - collapsed.length();
                    if (collapsedAuto == null && extra <= 2) {
                        collapsedAuto = collapsed;
                        collapsedEdit = extra * 650;
                    }
                }
            }
        }

        String auto = null;
        int autoEdit = best0Edit;
        if (len >= 3 && best0 != null && score0 <= autoScoreLimit) {
            boolean marginOk = score1 == Integer.MAX_VALUE
                    || (score1 - score0 >= autoMargin)
                    || (len >= 4 && score0 <= autoScoreLimit - 600 && score1 - score0 >= 60);
            if (marginOk) {
                if (len == 3 && best0.shape.length() == 3) {
                    if (allowThreeLetterAuto(query, best0, tx, ty, kx, ky)) auto = best0.text;
                } else {
                    auto = best0.text;
                }
            }
        }
        if (auto == null && collapsedAuto != null && len >= 3) {
            auto = collapsedAuto;
            autoEdit = collapsedEdit;
        }
        if (properNoun && auto != null && (!isProperNounBase(auto, french) || autoEdit > 1350)) {
            auto = null;
        }
        return new CoreResult(List.copyOf(suggestions), auto, autoEdit);
    }

    private static boolean allowThreeLetterAuto(String query, Word word,
                                                float[] tx, float[] ty, float[] kx, float[] ky) {
        int m0 = -1, mismatches = 0;
        for (int i = 0; i < 3; i++) {
            if (query.charAt(i) != word.shape.charAt(i)) {
                m0 = i;
                mismatches++;
            }
        }
        if (mismatches != 1) return true;
        int q = query.charAt(m0) - 'a';
        int w = word.shape.charAt(m0) - 'a';
        float keyDist2 = dist2(kx[q], ky[q], kx[w], ky[w]);
        float d2Target = tx != null ? dist2(tx[m0], ty[m0], kx[w], ky[w]) : keyDist2;
        return (keyDist2 <= 2.3f && d2Target <= 0.85f) || (keyDist2 <= 1.35f && word.rank <= 250);
    }

    public boolean knows(String input) {
        return known.contains(input.toLowerCase(Locale.ROOT));
    }

    private static int letterMask(String shape) {
        int mask = 0;
        for (int i = 0; i < shape.length(); i++) {
            mask |= 1 << (shape.charAt(i) - 'a');
        }
        return mask;
    }

    private static boolean hasAdjacentDuplicate(String query) {
        for (int i = 1; i < query.length(); i++) {
            if (query.charAt(i) == query.charAt(i - 1)) return true;
        }
        return false;
    }

    private static boolean hasTripleRepeat(String query) {
        int run = 1;
        for (int i = 1; i < query.length(); i++) {
            if (query.charAt(i) == query.charAt(i - 1)) {
                if (++run >= 3) return true;
            } else {
                run = 1;
            }
        }
        return false;
    }

    private static String collapseRuns(String text, int maxRun) {
        var out = new StringBuilder(text.length());
        int run = 0;
        char prev = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            run = (c == prev) ? run + 1 : 1;
            prev = c;
            if (run <= maxRun) out.append(c);
        }
        return out.toString();
    }

    private static float dist2(float x1, float y1, float x2, float y2) {
        float dx = x1 - x2, dy = y1 - y2;
        return dx * dx + dy * dy;
    }

    private static int weightedEditCost(String query, String word, int maxEdits, int editLimit,
                                        float[] tx, float[] ty, float[] kx, float[] ky,
                                        int[] prev2, int[] prev, int[] curr) {
        int len = query.length(), wlen = word.length();
        if (Math.abs(len - wlen) > maxEdits) return -1;

        prev[0] = 0;
        for (int j = 1; j <= wlen; j++) {
            prev[j] = j <= maxEdits ? prev[j - 1] + insertionCost(word, j - 1) : INF;
        }
        int prevRowMin = 0;

        for (int i = 1; i <= len; i++) {
            int jStart = Math.max(1, i - maxEdits);
            int jEnd = Math.min(wlen, i + maxEdits);
            curr[0] = i <= maxEdits ? prev[0] + deletionCost(query, i - 1, kx, ky) : INF;
            if (jStart > 1) curr[jStart - 1] = INF;
            if (jEnd < wlen) curr[jEnd + 1] = INF;

            int rowMin = curr[0];
            char qc = query.charAt(i - 1);
            int delCost = deletionCost(query, i - 1, kx, ky);

            for (int j = jStart; j <= jEnd; j++) {
                char wc = word.charAt(j - 1);
                int best = INF;
                if (prev[j - 1] < INF) {
                    int sub = (qc == wc) ? 0 : substitutionCost(qc, wc, i - 1, j - 1, tx, ty, kx, ky);
                    best = Math.min(best, prev[j - 1] + sub);
                }
                if (prev[j] < INF) {
                    best = Math.min(best, prev[j] + delCost);
                }
                if (curr[j - 1] < INF) {
                    best = Math.min(best, curr[j - 1] + insertionCost(word, j - 1));
                }
                if (i >= 2 && j >= 2 && prev2[j - 2] < INF
                        && qc == word.charAt(j - 2) && query.charAt(i - 2) == wc) {
                    best = Math.min(best, prev2[j - 2] + 750);
                }
                curr[j] = best;
                if (best < rowMin) rowMin = best;
            }
            if (i >= 2 && Math.min(rowMin, prevRowMin) > editLimit) return -1;
            prevRowMin = rowMin;
            int[] rot = prev2;
            prev2 = prev;
            prev = curr;
            curr = rot;
        }
        return prev[wlen] <= editLimit ? prev[wlen] : -1;
    }

    private static int substitutionCost(char qc, char wc, int qi, int wi,
                                        float[] tx, float[] ty, float[] kx, float[] ky) {
        int q = qc - 'a', w = wc - 'a';
        float keyDist2 = dist2(kx[q], ky[q], kx[w], ky[w]);
        float d2Target = tx != null ? dist2(tx[qi], ty[qi], kx[w], ky[w]) : keyDist2;
        int cost;
        if (keyDist2 <= 2.3f || (tx != null && d2Target <= 1.8f)) {
            cost = 550 + Math.round(450f * Math.min(d2Target, 2.2f));
        } else if (orthographicPair(qc, wc)) {
            cost = 1250;
        } else {
            cost = 1650;
        }
        if (qi == 0 && wi == 0 && d2Target >= 0.70f) cost += 200;
        return cost;
    }

    private static int deletionCost(String query, int index, float[] kx, float[] ky) {
        char extra = query.charAt(index);
        if ((index > 0 && query.charAt(index - 1) == extra)
                || (index + 1 < query.length() && query.charAt(index + 1) == extra)) {
            return 650;
        }
        if (index == 0) return 1350;
        int e = extra - 'a';
        boolean adj = dist2(kx[e], ky[e],
                kx[query.charAt(index - 1) - 'a'], ky[query.charAt(index - 1) - 'a']) <= 1.5f
                || (index + 1 < query.length() && dist2(kx[e], ky[e],
                kx[query.charAt(index + 1) - 'a'], ky[query.charAt(index + 1) - 'a']) <= 1.5f);
        return adj ? 950 : 1300;
    }

    private static int insertionCost(String word, int index) {
        char target = word.charAt(index);
        boolean doubled = (index > 0 && word.charAt(index - 1) == target)
                || (index + 1 < word.length() && word.charAt(index + 1) == target);
        if (doubled) return 700;
        return index == 0 ? 1300 : 1150;
    }

    private static boolean orthographicPair(char a, char b) {
        if (a > b) { char t = a; a = b; b = t; }
        return (a == 'a' && (b == 'e' || b == 'i'))
                || (a == 'e' && b == 'i')
                || (a == 'o' && b == 'u')
                || (a == 'c' && (b == 'k' || b == 's'))
                || (a == 'f' && b == 'v')
                || (a == 's' && b == 'z')
                || (a == 'i' && b == 'y')
                || (a == 'g' && b == 'j')
                || (a == 'm' && b == 'n');
    }

    public static String contraction(String input, boolean french) {
        if (input == null || input.isEmpty()) return null;
        if (input.length() > 1 && input.substring(1).codePoints().anyMatch(Character::isUpperCase)) return null;
        String lower = input.replace('’', '\'').toLowerCase(Locale.ROOT);
        if (!french && "i".equals(lower)) {
            return "i".equals(input) ? "I" : null;
        }
        Map<String, String> table = french ? FR_CONTRACTIONS : EN_CONTRACTIONS;
        String direct = table.get(lower);
        if (direct != null) return direct;
        if (lower.indexOf('\'') >= 0 && !table.containsValue(lower)) {
            String stripped = lower.replace("'", "");
            String fixed = table.get(stripped);
            if (fixed == null && !french) {
                fixed = switch (stripped) {
                    case "ill" -> "I'll";
                    case "id" -> "I'd";
                    default -> null;
                };
            }
            if (fixed != null && !fixed.equalsIgnoreCase(lower)) return fixed;
        }
        return null;
    }

    public static String contractionSuggestion(String input, boolean french) {
        if (french || input == null || input.isEmpty()) return null;
        if (input.length() > 1 && input.substring(1).codePoints().anyMatch(Character::isUpperCase)) return null;
        String lower = input.replace('’', '\'').toLowerCase(Locale.ROOT);
        return EN_CONTRACTION_SUGGESTIONS.get(lower);
    }

    public static String properCase(String input, boolean french) {
        if (input == null || input.isEmpty()) return null;
        if (input.length() > 1 && input.substring(1).codePoints().anyMatch(Character::isUpperCase)) {
            return null;
        }
        String lower = input.toLowerCase(Locale.ROOT);
        String canonical = (french ? FR_AUTO_PROPER_CASE : EN_AUTO_PROPER_CASE).get(lower);
        return canonical != null && !canonical.equals(input) ? canonical : null;
    }

    public static boolean isProperNounBase(String word, boolean french) {
        if (word == null || word.isEmpty()) return false;
        String lower = word.toLowerCase(Locale.ROOT);
        return french ? FR_AUTO_PROPER_CASE.containsKey(lower) : EN_PROPER_NOUN_BASES.contains(lower);
    }

    public static String applyProperCase(String word, boolean french) {
        if (word == null || word.isEmpty()) return word;
        String canonical = (french ? FR_AUTO_PROPER_CASE : EN_AUTO_PROPER_CASE).get(word.toLowerCase(Locale.ROOT));
        return canonical != null ? canonical : word;
    }

    private static Map<String, String> buildEnglishProperCase() {
        String[] entries = {
                "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday",
                "January", "February", "April", "June", "July", "August", "September", "October",
                "November", "December",
                "Canada", "Canadian", "Canadians", "Ontario", "Quebec", "Québec", "Alberta",
                "Manitoba", "Saskatchewan", "Newfoundland", "Labrador", "Yukon", "Nunavut",
                "Toronto", "Montreal", "Montréal", "Vancouver", "Ottawa", "Calgary", "Edmonton",
                "Winnipeg", "Halifax", "Waterloo", "Mississauga", "Brampton", "Saskatoon", "Regina",
                "America", "American", "Americans", "Europe", "European", "Asia", "Asian",
                "Africa", "African", "Australia", "Australian", "Britain", "British",
                "England", "Scotland", "Ireland", "France", "Germany", "Italy", "Spain",
                "Japan", "China", "India", "Mexico", "Brazil", "London", "Paris", "Tokyo",
                "Beijing", "Delhi", "Mumbai",
                "English", "French", "Bangla", "Bengali", "Spanish", "German", "Arabic",
                "Mandarin", "Hindi", "Japanese", "Korean",
                "Christmas", "Halloween", "Thanksgiving", "Easter", "Ramadan", "Diwali", "Hanukkah",
                "iPhone", "iPad", "iOS", "macOS", "MacBook", "AirPods", "Android", "Google",
                "YouTube", "GitHub", "WhatsApp", "Instagram", "LinkedIn", "TikTok", "Netflix",
                "Spotify", "Opaltype"
        };
        var map = new HashMap<String, String>(entries.length * 2);
        for (String value : entries) {
            map.put(value.toLowerCase(Locale.ROOT), value);
        }
        return Map.copyOf(map);
    }

    private static Map<String, String> buildFrenchProperCase() {
        String[] entries = {
                "Québec", "Montréal", "Canada", "Ontario", "Toronto", "Ottawa", "Vancouver",
                "Calgary", "France", "Paris", "iPhone", "iPad", "iOS", "macOS", "Android",
                "Google", "YouTube", "GitHub", "WhatsApp", "Opaltype"
        };
        var map = new HashMap<String, String>(entries.length * 2);
        for (String value : entries) {
            map.put(value.toLowerCase(Locale.ROOT), value);
        }
        map.put("quebec", "Québec");
        map.put("montreal", "Montréal");
        return Map.copyOf(map);
    }

    private static Set<String> buildEnglishProperBases() {
        var bases = new HashSet<String>(EN_AUTO_PROPER_CASE.keySet());
        String[] names = {
                "sarah", "david", "michael", "emily", "daniel", "alex", "chris", "james", "john",
                "robert", "william", "joseph", "thomas", "charles", "matthew", "anthony", "andrew",
                "joshua", "kevin", "brian", "jason", "justin", "ryan", "nathan", "jacob", "adam",
                "aaron", "eric", "kyle", "dylan", "tyler", "brandon", "patrick", "sean", "liam",
                "noah", "ethan", "lucas", "oliver", "benjamin", "samuel", "gabriel", "alexander",
                "nicholas", "sebastian", "jessica", "jennifer", "amanda", "ashley", "stephanie",
                "melissa", "michelle", "nicole", "samantha", "lauren", "rachel", "hannah", "olivia",
                "sophia", "emma", "ava", "mia", "chloe", "claire", "megan", "elizabeth",
                "catherine", "katherine", "rebecca", "natalie", "abigail", "madison", "julia",
                "julie", "anna", "maria", "laura", "lisa", "maya", "charlotte", "amelia",
                "isabella", "evelyn", "elena", "zoe", "kate", "katie", "amy"
        };
        bases.addAll(Arrays.asList(names));
        return Set.copyOf(bases);
    }

    private static Map<String, String> buildEnglishContractions() {
        var spellings = new HashMap<>(contractions(
                "I'm I've you're you've you'll you'd he's she's we've they've they're they'll they'd "
                + "that's what's whats where's how's here's there's don't doesn't didn't isn't aren't wasn't weren't "
                + "couldn't wouldn't shouldn't haven't hasn't hadn't mustn't can't won't ain't who's y'all"));
        spellings.put("whats", "what's");
        spellings.put("i'm", "I'm");
        spellings.put("i've", "I've");
        spellings.put("i'll", "I'll");
        spellings.put("i'd", "I'd");
        return Map.copyOf(spellings);
    }

    private static Map<String, String> contractions(String words) {
        // Pairs such as its/it's, were/we're, well/we'll, ill/I'll and id/I'd need context.
        var spellings = new HashMap<String, String>();
        for (String word : words.split(" ")) {
            spellings.put(word.replace("'", "").toLowerCase(Locale.ROOT), word);
        }
        return Map.copyOf(spellings);
    }

    public String glide(GlidePath path, float[] x, float[] y, float pitchX, float pitchY) {
        if (!path.hasMovement()) return "";
        var match = path.match(x, y, pitchX, pitchY);
        float best = 1.20f;
        String result = "";
        for (int first = 0; first < 26; first++) {
            float startError = match.endpoint(first, true);
            if (startError > 1.44f) continue;
            for (int last = 0; last < 26; last++) {
                float endpointError = startError + match.endpoint(last, false);
                if (endpointError > 1.55f) continue;
                float endpointPenalty = endpointError * .46f;
                for (var word : endpoints.getOrDefault(pair((char) ('a' + first), (char) ('a' + last)), List.of())) {
                    float score = match.score(word.gesture) + endpointPenalty
                            + .014f * (float) Math.log1p(word.rank) + .014f * word.gesture.length();
                    if (score < best) {
                        best = score;
                        result = word.text;
                    }
                }
            }
        }
        return result;
    }

    public static String fold(String text) {
        return MARKS.matcher(Normalizer.normalize(text, Normalizer.Form.NFD))
                .replaceAll("").replace("œ", "oe").replace('’', '\'');
    }

    private static int pair(char start, char end) { return (start << 8) + end; }

    private static String squeeze(String text) {
        var result = new StringBuilder();
        for (int i=0; i<text.length(); i++) {
            if (i == 0 || text.charAt(i) != text.charAt(i-1)) result.append(text.charAt(i));
        }
        return result.toString();
    }

}
