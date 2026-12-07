// SPDX-License-Identifier: Unlicense
package dev.opaltype.touchtest;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.InputType;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.accessibility.AccessibilityWindowInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;

import java.util.concurrent.atomic.AtomicReference;

public final class TouchTest extends Instrumentation {
    private EditText field;

    public static final class Editor extends Activity {
        private EditText sample;
        private boolean keyboardRequested;

        @Override public void onCreate(Bundle state) {
            super.onCreate(state);
            sample = new EditText(this);
            sample.setHint("Synthetic typing");
            sample.setSingleLine(true);
            sample.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            var layout = new android.widget.LinearLayout(this);
            layout.addView(sample, -1, -2);
            setContentView(layout);
            sample.requestFocus();
        }

        @Override public void onWindowFocusChanged(boolean focused) {
            super.onWindowFocusChanged(focused);
            if (!focused || keyboardRequested) return;
            keyboardRequested = true;
            sample.post(() -> getSystemService(InputMethodManager.class)
                    .showSoftInput(sample, InputMethodManager.SHOW_IMPLICIT));
        }
    }

    @Override public void onCreate(Bundle options) {
        super.onCreate(options);
        start();
    }

    @Override public void onStart() {
        var result = new Bundle();
        try {
            check();
            result.putString("stream", "\nFast taps, rollover, glide release and accents passed.\n");
            finish(Activity.RESULT_OK, result);
        } catch (Exception | AssertionError failure) {
            result.putString("stream", android.util.Log.getStackTraceString(failure));
            finish(Activity.RESULT_CANCELED, result);
        }
    }

    private void check() {
        var automation = getUiAutomation();
        var service = automation.getServiceInfo();
        service.flags |= AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
        automation.setServiceInfo(service);
        var activity = (Editor) startActivitySync(new Intent(getTargetContext(), Editor.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        field = activity.sample;
        SystemClock.sleep(750);
        var bounds = new Rect();
        runOnMainSync(() -> {
            int[] origin = new int[2];
            field.getLocationOnScreen(origin);
            bounds.set(origin[0], origin[1], origin[0] + field.getWidth(), origin[1] + field.getHeight());
        });
        tap(bounds);
        SystemClock.sleep(1500);

        try {

            Rect a = key("a"), s = key("s");
            int y = a.centerY();
            long down = down(a.right - 3, y);
            SystemClock.sleep(18);
            int driftX = s.left + s.width() / 4;
            send(down, MotionEvent.ACTION_MOVE, driftX, y);
            send(down, MotionEvent.ACTION_UP, driftX, y);
            expect("A");

            reset();
            overlap(key("a"), key("b"));
            expect("Ab");

            reset();
            tap(key("a"));
            overlap(find("Space, English keyboard", true), key("b"));
            expect("A b");

            reset();
            Rect i = key("i"), t = key("t");
            down = down(i.centerX(), i.centerY());
            SystemClock.sleep(30);
            send(down, MotionEvent.ACTION_MOVE, i.centerX() - 4, i.centerY());
            SystemClock.sleep(25);
            send(down, MotionEvent.ACTION_UP, t.centerX(), t.centerY());
            expect("It ");

            reset();
            Rect h = key("h"), e = key("e"), l = key("l"), o = key("o");
            down = down(h.centerX(), h.centerY());
            SystemClock.sleep(24);
            send(down, MotionEvent.ACTION_MOVE, e.centerX(), e.centerY());
            SystemClock.sleep(24);
            send(down, MotionEvent.ACTION_MOVE, l.centerX(), l.centerY());
            send(down, MotionEvent.ACTION_UP, o.centerX(), o.centerY());
            expect("Hello ");

            reset();
            e = key("e");
            down = down(e.centerX(), e.centerY());
            SystemClock.sleep(android.view.ViewConfiguration.getLongPressTimeout() + 120);
            send(down, MotionEvent.ACTION_UP, e.centerX(), e.centerY());
            tap(find("É", false));
            expect("É");

            reset();
            Rect[] keys = {key("q"), key("e"), key("d"), find("Space, English keyboard", true)};
            for (int word = 0; word < 18; word++) {
                for (Rect key : keys) {
                    down = down(key.centerX(), key.centerY());
                    SystemClock.sleep(15);
                    send(down, MotionEvent.ACTION_UP, key.centerX(), key.centerY());
                }
            }
            expect("Qed " + "qed ".repeat(17));
        } finally {
            runOnMainSync(activity::finish);
        }
    }

    private void reset() {
        runOnMainSync(() -> {
            field.getText().clear();
            field.getContext().getSystemService(InputMethodManager.class).restartInput(field);
        });
        SystemClock.sleep(180);
    }

    private void expect(String expected) {
        SystemClock.sleep(180);
        var actual = new AtomicReference<String>();
        runOnMainSync(() -> actual.set(field.getText().toString()));
        if (!expected.equals(actual.get())) {
            throw new AssertionError("Expected [" + expected + "], got [" + actual.get() + "]");
        }
    }

    private Rect key(String label) {
        return find(label.toUpperCase(java.util.Locale.ROOT), false);
    }

    private Rect find(String label, boolean description) {
        var automation = getUiAutomation();
        Rect found = null;
        for (var window : automation.getWindows()) {
            if (window.getType() != AccessibilityWindowInfo.TYPE_INPUT_METHOD
                    && window.getType() != AccessibilityWindowInfo.TYPE_APPLICATION) continue;
            var root = window.getRoot();
            if (root == null) continue;
            for (var node : root.findAccessibilityNodeInfosByText(label)) {
                var value = description ? node.getContentDescription() : node.getText();
                if (!label.equalsIgnoreCase(String.valueOf(value))) continue;
                var bounds = new Rect();
                node.getBoundsInScreen(bounds);
                if (!bounds.isEmpty() && (found == null || bounds.bottom > found.bottom)) found = bounds;
            }
        }
        // A suggestion can have the same label as a letter. The key sits below it.
        if (found != null) return found;
        throw new AssertionError("Could not find " + label + " in " + automation.getWindows());
    }

    private void tap(Rect key) {
        long down = down(key.centerX(), key.centerY());
        SystemClock.sleep(12);
        send(down, MotionEvent.ACTION_UP, key.centerX(), key.centerY());
    }

    private void overlap(Rect first, Rect second) {
        int x = first.centerX(), y = first.centerY();
        long down = down(x, y);
        SystemClock.sleep(12);
        int secondPointer = 1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT;
        send(down, MotionEvent.ACTION_POINTER_DOWN | secondPointer, x, y, second.centerX(), second.centerY());
        SystemClock.sleep(12);
        send(down, MotionEvent.ACTION_POINTER_UP | secondPointer, x, y, second.centerX(), second.centerY());
        send(down, MotionEvent.ACTION_UP, x, y);
    }

    private long down(int x, int y) {
        long time = SystemClock.uptimeMillis();
        send(time, MotionEvent.ACTION_DOWN, x, y);
        return time;
    }

    private void send(long down, int action, int... points) {
        var pointers = new MotionEvent.PointerProperties[points.length / 2];
        var coords = new MotionEvent.PointerCoords[pointers.length];
        for (int i = 0; i < pointers.length; i++) {
            var pointer = new MotionEvent.PointerProperties();
            pointer.id = i;
            pointer.toolType = MotionEvent.TOOL_TYPE_FINGER;
            pointers[i] = pointer;
            var position = new MotionEvent.PointerCoords();
            position.x = points[2 * i];
            position.y = points[2 * i + 1];
            position.pressure = 1;
            coords[i] = position;
        }
        var event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, pointers.length,
                pointers, coords, 0, 0, 1, 1, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0);
        boolean delivered = getUiAutomation().injectInputEvent(event, true);
        event.recycle();
        if (!delivered) throw new AssertionError("Touch injection failed");
    }
}
