// SPDX-License-Identifier: Unlicense
package dev.opaltype;

import android.content.Context;
import android.net.Uri;

import dev.opaltype.engine.Lexicon;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/** A local search index for a curated set of Google's downloadable Noto reactions. */
final class ReactionCatalogue {
    static final String CREDIT = "Noto Emoji by Google · CC BY 4.0";
    private static final String CDN = "https://fonts.gstatic.com/s/e/notoemoji/latest/";
    private static final Pattern ID = Pattern.compile("noto_([a-f0-9]{4,6})_(gif|webp)");
    private static final Pattern CODEPOINT = Pattern.compile("[a-f0-9]{4,6}");
    private static final Pattern ASSET = Pattern.compile(
            "/s/e/notoemoji/latest/[a-f0-9]{4,6}/(128\\.png|512\\.(gif|webp))");

    private ReactionCatalogue() {}

    static List<MediaShelf.Remote> search(Context context, String query, boolean sticker) throws IOException {
        String canonical = normalized(query);
        if (canonical.isEmpty()) return List.of();
        var terms = canonical.split(" ");
        var matches = new ArrayList<MediaShelf.Remote>();
        String format = sticker ? "webp" : "gif";
        try (var input = new BufferedReader(new InputStreamReader(
                context.getAssets().open("reactions.tsv"), StandardCharsets.UTF_8))) {
            for (String line; (line = input.readLine()) != null;) {
                var columns = line.split("\t", 3);
                if (columns.length != 3 || !CODEPOINT.matcher(columns[0]).matches()) continue;
                String searchable = normalized(columns[1] + " " + columns[2]);
                boolean matching = true;
                for (var term : terms) {
                    if (!searchable.contains(term)) {
                        matching = false;
                        break;
                    }
                }
                if (!matching) continue;
                String id = "noto_" + columns[0] + "_" + format;
                var preview = asset(columns[0], "128.png");
                var animation = asset(columns[0], "512." + format);
                var formats = sticker ? Map.of(format, animation, "png", preview) : Map.of(format, animation);
                matches.add(new MediaShelf.Remote(id, columns[1], preview, formats, sourceLink(id)));
                if (matches.size() == 18) break;
            }
        }
        return matches;
    }

    private static String normalized(String text) {
        return Lexicon.fold(text.toLowerCase(Locale.ROOT)).replaceAll("[^a-z0-9]+", " ").strip();
    }

    static boolean downloadable(String id) {
        return ID.matcher(id).matches();
    }

    static Uri download(String id, String extension) {
        var match = ID.matcher(id);
        if (!match.matches()) return null;
        if (extension.equals(match.group(2))) return asset(match.group(1), "512." + extension);
        if (extension.equals("png") && match.group(2).equals("webp")) return asset(match.group(1), "128.png");
        return null;
    }

    static Uri sourceLink(String id) {
        var match = ID.matcher(id);
        if (!match.matches()) return null;
        return Uri.parse("https://googlefonts.github.io/noto-emoji-animation/").buildUpon()
                .appendQueryParameter("selected", "Animated Emoji:emoji_u" + match.group(1) + ":").build();
    }

    static boolean validAsset(Uri uri) {
        return "fonts.gstatic.com".equals(uri.getHost()) && uri.getPath() != null
                && ASSET.matcher(uri.getPath()).matches() && uri.getEncodedQuery() == null
                && uri.getEncodedFragment() == null;
    }

    private static Uri asset(String codepoint, String file) {
        return Uri.parse(CDN + codepoint + "/" + file);
    }
}
