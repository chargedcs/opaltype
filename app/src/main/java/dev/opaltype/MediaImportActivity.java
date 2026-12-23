// SPDX-License-Identifier: Unlicense
package dev.opaltype;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

public final class MediaImportActivity extends Activity {
    static final String EXTRA_STATUS = "status";
    static final String EXTRA_TARGET_IME = "target_ime";

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        if (state == null) startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .setType("image/*").addCategory(Intent.CATEGORY_OPENABLE), 1);
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != 1 || result != RESULT_OK || data == null || data.getData() == null) {
            finish();
            return;
        }
        var shelf = new MediaShelf(this);
        var uri = data.getData();
        new Thread(() -> {
            String message;
            try {
                shelf.importFile(uri);
                message = "Added to Favourites";
            } catch (java.io.IOException | SecurityException error) {
                message = error.getMessage() == null ? "The image could not be imported" : error.getMessage();
            }
            final String status = message;
            runOnUiThread(() -> {
                if (getIntent().getBooleanExtra(EXTRA_TARGET_IME, false)) {
                    OpalToast.queueForIme(status);
                } else {
                    setResult(RESULT_OK, new Intent().putExtra(EXTRA_STATUS, status));
                }
                finish();
            });
        }, "opaltype-import").start();
    }
}
