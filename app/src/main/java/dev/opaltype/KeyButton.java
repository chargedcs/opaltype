// SPDX-License-Identifier: Unlicense
package dev.opaltype;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.widget.Button;

/** Delivers the key before the next touch can enqueue another editor operation. */
final class KeyButton extends Button {
    private final int slop;
    private boolean held;
    private boolean letter;
    private int pointer = -1;
    private float downX, downY;
    private int glyphId;
    private Drawable glyph;
    private final Runnable hold = () -> {
        if (isPressed()) held = performLongClick();
    };

    KeyButton(Context context) {
        super(context);
        setStateListAnimator(null);
        setElevation(0);
        slop = ViewConfiguration.get(context).getScaledTouchSlop();
    }

    void setLetterKey() {
        letter = true;
    }

    void showGlyph(int icon, int colour) {
        if (glyphId == icon) return;
        glyphId = icon;
        glyph = getContext().getDrawable(icon);
        if (glyph != null) {
            glyph = glyph.mutate();
            glyph.setTint(colour);
        }
        setText("");
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (glyph == null) return;
        int w = Math.min(getWidth(),glyph.getIntrinsicWidth());
        int h = Math.min(getHeight(),glyph.getIntrinsicHeight());
        int x = (getWidth()-w)/2;
        int y = (getHeight()-h)/2;
        glyph.setBounds(x,y,x+w,y+h);
        glyph.draw(canvas);
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (!isEnabled()) return false;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN -> startPress(event, 0);
            case MotionEvent.ACTION_POINTER_DOWN -> {
                if (letter && pointer == -1) startPress(event, event.getActionIndex());
            }
            case MotionEvent.ACTION_MOVE -> {
                int index = event.findPointerIndex(pointer);
                if (index < 0) break;
                float x = event.getX(index), y = event.getY(index);
                boolean drift = letter && Math.abs(x - downX) < getWidth() * .7f
                        && Math.abs(y - downY) < getHeight() * .7f;
                if (!drift && (x < -slop || y < -slop || x >= getWidth()+slop || y >= getHeight()+slop)) {
                    cancelPress();
                }
            }
            case MotionEvent.ACTION_CANCEL -> cancelPress();
            case MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                if (event.getPointerId(event.getActionIndex()) == pointer) finishTap();
            }
            default -> { }
        }
        return true;
    }

    private void startPress(MotionEvent event, int index) {
        pointer = event.getPointerId(index);
        downX = event.getX(index);
        downY = event.getY(index);
        held = false;
        setPressed(true);
        if (isLongClickable()) postDelayed(hold, ViewConfiguration.getLongPressTimeout());
    }

    void finishTap() {
        boolean click = isPressed() && !held;
        cancelPress();
        if (click) performClick();
    }

    private void cancelPress() {
        removeCallbacks(hold);
        setPressed(false);
        pointer = -1;
    }

    @Override protected void onDetachedFromWindow() {
        cancelPress();
        super.onDetachedFromWindow();
    }

    @Override public boolean performClick() {
        return super.performClick();
    }
}
