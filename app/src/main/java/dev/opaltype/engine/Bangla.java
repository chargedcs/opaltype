// SPDX-License-Identifier: Unlicense
package dev.opaltype.engine;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class Bangla {
    private static final String HASANTA = "্";
    private static final Map<String, String> COMMON = Map.ofEntries(
            Map.entry("ami","আমি"), Map.entry("amra","আমরা"), Map.entry("amar","আমার"),
            Map.entry("tumi","তুমি"), Map.entry("tomar","তোমার"), Map.entry("apni","আপনি"),
            Map.entry("apnar","আপনার"), Map.entry("bhalo","ভালো"), Map.entry("valo","ভালো"),
            Map.entry("acho","আছো"), Map.entry("achho","আছো"), Map.entry("achi","আছি"),
            Map.entry("achen","আছেন"), Map.entry("kemon","কেমন"), Map.entry("keno","কেন"),
            Map.entry("bangla","বাংলা"), Map.entry("bangladesh","বাংলাদেশ"), Map.entry("dhaka","ঢাকা"),
            Map.entry("shob","সব"), Map.entry("sob","সব"), Map.entry("shobai","সবাই"),
            Map.entry("bhasha","ভাষা"), Map.entry("asha","আশা"), Map.entry("bari","বাড়ি"),
            Map.entry("onek","অনেক"), Map.entry("ekhon","এখন"), Map.entry("aj","আজ"),
            Map.entry("kal","কাল"), Map.entry("dhonnobad","ধন্যবাদ"), Map.entry("nam","নাম"),
            Map.entry("jabo","যাবো"), Map.entry("hobe","হবে"), Map.entry("korbo","করবো"),
            Map.entry("kore","করে"), Map.entry("korchi","করছি"), Map.entry("bujhi","বুঝি"),
            Map.entry("shuno","শোনো"), Map.entry("shokal","সকাল"), Map.entry("rate","রাতে"),
            Map.entry("bondhu","বন্ধু"), Map.entry("manush","মানুষ"), Map.entry("shomoy","সময়"),
            Map.entry("somoy","সময়"), Map.entry("bhalobashi","ভালোবাসি"), Map.entry("valobashi","ভালোবাসি")
    );
    private static final List<Sound> CONSONANTS = List.of(
            new Sound("kkh","ক্ষ"), new Sound("chh","ছ"), new Sound("ng","ং"), new Sound("kh","খ"),
            new Sound("gh","ঘ"), new Sound("ch","চ"), new Sound("jh","ঝ"), new Sound("th","থ"),
            new Sound("dh","ধ"), new Sound("ph","ফ"), new Sound("bh","ভ"), new Sound("sh","শ"),
            new Sound("rh","ঢ়"), new Sound("ny","ঞ"), new Sound("tt","ট্ট"), new Sound("dd","ড্ড"),
            new Sound("k","ক"), new Sound("g","গ"), new Sound("c","চ"), new Sound("j","জ"),
            new Sound("t","ত"), new Sound("d","দ"), new Sound("n","ন"), new Sound("p","প"),
            new Sound("f","ফ"), new Sound("b","ব"), new Sound("v","ভ"), new Sound("m","ম"),
            new Sound("z","জ"), new Sound("r","র"), new Sound("l","ল"), new Sound("s","স"),
            new Sound("h","হ"), new Sound("y","য়"), new Sound("w","ও"), new Sound("q","ক"),
            new Sound("x","ক্স")
    );
    private static final List<Vowel> VOWELS = List.of(
            new Vowel("aa","আ","া"), new Vowel("ii","ঈ","ী"), new Vowel("ee","ঈ","ী"),
            new Vowel("uu","ঊ","ূ"), new Vowel("oo","উ","ু"), new Vowel("oi","ঐ","ৈ"),
            new Vowel("ou","ঔ","ৌ"), new Vowel("a","আ","া"), new Vowel("i","ই","ি"),
            new Vowel("u","উ","ু"), new Vowel("e","এ","ে"), new Vowel("o","অ","")
    );
    private record Sound(String latin, String bangla) {}
    private record Vowel(String latin, String solo, String attached) {}

    private static final java.util.regex.Pattern LATIN = java.util.regex.Pattern.compile("[a-z]{1,40}");

    private Bangla() {}

    public static List<String> latinWords() {
        var words = new ArrayList<>(COMMON.keySet());
        java.util.Collections.sort(words);
        return words;
    }

    public static List<String> candidates(String input) {
        String word = input.toLowerCase(Locale.ROOT);
        if (!LATIN.matcher(word).matches()) return List.of(input);
        var result = new LinkedHashSet<String>();
        if (COMMON.containsKey(word)) result.add(COMMON.get(word));
        result.add(transcribe(word, false));
        var limited = new ArrayList<String>(result);
        if (limited.size() < 2 && word.indexOf('o') >= 0) result.add(transcribe(word, true));
        result.add(input);
        return List.copyOf(result);
    }

    private static String transcribe(String word, boolean explicitO) {
        var result = new StringBuilder();
        boolean afterConsonant = false;
        for (int index=0; index<word.length();) {
            boolean matched = false;
            for (var vowel : VOWELS) {
                if (!word.startsWith(vowel.latin, index)) continue;
                if (afterConsonant && explicitO && vowel.latin.equals("o")) result.append("ো");
                else result.append(afterConsonant ? vowel.attached : vowel.solo);
                index += vowel.latin.length();
                afterConsonant = false;
                matched = true;
                break;
            }
            if (matched) continue;
            for (var sound : CONSONANTS) {
                if (!word.startsWith(sound.latin, index)) continue;
                if (afterConsonant && !sound.bangla.equals("ং")) result.append(HASANTA);
                result.append(sound.bangla);
                index += sound.latin.length();
                afterConsonant = !sound.bangla.equals("ং");
                break;
            }
        }
        return result.toString();
    }
}
