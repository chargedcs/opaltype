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

    void showGlyph(int icon, int color) {
        if (glyphId == icon) return;
        glyphId = icon;
        glyph = getContext().getDrawable(icon);
        if (glyph != null) {
            glyph = glyph.mutate();
            glyph.setTint(color);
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
            case MotionEvent.ACTION_DOWN -> {
                held = false;
                setPressed(true);
                if (isLongClickable()) postDelayed(hold, ViewConfiguration.getLongPressTimeout());
            }
            case MotionEvent.ACTION_MOVE -> {
                if (event.getX() < -slop || event.getY() < -slop ||
                        event.getX() >= getWidth()+slop || event.getY() >= getHeight()+slop) {
                    cancelPress();
                }
            }
            case MotionEvent.ACTION_CANCEL -> cancelPress();
            case MotionEvent.ACTION_UP -> {
                boolean click = isPressed() && !held;
                cancelPress();
                if (click) performClick();
            }
            default -> { }
        }
        return true;
    }

    private void cancelPress() {
        removeCallbacks(hold);
        setPressed(false);
    }

    @Override protected void onDetachedFromWindow() {
        cancelPress();
        super.onDetachedFromWindow();
    }

    @Override public boolean performClick() {
        return super.performClick();
    }
}
