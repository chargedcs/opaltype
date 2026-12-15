// SPDX-License-Identifier: Unlicense
package dev.opaltype;

import dev.opaltype.engine.Bangla;
import dev.opaltype.engine.GlidePath;
import dev.opaltype.engine.Lexicon;
import dev.opaltype.engine.TouchModel;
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

        testNextLetters(english, french, bangla);
        testSpatialCorrections(english);
        testTouchModel(english);
        System.out.println("Typing engine checks passed");
    }

    private static void testNextLetters(Lexicon english, Lexicon french, Bangla bangla) {
        float[] weights = new float[26];
        float end = english.nextLetters("th", weights);
        assert weights['e' - 'a'] > weights['q' - 'a'] : "Expected 'e' > 'q' after 'th'";
        assert weights['a' - 'a'] > weights['z' - 'a'] : "Expected 'a' > 'z' after 'th'";
        assert end >= 0f;

        float theEnd = english.nextLetters("the", weights);
        assert theEnd > 0.2f : "Expected high word-end weight for 'the', got " + theEnd;

        french.nextLetters("bon", weights);
        assert weights['j' - 'a'] > 0f || weights['n' - 'a'] > 0f : "Expected French completion weights";

        float bnEnd = bangla.nextLetters("ami", weights);
        assert bnEnd >= 0f;
        bangla.nextLetters("am", weights);
        assert weights['i' - 'a'] > 0f : "Expected Bangla next-letter weight for 'ami'";
    }

    private static void testSpatialCorrections(Lexicon english) {
        assert english.correction("qed").equals("qed") : english.correction("qed");
        assert english.correction("rhe").equals("the") : english.correction("rhe");
        assert english.correction("yhis").equals("this") : english.correction("yhis");
        assert english.correction("thst").equals("that") : english.correction("thst");
        assert english.correction("wjat").equals("what") : english.correction("wjat");
        assert english.correction("aboyt").equals("about") : english.correction("aboyt");
        assert english.correction("fom").equals("from") : english.correction("fom");
        assert english.correction("thwe").equals("the") : english.correction("thwe");
        assert english.correction("becuase").equals("because") : english.correction("becuase");

        float[] tx = {KEY_X['t' - 'a'], KEY_X['g' - 'a'] + 0.45f, KEY_X['e' - 'a']};
        float[] ty = {KEY_Y['t' - 'a'], KEY_Y['g' - 'a'], KEY_Y['e' - 'a']};
        assert english.correction("tge", tx, ty, KEY_X, KEY_Y).equals("the")
                : english.correction("tge", tx, ty, KEY_X, KEY_Y);
    }

    private static void testTouchModel(Lexicon english) {
        var model = new TouchModel();
        float pitchX = 108f, keyW = 96f, keyH = 120f, pitchY = 148f;
        float marginX = (pitchX - keyW) * 0.5f;
        String[] rows = {"qwertyuiop", "asdfghjkl", "zxcvbnm"};
        float[] rowStart = {marginX, 54f + marginX, 162f + marginX};
        for (int r = 0; r < rows.length; r++) {
            float y = r * pitchY + 14f;
            for (int i = 0; i < rows[r].length(); i++) {
                float x = rowStart[r] + i * pitchX;
                model.add(x, y, x + keyW, y + keyH, TouchModel.ROLE_LETTER, rows[r].charAt(i));
            }
        }
        float row2Y = 2 * pitchY + 14f;
        int shiftIdx = model.count();
        model.add(marginX, row2Y, 140f, row2Y + keyH, TouchModel.ROLE_SHIFT, (char) 0);
        int delIdx = model.count();
        model.add(940f, row2Y, 1080f - marginX, row2Y + keyH, TouchModel.ROLE_DELETE, (char) 0);
        float row3Y = 3 * pitchY + 14f;
        model.add(marginX, row3Y, 220f, row3Y + keyH, TouchModel.ROLE_NUMBERS, (char) 0);
        int spaceIdx = model.count();
        model.add(232f, row3Y, 848f, row3Y + keyH, TouchModel.ROLE_SPACE, (char) 0);
        model.add(860f, row3Y, 1080f - marginX, row3Y + keyH, TouchModel.ROLE_ACTION, (char) 0);
        model.finish(pitchX, pitchY, keyH, false);

        // Inter-row gap below 'w' resolves to 'w', while top pixel of 's' stays 's'.
        int wIdx = 1, sIdx = 11, eIdx = 2, rIdx = 3, aIdx = 10, lIdx = 18, zIdx = 19;
        assert model.resolve(model.cx(wIdx), model.bottom(wIdx) + 4f, null, 0f, false, false) == wIdx;
        assert model.resolve(model.cx(sIdx), model.top(sIdx) + 1f, null, 0f, false, false) == sIdx;

        // Inter-key gap between 'e' and 'r' resolves cleanly (never -1).
        float erGapX = (model.right(eIdx) + model.left(rIdx)) * 0.5f;
        int erRes = model.resolve(erGapX, model.cy(eIdx), null, 0f, false, false);
        assert erRes == eIdx || erRes == rIdx;

        // Left-of-'a' and right-of-'l' side gutters resolve to 'a' and 'l'.
        assert model.resolve(4f, model.cy(aIdx), null, 0f, false, false) == aIdx;
        assert model.resolve(1076f, model.cy(lIdx), null, 0f, false, false) == lIdx;

        // Anchored core protection and dynamic border expansion after "th".
        float[] weights = new float[26];
        english.nextLetters("th", weights);
        assert model.resolve(model.cx(rIdx), model.cy(rIdx), weights, 0f, true, true) == rIdx;
        assert model.resolve(erGapX + 2f, model.cy(eIdx), weights, 0f, true, true) == eIdx;

        // Spacebar end-of-word expansion vs mid-word.
        float theEnd = english.nextLetters("the", weights);
        float borderY = model.top(spaceIdx) - 3f;
        int midChoice = model.resolve(model.cx(spaceIdx), borderY, weights, 0f, true, true);
        int endChoice = model.resolve(model.cx(spaceIdx), borderY, weights, theEnd, true, true);
        assert endChoice == spaceIdx && (midChoice == spaceIdx || model.role(midChoice) == TouchModel.ROLE_LETTER);

        // Shift/z spacer guard mid-word, while Shift core stays Shift.
        float shiftZGap = (model.right(shiftIdx) + model.left(zIdx)) * 0.5f - 1f;
        assert model.resolve(shiftZGap, model.cy(zIdx), null, 0f, false, false) == shiftIdx;
        assert model.resolve(shiftZGap, model.cy(zIdx), weights, 0f, true, true) == zIdx;
        assert model.resolve(model.cx(shiftIdx), model.cy(shiftIdx), weights, 0f, true, true) == shiftIdx;
        assert model.resolve(model.cx(delIdx), model.cy(delIdx), weights, 0f, true, true) == delIdx;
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
