// SPDX-License-Identifier: Unlicense
package dev.opaltype;

import android.app.Activity;
import android.app.Instrumentation;
import android.net.Uri;
import android.os.Bundle;
import android.util.Base64;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.util.Arrays;

public final class Smoke extends Instrumentation {
    @Override public void onCreate(Bundle arguments) {
        super.onCreate(arguments);
        start();
    }

    @Override public void onStart() {
        var report = new Bundle();
        try {
            checkDictionary();
            checkBangla();
            checkMedia();
            report.putString("stream", "\nFreeDict, Bangla, Unicode emoji, local GIF import and linked favourite checks passed.\n");
            finish(Activity.RESULT_OK, report);
        } catch (Exception | AssertionError failure) {
            report.putString("stream", "\n" + android.util.Log.getStackTraceString(failure));
            finish(Activity.RESULT_CANCELED, report);
        }
    }

    private void checkDictionary() throws Exception {
        var data = new KeyboardData(getTargetContext());
        check(data.translate(false, "bank").stream().anyMatch(item -> item.text().equals("banque")),
                "English → French dictionary entry");
        check(data.translate(true, "chat").stream().anyMatch(item -> item.text().equals("cat")),
                "French → English dictionary entry");
        check(data.emoji().stream().anyMatch(item -> item.symbol().equals("🇨🇦")), "Unicode emoji asset");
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

    private static void check(boolean result, String name) {
        if (!result) throw new AssertionError(name);
    }
}
