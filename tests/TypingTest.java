// SPDX-License-Identifier: Unlicense
package dev.opaltype;

import dev.opaltype.engine.Bangla;
import dev.opaltype.engine.Lexicon;
import java.util.List;

public final class TypingTest {
    public static void main(String[] args) {
        assert Bangla.candidates("ami").get(0).equals("আমি");
        assert Bangla.candidates("bhalo").get(0).equals("ভালো");
        assert Bangla.candidates("shob").contains("shob");
        var words = new Lexicon(List.of("colour", "colours", "cloud", "bonjour", "monde"));
        assert words.complete("col").equals(List.of("colour", "colours"));
        assert words.correction("cluod").equals("cloud");
        assert words.glide("bvbonjuiur").equals("bonjour");
        System.out.println("Typing engine checks passed");
    }
}
