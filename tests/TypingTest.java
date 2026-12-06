// SPDX-License-Identifier: Unlicense
package dev.opaltype;

import dev.opaltype.engine.Bangla;
import dev.opaltype.engine.Lexicon;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.GZIPInputStream;

public final class TypingTest {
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
        assert bangla.glide("brishti").equals("বৃষ্টি") : bangla.glide("brishti");
        var words = new Lexicon(List.of("colour", "colours", "cloud", "bonjour", "monde"));
        assert words.complete("col").equals(List.of("colour", "colours"));
        assert words.correction("cluod").equals("cloud");
        assert words.glide("bvbonjuiur").equals("bonjour");
        System.out.println("Typing engine checks passed");
    }
}
