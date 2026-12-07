// SPDX-License-Identifier: Unlicense
package dev.opaltype;

import android.app.Activity;
import android.app.Instrumentation;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.util.Base64;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.util.Arrays;

public final class Smoke extends Instrumentation {
    private boolean onlineMedia;
    @Override public void onCreate(Bundle arguments) {
        super.onCreate(arguments);
        onlineMedia = arguments != null && "true".equals(arguments.getString("onlineMedia"));
        start();
    }

    @Override public void onStart() {
        var report = new Bundle();
        try {
            checkLauncherIcon();
            checkDictionary();
            checkBangla();
            checkMedia();
            if (onlineMedia) checkLiveMedia();
            report.putString("stream", "\nThemed launcher icon, FreeDict, Bangla, Unicode emoji, local GIF import and linked favourite checks passed.\n"
                    + (onlineMedia ? "Live Noto GIF and sticker downloads and favourite readback passed.\n" : ""));
            finish(Activity.RESULT_OK, report);
        } catch (Exception | AssertionError failure) {
            report.putString("stream", "\n" + android.util.Log.getStackTraceString(failure));
            finish(Activity.RESULT_CANCELED, report);
        }
    }

    private void checkLauncherIcon() {
        var context = getTargetContext();
        var icon = context.getDrawable(context.getApplicationInfo().icon);
        check(icon instanceof AdaptiveIconDrawable adaptive && adaptive.getMonochrome() != null,
                "Launcher icon supplies an Android monochrome layer");
    }

    private void checkDictionary() throws Exception {
        var data = new KeyboardData(getTargetContext());
        check(data.translate(false, "bank").stream().anyMatch(item -> item.text().equals("banque")),
                "English → French dictionary entry");
        check(data.translate(true, "chat").stream().anyMatch(item -> item.text().equals("cat")),
                "French → English dictionary entry");
        check(data.emoji().stream().anyMatch(item -> item.symbol().equals("🇨🇦")), "Unicode emoji asset");
        var tones = data.emojiSkinTones();
        var thumbs = tones.get("👍");
        check(thumbs.stream().map(KeyboardData.Emoji::symbol).collect(java.util.stream.Collectors.toList())
                        .equals(java.util.List.of("👍", "👍🏻", "👍🏼", "👍🏽", "👍🏾", "👍🏿")),
                "Thumbs up groups all five skin tones");
        check(tones.get("👍🏽") == thumbs, "A selected tone opens the same choices");
        check(!tones.containsKey("😀") && !tones.containsKey("🫱🏻‍🫲🏼"),
                "Ordinary and mixed-tone emoji stay individually available");
    }

    private void checkBangla() throws Exception {
        var bangla = new KeyboardData(getTargetContext()).bangla();
        check(bangla.candidates("porikkha").get(0).equals("পরীক্ষা"), "Bangla typing uses packaged lexicon");
        check(bangla.candidates("boi").equals(java.util.List.of("বই", "বউ", "boi")),
                "Bangla ranks ambiguous spellings and keeps Latin text");
        check(bangla.glide("brishti").equals("বৃষ্টি"), "Bangla glide uses packaged lexicon");
    }

    private void checkMedia() throws Exception {
        var context = getTargetContext();
        var shelf = new MediaShelf(context);
        String fixture = """
            {"results":[{"id":"opaltype_smoke","content_description":"Fixture","media_formats":{
              "gif":{"url":"https://static.klipy.com/a.gif","size":100}}}]}
            """;
        var remote = MediaShelf.decode(new JSONObject(fixture)).get(0);
        if (!shelf.favourite(remote)) shelf.toggle(remote);
        var reopened = new MediaShelf(context);
        check(reopened.favourite(remote), "Online favourite retains its identifier");
        var link = reopened.favourites().stream().filter(item -> item.id().equals(remote.id())).findFirst().orElseThrow();
        check(link.file().isEmpty(), "Online favourite is a reference");
        reopened.remove(link);

        byte[] gif = Base64.decode("R0lGODlhAQABAIAAAAAAAP///yH5BAEAAAAALAAAAAABAAEAAAIBRAA7", Base64.DEFAULT);
        File source = File.createTempFile("opaltype-smoke", ".gif", context.getCacheDir());
        MediaShelf.Favourite saved = null;
        try {
            try (var output = new FileOutputStream(source)) { output.write(gif); }
            saved = shelf.importFile(Uri.fromFile(source));
            var reopenedAttachment = new MediaShelf(context).attachment(saved);
            check(reopenedAttachment.mime().equals("image/gif"), "GIF detected from file contents");
            try (var input = context.getContentResolver().openInputStream(reopenedAttachment.uri())) {
                check(input != null && Arrays.equals(input.readAllBytes(), gif),
                        "Android content URI carries the exact GIF bytes");
            }
        } finally {
            if (saved != null) shelf.remove(saved);
            source.delete();
        }
    }

    private void checkLiveMedia() throws Exception {
        var shelf = new MediaShelf(getTargetContext());
        check(!shelf.configured(), "Use a disposable Android profile without a KLIPY key");
        var gif = shelf.search("rire", false, true).stream()
                .filter(item -> item.title().equals("Tears of joy")).findFirst().orElseThrow();
        check(gif.formats().containsKey("gif"), "Built-in catalogue returns a GIF without a key");
        var sticker = shelf.search("laugh", true, false).stream()
                .filter(item -> item.title().equals(gif.title())).findFirst().orElseThrow();
        check(sticker.formats().containsKey("webp"), "Sticker search returns animated WebP");
        check(shelf.preview(null, gif, 96) != null, "Live thumbnail decodes on Android");
        for (var item : java.util.List.of(gif, sticker)) {
            var preview = shelf.animatedPreview(null, item, 96);
            check(preview instanceof android.graphics.drawable.AnimatedImageDrawable
                            && preview.getIntrinsicWidth() <= 96 && preview.getIntrinsicHeight() <= 96,
                    "Live preview retains animation at its target size");
        }
        checkTransfer(shelf, gif, "image/gif", "GIF");
        checkTransfer(shelf, sticker, "image/webp", "RIFF");
    }

    private void checkTransfer(MediaShelf shelf, MediaShelf.Remote item, String mime, String magic)
            throws Exception {
        var remote = shelf.attachment(item, mime::equals);
        check(remote != null && remote.title().contains(ReactionCatalog.CREDIT), "Attachment carries attribution");
        byte[] online = readContent(remote);
        check(online.length > 100 && new String(online, 0, magic.length(),
                java.nio.charset.StandardCharsets.US_ASCII).equals(magic), "Live content stream is " + mime);
        var prior = shelf.favourites().stream().filter(value -> value.id().equals(item.id())).findFirst();
        check(prior.isEmpty(), "Use a disposable profile without saved test reactions");
        MediaShelf.Favourite saved = null;
        try {
            shelf.toggle(item);
            var restarted = new MediaShelf(getTargetContext());
            saved = restarted.favourites().stream().filter(value -> value.id().equals(item.id())).findFirst().orElseThrow();
            var local = restarted.attachment(saved);
            check(local.uri().getPathSegments().get(0).equals("local") && local.mime().equals(mime),
                    "Saved reaction uses a local content URI");
            check(Arrays.equals(online, readContent(local)), "Local favourite preserves the provider bytes");
        } finally {
            if (saved != null) shelf.remove(saved);
        }
    }

    private byte[] readContent(MediaShelf.Attachment item) throws Exception {
        try (var input = getTargetContext().getContentResolver().openInputStream(item.uri())) {
            if (input == null) throw new java.io.IOException("Content stream unavailable");
            return input.readNBytes(MediaShelf.MAX_BYTES + 1);
        }
    }

    private static void check(boolean result, String name) {
        if (!result) throw new AssertionError(name);
    }
}
