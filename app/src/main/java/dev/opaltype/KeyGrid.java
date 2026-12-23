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

import dev.opaltype.engine.DeleteLogic;
import dev.opaltype.engine.GlidePath;
import dev.opaltype.engine.TouchModel;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@android.annotation.SuppressLint({"ViewConstructor","ClickableViewAccessibility"})
final class KeyGrid extends LinearLayout {
    private static final int MAX_POINTERS = 5;

    private static final class Pointer {
        boolean active;
        int id = -1;
        KeyButton key;
        int keyIndex = -1;
        byte role;
        float downX, downY, lastX, lastY, anchorX, anchorY;
        long downTime;
        boolean committed, held, dragging, selecting, chordUsed, cancelled, movedOffAlternate;
        int repeatCount;
        Runnable timer;

        void reset() {
            active = false;
            id = -1;
            key = null;
            keyIndex = -1;
            role = 0;
            downX = downY = lastX = lastY = anchorX = anchorY = 0f;
            downTime = 0L;
            committed = held = dragging = selecting = chordUsed = cancelled = movedOffAlternate = false;
            repeatCount = 0;
            timer = null;
        }
    }

    private final OpalIme ime;
    private final Glass glass;
    private final ArrayList<KeyButton> keys = new ArrayList<>();
    private byte[] keyRoles = new byte[64];
    private final ArrayList<KeyButton> letters = new ArrayList<>();
    private final ArrayList<TextView> numberChoices = new ArrayList<>();
    private final TouchModel touchModel = new TouchModel();
    private boolean touchModelDirty = true;
    private final float[] nextWeights = new float[26];
    private final float[] nextEnd = new float[1];
    private final Pointer[] pointers = new Pointer[MAX_POINTERS];
    private boolean passthrough;

    private final Rect bounds = new Rect();
    private final int[] optionOrigin = new int[2];
    private final int[] gridOrigin = new int[2];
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
    private int glideWidth, letterPointer = -1, glideVisits;
    private char lastGlideKey;
    private boolean trackingGlide, gliding, candidateSearch;
    private boolean landscape;
    private TextView dragTarget;
    private ImageButton microphone, landscapeEmoji;
    private LinearLayout accessoryRow, numberFooter;
    private KeyButton spaceKey, shiftKey, numbersKey;
    private boolean numbersPreview;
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
        for (int i = 0; i < MAX_POINTERS; i++) pointers[i] = new Pointer();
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
        letterPointer = -1;
        passthrough = false;
        if (numbersPreview) {
            for (var p : pointers) {
                if (p.active && p.role == TouchModel.ROLE_NUMBERS) {
                    cancelTimer(p);
                    p.key = null;
                    p.keyIndex = -1;
                } else if (p.active) {
                    cancelTimer(p);
                    p.reset();
                }
            }
        } else {
            resetPointers();
        }
        keys.clear();
        letters.clear();
        numberChoices.clear();
        touchModel.clear();
        touchModelDirty = true;
        numbersKey = null;
        spaceKey = null;
        shiftKey = null;
        microphone = null;
        landscapeEmoji = null;
        accessoryRow = null;
        numberFooter = null;
        characterPreviews = false;
        removeAllViews();
        candidateSearch = search;
        var configuration = getResources().getConfiguration();
        landscape = configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
        int portraitHeight = Math.max(36, Math.min(47, Math.round(configuration.screenWidthDp * .109f)));
        int height = landscape ? (search ? 23 : 29) : portraitHeight;
        rowMargin = landscape ? (search ? 2.5f : 3.5f) : portraitHeight * .12f;
        setHandInset(0);
        int kind = inputType & InputType.TYPE_MASK_CLASS;
        if ((kind == InputType.TYPE_CLASS_NUMBER || kind == InputType.TYPE_CLASS_PHONE) && !search) {
            layoutNumberPad(inputType, configuration.screenWidthDp);
            return;
        }
        if (kind == InputType.TYPE_CLASS_DATETIME && !search) {
            int available = ime.standardContentHeightPx() - glass.dp(37);
            int dtMargin = glass.dp(3);
            int dtKeyH = Math.max(glass.dp(32), (available / 4) - 2 * dtMargin);
            int dtDp = Math.max(28, Math.round(dtKeyH / Math.max(1f, getResources().getDisplayMetrics().density)));
            rowMargin = 3f;
            String extra = "/0:-";
            for (String digits : List.of("123", "456", "789", extra)) {
                var row = row(0);
                digits.codePoints().forEach(cp -> ordinary(row, Character.toString(cp), dtDp, 1));
                if (digits.equals("789")) utility(row, "⌫", "Delete", dtDp, 1, TouchModel.ROLE_DELETE, ime::delete);
                if (digits.equals(extra)) enterKey(row, dtDp, 1, false);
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
            glass.styleKey(shift, false, false);
            glass.rowItem(third, shift, height, modifier, 2.5f, rowMargin);
            shiftKey = shift;
            registerKey(shift, TouchModel.ROLE_SHIFT);
            third.addView(new View(getContext()), glass.dp(landscape ? 12 : 9), 1);
            "zxcvbnm".chars().forEach(cp -> ordinary(third, Character.toString(cp), height, 1));
            third.addView(new View(getContext()), glass.dp(landscape ? 12 : 9), 1);
            utility(third, "⌫", "Delete", height, modifier, TouchModel.ROLE_DELETE, ime::delete);
        } else {
            var first = row(0);
            (symbols == 1 ? "1234567890" : "[]{}#%^*+=").chars()
                    .forEach(cp -> ordinary(first, Character.toString(cp), height, 1));
            var second = row(0);
            (symbols == 1 ? "-/:;()$&@\"" : "_\\|~<>€£¥•").chars()
                    .forEach(cp -> ordinary(second, Character.toString(cp), height, 1));
            var third = row(0);
            var more = utility(third, symbols == 1 ? "#+=" : "123", "More symbols", height, modifier,
                    TouchModel.ROLE_ACTION, ime::otherSymbols);
            int toggleSize = landscape ? 12 : 14;
            more.setTextSize(toggleSize);
            glass.font(more, 500, toggleSize);
            if (!landscape) third.addView(new View(getContext()), glass.dp(9), 1);
            for (var symbol : List.of(".", ",", "?", "!", "'")) ordinary(third, symbol, height, 1.45f);
            if (!landscape) third.addView(new View(getContext()), glass.dp(9), 1);
            utility(third, "⌫", "Delete", height, modifier, TouchModel.ROLE_DELETE, ime::delete);
        }
        var bottom = row(0);
        float flank = landscape ? 1.65f : 2.1f;
        int variation = kind == InputType.TYPE_CLASS_TEXT && !search && symbols == 0
                ? inputType & InputType.TYPE_MASK_VARIATION : 0;
        var numbers = utility(bottom, symbols == 0 ? "123" : "ABC", "Letters and symbols", height, flank,
                symbols == 0 ? TouchModel.ROLE_NUMBERS : TouchModel.ROLE_ACTION, ime::numbers);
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
            if (!ime.privateInput() && !search) landscapeControls(bottom);
        } else if (search) {
            bottom.setPadding(bottom.getPaddingLeft(), 0, bottom.getPaddingRight(), glass.dp(12));
        } else {
            var controls = row(5);
            int bottomClearance = glass.dp(2);
            controls.setPadding(controls.getPaddingLeft(), 0, controls.getPaddingRight(), bottomClearance);
            controls.setMinimumHeight(glass.dp(36) + bottomClearance);
            accessoryRow = controls;
            if (!ime.privateInput()) {
                glass.rowItem(controls, glass.icon(R.drawable.keyboard_emoji, "Emoji", ime::openEmoji), 36, 1, 0);
                glass.rowItem(controls, new View(getContext()), 36, 4.2f, 0);
                glass.rowItem(controls, microphone(), 36, 1, 0);
            }
        }
        updateShift();
    }

    private void registerKey(KeyButton key, byte role) {
        int index = keys.size();
        if (index == keyRoles.length) keyRoles = Arrays.copyOf(keyRoles, keyRoles.length * 2);
        keyRoles[index] = role;
        keys.add(key);
    }

    private void spacebar(LinearLayout row, int height, float weight) {
        var space = utility(row, "", "Space", height, weight, TouchModel.ROLE_SPACE, ime::space);
        space.setTag("spacebar");
        space.setGravity(Gravity.END | Gravity.BOTTOM);
        space.setPaddingRelative(glass.dp(9), 0, glass.dp(10), glass.dp(6));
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
        int totalH = ime.standardContentHeightPx();
        float density = Math.max(1f, getResources().getDisplayMetrics().density);
        String action = ime.enterLabel();
        boolean hasAction = !"↵".equals(action);
        int footerPx = (!landscape || hasAction) ? glass.dp(landscape ? 34 : 42) : 0;
        int topPadPx = landscape ? glass.dp(4) : glass.dp(10);
        int availRowsPx = Math.max(glass.dp(120), totalH - footerPx - topPadPx);
        rowMargin = landscape ? 2f : 3f;
        int marginPx = glass.dp(rowMargin);
        int height = Math.max(landscape ? 28 : 40,
                Math.round(((availRowsPx / 4f) - 2f * marginPx) / density));
        if (topPadPx > 0) addView(new View(getContext()), -1, topPadPx);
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
        glass.settingsControl(utility(bottom, "⌫", "Delete", height, 1, TouchModel.ROLE_DELETE, ime::delete), false);
        if (!landscape || hasAction) {
            var footer = row(0);
            footer.setMinimumHeight(footerPx);
            numberFooter = footer;
            if (hasAction) {
                footer.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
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
        touchModelDirty = true;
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
        landscapeEmoji = emoji;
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
        registerKey(key, letter ? TouchModel.ROLE_LETTER : TouchModel.ROLE_SYMBOL);
        if (numbersPreview) numberChoices.add(key);
        if (alternates != null) key.setOnLongClickListener(anchor -> showAlternates(anchor, alternates));
        glass.rowItem(row, key, height, weight, rowMargin);
        return key;
    }

    private boolean supportsPreview(KeyButton key, byte role) {
        return characterPreviews && (role == TouchModel.ROLE_LETTER
                || (role == TouchModel.ROLE_SYMBOL && key.getTag() instanceof String s && s.length() == 1));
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
        var labels = Arrays.stream(alternates.split(" "))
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
                if (movedFromAnchor) highlightAlternate(event.getRawX(), event.getRawY());
            }
            case MotionEvent.ACTION_UP -> {
                if (movedFromAnchor) {
                    var selected = highlightAlternate(event.getRawX(), event.getRawY());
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

    private View highlightAlternate(float screenX, float screenY) {
        var options = (LinearLayout) alternatePopup.getContentView();
        options.getLocationOnScreen(optionOrigin);
        float x = screenX - optionOrigin[0];
        float y = screenY - optionOrigin[1];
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
        resetPointers();
        super.onDetachedFromWindow();
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        touchModelDirty = true;
        ensureTouchModel();
    }

    private void styleLegend(TextView key, boolean lowercase) {
        int size = landscape ? 17 : lowercase ? 24 : 22;
        key.setTextSize(size);
        glass.font(key, 465, size);
    }

    private void enterKey(LinearLayout row, int height, float weight, boolean search) {
        String description = search ? "Submit search" : ime.enterLabel();
        if ("↵".equals(description)) description = "Return";
        utility(row, "↵", description, height, weight, TouchModel.ROLE_ACTION, ime::enter);
    }

    private KeyButton utility(LinearLayout row, String label, String description,
                              int height, float weight, byte role, Runnable action) {
        var key = glass.action(label, description, action);
        if (label.equals("↵")) {
            key.showGlyph(R.drawable.keyboard_return, glass.ink);
        } else if (label.equals("⌫")) {
            key.showGlyph(R.drawable.keyboard_delete, glass.ink);
        } else if (!label.isEmpty()) {
            int size = landscape ? 13 : 18;
            key.setTextSize(size);
            glass.font(key, 500, size);
        }
        registerKey(key, role);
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
        var shift = shiftKey != null ? shiftKey : findViewWithTag("shift");
        if (shift instanceof KeyButton key) {
            int icon = ime.capsLocked() ? R.drawable.keyboard_caps
                    : ime.uppercase() ? R.drawable.keyboard_shift_on : R.drawable.keyboard_shift;
            key.showGlyph(icon, glass.ink);
            key.setContentDescription(ime.capsLocked() ? "Caps Lock is on" : "Shift");
            key.setSelected(ime.uppercase());
        }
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
    }

    private void ensureTouchModel() {
        if (!touchModelDirty && touchModel.count() == keys.size()) return;
        if (keys.isEmpty()) return;
        if (keys.get(0).getWidth() == 0) return;

        touchModel.clear();
        float qCx = 0f, qCy = 0f, wCx = 0f, aCy = 0f;
        float qHeight = keys.get(0).getHeight();
        boolean hasQ = false, hasW = false, hasA = false;

        for (int i = 0; i < keys.size(); i++) {
            var key = keys.get(i);
            key.getDrawingRect(bounds);
            offsetDescendantRectToMyCoords(key, bounds);
            byte role = keyRoles[i];
            char letter = 0;
            if (role == TouchModel.ROLE_LETTER && key.getTag() instanceof String s && s.length() == 1) {
                letter = s.charAt(0);
                float cx = (bounds.left + bounds.right) * 0.5f;
                float cy = (bounds.top + bounds.bottom) * 0.5f;
                if (letter == 'q') { qCx = cx; qCy = cy; qHeight = bounds.height(); hasQ = true; }
                else if (letter == 'w') { wCx = cx; hasW = true; }
                else if (letter == 'a') { aCy = cy; hasA = true; }
            }
            touchModel.add(bounds.left, bounds.top, bounds.right, bounds.bottom, role, letter);
        }

        float pitchX = hasQ && hasW ? wCx - qCx : 0f;
        float pitchY = hasQ && hasA ? aCy - qCy : 0f;
        float keyHeight = hasQ ? qHeight : keys.get(0).getHeight();

        if (pitchX <= 0f || pitchY <= 0f) {
            float minDx = Float.POSITIVE_INFINITY;
            float minDy = Float.POSITIVE_INFINITY;
            for (int i = 0; i < touchModel.count(); i++) {
                float cx1 = (touchModel.left(i) + touchModel.right(i)) * 0.5f;
                float cy1 = (touchModel.top(i) + touchModel.bottom(i)) * 0.5f;
                for (int j = i + 1; j < touchModel.count(); j++) {
                    float cx2 = (touchModel.left(j) + touchModel.right(j)) * 0.5f;
                    float cy2 = (touchModel.top(j) + touchModel.bottom(j)) * 0.5f;
                    float dy = Math.abs(cy2 - cy1);
                    if (dy < keyHeight * 0.5f) {
                        float dx = Math.abs(cx2 - cx1);
                        if (dx > 0f && dx < minDx) minDx = dx;
                    } else if (dy < minDy) {
                        minDy = dy;
                    }
                }
            }
            if (pitchX <= 0f) {
                pitchX = Float.isFinite(minDx) ? minDx : keys.get(0).getWidth() + glass.dp(4);
            }
            if (pitchY <= 0f) {
                pitchY = Float.isFinite(minDy) ? minDy : keyHeight + glass.dp(rowMargin * 2);
            }
        }

        touchModel.finish(pitchX, pitchY, keyHeight, landscape);
        if (letters.size() == 26) {
            for (int i = 0; i < touchModel.count(); i++) {
                if (touchModel.role(i) != TouchModel.ROLE_LETTER) continue;
                char ch = touchModel.letter(i);
                if (ch >= 'a' && ch <= 'z') {
                    glideX[ch - 'a'] = touchModel.cx(i) / pitchX;
                    glideY[ch - 'a'] = touchModel.cy(i) / pitchY;
                }
            }
        }
        touchModelDirty = false;
    }

    private boolean inAccessoryArea(float x, float y) {
        if (accessoryRow != null && accessoryRow.getVisibility() == View.VISIBLE
                && y >= accessoryRow.getTop()) {
            return true;
        }
        if (numberFooter != null && numberFooter.getVisibility() == View.VISIBLE
                && y >= numberFooter.getTop()) {
            return true;
        }
        if (landscape) {
            if (hitsAccessory(landscapeEmoji, x, y) || hitsAccessory(microphone, x, y)) {
                return true;
            }
        }
        return false;
    }

    private boolean hitsAccessory(View view, float x, float y) {
        if (view == null || !view.isAttachedToWindow() || view.getVisibility() != View.VISIBLE) return false;
        view.getDrawingRect(bounds);
        offsetDescendantRectToMyCoords(view, bounds);
        bounds.offset(0, Math.round(view.getTranslationY()));
        bounds.inset(-glass.dp(4), -glass.dp(4));
        return bounds.contains((int) x, (int) y);
    }

    private Pointer findPointer(int pointerId) {
        for (var p : pointers) {
            if (p.active && p.id == pointerId) return p;
        }
        return null;
    }

    private Pointer allocatePointer(int pointerId) {
        for (var p : pointers) {
            if (!p.active) {
                p.reset();
                p.active = true;
                p.id = pointerId;
                return p;
            }
        }
        return null;
    }

    private int activePointerCount() {
        int count = 0;
        for (var p : pointers) {
            if (p.active && !p.committed) count++;
        }
        return count;
    }

    private boolean isShiftHeld() {
        for (var p : pointers) {
            if (p.active && !p.committed && !p.cancelled && p.role == TouchModel.ROLE_SHIFT) return true;
        }
        return false;
    }

    private void cancelTimer(Pointer p) {
        if (p.timer != null) {
            removeCallbacks(p.timer);
            p.timer = null;
        }
    }

    private void releasePointer(Pointer p) {
        cancelTimer(p);
        if (p.key != null) p.key.setPressed(false);
        p.reset();
    }

    private void resetPointers() {
        for (var p : pointers) {
            if (p.active) releasePointer(p);
        }
    }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        int actionIndex = event.getActionIndex();
        float ax = event.getX(actionIndex), ay = event.getY(actionIndex);

        if (action == MotionEvent.ACTION_DOWN) {
            passthrough = inAccessoryArea(ax, ay);
        }
        if (passthrough) {
            boolean handled = super.dispatchTouchEvent(event);
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                passthrough = false;
            }
            return handled;
        }

        ensureTouchModel();
        if (touchModel.count() == 0) {
            return super.dispatchTouchEvent(event);
        }

        switch (action) {
            case MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                if (gliding) return true;
                if (action == MotionEvent.ACTION_DOWN && alternatePopup != null && alternateAnchor == null) {
                    dismissPopups();
                }
                if (action == MotionEvent.ACTION_POINTER_DOWN) {
                    trackingGlide = false;
                    for (var other : pointers) {
                        if (other.active && other.role == TouchModel.ROLE_NUMBERS) {
                            boolean restore = numbersPreview;
                            clearNumbersGesture();
                            if (restore) ime.refreshGrid();
                            return true;
                        }
                    }
                }
                int pointerId = event.getPointerId(actionIndex);
                int rawIdx = touchModel.resolve(ax, ay, null, 0f, false, false);
                byte rawRole = rawIdx >= 0 ? touchModel.role(rawIdx) : TouchModel.ROLE_LETTER;

                // Two-finger spacebar trackpad selection.
                Pointer activeSpace = null;
                for (var other : pointers) {
                    if (other.active && !other.committed && other.role == TouchModel.ROLE_SPACE) {
                        activeSpace = other;
                        break;
                    }
                }
                if (activeSpace != null && (activeSpace.dragging || rawRole == TouchModel.ROLE_SPACE)) {
                    activeSpace.selecting = true;
                    activeSpace.dragging = true;
                    cancelTimer(activeSpace);
                    return true;
                }

                // Roll over uncommitted keys in press order before dynamic next-letter lookup.
                for (var other : pointers) {
                    if (!other.active || other.committed || other.cancelled || other.held) continue;
                    if (other.role == TouchModel.ROLE_SHIFT && rawRole == TouchModel.ROLE_LETTER) {
                        other.chordUsed = true;
                        cancelTimer(other);
                    } else if (other.role == TouchModel.ROLE_SPACE) {
                        if (!other.dragging) commitPointer(other, other.lastX, other.lastY);
                    } else if (other.role == TouchModel.ROLE_LETTER || other.role == TouchModel.ROLE_SYMBOL
                            || other.role == TouchModel.ROLE_ACTION || other.role == TouchModel.ROLE_DELETE) {
                        commitPointer(other, other.lastX, other.lastY);
                    }
                }

                boolean dynamic = ime.fillNextLetters(nextWeights, nextEnd);
                int keyIdx = touchModel.resolve(ax, ay, nextWeights, nextEnd[0], dynamic, ime.composingLength() > 0);
                if (keyIdx < 0) return true;

                var p = allocatePointer(pointerId);
                if (p == null) return true;
                p.keyIndex = keyIdx;
                p.key = keys.get(keyIdx);
                p.role = touchModel.role(keyIdx);
                p.downX = p.lastX = ax;
                p.downY = p.lastY = ay;
                p.anchorX = p.role == TouchModel.ROLE_SPACE ? ax : touchModel.cx(keyIdx);
                p.anchorY = p.role == TouchModel.ROLE_SPACE ? ay : touchModel.cy(keyIdx);
                p.downTime = event.getEventTime();

                p.key.setPressed(true);
                ime.feedback();

                if (alternatePopup == null && supportsPreview(p.key, p.role)) {
                    removeCallbacks(closeCharacter);
                    removeCallbacks(showCharacter);
                    characterAnchor = p.key;
                    if (p.role == TouchModel.ROLE_LETTER && ime.glideEnabled()) {
                        postDelayed(showCharacter, 16);
                    } else {
                        showCharacterPreview();
                    }
                }

                if (action == MotionEvent.ACTION_DOWN && activePointerCount() == 1
                        && p.role == TouchModel.ROLE_LETTER && alternateAnchor == null && ime.glideEnabled()) {
                    downX = ax;
                    downY = ay;
                    letterPointer = pointerId;
                    trackingGlide = true;
                    gliding = false;
                    glideWidth = p.key.getWidth();
                    glideDistanceSquared = 0f;
                    glideVisits = 0;
                    lastGlideKey = 0;
                    glidePath.clear();
                    record(ax, ay, false);
                } else {
                    trackingGlide = false;
                }

                scheduleHoldTimer(p);
                return true;
            }
            case MotionEvent.ACTION_MOVE -> {
                for (int i = 0; i < event.getPointerCount(); i++) {
                    int pointerId = event.getPointerId(i);
                    var p = findPointer(pointerId);
                    if (p == null || p.committed) continue;
                    float x = event.getX(i), y = event.getY(i);
                    p.lastX = x;
                    p.lastY = y;

                    if (p.key != null && p.key == alternateAnchor && alternatePopup != null) {
                        p.key.getDrawingRect(bounds);
                        offsetDescendantRectToMyCoords(p.key, bounds);
                        float lx = x - bounds.left, ly = y - bounds.top;
                        p.movedOffAlternate |= lx < 0 || lx >= p.key.getWidth()
                                || ly < 0 || ly >= p.key.getHeight();
                        if (p.movedOffAlternate) {
                            getLocationOnScreen(gridOrigin);
                            highlightAlternate(gridOrigin[0] + x, gridOrigin[1] + y);
                        }
                        continue;
                    }

                    if (p.role == TouchModel.ROLE_SPACE) {
                        if (!p.dragging) {
                            float dx = x - p.downX, dy = y - p.downY;
                            if (Math.abs(dx) < glass.dp(24) && Math.abs(dy) < glass.dp(24)) continue;
                            p.dragging = true;
                            cancelTimer(p);
                            p.anchorX = x;
                            p.anchorY = y;
                            continue;
                        }
                        if (candidateSearch) continue;
                        float dx = x - p.anchorX, dy = y - p.anchorY;
                        int horizontal = (int) (dx / glass.dp(9));
                        boolean vertical = Math.abs(dy) >= glass.dp(23);
                        if (horizontal != 0) {
                            ime.moveCursor(horizontal, p.selecting);
                            p.anchorX = x;
                        }
                        if (vertical) {
                            ime.moveCursorLine(dy > 0, p.selecting);
                            p.anchorY = y;
                        }
                        continue;
                    }

                    if (p.role == TouchModel.ROLE_SHIFT) {
                        if (p.chordUsed || p.key == null) continue;
                        if (!p.dragging) {
                            p.key.getDrawingRect(bounds);
                            offsetDescendantRectToMyCoords(p.key, bounds);
                            bounds.inset(-slop, -slop);
                            if (bounds.contains((int) x, (int) y)) continue;
                            p.dragging = true;
                            p.key.setPressed(false);
                            cancelTimer(p);
                        }
                        int targetIdx = touchModel.resolveLetter(x, y);
                        highlightDragTarget(targetIdx >= 0 ? keys.get(targetIdx) : null);
                        continue;
                    }

                    if (p.role == TouchModel.ROLE_NUMBERS) {
                        if (!numbersPreview && p.key != null) {
                            p.key.getDrawingRect(bounds);
                            offsetDescendantRectToMyCoords(p.key, bounds);
                            bounds.inset(-slop, -slop);
                            if (!bounds.contains((int) x, (int) y)) {
                                p.dragging = true;
                                previewNumbers();
                            }
                        }
                        if (numbersPreview) {
                            ensureTouchModel();
                            int idx = touchModel.resolve(x, y, null, 0f, false, false);
                            var target = idx >= 0 ? keys.get(idx) : null;
                            highlightDragTarget(target != null && numberChoices.contains(target) ? target : null);
                        }
                        continue;
                    }

                    if (trackingGlide && p.id == letterPointer && alternateAnchor == null) {
                        if (Math.hypot(x - p.downX, y - p.downY) > slop) cancelTimer(p);
                        for (int h = 0; h < event.getHistorySize(); h++) {
                            record(event.getHistoricalX(i, h), event.getHistoricalY(i, h), false);
                        }
                        record(x, y, false);
                        long elapsed = event.getEventTime() - p.downTime;
                        if (!gliding && deliberateGlide(elapsed, false)) {
                            gliding = true;
                            cancelTimer(p);
                            if (p.key != null) p.key.setPressed(false);
                            if (characterAnchor == p.key) hideCharacterPreview();
                            trail.reset();
                            trail.moveTo(downX, downY);
                        }
                        if (gliding) {
                            trail.lineTo(x, y);
                            postInvalidateOnAnimation();
                        } else if (characterAnchor == p.key
                                && Math.hypot(x - p.anchorX, y - p.anchorY) >= 0.75f * touchModel.pitchX()) {
                            hideCharacterPreview();
                        }
                        continue;
                    }

                    if (p.role == TouchModel.ROLE_DELETE || p.role == TouchModel.ROLE_ACTION) {
                        if (!p.cancelled && p.key != null) {
                            p.key.getDrawingRect(bounds);
                            offsetDescendantRectToMyCoords(p.key, bounds);
                            float margin = slop * 2.5f;
                            if (x < bounds.left - margin || x >= bounds.right + margin
                                    || y < bounds.top - margin || y >= bounds.bottom + margin) {
                                p.cancelled = true;
                                p.key.setPressed(false);
                                cancelTimer(p);
                                if (p.held && p.role == TouchModel.ROLE_DELETE) ime.onDeleteHoldFinished();
                            }
                        }
                        continue;
                    }

                    // Non-glide letter / symbol: slide-to-correct with 0.75*pitchX hysteresis.
                    if (p.key != null && p.key.isLongClickable()
                            && Math.hypot(x - p.downX, y - p.downY) > slop) {
                        cancelTimer(p);
                    }
                    if (y < -1.2f * touchModel.keyHeight()) {
                        p.cancelled = true;
                        if (p.key != null) p.key.setPressed(false);
                        if (characterAnchor == p.key) hideCharacterPreview();
                        cancelTimer(p);
                    } else if (!p.cancelled) {
                        float dist = (float) Math.hypot(x - p.anchorX, y - p.anchorY);
                        if (dist >= 0.75f * touchModel.pitchX()) {
                            int nextIdx = touchModel.resolve(x, y, null, 0f, false, false);
                            if (nextIdx >= 0 && nextIdx != p.keyIndex) {
                                byte nextRole = touchModel.role(nextIdx);
                                if (nextRole == TouchModel.ROLE_LETTER || nextRole == TouchModel.ROLE_SYMBOL) {
                                    if (p.key != null) p.key.setPressed(false);
                                    if (characterAnchor == p.key) hideCharacterPreview();
                                    cancelTimer(p);
                                    p.keyIndex = nextIdx;
                                    p.key = keys.get(nextIdx);
                                    p.role = nextRole;
                                    p.anchorX = touchModel.cx(nextIdx);
                                    p.anchorY = touchModel.cy(nextIdx);
                                    p.key.setPressed(true);
                                    if (alternatePopup == null && supportsPreview(p.key, p.role)) {
                                        characterAnchor = p.key;
                                        showCharacterPreview();
                                    }
                                }
                            }
                        }
                    }
                }
                return true;
            }
            case MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                int pointerId = event.getPointerId(actionIndex);
                var p = findPointer(pointerId);
                if (p == null) return true;
                float x = event.getX(actionIndex), y = event.getY(actionIndex);

                if (p.committed) {
                    releasePointer(p);
                    return true;
                }

                if (p.key != null && p.key == alternateAnchor && alternatePopup != null) {
                    if (p.movedOffAlternate) {
                        getLocationOnScreen(gridOrigin);
                        var selected = highlightAlternate(gridOrigin[0] + x, gridOrigin[1] + y);
                        if (selected == null) dismissPopups();
                        else selected.performClick();
                    } else {
                        alternateAnchor = null;
                        alternatePopup.setFocusable(true);
                        alternatePopup.update();
                    }
                    releasePointer(p);
                    return true;
                }

                if (p.role == TouchModel.ROLE_NUMBERS) {
                    var anchor = p.key;
                    boolean tap = !p.dragging && !p.held && !numbersPreview;
                    boolean restore = numbersPreview;
                    TextView choice = null;
                    if (!tap && numbersPreview) {
                        ensureTouchModel();
                        int idx = touchModel.resolve(x, y, null, 0f, false, false);
                        var target = idx >= 0 ? keys.get(idx) : dragTarget;
                        if (target != null && numberChoices.contains(target)) choice = target;
                    }
                    clearNumbersGesture();
                    releasePointer(p);
                    if (tap && anchor != null) {
                        ime.runWithoutFeedback(anchor::performClick);
                    } else {
                        if (choice != null) ime.runWithoutFeedback(choice::performClick);
                        if (restore) ime.refreshGrid();
                    }
                    return true;
                }

                if (trackingGlide && p.id == letterPointer && alternateAnchor == null) {
                    for (int h = 0; h < event.getHistorySize(); h++) {
                        record(event.getHistoricalX(actionIndex, h), event.getHistoricalY(actionIndex, h), false);
                    }
                    record(x, y, true);
                    long elapsed = event.getEventTime() - p.downTime;
                    boolean wasGliding = gliding;
                    boolean shouldGlide = wasGliding || deliberateGlide(elapsed, true);
                    trackingGlide = false;
                    if (wasGliding) clearGlideTrail();
                    if (shouldGlide) {
                        boolean ok = commitGlide();
                        if (!wasGliding && !ok && glideVisits <= 2 && y >= -1.2f * touchModel.keyHeight()) {
                            commitPointer(p, x, y);
                        }
                        releasePointer(p);
                        return true;
                    }
                }

                if (!p.held && !p.cancelled
                        && !(p.role == TouchModel.ROLE_LETTER && y < -1.2f * touchModel.keyHeight())) {
                    commitPointer(p, x, y);
                } else {
                    if (p.role == TouchModel.ROLE_SHIFT) highlightDragTarget(null);
                    if (p.held && p.role == TouchModel.ROLE_DELETE) ime.onDeleteHoldFinished();
                    if (characterAnchor == p.key) hideCharacterPreview();
                }
                releasePointer(p);
                return true;
            }
            case MotionEvent.ACTION_CANCEL -> {
                boolean heldDelete = false;
                for (var p : pointers) {
                    if (p.active && p.held && p.role == TouchModel.ROLE_DELETE) {
                        heldDelete = true;
                        break;
                    }
                }
                trackingGlide = false;
                letterPointer = -1;
                if (gliding) clearGlideTrail();
                if (numbersPreview) {
                    clearNumbersGesture();
                    ime.refreshGrid();
                }
                highlightDragTarget(null);
                dismissPopups();
                resetPointers();
                if (heldDelete) ime.onDeleteHoldFinished();
                return true;
            }
            default -> {
                return true;
            }
        }
    }

    private void scheduleHoldTimer(Pointer p) {
        if (p.role == TouchModel.ROLE_DELETE) {
            p.timer = new Runnable() {
                @Override public void run() {
                    if (!p.active || p.committed || p.cancelled || p.key == null || !p.key.isAttachedToWindow()) return;
                    p.held = true;
                    p.repeatCount++;
                    if (p.repeatCount == 1) ime.delete();
                    else ime.deleteRepeat(DeleteLogic.shouldDeleteWord(p.repeatCount));
                    postDelayed(this, DeleteLogic.nextDelayMs(p.repeatCount));
                }
            };
            postDelayed(p.timer, DeleteLogic.INITIAL_DELAY_MS);
        } else if (p.role == TouchModel.ROLE_SPACE) {
            p.timer = () -> {
                if (!p.active || p.committed || p.dragging || p.key == null || !p.key.isAttachedToWindow()) return;
                p.held = true;
                p.key.setPressed(false);
                p.key.performLongClick();
            };
            postDelayed(p.timer, ViewConfiguration.getLongPressTimeout());
        } else if (p.role == TouchModel.ROLE_NUMBERS) {
            int delay = p.key.isLongClickable() ? ViewConfiguration.getLongPressTimeout() : 160;
            p.timer = () -> {
                if (!p.active || p.committed || p.key == null || !p.key.isAttachedToWindow()) return;
                if (p.key.isLongClickable()) {
                    var anchor = p.key;
                    clearNumbersGesture();
                    anchor.performLongClick();
                } else {
                    previewNumbers();
                }
            };
            postDelayed(p.timer, delay);
        } else if ((p.role == TouchModel.ROLE_LETTER || p.role == TouchModel.ROLE_SYMBOL)
                && p.key.isLongClickable()) {
            p.timer = () -> {
                if (!p.active || p.committed || p.cancelled || gliding
                        || p.key == null || !p.key.isAttachedToWindow()) return;
                p.held = p.key.performLongClick();
            };
            postDelayed(p.timer, ViewConfiguration.getLongPressTimeout());
        }
    }

    private void commitPointer(Pointer p, float x, float y) {
        if (p.committed) return;
        p.committed = true;
        cancelTimer(p);
        if (p.key != null) p.key.setPressed(false);
        if (characterAnchor == p.key) hideCharacterPreview();

        switch (p.role) {
            case TouchModel.ROLE_LETTER -> {
                if (p.key == null) return;
                String token = (String) p.key.getTag();
                boolean forceCapital = isShiftHeld();
                boolean movedKey = p.keyIndex >= 0
                        && (Math.abs(p.anchorX - touchModel.cx(p.keyIndex)) > 0.5f
                        || Math.hypot(x - p.downX, y - p.downY) >= 0.75f * touchModel.pitchX());
                float tapPosX = movedKey ? x : p.downX;
                float tapPosY = movedKey ? y : p.downY;
                float nx = tapPosX / touchModel.pitchX();
                float ny = (tapPosY - touchModel.yBias()) / touchModel.pitchY();
                ime.runWithoutFeedback(() ->
                        ime.typedLetter(token, forceCapital, nx, ny, letters.size() == 26 ? glideX : null,
                                letters.size() == 26 ? glideY : null));
            }
            case TouchModel.ROLE_SHIFT -> {
                if (p.dragging) {
                    var target = dragTarget;
                    highlightDragTarget(null);
                    if (target != null && target.getTag() instanceof String tag) {
                        ime.runWithoutFeedback(() -> ime.capitalCharacter(tag));
                    }
                } else if (!p.chordUsed && !p.held && p.key != null) {
                    ime.runWithoutFeedback(p.key::performClick);
                }
            }
            case TouchModel.ROLE_SPACE -> {
                if (!p.dragging && !p.held && p.key != null) {
                    ime.runWithoutFeedback(p.key::performClick);
                }
            }
            case TouchModel.ROLE_SYMBOL, TouchModel.ROLE_ACTION, TouchModel.ROLE_DELETE -> {
                if (p.key != null) ime.runWithoutFeedback(p.key::performClick);
            }
            default -> { }
        }
    }

    private void previewNumbers() {
        if (numbersPreview) return;
        for (var p : pointers) {
            if (p.active && p.role == TouchModel.ROLE_NUMBERS) {
                cancelTimer(p);
                if (p.key != null) p.key.setPressed(false);
            }
        }
        numbersPreview = true;
        ime.previewNumbers();
    }

    void clearNumbersGesture() {
        numbersPreview = false;
        for (var p : pointers) {
            if (p.active && p.role == TouchModel.ROLE_NUMBERS) {
                cancelTimer(p);
                if (p.key != null) p.key.setPressed(false);
                p.reset();
            }
        }
        highlightDragTarget(null);
    }

    private boolean deliberateGlide(long elapsed, boolean released) {
        if (glideVisits < (released ? 2 : 3)) return false;
        boolean multi = glideVisits >= 3;
        float minTravel = glideWidth * (multi ? 0.90f : 1.12f);
        long minTime = multi || glideDistanceSquared > glideWidth * glideWidth * 2f ? 24 : 55;
        return elapsed >= minTime && glideDistanceSquared >= minTravel * minTravel;
    }

    private boolean commitGlide() {
        ensureTouchModel();
        float pitchX = touchModel.pitchX();
        float pitchY = touchModel.pitchY();
        if (letters.size() != 26 || pitchX <= 0f || pitchY <= 0f) return false;
        return ime.glide(glidePath, glideX, glideY, pitchX, pitchY);
    }

    private void clearGlideTrail() {
        gliding = false;
        trail.reset();
        postInvalidateOnAnimation();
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

    private void record(float x, float y, boolean release) {
        float dx = x - downX, dy = y - downY;
        glideDistanceSquared = Math.max(glideDistanceSquared, dx * dx + dy * dy);
        var key = letterAt(x, y, 0);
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
