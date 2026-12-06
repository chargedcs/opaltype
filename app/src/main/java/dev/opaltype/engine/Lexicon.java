// SPDX-License-Identifier: Unlicense
package dev.opaltype.engine;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.regex.Pattern;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class Lexicon {
    private record Word(String text, String shape, String gesture, int rank) {}
    private record Prefix(String key, Word word) {}
    private static final Pattern MARKS = Pattern.compile("\\p{M}+");
    private static final Pattern NON_LATIN = Pattern.compile("[^a-z]");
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
            initial.computeIfAbsent(shape.charAt(0), key -> new ArrayList<>()).add(word);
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
        if (key.length() < 3 || key.length() > 24 || known.contains(key)) return input;
        String query = fold(key);
        int best = Integer.MAX_VALUE;
        String corrected = input;
        int[] workspace = new int[(query.length()+1)*3];
        for (var word : initial.getOrDefault(query.charAt(0), List.of())) {
            if (Math.abs(query.length()-word.shape.length()) > 1) continue;
            int distance = distance(word.shape, query, workspace);
            if (distance > 1 || (distance == 1 && query.length() <= 3)) continue;
            int score = 16_000*distance + word.rank;
            if (score < best) {
                best = score;
                corrected = word.text;
            }
        }
        return corrected;
    }

    public String glide(String input) {
        String path = squeeze(input);
        if (path.length() < 2) return "";
        var words = endpoints.getOrDefault(pair(path.charAt(0), path.charAt(path.length()-1)), List.of());
        int[] workspace = new int[(path.length()+1)*3];
        int best = Integer.MAX_VALUE;
        String result = "";
        for (var word : words) {
            if (word.rank > 32_000 && best < Integer.MAX_VALUE) continue;
            String shape = word.gesture;
            if (Math.abs(shape.length() - path.length()) > Math.max(2, path.length()/2)) continue;
            if (shape.length() < 2) continue;
            int difference = distance(shape, path, workspace);
            if (difference > Math.max(2, path.length()/2)) continue;
            int score = difference*5_000 + Math.abs(shape.length()-path.length())*650
                    + Math.min(word.rank, 20_000)/8;
            if (score < best) { best = score; result = word.text; }
        }
        return result;
    }

    public List<String> suggestions(String input) {
        if (input.isEmpty()) return List.of();
        String lower = input.toLowerCase(Locale.ROOT);
        var result = new LinkedHashSet<String>();
        result.add(input);
        var exact = complete(lower);
        if (exact.isEmpty()) result.add(correction(input));
        result.addAll(exact);
        var list = new ArrayList<>(result);
        return list.subList(0, Math.min(3, list.size()));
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

    // Three reusable rows are sufficient for adjacent transpositions.
    private static int distance(String word, String query, int[] rows) {
        int width = query.length()+1;
        for (int j=0; j<width; j++) rows[j] = j;
        for (int i=1; i<=word.length(); i++) {
            int row = (i%3)*width, prev = ((i-1)%3)*width;
            rows[row] = i;
            for (int j=1; j<width; j++) {
                int cost = word.charAt(i-1) == query.charAt(j-1) ? 0 : 1;
                rows[row+j] = Math.min(rows[prev+j-1] + cost,
                        Math.min(rows[prev+j] + 1, rows[row+j-1] + 1));
                if (i>1 && j>1 && word.charAt(i-1)==query.charAt(j-2) &&
                        word.charAt(i-2)==query.charAt(j-1)) {
                    rows[row+j] = Math.min(rows[row+j], rows[((i-2)%3)*width+j-2]+1);
                }
            }
        }
        return rows[(word.length()%3)*width+width-1];
    }
}
