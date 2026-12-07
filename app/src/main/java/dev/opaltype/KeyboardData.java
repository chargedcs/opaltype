// SPDX-License-Identifier: Unlicense
package dev.opaltype;

import android.content.Context;

import dev.opaltype.engine.Bangla;
import dev.opaltype.engine.Lexicon;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.GZIPInputStream;

final class KeyboardData {
    record Translation(String partOfSpeech, String text) {}
    record Emoji(String group, String symbol, String name) {}
    private final Context context;
    private final Map<String, Map<String, List<Translation>>> dictionaries = new HashMap<>();
    private List<Emoji> emoji;
    private Map<String, List<Emoji>> skinTones;
    KeyboardData(Context context) { this.context = context; }

    Lexicon lexicon(String locale) throws IOException {
        var words = new ArrayList<String>();
        try (var input = read(locale + ".pack")) {
            for (String line; (line = input.readLine()) != null;) words.add(line);
        }
        return new Lexicon(words);
    }

    Bangla bangla() throws IOException {
        try (var input = read("bangla.pack")) {
            return Bangla.read(input);
        }
    }

    List<Translation> translate(boolean french, String word) throws IOException {
        String pair = french ? "fra-eng" : "eng-fra";
        var data = dictionaries.get(pair);
        if (data == null) {
            data = new HashMap<>();
            try (var input = read(pair + ".pack")) {
                for (String line; (line = input.readLine()) != null;) {
                    String[] parts = line.split("\t", 3);
                    if (parts.length != 3) continue;
                    data.computeIfAbsent(key(parts[0]), ignored -> new ArrayList<>())
                            .add(new Translation(parts[1], parts[2]));
                }
            }
            dictionaries.put(pair, data);
        }
        return data.getOrDefault(key(word), List.of());
    }

    List<Emoji> emoji() throws IOException {
        if (emoji == null) {
            var rows = new ArrayList<Emoji>();
            try (var input = read("emoji.pack")) {
                for (String line; (line = input.readLine()) != null;) {
                    String[] parts = line.split("\t", 3);
                    if (parts.length == 3) rows.add(new Emoji(parts[0], parts[1], parts[2]));
                }
            }
            emoji = rows;
        }
        return emoji;
    }

    Map<String, List<Emoji>> emojiSkinTones() throws IOException {
        if (skinTones != null) return skinTones;
        var items = emoji();
        var bases = new HashMap<String, Emoji>();
        for (var item : items) {
            if (item.symbol().codePoints().noneMatch(KeyboardData::skinTone)) {
                bases.put(withoutTone(item.symbol()), item);
            }
        }
        var groups = new HashMap<String, List<Emoji>>();
        for (var item : items) {
            // Mixed-tone sequences stay individually available in the grid.
            if (item.symbol().codePoints().filter(KeyboardData::skinTone).count() != 1) continue;
            var base = bases.get(withoutTone(item.symbol()));
            if (base != null) {
                groups.computeIfAbsent(base.symbol(), ignored -> new ArrayList<>(List.of(base))).add(item);
            }
        }
        var bySymbol = new HashMap<String, List<Emoji>>();
        for (var choices : groups.values()) {
            var group = List.copyOf(choices);
            for (var choice : group) bySymbol.put(choice.symbol(), group);
        }
        skinTones = Map.copyOf(bySymbol);
        return skinTones;
    }

    private static boolean skinTone(int cp) { return cp >= 0x1f3fb && cp <= 0x1f3ff; }

    private static String withoutTone(String symbol) {
        var base = new StringBuilder(symbol.length());
        symbol.codePoints().filter(cp -> cp != 0xfe0f && !skinTone(cp)).forEach(base::appendCodePoint);
        return base.toString();
    }

    private BufferedReader read(String name) throws IOException {
        return new BufferedReader(new InputStreamReader(new GZIPInputStream(
                context.getAssets().open(name)), StandardCharsets.UTF_8));
    }

    private static String key(String word) {
        return java.text.Normalizer.normalize(word.strip().replace('’', '\'').toLowerCase(Locale.ROOT),
                java.text.Normalizer.Form.NFC);
    }
}
