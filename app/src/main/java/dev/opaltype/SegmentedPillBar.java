// SPDX-License-Identifier: Unlicense
package dev.opaltype;

import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.function.IntConsumer;

/** Animated capsule segmented control supporting both smooth tap slides and finger drag scrubbing. */
@SuppressLint("ViewConstructor")
final class SegmentedPillBar extends FrameLayout {
    private final Glass glass;
    private final String[] labels;
    private final IntConsumer onSelect;
    private final TextView[] items;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF trackRect = new RectF();
    private final RectF thumbRect = new RectF();
    private final RectF shadowRect = new RectF();
    private final int insetPx;

    private int selectedIndex;
    private float thumbPos;
    private float thumbLift;
    private ValueAnimator animator;
    private boolean dragging;
    private float downX;
    private int dragStartIndex;

    SegmentedPillBar(Glass glass, String[] labels, int initialIndex, IntConsumer onSelect) {
        super(glass.context);
        this.glass = glass;
        this.labels = labels;
        this.onSelect = onSelect;
        this.selectedIndex = Math.max(0, Math.min(labels.length - 1, initialIndex));
        this.thumbPos = selectedIndex;
        this.insetPx = glass.dp(3);

        setWillNotDraw(false);
        GlassMotion.preferSmoothMotion(this);
        setClipChildren(false);
        setClipToPadding(false);

        var row = new LinearLayout(glass.context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(insetPx, insetPx, insetPx, insetPx);
        addView(row, new LayoutParams(-1, -1));

        items = new TextView[labels.length];
        for (int i = 0; i < labels.length; i++) {
            final int index = i;
            var label = glass.text(labels[i], 13f);
            label.setSingleLine(true);
            label.setEllipsize(TextUtils.TruncateAt.END);
            label.setGravity(Gravity.CENTER);
            label.setClickable(true);
            label.setFocusable(true);
            label.setContentDescription(labels[i]);
            label.setOnClickListener(view -> select(index, true, true));
            items[i] = label;
            row.addView(label, new LinearLayout.LayoutParams(0, -1, 1f));
        }
        applyLabelStyles(selectedIndex);
    }

    int selectedIndex() {
        return selectedIndex;
    }

    void setSelectedIndex(int index, boolean animate) {
        select(index, animate, false);
    }

    private void select(int index, boolean animate, boolean notify) {
        int clamped = Math.max(0, Math.min(labels.length - 1, index));
        boolean changed = clamped != selectedIndex;
        selectedIndex = clamped;
        applyLabelStyles(clamped);
        if (animate) animateTo(clamped);
        else {
            cancelAnimator();
            thumbPos = clamped;
            thumbLift = 0f;
            invalidate();
        }
        if (changed && notify && onSelect != null) {
            onSelect.accept(clamped);
        }
    }

    private void applyLabelStyles(int active) {
        int ink = glass.dark ? 0xffffffff : 0xff0d0d0f;
        for (int i = 0; i < items.length; i++) {
            boolean isActive = i == active;
            items[i].setTextColor(ink);
            glass.font(items[i], isActive ? 610 : 470, 14);
            items[i].setSelected(isActive);
        }
    }

    private void cancelAnimator() {
        if (animator != null) {
            animator.cancel();
            animator = null;
        }
    }

    private void animateTo(float target) {
        cancelAnimator();
        if (!ValueAnimator.areAnimatorsEnabled() || Math.abs(thumbPos - target) < 0.002f) {
            thumbPos = target;
            thumbLift = 0f;
            invalidate();
            return;
        }
        final float start = thumbPos;
        final float startLift = thumbLift;
        animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(240);
        animator.setInterpolator(GlassMotion.EASE);
        animator.addUpdateListener(anim -> {
            float t = (float) anim.getAnimatedValue();
            thumbPos = start + (target - start) * t;
            thumbLift = (1f - t) * startLift + (float) Math.sin(t * Math.PI) * 0.55f;
            invalidate();
        });
        animator.start();
    }

    @Override public boolean onInterceptTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN -> {
                downX = event.getX();
                dragStartIndex = selectedIndex;
                dragging = false;
            }
            case MotionEvent.ACTION_MOVE -> {
                if (Math.abs(event.getX() - downX) > glass.dp(6)) {
                    dragging = true;
                    return true;
                }
            }
            default -> { }
        }
        return false;
    }

    @Override @SuppressLint("ClickableViewAccessibility")
    public boolean onTouchEvent(MotionEvent event) {
        float innerW = Math.max(1f, getWidth() - 2f * insetPx);
        float segW = innerW / labels.length;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN -> {
                downX = event.getX();
                dragStartIndex = selectedIndex;
                return true;
            }
            case MotionEvent.ACTION_MOVE -> {
                dragging = true;
                cancelAnimator();
                float raw = (event.getX() - insetPx) / segW - 0.5f;
                float maxIdx = labels.length - 1f;
                if (raw < 0f) thumbPos = raw * 0.14f;
                else if (raw > maxIdx) thumbPos = maxIdx + (raw - maxIdx) * 0.14f;
                else thumbPos = raw;
                thumbLift = 1f;
                int hover = Math.max(0, Math.min(labels.length - 1, Math.round(thumbPos)));
                applyLabelStyles(hover);
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                int target;
                if (dragging) {
                    target = Math.max(0, Math.min(labels.length - 1, Math.round(thumbPos)));
                } else {
                    float raw = (event.getX() - insetPx) / segW;
                    target = Math.max(0, Math.min(labels.length - 1, (int) Math.floor(raw)));
                    if (event.getActionMasked() == MotionEvent.ACTION_CANCEL) target = dragStartIndex;
                }
                dragging = false;
                select(target, true, true);
                return true;
            }
            default -> {
                return super.onTouchEvent(event);
            }
        }
    }

    @Override protected void dispatchDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        // Clean full-capsule track without border strokes.
        trackRect.set(0f, 0f, w, h);
        float trackR = h * 0.5f;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(glass.dark ? 0xff2c2c2e : 0xffe2e2e7);
        canvas.drawRoundRect(trackRect, trackR, trackR, paint);

        // Sliding elevated thumb capsule.
        float innerW = w - 2f * insetPx;
        float segW = innerW / labels.length;
        float swellX = thumbLift * glass.dp(1.5f);
        float swellY = thumbLift * glass.dp(0.6f);
        float left = insetPx + thumbPos * segW - swellX;
        float right = left + segW + swellX * 2f;
        float top = insetPx - swellY;
        float bottom = h - insetPx + swellY;
        thumbRect.set(left, top, right, bottom);
        float thumbR = thumbRect.height() * 0.5f;

        // Soft neutral drop shadow beneath active thumb.
        float dy = glass.dp(1.0f + 0.6f * thumbLift);
        shadowRect.set(thumbRect.left, thumbRect.top + dy, thumbRect.right, thumbRect.bottom + dy);
        shadowPaint.setStyle(Paint.Style.FILL);
        shadowPaint.setColor(glass.dark ? 0x33000000 : 0x16000000);
        canvas.drawRoundRect(shadowRect, thumbR, thumbR, shadowPaint);

        paint.setColor(glass.dark ? 0xff636366 : 0xffffffff);
        canvas.drawRoundRect(thumbRect, thumbR, thumbR, paint);

        super.dispatchDraw(canvas);
    }
}
