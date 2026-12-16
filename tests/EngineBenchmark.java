// SPDX-License-Identifier: Unlicense
package dev.opaltype;

import dev.opaltype.engine.Lexicon;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.function.IntSupplier;
import java.util.zip.GZIPInputStream;

public final class EngineBenchmark {
    public static void main(String[] args) throws Exception {
        var words = new ArrayList<String>();
        try (var reader = new BufferedReader(new InputStreamReader(new GZIPInputStream(
                Files.newInputStream(Path.of("app/src/main/assets/en.pack"))), StandardCharsets.UTF_8))) {
            for (String line; (line = reader.readLine()) != null;) words.add(line);
        }
        long start = System.nanoTime();
        var lexicon = new Lexicon(words);
        long initialize = System.nanoTime() - start;
        System.out.printf("%,d English words indexed in %.1f ms%n",words.size(),initialize / 1e6);
        measure("prefix complete", () -> lexicon.complete("colo").size()
                + lexicon.complete("colou").size() + lexicon.complete("the").size(), 3);
        measure("spelling", () -> lexicon.correction("cluod").length()
                + lexicon.correction("nighbour").length(), 2);
        var hello = TypingTest.swipe("helo");
        var colour = TypingTest.swipe("colour");
        measure("glide", () -> lexicon.glide(hello, TypingTest.KEY_X, TypingTest.KEY_Y, 1, 1).length()
                + lexicon.glide(colour, TypingTest.KEY_X, TypingTest.KEY_Y, 1, 1).length(), 2);
        float[] weights = new float[26];
        measure("nextLetters", () -> Math.round((lexicon.nextLetters("th", weights)
                + lexicon.nextLetters("the", weights) + lexicon.nextLetters("colo", weights) + 1f) * 100f), 3);
        float[] tx = {TypingTest.KEY_X['t' - 'a'], TypingTest.KEY_X['g' - 'a'] + 0.45f, TypingTest.KEY_X['e' - 'a']};
        float[] ty = {TypingTest.KEY_Y['t' - 'a'], TypingTest.KEY_Y['g' - 'a'], TypingTest.KEY_Y['e' - 'a']};
        measure("spatial correction", () -> lexicon.correction("rhe").length()
                + lexicon.correction("becuase").length()
                + lexicon.correction("tge", tx, ty, TypingTest.KEY_X, TypingTest.KEY_Y).length(), 3);
    }

    private static void measure(String label, IntSupplier action, int calls) {
        int sum = 0;
        for (int i=0; i<500; i++) sum += action.getAsInt();
        var sample = new long[2000];
        for (int i=0; i<sample.length; i++) {
            long start = System.nanoTime();
            sum += action.getAsInt();
            sample[i] = System.nanoTime() - start;
        }
        if (sum == 0) throw new IllegalStateException("Empty benchmark for " + label);
        Arrays.sort(sample);
        System.out.printf("%s p50 %.3f ms, p95 %.3f ms per %d calls%n",
                label, sample[999]/1e6, sample[1899]/1e6, calls);
    }
}
