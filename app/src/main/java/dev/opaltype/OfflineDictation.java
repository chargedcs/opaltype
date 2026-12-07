// SPDX-License-Identifier: Unlicense
package dev.opaltype;

import android.Manifest;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.speech.RecognitionService;

final class OfflineDictation {
    private static final String PACKAGE = "dev.notune.transcribe";
    private static final ComponentName SERVICE =
            new ComponentName(PACKAGE, PACKAGE + ".VoiceRecognitionService");
    private static final String BIND_RECOGNITION = "android.permission.BIND_RECOGNITION_SERVICE";
    private static final Uri RELEASES =
            Uri.parse("https://github.com/notune/android_transcribe_app/releases/latest");

    private OfflineDictation() {}

    static ComponentName companion(Context context) {
        var packages = context.getPackageManager();
        var query = new Intent(RecognitionService.SERVICE_INTERFACE).setPackage(PACKAGE);
        // Recheck Internet access at each mic tap in case the companion was updated.
        if (packages.checkPermission(Manifest.permission.INTERNET, PACKAGE) != PackageManager.PERMISSION_DENIED) {
            return null;
        }
        for (var match : packages.queryIntentServices(query, PackageManager.ResolveInfoFlags.of(0))) {
            var service = match.serviceInfo;
            if (service != null && service.exported && SERVICE.getClassName().equals(service.name)
                    && BIND_RECOGNITION.equals(service.permission)) {
                return SERVICE;
            }
        }
        return null;
    }

    static Intent setupIntent(Context context) {
        if (companion(context) != null) {
            var launch = context.getPackageManager().getLaunchIntentForPackage(PACKAGE);
            if (launch != null) return launch;
        }
        return new Intent(Intent.ACTION_VIEW, RELEASES);
    }

    static Intent panel(Context context, Intent request) {
        if (companion(context) == null) return null;
        return new Intent(request).setClassName(PACKAGE, PACKAGE + ".RecognizeActivity")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }
}
