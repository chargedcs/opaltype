// SPDX-License-Identifier: Unlicense
package dev.opaltype;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@android.annotation.SuppressLint({"ViewConstructor","ClickableViewAccessibility"})
final class KeyGrid extends LinearLayout {
    private final OpalIme ime;
    private final Glass glass;
    private final ArrayList<TextView> letters = new ArrayList<>();
    private final Rect bounds = new Rect();
    private final int[] optionOrigin = new int[2];
    private PopupWindow alternatePopup;
    private View alternateAnchor;
    private boolean movedFromAnchor;
    private final Path trail = new Path();
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final StringBuilder trace = new StringBuilder();
    private float downX, downY;
    private boolean beganOnLetter, gliding, candidateSearch;
    private boolean landscape;
    private TextView shiftTarget;
    private boolean shiftSwiping;
    private float rowMargin;
    private final int slop;
    private static final Map<String, String> ACCENTS = Map.ofEntries(
            Map.entry("a","à â ä æ á ã å"), Map.entry("c","ç ć č"), Map.entry("e","ë é e è ê ě ẽ ē ė ę"),
            Map.entry("i","î ï í ì ī"), Map.entry("o","ô œ ö ó ò õ"), Map.entry("u","ù û ü ú ū"),
            Map.entry("y","ÿ ý"), Map.entry("n","ñ ń"), Map.entry("$","¢ € £ ¥"),
            Map.entry("-","– — •"), Map.entry("'","’ ‘ « »"), Map.entry(".","… .com .ca"),
            Map.entry("!","¡"), Map.entry("?","¿"));

    KeyGrid(OpalIme ime, Glass glass) {
        super(ime);
        this.ime = ime;
        this.glass = glass;
        slop = ViewConfiguration.get(ime).getScaledTouchSlop();
        setOrientation(VERTICAL);
        setPadding(glass.dp(4), 0, glass.dp(4), glass.dp(3));
        stroke.setColor(glass.dark ? 0xccdadada : 0xcc494949);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(glass.dp(4));
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);
    }

    void layoutKeys(int symbols, int kind, int side, boolean search) {
        dismissAlternates();
        highlightShiftTarget(null);
        letters.clear();
        removeAllViews();
        candidateSearch = search;
        var configuration = getResources().getConfiguration();
        landscape = configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
        int portraitHeight = Math.max(36, Math.min(47, Math.round(configuration.screenWidthDp * .107f)));
        int height = landscape ? 33 : portraitHeight;
        rowMargin = landscape ? 4 : portraitHeight / 8f;
        int sidePadding = landscape ? glass.dp(4) : 0;
        setPadding(sidePadding, 0, sidePadding, glass.dp(3));
        if (kind != android.text.InputType.TYPE_CLASS_TEXT && kind != 0 && !search) {
            String extra = switch (kind) {
                case android.text.InputType.TYPE_CLASS_PHONE -> "*0#+";
                case android.text.InputType.TYPE_CLASS_DATETIME -> "/0:-";
                default -> "-0.";
            };
            for (String digits : List.of("123", "456", "789", extra)) {
                var row = row(side, 0);
                digits.codePoints().forEach(cp -> ordinary(row, Character.toString(cp), height, 1));
                if (digits.equals("789")) utility(row, "⌫", "Delete", height, 1, ime::delete);
                if (digits.equals(extra)) enterKey(row, height, 1, false);
            }
            return;
        }
        if (symbols == 0) {
            var first = row(side, 0);
            "qwertyuiop".chars().forEach(cp -> ordinary(first, Character.toString(cp), height, 1));
            var second = row(side, landscape ? 11 : 20);
            "asdfghjkl".chars().forEach(cp -> ordinary(second, Character.toString(cp), height, 1));
            var third = row(side, 0);
            var shift = glass.action("", "Shift", ime::shift);
            shift.setTag("shift");
            shift.setOnTouchListener(this::slideShift);
            glass.styleKey(shift, false, false);
            float modifier = landscape ? 1.3f : 1.36f;
            glass.rowItem(third, shift, height, modifier, rowMargin);
            if (!landscape) third.addView(new View(getContext()), glass.dp(7), 1);
            "zxcvbnm".chars().forEach(cp -> ordinary(third, Character.toString(cp), height, 1));
            if (!landscape) third.addView(new View(getContext()), glass.dp(7), 1);
            utility(third, "⌫", "Delete", height, modifier, ime::delete);
        } else {
            var first = row(side, 0);
            (symbols == 1 ? "1234567890" : "[]{}#%^*+=").chars()
                    .forEach(cp -> ordinary(first, Character.toString(cp), height, 1));
            var second = row(side, 0);
            (symbols == 1 ? "@#$/&-+()\"" : "_\\|~<>€£¥•").chars()
                    .forEach(cp -> ordinary(second, Character.toString(cp), height, 1));
            var third = row(side, 0);
            utility(third, symbols == 1 ? "#+=" : "123", "More symbols", height, 1.7f, ime::otherSymbols);
            for (var symbol : List.of(",", ".", "?", "!", "'", ":")) ordinary(third, symbol, height, 1);
            utility(third, "⌫", "Delete", height, 1.7f, ime::delete);
        }
        var bottom = row(side, 0);
        float flank = landscape ? 1.8f : 2.1f;
        utility(bottom, symbols == 0 ? "123" : "ABC", "Letters and symbols", height, flank, ime::numbers);
        var space = utility(bottom, "", "Space", height, landscape ? 4.75f : 4.35f, ime::space);
        space.setTag("spacebar");
        space.setGravity(Gravity.END | Gravity.BOTTOM);
        space.setPaddingRelative(glass.dp(9), 0, glass.dp(9), glass.dp(4));
        space.setIncludeFontPadding(false);
        space.setTextSize(10);
        space.setTextColor(glass.dark ? 0xffb3b3b3 : 0xff6d6d6d);
        glass.font(space, 570, 14);
        updateLanguage();
        setupSpacebar(space);
        enterKey(bottom, height, flank, search);
        if (landscape) {
            if (!ime.privateInput()) landscapeControls(bottom);
        } else {
            var controls = row(side, 5);
            int top = glass.dp(4);
            controls.setPadding(controls.getPaddingLeft(), top, controls.getPaddingRight(), 0);
            controls.setMinimumHeight(glass.dp(33) + 2 * glass.dp(3) + top);
            if (!ime.privateInput()) {
                glass.rowItem(controls, glass.icon(R.drawable.keyboard_emoji, "Emoji", ime::openEmoji), 33, 1);
                glass.rowItem(controls, new View(getContext()), 33, 4.2f);
                glass.rowItem(controls, microphone(), 33, 1);
            }
        }
        updateShift();
    }

    private LinearLayout row(int side, int padding) {
        var row = new LinearLayout(getContext());
        row.setGravity(Gravity.CENTER);
        int outer = side == 0 ? 0 : glass.dp(51);
        int inset = glass.dp(padding) + (landscape ? ime.landscapeInset() : 0);
        row.setPadding(inset + (side > 0 ? outer : 0), 0, inset + (side < 0 ? outer : 0), 0);
        addView(row, new LayoutParams(-1, -2));
        return row;
    }

    private View microphone() {
        boolean listening = ime.isDictating();
        return glass.icon(listening ? R.drawable.keyboard_stop : R.drawable.keyboard_mic,
                listening ? "Stop dictation" : "Dictation", ime::toggleSpeech);
    }

    private void landscapeControls(LinearLayout bottom) {
        removeView(bottom);
        var holder = new FrameLayout(getContext());
        holder.addView(bottom, new FrameLayout.LayoutParams(-1, -2));
        int size = Math.min(glass.dp(38), ime.landscapeInset());
        int gutter = (ime.landscapeInset() - size) / 2;
        var left = new FrameLayout.LayoutParams(size, glass.dp(41), Gravity.LEFT | Gravity.CENTER_VERTICAL);
        var right = new FrameLayout.LayoutParams(size, glass.dp(41), Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        left.leftMargin = gutter;
        right.rightMargin = gutter;
        holder.addView(glass.icon(R.drawable.keyboard_emoji, "Emoji", ime::openEmoji), left);
        holder.addView(microphone(), right);
        addView(holder, new LayoutParams(-1, -2));
    }

    private void ordinary(LinearLayout row, String token, int height, float weight) {
        var key = glass.action(token, null, () -> ime.character(token));
        boolean letter = token.length() == 1 && token.charAt(0) >= 'a' && token.charAt(0) <= 'z';
        styleLegend(key, letter);
        key.setLetterSpacing(-0.025f);
        key.setTag(token);
        glass.styleKey(key, false, false);
        if (letter) letters.add(key);
        String alternates = ACCENTS.get(token);
        if (alternates != null) {
            key.setOnLongClickListener(anchor -> showAlternates(anchor, alternates));
            key.setOnTouchListener(this::slideAlternate);
        }
        glass.rowItem(row, key, height, weight, rowMargin);
    }

    private boolean showAlternates(View anchor, String alternates) {
        dismissAlternates();
        var options = new LinearLayout(getContext());
        options.setAccessibilityPaneTitle("Key alternatives");
        int padding = glass.dp(6);
        options.setPadding(padding, padding, padding, padding);
        var values = alternates.split(" ");
        anchor.getWindowVisibleDisplayFrame(bounds);
        int cellWidth = glass.dp(alternates.contains(" .") ? 48 : 40);
        int width = Math.min(cellWidth * values.length + 2 * padding, bounds.width() - 2 * padding);
        if (width <= 0) return false;
        int cellHeight = landscape ? 39 : 55;
        int height = glass.dp(cellHeight) + 2 * padding;
        var popup = new PopupWindow(options, width, height, !anchor.isPressed());
        popup.setBackgroundDrawable(glass.popupFace());
        popup.setElevation(glass.dp(8));
        popup.setOutsideTouchable(true);
        popup.setInputMethodMode(PopupWindow.INPUT_METHOD_NOT_NEEDED);
        popup.setOnDismissListener(() -> {
            if (alternatePopup != popup) return;
            alternatePopup = null;
            alternateAnchor = null;
        });
        int preferred = "e".equals(anchor.getTag()) ? 1 : 0;
        for (int i = 0; i < values.length; i++) {
            String value = values[i];
            String label = ime.uppercase() ? value.toUpperCase(Locale.ROOT) : value;
            var option = glass.action(label, null, () -> {
                popup.dismiss();
                ime.character(label);
            });
            int size = label.length() > 1 ? 14 : landscape ? 19 : 23;
            option.setTextSize(size);
            glass.font(option, 465, size);
            glass.selectionPill(option, 1, 4);
            option.setSelected(i == preferred);
            options.addView(option, new LinearLayout.LayoutParams(0, glass.dp(cellHeight), 1));
        }
        alternatePopup = popup;
        alternateAnchor = anchor.isPressed() ? anchor : null;
        movedFromAnchor = false;
        anchor.getLocationOnScreen(optionOrigin);
        int target = padding + Math.round((preferred + .5f) * (width - 2 * padding) / values.length);
        int left = optionOrigin[0] + anchor.getWidth() / 2 - target;
        left = Math.max(bounds.left + padding, Math.min(left, bounds.right - padding - width));
        popup.showAsDropDown(anchor, left - optionOrigin[0], -anchor.getHeight() - height - padding);
        return true;
    }

    private boolean slideAlternate(View anchor, MotionEvent event) {
        if (anchor != alternateAnchor || alternatePopup == null) return false;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_MOVE -> {
                movedFromAnchor |= event.getX() < 0 || event.getX() >= anchor.getWidth()
                        || event.getY() < 0 || event.getY() >= anchor.getHeight();
                if (movedFromAnchor) highlightAlternate(event);
            }
            case MotionEvent.ACTION_UP -> {
                if (movedFromAnchor) {
                    var selected = highlightAlternate(event);
                    if (selected == null) dismissAlternates();
                    else selected.performClick();
                } else {
                    alternateAnchor = null;
                    alternatePopup.setFocusable(true);
                    alternatePopup.update();
                }
            }
            case MotionEvent.ACTION_CANCEL -> dismissAlternates();
            default -> { }
        }
        return false;
    }

    private View highlightAlternate(MotionEvent event) {
        var options = (LinearLayout) alternatePopup.getContentView();
        options.getLocationOnScreen(optionOrigin);
        float x = event.getRawX() - optionOrigin[0];
        float y = event.getRawY() - optionOrigin[1];
        View selected = null;
        for (int i = 0; i < options.getChildCount(); i++) {
            var option = options.getChildAt(i);
            boolean inside = x >= option.getLeft() && x < option.getRight()
                    && y >= option.getTop() && y < option.getBottom();
            option.setSelected(inside);
            if (inside) selected = option;
        }
        return selected;
    }

    void dismissAlternates() {
        if (alternatePopup != null) alternatePopup.dismiss();
    }

    @Override protected void onDetachedFromWindow() {
        dismissAlternates();
        super.onDetachedFromWindow();
    }

    private void styleLegend(TextView key, boolean lowercase) {
        int size = landscape ? 17 : lowercase ? 24 : 22;
        key.setTextSize(size);
        glass.font(key, 465, size);
    }

    private void enterKey(LinearLayout row, int height, float weight, boolean search) {
        String description = search ? "Submit search" : ime.enterLabel();
        if ("↵".equals(description)) description = "Return";
        utility(row, "↵", description, height, weight, ime::enter);
    }

    private KeyButton utility(LinearLayout row, String label, String description,
                             int height, float weight, Runnable action) {
        var key = glass.action(label, description, action);
        if (label.equals("↵")) {
            key.showGlyph(R.drawable.keyboard_return, glass.ink);
        } else if (label.equals("⌫")) {
            key.showGlyph(R.drawable.keyboard_delete, glass.ink);
            key.setOnTouchListener(new OnTouchListener() {
                boolean repeated;
                final Runnable repeat = new Runnable() {
                    @Override public void run() {
                        if (!key.isAttachedToWindow() || !key.isPressed()) return;
                        repeated = true;
                        action.run();
                        key.postDelayed(this, 55);
                    }
                };
                @Override public boolean onTouch(View view, MotionEvent event) {
                    switch (event.getActionMasked()) {
                        case MotionEvent.ACTION_DOWN -> {
                            repeated = false;
                            view.setPressed(true);
                            key.postDelayed(repeat, 350);
                            return true;
                        }
                        case MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                            view.setPressed(false);
                            key.removeCallbacks(repeat);
                            if (!repeated && event.getActionMasked() == MotionEvent.ACTION_UP) view.performClick();
                            return true;
                        }
                        default -> { return true; }
                    }
                }
            });
        } else if (!label.isEmpty()) {
            int size = landscape ? 13 : 19;
            key.setTextSize(size);
            glass.font(key, 500, size);
        }
        glass.rowItem(row, key, height, weight, rowMargin);
        return key;
    }

    void updateLanguage() {
        if (findViewWithTag("spacebar") instanceof TextView space) {
            space.setText(ime.languageLabel());
            space.setContentDescription("Space, " + ime.spaceLabel() + " keyboard");
        }
    }

    void updateShift() {
        boolean uppercase = ime.uppercase();
        for (var letter : letters) {
            String value = (String) letter.getTag();
            String label = uppercase ? value.toUpperCase(Locale.ROOT) : value;
            if (!label.contentEquals(letter.getText())) {
                letter.setText(label);
                styleLegend(letter, !uppercase);
            }
        }
        var shift = findViewWithTag("shift");
        if (shift instanceof KeyButton key) {
            int icon = ime.capsLocked() ? R.drawable.keyboard_caps
                    : ime.uppercase() ? R.drawable.keyboard_shift_on : R.drawable.keyboard_shift;
            key.showGlyph(icon, glass.ink);
            key.setContentDescription(ime.capsLocked() ? "Caps Lock is on" : "Shift");
            key.setSelected(ime.uppercase());
        }
    }

    private boolean slideShift(View shift, MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_CANCEL) {
            shiftSwiping = false;
            highlightShiftTarget(null);
        } else if (action == MotionEvent.ACTION_MOVE || action == MotionEvent.ACTION_UP) {
            float x = event.getX();
            float y = event.getY();
            shiftSwiping |= x < -slop || x >= shift.getWidth() + slop
                    || y < -slop || y >= shift.getHeight() + slop;
            if (!shiftSwiping) return false;
            shift.setPressed(false);
            shift.getDrawingRect(bounds);
            offsetDescendantRectToMyCoords(shift, bounds);
            var target = letterAt(bounds.left + x, bounds.top + y);
            if (action == MotionEvent.ACTION_UP) {
                highlightShiftTarget(null);
                if (target != null) ime.capitalCharacter((String) target.getTag());
            } else {
                highlightShiftTarget(target);
            }
            return true;
        }
        return false;
    }

    private void highlightShiftTarget(TextView key) {
        if (shiftTarget == key) return;
        if (shiftTarget != null) shiftTarget.setPressed(false);
        shiftTarget = key;
        if (key != null) key.setPressed(true);
    }

    private void setupSpacebar(KeyButton space) {
        space.setOnLongClickListener(view -> {
            ime.languageMenu(view);
            return true;
        });
        space.setOnTouchListener(new OnTouchListener() {
            float x, y;
            boolean tracking, selecting;
            final Runnable hold = () -> {
                if (!space.isAttachedToWindow() || !space.isPressed()) return;
                space.setPressed(false);
                space.performLongClick();
            };

            @Override public boolean onTouch(View view, MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN -> {
                        x = event.getX();
                        y = event.getY();
                        tracking = false;
                        selecting = false;
                        view.setPressed(true);
                        view.postDelayed(hold, ViewConfiguration.getLongPressTimeout());
                    }
                    case MotionEvent.ACTION_POINTER_DOWN -> {
                        if (!view.isPressed()) return true;
                        selecting = true;
                        tracking = true;
                        view.removeCallbacks(hold);
                    }
                    case MotionEvent.ACTION_MOVE -> {
                        if (!view.isPressed()) return true;
                        float dx = event.getX() - x, dy = event.getY() - y;
                        int horizontal = (int) (dx / glass.dp(9));
                        boolean vertical = Math.abs(dy) >= glass.dp(23);
                        if (horizontal == 0 && !vertical) return true;
                        tracking = true;
                        view.removeCallbacks(hold);
                        if (candidateSearch) return true;
                        if (horizontal != 0) {
                            ime.moveCursor(horizontal, selecting);
                            x = event.getX();
                        }
                        if (vertical) {
                            ime.moveCursorLine(dy > 0, selecting);
                            y = event.getY();
                        }
                    }
                    case MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        boolean tap = view.isPressed() && !tracking && event.getActionMasked() == MotionEvent.ACTION_UP;
                        view.removeCallbacks(hold);
                        view.setPressed(false);
                        if (tap) view.performClick();
                    }
                    default -> { }
                }
                return true;
            }
        });
    }

    @Override public boolean onInterceptTouchEvent(MotionEvent event) {
        if (alternateAnchor != null || candidateSearch || letters.isEmpty() || !ime.glideEnabled()) return false;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN -> {
                downX = event.getX();
                downY = event.getY();
                trace.setLength(0);
                beganOnLetter = record(downX, downY);
                gliding = false;
            }
            case MotionEvent.ACTION_MOVE -> {
                if (beganOnLetter && Math.hypot(event.getX()-downX,event.getY()-downY) > slop*2.1 &&
                        event.getEventTime() - event.getDownTime() < 370) {
                    recordMotion(event);
                    if (trace.length() > 1) {
                        gliding = true;
                        trail.reset();
                        trail.moveTo(downX, downY);
                        trail.lineTo(event.getX(), event.getY());
                        invalidate();
                        return true;
                    }
                }
            }
            default -> { }
        }
        return false;
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (!gliding) return super.onTouchEvent(event);
        if (event.getActionMasked() == MotionEvent.ACTION_MOVE) {
            recordMotion(event);
            trail.lineTo(event.getX(), event.getY());
        } else if (event.getActionMasked() == MotionEvent.ACTION_UP ||
                event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
            if (event.getActionMasked() == MotionEvent.ACTION_UP) {
                record(event.getX(), event.getY());
                ime.glide(trace.toString());
            }
            gliding = false;
            trail.reset();
        }
        invalidate();
        return true;
    }

    private void recordMotion(MotionEvent event) {
        for (int i=0; i<event.getHistorySize(); i++) {
            record(event.getHistoricalX(i), event.getHistoricalY(i));
        }
        record(event.getX(), event.getY());
    }

    private TextView letterAt(float x, float y) {
        for (var key : letters) {
            key.getDrawingRect(bounds);
            offsetDescendantRectToMyCoords(key, bounds);
            if (bounds.contains((int) x, (int) y)) return key;
        }
        return null;
    }

    private boolean record(float x, float y) {
        var key = letterAt(x, y);
        if (key == null) return false;
        char token = ((String) key.getTag()).charAt(0);
        if (trace.length() < 32 && (trace.length() == 0 || trace.charAt(trace.length()-1) != token)) {
            trace.append(token);
        }
        return true;
    }

    @Override protected void dispatchDraw(Canvas canvas) {
        super.dispatchDraw(canvas);
        if (gliding) canvas.drawPath(trail, stroke);
    }
}
