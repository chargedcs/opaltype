// SPDX-License-Identifier: Unlicense
package dev.opaltype;

import android.animation.ValueAnimator;
import android.view.View;
import android.view.animation.PathInterpolator;

final class GlassMotion {
    static final PathInterpolator EASE = new PathInterpolator(.18f, .75f, .22f, 1f);

    private GlassMotion() {}

    static void appear(View content, float distance) {
        if (!ValueAnimator.areAnimatorsEnabled()) return;
        content.animate().cancel();
        content.setAlpha(.72f);
        content.setTranslationY(distance);
        content.animate().alpha(1f).translationY(0f).setInterpolator(EASE).setDuration(205).start();
    }
}
