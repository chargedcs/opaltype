// SPDX-License-Identifier: Unlicense
package dev.opaltype;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.text.InputType;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.RelativeSizeSpan;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;

import dev.opaltype.engine.GlidePath;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@android.annotation.SuppressLint({"ViewConstructor","ClickableViewAccessibility"})
final class KeyGrid extends LinearLayout {
    private final OpalIme ime;
    private final Glass glass;
    private final ArrayList<KeyButton> letters = new ArrayList<>();
    private final ArrayList<TextView> numberChoices = new ArrayList<>();
    private final Rect bounds = new Rect();
    private final Rect numbersBounds = new Rect();
    private final int[] optionOrigin = new int[2];
    private PopupWindow characterPopup;
    private TextView characterLabel, characterAnchor;
    private boolean characterPreviews;
    private final Runnable showCharacter = this::showCharacterPreview;
    private final Runnable closeCharacter = this::closeCharacterPreview;
    private PopupWindow alternatePopup;
    private View alternateAnchor;
    private boolean movedFromAnchor;
    private final Path trail = new Path();
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final GlidePath glidePath = new GlidePath();
    private float downX, downY;
    private final float[] glideX = new float[26], glideY = new float[26];
    private float glideDistanceSquared;
    private int glideWidth, letterPointer, glideVisits;
    private char lastGlideKey;
    private KeyButton pendingLetter;
    private boolean trackingGlide, gliding, candidateSearch;
    private boolean landscape;
    private TextView dragTarget;
    private ImageButton microphone;
    private KeyButton spaceKey;
    private SpaceGesture spaceGesture;
    private boolean shiftSwiping;
    private KeyButton numbersKey, numbersAnchor;
    private boolean numbersPreview, numbersDragged;
    private final Runnable holdNumbers = () -> {
        if (numbersAnchor == null) return;
        if (numbersAnchor.isLongClickable()) {
            var anchor = numbersAnchor;
            clearNumbersGesture();
            anchor.performLongClick();
        } else {
            previewNumbers();
        }
    };
    private float rowMargin;
    private final int slop;
    private static final String[] PHONE_LETTERS = {
        "", "", "A B C", "D E F", "G H I", "J K L", "M N O", "P Q R S", "T U V", "W X Y Z"
    };
    private static final String DOMAIN_SUFFIXES = ".com .ca .org .net .edu";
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
        setMotionEventSplittingEnabled(true);
        GlassMotion.preferSmoothMotion(this);
        setOrientation(VERTICAL);
        setPadding(glass.dp(4), 0, glass.dp(4), glass.dp(3));
        stroke.setColor(glass.dark ? 0xccdadada : 0xcc494949);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(glass.dp(4));
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);
    }

    void layoutKeys(int symbols, int inputType, boolean search) {
        dismissPopups();
        highlightDragTarget(null);
        if (gliding) clearGlideTrail();
        trackingGlide = false;
        pendingLetter = null;
        letters.clear();
        numberChoices.clear();
        numbersKey = null;
        spaceKey = null;
        spaceGesture = null;
        microphone = null;
        characterPreviews = false;
        removeAllViews();
        candidateSearch = search;
        var configuration = getResources().getConfiguration();
        landscape = configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
        int portraitHeight = Math.max(36, Math.min(47, Math.round(configuration.screenWidthDp * .109f)));
        int height = landscape ? 29 : portraitHeight;
        rowMargin = landscape ? 3.5f : portraitHeight * .12f;
        setHandInset(0);
        int kind = inputType & InputType.TYPE_MASK_CLASS;
        if ((kind == InputType.TYPE_CLASS_NUMBER || kind == InputType.TYPE_CLASS_PHONE) && !search) {
            layoutNumberPad(inputType, configuration.screenWidthDp);
            return;
        }
        if (kind == InputType.TYPE_CLASS_DATETIME && !search) {
            String extra = "/0:-";
            for (String digits : List.of("123", "456", "789", extra)) {
                var row = row(0);
                digits.codePoints().forEach(cp -> ordinary(row, Character.toString(cp), height, 1));
                if (digits.equals("789")) utility(row, "⌫", "Delete", height, 1, ime::delete);
                if (digits.equals(extra)) enterKey(row, height, 1, false);
            }
            return;
        }
        characterPreviews = !ime.privateInput() && ime.prefs.getBoolean("character_preview", true);
        float modifier = landscape ? 1.3f : 1.36f;
        if (symbols == 0) {
            var first = row(0);
            "qwertyuiop".chars().forEach(cp -> ordinary(first, Character.toString(cp), height, 1));
            var second = row(landscape ? configuration.screenWidthDp * .041f : 20);
            "asdfghjkl".chars().forEach(cp -> ordinary(second, Character.toString(cp), height, 1));
            var third = row(0);
            var shift = glass.action("", "Shift", ime::shift);
            shift.setTag("shift");
            shift.setOnTouchListener(this::slideShift);
            glass.styleKey(shift, false, false);
            glass.rowItem(third, shift, height, modifier, rowMargin);
            third.addView(new View(getContext()), glass.dp(landscape ? 12 : 7), 1);
            "zxcvbnm".chars().forEach(cp -> ordinary(third, Character.toString(cp), height, 1));
            third.addView(new View(getContext()), glass.dp(landscape ? 12 : 7), 1);
            utility(third, "⌫", "Delete", height, modifier, ime::delete);
        } else {
            var first = row(0);
            (symbols == 1 ? "1234567890" : "[]{}#%^*+=").chars()
                    .forEach(cp -> ordinary(first, Character.toString(cp), height, 1));
            var second = row(0);
            (symbols == 1 ? "-/:;()$&@\"" : "_\\|~<>€£¥•").chars()
                    .forEach(cp -> ordinary(second, Character.toString(cp), height, 1));
            var third = row(0);
            var more = utility(third, symbols == 1 ? "#+=" : "123", "More symbols", height, modifier, ime::otherSymbols);
            int toggleSize = landscape ? 12 : 14;
            more.setTextSize(toggleSize);
            glass.font(more, 500, toggleSize);
            if (!landscape) third.addView(new View(getContext()), glass.dp(7), 1);
            for (var symbol : List.of(".", ",", "?", "!", "'")) ordinary(third, symbol, height, 1.45f);
            if (!landscape) third.addView(new View(getContext()), glass.dp(7), 1);
            utility(third, "⌫", "Delete", height, modifier, ime::delete);
        }
        var bottom = row(0);
        float flank = landscape ? 1.65f : 2.1f;
        int variation = kind == InputType.TYPE_CLASS_TEXT && !search && symbols == 0
                ? inputType & InputType.TYPE_MASK_VARIATION : 0;
        var numbers = utility(bottom, symbols == 0 ? "123" : "ABC", "Letters and symbols", height, flank, ime::numbers);
        if (symbols == 0) numbersKey = numbers;
        if (variation == InputType.TYPE_TEXT_VARIATION_URI) {
            numbers.setOnLongClickListener(anchor -> {
                ime.languageMenu(anchor);
                return true;
            });
            float punctuation = flank * .65f;
            ordinary(bottom, ".", height, punctuation, DOMAIN_SUFFIXES);
            ordinary(bottom, "/", height, punctuation);
            var domain = ordinary(bottom, ".com", height, punctuation, null);
            domain.setTextSize(16);
            glass.font(domain, 465, 16);
        } else if (variation == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
                || variation == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS) {
            spacebar(bottom, height, flank);
            ordinary(bottom, "@", height, flank * .47f);
            ordinary(bottom, ".", height, flank * .47f, DOMAIN_SUFFIXES);
        } else {
            spacebar(bottom, height, landscape ? 5.05f : 4.35f);
        }
        enterKey(bottom, height, flank, search);
        if (landscape) {
            if (!ime.privateInput()) landscapeControls(bottom);
        } else {
            var controls = row(5);
            int bottomClearance = glass.dp(2);
            controls.setPadding(controls.getPaddingLeft(), 0, controls.getPaddingRight(), bottomClearance);
            controls.setMinimumHeight(glass.dp(33) + bottomClearance);
            if (!ime.privateInput()) {
                glass.rowItem(controls, glass.icon(R.drawable.keyboard_emoji, "Emoji", ime::openEmoji), 33, 1, 0);
                glass.rowItem(controls, new View(getContext()), 33, 4.2f, 0);
                glass.rowItem(controls, microphone(), 33, 1, 0);
            }
        }
        updateShift();
    }

    private void spacebar(LinearLayout row, int height, float weight) {
        var space = utility(row, "", "Space", height, weight, ime::space);
        space.setTag("spacebar");
        space.setGravity(Gravity.END | Gravity.BOTTOM);
        space.setPaddingRelative(glass.dp(9), 0, glass.dp(9), glass.dp(4));
        space.setIncludeFontPadding(false);
        space.setTextSize(10);
        space.setTextColor(glass.dark ? 0xffb3b3b3 : 0xff6d6d6d);
        glass.font(space, 570, 14);
        updateLanguage();
        setupSpacebar(space);
    }

    private void layoutNumberPad(int inputType, int widthDp) {
        boolean phone = (inputType & InputType.TYPE_MASK_CLASS) == InputType.TYPE_CLASS_PHONE;
        boolean pin = (inputType & InputType.TYPE_MASK_VARIATION) == InputType.TYPE_NUMBER_VARIATION_PASSWORD;
        boolean signed = !phone && !pin && (inputType & InputType.TYPE_NUMBER_FLAG_SIGNED) != 0;
        boolean decimal = !phone && !pin && (inputType & InputType.TYPE_NUMBER_FLAG_DECIMAL) != 0;
        int height = landscape ? 36 : Math.max(42, Math.min(51, Math.round(widthDp * .124f)));
        rowMargin = landscape ? 2 : 3;
        if (!landscape) addView(new View(getContext()), -1, glass.dp(10));
        LinearLayout keys = null;
        for (int digit = 1; digit <= 9; digit++) {
            if (digit % 3 == 1) keys = row(0);
            numberKey(keys, digit, height, null);
        }

        var bottom = row(0);
        String extra = phone ? "*" : decimal ? ime.decimalSeparator() : signed ? "-" : null;
        if (extra == null) {
            glass.rowItem(bottom, new View(getContext()), height, 1, rowMargin);
        } else {
            String alternates = phone ? "#" : signed ? (decimal ? "- +" : "+") : null;
            glass.settingsControl(ordinary(bottom, extra, height, 1, alternates), false);
        }
        numberKey(bottom, 0, height, phone ? "+" : null);
        glass.settingsControl(utility(bottom, "⌫", "Delete", height, 1, ime::delete), false);
        String action = ime.enterLabel();
        boolean hasAction = !"↵".equals(action);
        if (!landscape || hasAction) {
            var footer = row(0);
            footer.setMinimumHeight(glass.dp(landscape ? 34 : 44));
            if (hasAction) {
                footer.setGravity(Gravity.END | Gravity.TOP);
                var button = glass.action(action, null, ime::enter);
                button.setPadding(glass.dp(14), 0, glass.dp(14), 0);
                glass.settingsControl(button, false);
                footer.addView(button, -2, glass.dp(34));
            }
        }
    }

    private void numberKey(LinearLayout row, int digit, int height, String alternates) {
        String token = Integer.toString(digit);
        var key = ordinary(row, token, height, 1, alternates);
        key.setContentDescription(token);
        key.setIncludeFontPadding(false);
        key.setTextSize(landscape ? 17 : 23);
        String letters = PHONE_LETTERS[digit];
        if (!letters.isEmpty()) {
            var label = new SpannableString(token + "\n" + letters);
            label.setSpan(new RelativeSizeSpan(.39f), token.length() + 1,
                    label.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            key.setText(label);
        }
    }

    int handInset() {
        return getPaddingLeft() - getPaddingRight();
    }

    void setHandInset(int inset) {
        int pad = landscape ? glass.dp(4) : 0;
        setPadding(pad + Math.max(0, inset), 0, pad + Math.max(0, -inset), glass.dp(3));
    }

    private LinearLayout row(float padding) {
        var row = new LinearLayout(getContext());
        row.setMotionEventSplittingEnabled(true);
        row.setGravity(Gravity.CENTER);
        int inset = glass.dp(padding) + (landscape ? ime.landscapeInset() : 0);
        row.setPadding(inset, 0, inset, 0);
        addView(row, new LayoutParams(-1, -2));
        return row;
    }

    private View microphone() {
        microphone = glass.icon(R.drawable.keyboard_mic, "Dictation", ime::toggleSpeech);
        if (ime.isDictating()) updateMicrophone();
        return microphone;
    }

    void updateMicrophone() {
        if (microphone == null) return;
        boolean listening = ime.isDictating();
        microphone.setImageResource(listening ? R.drawable.keyboard_stop : R.drawable.keyboard_mic);
        microphone.setContentDescription(listening ? "Stop dictation" : "Dictation");
    }

    private void landscapeControls(LinearLayout bottom) {
        removeView(bottom);
        var holder = new FrameLayout(getContext());
        holder.addView(bottom, new FrameLayout.LayoutParams(-1, -2));
        int size = Math.min(glass.dp(38), ime.landscapeInset());
        int gutter = (ime.landscapeInset() - size) / 2;
        var left = new FrameLayout.LayoutParams(size, glass.dp(36), Gravity.LEFT | Gravity.CENTER_VERTICAL);
        var right = new FrameLayout.LayoutParams(size, glass.dp(36), Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        left.leftMargin = gutter;
        right.rightMargin = gutter;
        var emoji = glass.icon(R.drawable.keyboard_emoji, "Emoji", ime::openEmoji);
        var mic = microphone();
        // Keep the accessory touch centres above Android's navigation controls.
        emoji.setTranslationY(-glass.dp(8));
        mic.setTranslationY(-glass.dp(8));
        holder.addView(emoji, left);
        holder.addView(mic, right);
        addView(holder, new LayoutParams(-1, -2));
    }

    private void ordinary(LinearLayout row, String token, int height, float weight) {
        ordinary(row, token, height, weight, ACCENTS.get(token));
    }

    private KeyButton ordinary(LinearLayout row, String token, int height, float weight, String alternates) {
        var key = glass.action(token, null, () -> ime.character(token));
        boolean letter = token.length() == 1 && token.charAt(0) >= 'a' && token.charAt(0) <= 'z';
        styleLegend(key, letter);
        key.setLetterSpacing(-0.025f);
        key.setTag(token);
        glass.styleKey(key, false, false);
        if (letter) {
            key.setLetterKey();
            letters.add(key);
        }
        if (numbersPreview) numberChoices.add(key);
        if (alternates != null) key.setOnLongClickListener(anchor -> showAlternates(anchor, alternates));
        if (characterPreviews && token.length() == 1) key.setOnTouchListener(this::trackCharacterPreview);
        else if (alternates != null) key.setOnTouchListener(this::slideAlternate);
        glass.rowItem(row, key, height, weight, rowMargin);
        return key;
    }

    private boolean trackCharacterPreview(View key, MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN -> {
                if (alternatePopup == null) {
                    removeCallbacks(closeCharacter);
                    removeCallbacks(showCharacter);
                    characterAnchor = (TextView) key;
                    // The pressed key is visible immediately. Show the separate callout for longer taps.
                    postDelayed(showCharacter, 30);
                }
            }
            case MotionEvent.ACTION_MOVE -> {
                if (key == characterAnchor && (event.getX() < -slop || event.getX() >= key.getWidth() + slop
                        || event.getY() < -slop || event.getY() >= key.getHeight() + slop)) {
                    hideCharacterPreview();
                }
            }
            case MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (key == characterAnchor) hideCharacterPreview();
            }
            default -> { }
        }
        return slideAlternate(key, event);
    }

    private void showCharacterPreview() {
        var key = characterAnchor;
        if (key == null || !key.isPressed() || !key.isAttachedToWindow()) return;
        if (characterPopup == null) {
            characterLabel = glass.text("", 33);
            glass.font(characterLabel, 465, landscape ? 26 : 34);
            characterLabel.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            characterLabel.setBackground(glass.characterPreviewFace());
            characterPopup = new PopupWindow(characterLabel, 0, 0, false);
            characterPopup.setTouchable(false);
            characterPopup.setAnimationStyle(0);
            characterPopup.setInputMethodMode(PopupWindow.INPUT_METHOD_NOT_NEEDED);
            characterPopup.setIsLaidOutInScreen(true);
            characterPopup.setIsClippedToScreen(true);
        }
        int height = Math.round(key.getHeight() * (landscape ? 1.97f : 1.57f));
        int width = Math.round(key.getHeight() * (landscape ? 2.4f : 1.39f));
        float size = key.getTextSize() * (landscape ? 1.8f : 1.6f);
        if (characterLabel.getTextSize() != size) {
            characterLabel.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, size);
        }
        characterLabel.setText(key.getText());
        key.getWindowVisibleDisplayFrame(bounds);
        key.getLocationOnScreen(optionOrigin);
        int left = optionOrigin[0] + (key.getWidth() - width) / 2;
        left = Math.max(bounds.left, Math.min(left, bounds.right - width));
        int top = Math.max(bounds.top, optionOrigin[1] - height - glass.dp(3));
        if (characterPopup.isShowing()) characterPopup.update(left, top, width, height);
        else {
            characterPopup.setWidth(width);
            characterPopup.setHeight(height);
            characterPopup.showAtLocation(this, Gravity.TOP | Gravity.LEFT, left, top);
        }
        characterLabel.setAlpha(1f);
    }

    private void hideCharacterPreview() {
        characterAnchor = null;
        removeCallbacks(showCharacter);
        if (characterPopup == null || !characterPopup.isShowing()) return;
        characterLabel.setAlpha(0f);
        // Keep the small window attached across fast taps.
        postDelayed(closeCharacter, 240);
    }

    private void closeCharacterPreview() {
        characterAnchor = null;
        removeCallbacks(showCharacter);
        removeCallbacks(closeCharacter);
        if (characterPopup != null) characterPopup.dismiss();
    }

    private boolean showAlternates(View anchor, String alternates) {
        var labels = java.util.Arrays.stream(alternates.split(" "))
                .map(value -> ime.uppercase() && !value.startsWith(".") ? value.toUpperCase(Locale.ROOT) : value)
                .collect(java.util.stream.Collectors.toList());
        int preferred = "e".equals(anchor.getTag()) ? 1 : 0;
        return showAlternates(anchor, labels, null, preferred, alternates.contains(" .") ? 48 : 40, ime::character);
    }

    void bindEmojiAlternates(KeyButton button, List<KeyboardData.Emoji> choices,
                             java.util.function.Consumer<String> choose) {
        button.setOnLongClickListener(anchor -> {
            var symbols = choices.stream().map(KeyboardData.Emoji::symbol).collect(java.util.stream.Collectors.toList());
            var descriptions = choices.stream().map(KeyboardData.Emoji::name).collect(java.util.stream.Collectors.toList());
            boolean opened = showAlternates(anchor, symbols, descriptions, Math.max(0, symbols.indexOf(button.getText().toString())), 43, choose);
            if (opened) anchor.getParent().requestDisallowInterceptTouchEvent(true);
            return opened;
        });
        button.setOnTouchListener(this::slideAlternate);
    }

    private boolean showAlternates(View anchor, List<String> labels, List<String> descriptions, int preferred,
                                   int cellWidthDp, java.util.function.Consumer<String> choose) {
        dismissPopups();
        var options = new LinearLayout(getContext());
        boolean emoji = descriptions != null;
        options.setAccessibilityPaneTitle(emoji ? "Emoji skin tones" : "Key alternatives");
        int padding = glass.dp(6);
        options.setPadding(padding, padding, padding, padding);
        anchor.getWindowVisibleDisplayFrame(bounds);
        int width = Math.min(glass.dp(cellWidthDp) * labels.size() + 2 * padding, bounds.width() - 2 * padding);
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
        for (int i = 0; i < labels.size(); i++) {
            String label = labels.get(i);
            var option = glass.action(label, emoji ? descriptions.get(i) : null, () -> {
                popup.dismiss();
                choose.accept(label);
            });
            int size = emoji ? 24 : label.length() > 1 ? 14 : landscape ? 19 : 23;
            option.setTextSize(size);
            if (emoji) {
                option.setTypeface(android.graphics.Typeface.DEFAULT);
                option.setFontVariationSettings(null);
            } else glass.font(option, 465, size);
            glass.selectionPill(option, 1, 4);
            option.setSelected(i == preferred);
            options.addView(option, new LinearLayout.LayoutParams(0, glass.dp(cellHeight), 1));
        }
        alternatePopup = popup;
        alternateAnchor = anchor.isPressed() ? anchor : null;
        movedFromAnchor = false;
        anchor.getLocationOnScreen(optionOrigin);
        int target = padding + Math.round((preferred + .5f) * (width - 2 * padding) / labels.size());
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
                    if (selected == null) dismissPopups();
                    else selected.performClick();
                } else {
                    alternateAnchor = null;
                    alternatePopup.setFocusable(true);
                    alternatePopup.update();
                }
            }
            case MotionEvent.ACTION_CANCEL -> dismissPopups();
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

    void dismissPopups() {
        closeCharacterPreview();
        if (alternatePopup != null) alternatePopup.dismiss();
    }

    @Override protected void onDetachedFromWindow() {
        dismissPopups();
        clearNumbersGesture();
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
            int size = landscape ? 13 : 18;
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
            highlightDragTarget(null);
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
                highlightDragTarget(null);
                if (target != null) ime.capitalCharacter((String) target.getTag());
            } else {
                highlightDragTarget(target);
            }
            return true;
        }
        return false;
    }

    private void highlightDragTarget(TextView key) {
        if (dragTarget == key) return;
        if (dragTarget != null) dragTarget.setPressed(false);
        dragTarget = key;
        if (key != null) key.setPressed(true);
    }

    private void setupSpacebar(KeyButton space) {
        space.setOnLongClickListener(view -> {
            ime.languageMenu(view);
            return true;
        });
        spaceKey = space;
        spaceGesture = new SpaceGesture(space);
        space.setOnTouchListener(spaceGesture);
    }

    private final class SpaceGesture implements OnTouchListener {
        private final KeyButton space;
        private float x, y;
        private boolean tracking, selecting;
        private final Runnable hold = this::showLanguageMenu;

        SpaceGesture(KeyButton space) {
            this.space = space;
        }

        private void showLanguageMenu() {
            if (!space.isAttachedToWindow() || !space.isPressed()) return;
            finish(false);
            space.performLongClick();
        }

        void finish(boolean tap) {
            boolean click = tap && space.isPressed() && !tracking;
            space.removeCallbacks(hold);
            space.setPressed(false);
            if (click) space.performClick();
        }

        void finishTap() {
            if (space.isPressed() && !tracking) finish(true);
        }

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
                case MotionEvent.ACTION_UP -> finish(true);
                case MotionEvent.ACTION_CANCEL -> finish(false);
                default -> { }
            }
            return true;
        }
    }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        int x = (int) event.getX(), y = (int) event.getY();
        if (action == MotionEvent.ACTION_DOWN && numbersKey != null) {
            numbersKey.getDrawingRect(numbersBounds);
            offsetDescendantRectToMyCoords(numbersKey, numbersBounds);
            if (numbersBounds.contains(x, y)) {
                numbersBounds.inset(-slop, -slop);
                numbersAnchor = numbersKey;
                numbersAnchor.setPressed(true);
                int delay = numbersAnchor.isLongClickable() ? ViewConfiguration.getLongPressTimeout() : 160;
                postDelayed(holdNumbers, delay);
                return true;
            }
        }
        if (numbersAnchor == null) {
            return dispatchLetters(event) || super.dispatchTouchEvent(event)
                    || (action == MotionEvent.ACTION_DOWN && trackingGlide);
        }

        switch (action) {
            case MotionEvent.ACTION_MOVE -> {
                if (!numbersBounds.contains(x, y)) {
                    numbersDragged = true;
                    previewNumbers();
                }
                if (numbersPreview) highlightDragTarget(keyAt(numberChoices, x, y));
            }
            case MotionEvent.ACTION_UP -> {
                var anchor = numbersAnchor;
                boolean tap = !numbersDragged && numbersBounds.contains(x, y);
                boolean restore = numbersPreview;
                var choice = numbersDragged ? keyAt(numberChoices, x, y) : null;
                clearNumbersGesture();
                if (tap) anchor.performClick();
                else {
                    if (choice != null) choice.performClick();
                    if (restore) ime.refreshGrid();
                }
            }
            case MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> {
                boolean restore = numbersPreview;
                clearNumbersGesture();
                if (restore) ime.refreshGrid();
            }
            default -> { }
        }
        return true;
    }

    private void previewNumbers() {
        if (numbersPreview) return;
        removeCallbacks(holdNumbers);
        numbersAnchor.setPressed(false);
        numbersPreview = true;
        ime.previewNumbers();
    }

    void clearNumbersGesture() {
        if (numbersAnchor == null) return;
        removeCallbacks(holdNumbers);
        numbersAnchor.setPressed(false);
        numbersAnchor = null;
        numbersPreview = false;
        numbersDragged = false;
        highlightDragTarget(null);
    }

    private boolean dispatchLetters(MotionEvent event) {
        int action = event.getActionMasked();
        int index = event.getActionIndex();
        if (action == MotionEvent.ACTION_DOWN) {
            downX = event.getX();
            downY = event.getY();
            pendingLetter = letterAt(downX, downY, glass.dp(3));
            letterPointer = event.getPointerId(0);
            gliding = false;
            trackingGlide = pendingLetter != null && alternateAnchor == null && ime.glideEnabled();
            if (trackingGlide) {
                glideWidth = pendingLetter.getWidth();
                glideDistanceSquared = 0;
                glideVisits = 0;
                lastGlideKey = 0;
                glidePath.clear();
                record(downX, downY, false);
            }
            return false;
        }
        if (action == MotionEvent.ACTION_POINTER_DOWN) {
            if (gliding) return true;
            trackingGlide = false;
            float x = event.getX(index), y = event.getY(index);
            var next = letterAt(x, y);
            boolean nextIsSpace = spaceKey != null && contains(spaceKey, (int) x, (int) y);
            if (alternateAnchor == null && (next != null || nextIsSpace) && pendingLetter != null) {
                // Commit rolled-over letter taps in press order, even if the second thumb lifts first.
                pendingLetter.finishTap();
                if (characterAnchor == pendingLetter) hideCharacterPreview();
            }
            if (next != null && spaceGesture != null) spaceGesture.finishTap();
            pendingLetter = next;
            letterPointer = event.getPointerId(index);
            return false;
        }
        if (action == MotionEvent.ACTION_CANCEL) {
            pendingLetter = null;
            trackingGlide = false;
            if (!gliding) return false;
            clearGlideTrail();
            return true;
        }
        boolean up = action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP;
        if (up && event.getPointerId(index) != letterPointer) return gliding;
        if (up) pendingLetter = null;
        if (!trackingGlide || alternateAnchor != null || (!up && action != MotionEvent.ACTION_MOVE)) return false;
        index = event.findPointerIndex(letterPointer);
        if (index < 0) return false;
        float x = event.getX(index), y = event.getY(index);
        for (int i = 0; i < event.getHistorySize(); i++) {
            record(event.getHistoricalX(index, i), event.getHistoricalY(index, i), false);
        }
        record(x, y, up);
        long elapsed = event.getEventTime() - event.getDownTime();
        if (!gliding && deliberateGlide(elapsed, up)) {
            var cancel = MotionEvent.obtainNoHistory(event);
            cancel.setAction(MotionEvent.ACTION_CANCEL);
            super.dispatchTouchEvent(cancel);
            cancel.recycle();
            trail.reset();
            trail.moveTo(downX, downY);
            gliding = true;
        }
        if (up) trackingGlide = false;
        if (!gliding) return false;
        if (up) {
            clearGlideTrail();
            commitGlide();
        } else {
            trail.lineTo(x, y);
            postInvalidateOnAnimation();
        }
        return true;
    }

    private boolean deliberateGlide(long elapsed, boolean released) {
        if (glideVisits < (released ? 2 : 3)) return false;
        boolean crossedMultipleKeys = glideVisits >= 3;
        float minTravel = glideWidth * .86f;
        long minTime = crossedMultipleKeys || glideDistanceSquared > glideWidth * glideWidth * 2f ? 24 : 48;
        return elapsed >= minTime && glideDistanceSquared >= minTravel * minTravel;
    }

    private void commitGlide() {
        for (var letter : letters) {
            int index = ((String) letter.getTag()).charAt(0) - 'a';
            var row = (View) letter.getParent();
            glideX[index] = row.getLeft() + letter.getLeft() + letter.getWidth() * .5f;
            glideY[index] = row.getTop() + letter.getTop() + letter.getHeight() * .5f;
        }
        float pitchX = glideX['w' - 'a'] - glideX['q' - 'a'];
        float pitchY = glideY[0] - glideY['q' - 'a'];
        if (pitchX <= 0 || pitchY <= 0) return;
        for (int i = 0; i < 26; i++) {
            glideX[i] /= pitchX;
            glideY[i] /= pitchY;
        }
        ime.glide(glidePath, glideX, glideY, pitchX, pitchY);
    }

    private void clearGlideTrail() {
        gliding = false;
        trail.reset();
        postInvalidateOnAnimation();
    }

    private KeyButton letterAt(float x, float y) {
        return letterAt(x, y, 0);
    }

    private KeyButton letterAt(float x, float y, int tolerance) {
        for (var letter : letters) {
            var row = (View) letter.getParent();
            float top = row.getTop() + letter.getTop();
            if (y < top - tolerance || y >= top + letter.getHeight() + tolerance) continue;
            float left = row.getLeft() + letter.getLeft();
            if (x >= left - tolerance && x < left + letter.getWidth() + tolerance) return letter;
        }
        return null;
    }

    private <T extends TextView> T keyAt(ArrayList<T> keys, int x, int y) {
        for (var key : keys) {
            if (contains(key, x, y)) return key;
        }
        return null;
    }

    private boolean contains(View key, int x, int y) {
        key.getDrawingRect(bounds);
        offsetDescendantRectToMyCoords(key, bounds);
        return bounds.contains(x, y);
    }

    private void record(float x, float y, boolean release) {
        float dx = x - downX, dy = y - downY;
        glideDistanceSquared = Math.max(glideDistanceSquared, dx * dx + dy * dy);
        var key = letterAt(x, y);
        if (key == null) key = letterAt(x, y, glass.dp(release ? 5 : 2));
        char token = key == null ? 0 : ((String) key.getTag()).charAt(0);
        glidePath.add(x, y);
        if (token != 0 && token != lastGlideKey) {
            glideVisits++;
            lastGlideKey = token;
        }
    }

    @Override protected void dispatchDraw(Canvas canvas) {
        super.dispatchDraw(canvas);
        if (gliding) canvas.drawPath(trail, stroke);
    }
}
