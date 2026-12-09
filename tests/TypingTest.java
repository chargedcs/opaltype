// SPDX-License-Identifier: Unlicense
package dev.opaltype;

import dev.opaltype.engine.Bangla;
import dev.opaltype.engine.GlidePath;
import dev.opaltype.engine.Lexicon;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.GZIPInputStream;

public final class TypingTest {
    static final float[] KEY_X = new float[26], KEY_Y = new float[26];
    static {
        String[] rows = {"qwertyuiop", "asdfghjkl", "zxcvbnm"};
        float[] offsets = {0, .5f, 1.5f};
        for (int row = 0; row < rows.length; row++) {
            for (int i = 0; i < rows[row].length(); i++) {
                int letter = rows[row].charAt(i) - 'a';
                KEY_X[letter] = i + offsets[row];
                KEY_Y[letter] = row;
            }
        }
    }

    public static void main(String[] args) throws Exception {
        Bangla bangla;
        try (var input = new BufferedReader(new InputStreamReader(new GZIPInputStream(
                Files.newInputStream(Path.of("app/src/main/assets/bangla.pack"))), StandardCharsets.UTF_8))) {
            bangla = Bangla.read(input);
        }
        assert bangla.candidates("ami").get(0).equals("আমি");
        assert bangla.candidates("bhalo").get(0).equals("ভালো");
        assert bangla.candidates("shob").contains("shob");
        assert bangla.candidates("porikkha").get(0).equals("পরীক্ষা") :
                bangla.candidates("porikkha");
        assert bangla.candidates("boi").equals(List.of("বই", "বউ", "boi")) : bangla.candidates("boi");
        assert bangla.candidates("zzxq").get(bangla.candidates("zzxq").size() - 1).equals("zzxq");
        String banglaGlide = bangla.glide(swipe("brishti"), KEY_X, KEY_Y, 1, 1);
        assert banglaGlide.equals("বৃষ্টি") : banglaGlide;
        var words = new Lexicon(List.of("colour", "colours", "cloud", "bonjour", "monde"));
        assert words.complete("col").equals(List.of("colour", "colours"));
        assert words.correction("cluod").equals("cloud");
        assert words.glide(swipe("bonjour"), KEY_X, KEY_Y, 1, 1).equals("bonjour");

        var english = lexicon("en");
        assert english.glide(swipe("helo"), KEY_X, KEY_Y, 1, 1).equals("hello");
        assert english.glide(swipe("colour"), KEY_X, KEY_Y, 1, 1).equals("colour");
        assert english.glide(swipe("q"), KEY_X, KEY_Y, 1, 1).isEmpty();
        assert english.correction("colouring").equals("colouring") : english.correction("colouring");
        assert english.correction("definiteley").equals("definitely") : english.correction("definiteley");
        assert english.correction("teh").equals("the") : english.correction("teh");
        assert english.correction("it's").equals("it's") : english.correction("it's");
        assert english.correction("its").equals("its") : english.correction("its");
        var french = lexicon("fr");
        String summer = french.glide(swipe("ete"), KEY_X, KEY_Y, 1, 1);
        assert summer.equals("été") : summer;
        assert french.correction("marchaient").equals("marchaient") : french.correction("marchaient");
        assert french.correction("j’aime").equals("j’aime") : french.correction("j’aime");
        assert Lexicon.contraction("dont", false).equals("don't");
        assert Lexicon.contraction("youre", false).equals("you're");
        assert Lexicon.contraction("its", false) == null;
        assert Lexicon.contraction("daccord", true).equals("d'accord");
        System.out.println("Typing engine checks passed");
    }

    static GlidePath swipe(String letters) {
        var path = new GlidePath();
        for (int i = 0; i < letters.length(); i++) {
            int letter = letters.charAt(i) - 'a';
            path.add(KEY_X[letter] + (i % 2 == 0 ? .10f : -.08f), KEY_Y[letter] + .13f);
        }
        return path;
    }

    private static Lexicon lexicon(String language) throws Exception {
        try (var input = new BufferedReader(new InputStreamReader(new GZIPInputStream(
                Files.newInputStream(Path.of("app/src/main/assets", language + ".pack"))), StandardCharsets.UTF_8))) {
            return new Lexicon(input.lines().toList());
        }
    }
}
