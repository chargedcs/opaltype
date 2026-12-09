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
    private final Prefix[] sorted;
    private final Map<String, List<String>> prefixes = new HashMap<>();
    private final Map<Character, List<Word>> initial = new HashMap<>();
    private final Map<Integer, List<Word>> endpoints = new HashMap<>();
    private final java.util.Set<String> known = new java.util.HashSet<>();

    public Lexicon(List<String> ranked) {
        var search = new ArrayList<Prefix>(ranked.size());
        for (String text : ranked) {
            if (!known.add(text)) continue;
            String folded = fold(text);
            String shape = NON_LATIN.matcher(folded).replaceAll("");
            if (shape.isEmpty()) continue;
            var word = new Word(text, shape, squeeze(shape), known.size());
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
        sorted = search.toArray(new Prefix[0]);
        Arrays.sort(sorted, Comparator.comparing(Prefix::key));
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
        String key = input.toLowerCase(Locale.ROOT);
        if (key.length() < 3 || key.length() > 24 || known.contains(key)
                || !key.codePoints().allMatch(Character::isLetter)
                || input.substring(1).codePoints().anyMatch(Character::isUpperCase)) return input;
        String query = fold(key);
        int best = Integer.MAX_VALUE;
        int runnerUp = Integer.MAX_VALUE;
        String corrected = input;
        for (var word : initial.getOrDefault(query.charAt(0), List.of())) {
            int edit = editCost(query, word.shape);
            if (edit < 0 || (edit >= 2 && query.length() <= 3)) continue;
            int score = 4_000 * edit + word.rank;
            if (score < best) {
                runnerUp = best;
                best = score;
                corrected = word.text;
            } else runnerUp = Math.min(runnerUp, score);
        }
        return runnerUp - best >= 350 ? corrected : input;
    }

    public boolean knows(String input) {
        return known.contains(input.toLowerCase(Locale.ROOT));
    }

    private static int editCost(String query, String word) {
        int difference = query.length() - word.length();
        if (Math.abs(difference) > 1) return -1;
        int shared = Math.min(query.length(), word.length());
        int index = 0;
        while (index < shared && query.charAt(index) == word.charAt(index)) index++;
        if (index == shared) return difference == 0 ? 0 : 2;
        if (difference > 0) return query.regionMatches(index + 1, word, index, shared - index) ? 2 : -1;
        if (difference < 0) return word.regionMatches(index + 1, query, index, shared - index) ? 2 : -1;
        if (index + 1 < shared && query.charAt(index + 1) == word.charAt(index)
                && query.charAt(index) == word.charAt(index + 1)
                && query.regionMatches(index + 2, word, index + 2, shared - index - 2)) return 1;
        return query.regionMatches(index + 1, word, index + 1, shared - index - 1) ? 2 : -1;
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
