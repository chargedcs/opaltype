// SPDX-License-Identifier: Unlicense
package dev.opaltype.engine;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.regex.Pattern;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class Lexicon {
    private record Word(String text, String shape, String gesture, int rank) {}
    private record Prefix(String key, Word word) {}
    private static final Pattern MARKS = Pattern.compile("\\p{M}+");
    private static final Pattern NON_LATIN = Pattern.compile("[^a-z]");
    private static final Map<String, String> EN_CONTRACTIONS = contractions(
            "i'm i've you're you've you'll you'd he's she's we've they've they're they'll they'd "
            + "that's what's where's how's here's there's don't doesn't didn't isn't aren't wasn't weren't "
            + "couldn't wouldn't shouldn't haven't hasn't hadn't mustn't y'all");
    private static final Map<String, String> FR_CONTRACTIONS = contractions(
            "j'ai j'avais j'aime j'étais j'espère c'est c'était d'accord d'ailleurs n'est "
            + "n'était s'il s'ils qu'il qu'ils qu'elle qu'elles aujourd'hui");
    private static final int CORRECTION_RANK = 8_000;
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
    private final Map<Character, List<Word>> initial = new HashMap<>();
    private final Map<Integer, List<Word>> endpoints = new HashMap<>();
    private final java.util.Set<String> known = new java.util.HashSet<>();
    private final float[] startWeights = new float[26];
    private final float[][] bigramWeights = new float[26][26];
    private final Map<String, float[]> prefixNext = new HashMap<>();

    public Lexicon(List<String> ranked) {
        var search = new ArrayList<Prefix>(ranked.size());
        for (String text : ranked) {
            if (!known.add(text)) continue;
            String folded = fold(text);
            String shape = NON_LATIN.matcher(folded).replaceAll("");
            if (shape.isEmpty()) continue;
            var word = new Word(text, shape, squeeze(shape), known.size());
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
            if (word.rank <= CORRECTION_RANK && text.codePoints().allMatch(Character::isLetter)) {
                initial.computeIfAbsent(shape.charAt(0), key -> new ArrayList<>()).add(word);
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
        String key = input.toLowerCase(Locale.ROOT);
        if (key.length() < 3 || key.length() > 24 || known.contains(key)
                || !key.codePoints().allMatch(Character::isLetter)
                || input.substring(1).codePoints().anyMatch(Character::isUpperCase)) return input;
        String query = fold(key);
        if (query.length() != key.length() || !NON_LATIN.matcher(query).replaceAll("").equals(query)) return input;
        float[] kx = keyX != null ? keyX : QWERTY_X;
        float[] ky = keyY != null ? keyY : QWERTY_Y;
        boolean hasCoords = touchX != null && touchY != null && touchX.length >= query.length()
                && touchY.length >= query.length();
        float[] tx = hasCoords ? touchX : null;
        float[] ty = hasCoords ? touchY : null;

        int best = Integer.MAX_VALUE;
        int runnerUp = Integer.MAX_VALUE;
        String corrected = input;
        int firstIdx = query.charAt(0) - 'a';
        for (int c = 0; c < 26; c++) {
            char ch = (char) ('a' + c);
            if (ch != query.charAt(0)) {
                float d2 = hasCoords ? dist2(tx[0], ty[0], kx[c], ky[c])
                        : dist2(kx[firstIdx], ky[firstIdx], kx[c], ky[c]);
                if (d2 > (hasCoords ? 1.56f : 1.32f)) continue;
            }
            for (var word : initial.getOrDefault(ch, List.of())) {
                if (Math.abs(query.length() - word.shape.length()) > 1) continue;
                int edit = spatialEditCost(query, word.shape, word.rank, tx, ty, kx, ky);
                if (edit < 0) continue;
                int score = edit + word.rank;
                if (score < best) {
                    runnerUp = best;
                    best = score;
                    corrected = word.text;
                } else {
                    runnerUp = Math.min(runnerUp, score);
                }
            }
        }
        return best < 12_000 && runnerUp - best >= 400 ? corrected : input;
    }

    public boolean knows(String input) {
        return known.contains(input.toLowerCase(Locale.ROOT));
    }

    private static float dist2(float x1, float y1, float x2, float y2) {
        float dx = x1 - x2, dy = y1 - y2;
        return dx * dx + dy * dy;
    }

    private static int spatialEditCost(String query, String word, int rank,
                                       float[] touchX, float[] touchY, float[] keyX, float[] keyY) {
        int len = query.length(), wlen = word.length();
        int diff = len - wlen;
        if (Math.abs(diff) > 1) return -1;
        if (diff == 0) {
            int m0 = -1, m1 = -1, mismatches = 0;
            for (int i = 0; i < len; i++) {
                if (query.charAt(i) != word.charAt(i)) {
                    if (mismatches == 0) m0 = i;
                    else if (mismatches == 1) m1 = i;
                    else return -1;
                    mismatches++;
                }
            }
            if (mismatches == 0) return 0;
            if (mismatches == 2 && m1 == m0 + 1
                    && query.charAt(m0) == word.charAt(m1)
                    && query.charAt(m1) == word.charAt(m0)) {
                return 3200;
            }
            if (mismatches == 1) {
                int q = query.charAt(m0) - 'a', w = word.charAt(m0) - 'a';
                float keyDist2 = dist2(keyX[q], keyY[q], keyX[w], keyY[w]);
                float d2Target = touchX != null ? dist2(touchX[m0], touchY[m0], keyX[w], keyY[w]) : keyDist2;
                if (len == 3 && !((keyDist2 <= 2.3f && d2Target <= 0.85f) || (keyDist2 <= 1.35f && rank <= 150))) {
                    return -1;
                }
                int cost = keyDist2 <= 2.3f ? Math.round(3200 + 2600 * Math.min(d2Target, 2.5f)) : 9500;
                if (m0 == 0 && d2Target >= 0.70f) cost += 600;
                return cost;
            }
            if (len < 5 || rank > 4000) return -1;
            int q0 = query.charAt(m0) - 'a', w0 = word.charAt(m0) - 'a';
            int q1 = query.charAt(m1) - 'a', w1 = word.charAt(m1) - 'a';
            float kd0 = dist2(keyX[q0], keyY[q0], keyX[w0], keyY[w0]);
            float kd1 = dist2(keyX[q1], keyY[q1], keyX[w1], keyY[w1]);
            if (kd0 > 1.5f || kd1 > 1.5f) return -1;
            float dt0 = touchX != null ? dist2(touchX[m0], touchY[m0], keyX[w0], keyY[w0]) : kd0;
            float dt1 = touchX != null ? dist2(touchX[m1], touchY[m1], keyX[w1], keyY[w1]) : kd1;
            int c0 = Math.round(3200 + 2600 * Math.min(dt0, 2.0f)) + (m0 == 0 && dt0 >= 0.70f ? 600 : 0);
            int c1 = Math.round(3200 + 2600 * Math.min(dt1, 2.0f));
            return c0 + c1;
        }
        if (diff < 0) {
            if (len == 3 && rank > 250) return -1;
            int index = 0;
            while (index < len && query.charAt(index) == word.charAt(index)) index++;
            if (!word.regionMatches(index + 1, query, index, len - index)) return -1;
            return index == 0 ? 7400 : 6800;
        }
        if (len < 4) return -1;
        int index = 0;
        while (index < wlen && query.charAt(index) == word.charAt(index)) index++;
        if (!query.regionMatches(index + 1, word, index, wlen - index)) return -1;
        int extra = query.charAt(index) - 'a';
        boolean dup = (index > 0 && query.charAt(index - 1) - 'a' == extra)
                || (index + 1 < len && query.charAt(index + 1) - 'a' == extra);
        if (dup) return 5200;
        boolean adj = (index > 0 && dist2(keyX[extra], keyY[extra],
                keyX[query.charAt(index - 1) - 'a'], keyY[query.charAt(index - 1) - 'a']) <= 1.5f)
                || (index + 1 < len && dist2(keyX[extra], keyY[extra],
                keyX[query.charAt(index + 1) - 'a'], keyY[query.charAt(index + 1) - 'a']) <= 1.5f);
        if (!adj) return 7600;
        return index == 0 ? 7200 : 6600;
    }

    public static String contraction(String input, boolean french) {
        if (input.isEmpty() || input.substring(1).codePoints().anyMatch(Character::isUpperCase)) return null;
        return (french ? FR_CONTRACTIONS : EN_CONTRACTIONS).get(input.toLowerCase(Locale.ROOT));
    }

    private static Map<String, String> contractions(String words) {
        // Pairs such as its/it's, were/we're, well/we'll and wont/won't need context.
        var spellings = new HashMap<String, String>();
        for (String word : words.split(" ")) spellings.put(word.replace("'", ""), word);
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
