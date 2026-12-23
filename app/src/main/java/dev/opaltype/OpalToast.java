// SPDX-License-Identifier: Unlicense
package dev.opaltype;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.PopupWindow;
import android.widget.TextView;

/** Floating neutral capsule notifications used across setup activities and the IME. */
final class OpalToast {
    private static final long DURATION_SHORT_MS = 2200L;
    private static final long DURATION_LONG_MS = 3400L;
    private static final long PENDING_TTL_MS = 15_000L;
    private static final String TOAST_TAG = "opaltype_toast_capsule";

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static Runnable hideActivityTask;
    private static Runnable hideImeTask;
    private static PopupWindow imePopup;
    private static String pendingImeMessage;
    private static long pendingImeAt;

    private OpalToast() {}

    static void show(Activity activity, String message) {
        show(activity, message, DURATION_SHORT_MS);
    }

    static void showLong(Activity activity, String message) {
        show(activity, message, DURATION_LONG_MS);
    }

    private static void show(Activity activity, String message, long durationMs) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed() || message == null || message.isEmpty()) {
            return;
        }
        ViewGroup content = activity.findViewById(android.R.id.content);
        if (content == null) return;
        var glass = new Glass(activity);

        if (hideActivityTask != null) {
            MAIN.removeCallbacks(hideActivityTask);
            hideActivityTask = null;
        }

        View existing = content.findViewWithTag(TOAST_TAG);
        if (existing != null) {
            existing.animate().cancel();
            content.removeView(existing);
        }

        var capsule = buildCapsule(glass, message);
        capsule.setTag(TOAST_TAG);
        capsule.setClickable(false);
        capsule.setFocusable(false);

        int bottomMargin = computeBottomMargin(activity, content, glass);
        var params = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        params.bottomMargin = bottomMargin;
        int side = glass.dp(22);
        params.leftMargin = side;
        params.rightMargin = side;
        content.addView(capsule, params);
        capsule.announceForAccessibility(message);

        if (ValueAnimator.areAnimatorsEnabled()) {
            GlassMotion.preferSmoothMotion(capsule);
            capsule.setAlpha(0f);
            capsule.setTranslationY(glass.dp(10));
            capsule.setScaleX(0.94f);
            capsule.setScaleY(0.94f);
            capsule.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(190)
                    .setInterpolator(GlassMotion.EASE)
                    .start();
        }

        Runnable hide = () -> {
            if (capsule.getParent() != content) return;
            if (!ValueAnimator.areAnimatorsEnabled()) {
                content.removeView(capsule);
                return;
            }
            capsule.animate()
                    .alpha(0f)
                    .translationY(glass.dp(6))
                    .scaleX(0.96f)
                    .scaleY(0.96f)
                    .setDuration(150)
                    .setInterpolator(GlassMotion.EASE)
                    .withEndAction(() -> {
                        if (capsule.getParent() == content) content.removeView(capsule);
                    })
                    .start();
        };
        hideActivityTask = hide;
        MAIN.postDelayed(hide, durationMs);
    }

    static void showInIme(View anchor, Glass glass, String message) {
        if (anchor == null || !anchor.isAttachedToWindow() || message == null || message.isEmpty()) return;
        dismissIme();

        var capsule = buildCapsule(glass, message);
        capsule.measure(
                View.MeasureSpec.makeMeasureSpec(Math.max(1, anchor.getWidth() - glass.dp(32)), View.MeasureSpec.AT_MOST),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        );
        int width = capsule.getMeasuredWidth();
        int height = capsule.getMeasuredHeight();

        var popup = new PopupWindow(capsule, width, height, false);
        popup.setBackgroundDrawable(null);
        popup.setTouchable(false);
        popup.setFocusable(false);
        popup.setOutsideTouchable(false);
        popup.setClippingEnabled(false);
        popup.setInputMethodMode(PopupWindow.INPUT_METHOD_NOT_NEEDED);
        popup.setAnimationStyle(ValueAnimator.areAnimatorsEnabled() ? R.style.GlassPopupAnimation : 0);
        popup.setElevation(glass.dp(10));

        try {
            int xOff = (anchor.getWidth() - width) / 2;
            int yOff = -anchor.getHeight() - height - glass.dp(10);
            popup.showAsDropDown(anchor, xOff, yOff);
        } catch (RuntimeException ignored) {
            return;
        }
        capsule.announceForAccessibility(message);
        imePopup = popup;
        Runnable dismiss = () -> {
            if (imePopup == popup) dismissIme();
        };
        hideImeTask = dismiss;
        MAIN.postDelayed(dismiss, DURATION_SHORT_MS);
    }

    static void dismiss(Activity activity) {
        if (hideActivityTask != null) {
            MAIN.removeCallbacks(hideActivityTask);
            hideActivityTask = null;
        }
        if (activity == null) return;
        ViewGroup content = activity.findViewById(android.R.id.content);
        if (content == null) return;
        View existing = content.findViewWithTag(TOAST_TAG);
        if (existing != null) {
            existing.animate().cancel();
            content.removeView(existing);
        }
    }

    static void dismissIme() {
        if (hideImeTask != null) {
            MAIN.removeCallbacks(hideImeTask);
            hideImeTask = null;
        }
        var popup = imePopup;
        imePopup = null;
        if (popup != null) {
            try {
                if (popup.isShowing()) popup.dismiss();
            } catch (IllegalArgumentException ignored) { }
        }
    }

    static void queueForIme(String message) {
        pendingImeMessage = message;
        pendingImeAt = SystemClock.uptimeMillis();
    }

    static String consumeForIme() {
        String msg = pendingImeMessage;
        long at = pendingImeAt;
        pendingImeMessage = null;
        pendingImeAt = 0;
        if (msg == null || SystemClock.uptimeMillis() - at > PENDING_TTL_MS) return null;
        return msg;
    }

    private static int computeBottomMargin(Activity activity, View content, Glass glass) {
        int baseBottom = 0;
        int imeBottom = 0;
        var insets = content.getRootWindowInsets();
        if (insets != null) {
            var bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            var ime = insets.getInsets(WindowInsets.Type.ime());
            baseBottom = bars.bottom;
            imeBottom = ime.bottom;
        }
        if (imeBottom > 0) {
            return imeBottom + glass.dp(16);
        }
        View dock = activity.findViewById(R.id.settings_dock);
        if (dock != null && dock.getVisibility() == View.VISIBLE && dock.getHeight() > 0) {
            return baseBottom + dock.getHeight() + glass.dp(24);
        }
        return baseBottom + glass.dp(24);
    }

    private static TextView buildCapsule(Glass glass, String message) {
        var view = glass.text(message, 13.5f);
        glass.font(view, 540, 14);
        view.setGravity(Gravity.CENTER);
        view.setMaxLines(2);
        view.setEllipsize(TextUtils.TruncateAt.END);
        view.setMinHeight(glass.dp(40));
        int screenW = glass.context.getResources().getDisplayMetrics().widthPixels;
        view.setMaxWidth(Math.min(screenW - glass.dp(44), glass.dp(360)));
        view.setPadding(glass.dp(18), glass.dp(10), glass.dp(18), glass.dp(10));
        var bg = new GradientDrawable();
        bg.setCornerRadius(glass.dp(24));
        bg.setColor(glass.dark ? 0xf02b2b2f : 0xf6ffffff);
        bg.setStroke(Math.max(1, glass.dp(0.85f)), glass.dark ? 0xff54545a : 0xffcfd0d7);
        view.setBackground(bg);
        view.setElevation(glass.dp(10));
        return view;
    }
}
