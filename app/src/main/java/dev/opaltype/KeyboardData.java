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

    private BufferedReader read(String name) throws IOException {
        return new BufferedReader(new InputStreamReader(new GZIPInputStream(
                context.getAssets().open(name)), StandardCharsets.UTF_8));
    }

    private static String key(String word) {
        return java.text.Normalizer.normalize(word.strip().replace('’', '\'').toLowerCase(Locale.ROOT),
                java.text.Normalizer.Form.NFC);
    }
}
