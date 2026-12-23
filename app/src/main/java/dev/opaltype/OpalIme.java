// SPDX-License-Identifier: Unlicense
package dev.opaltype;

import android.Manifest;
import android.animation.ValueAnimator;
import android.app.PendingIntent;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Rect;
import android.icu.text.BreakIterator;
import android.inputmethodservice.InputMethodService;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Choreographer;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewTreeObserver;
import android.view.WindowManager;
import android.view.WindowInsets;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputContentInfo;
import android.view.inputmethod.InputMethodSubtype;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.ScrollView;
import android.widget.TextView;

import dev.opaltype.engine.Bangla;
import dev.opaltype.engine.DeleteLogic;
import dev.opaltype.engine.GlidePath;
import dev.opaltype.engine.Lexicon;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class OpalIme extends InputMethodService {
    enum Language {
        EN("en-CA", "EN", "English"), FR("fr-CA", "FR", "Français"), BN("bn-BD", "বাং", "বাংলা");
        final String tag, label, title;
        Language(String tag, String label, String title) { this.tag=tag; this.label=label; this.title=title; }
    }

    private static final List<String> EN_START = List.of("I", "The", "Thanks");
    private static final List<String> FR_START = List.of("Je", "Le", "Merci");
    private static final java.util.Map<String, List<String>> EN_NEXT = java.util.Map.ofEntries(
            java.util.Map.entry("i", List.of("am", "have", "think")),
            java.util.Map.entry("i'm", List.of("going", "not", "sure")),
            java.util.Map.entry("i’m", List.of("going", "not", "sure")),
            java.util.Map.entry("i've", List.of("been", "got", "had")),
            java.util.Map.entry("i’ve", List.of("been", "got", "had")),
            java.util.Map.entry("you", List.of("can", "are", "have")),
            java.util.Map.entry("we", List.of("are", "can", "have")),
            java.util.Map.entry("they", List.of("are", "have", "were")),
            java.util.Map.entry("it", List.of("is", "was", "would")),
            java.util.Map.entry("it's", List.of("a", "not", "been")),
            java.util.Map.entry("it’s", List.of("a", "not", "been")),
            java.util.Map.entry("that", List.of("is", "was", "would")),
            java.util.Map.entry("that's", List.of("a", "good", "why")),
            java.util.Map.entry("that’s", List.of("a", "good", "why")),
            java.util.Map.entry("there", List.of("is", "are", "was")),
            java.util.Map.entry("here", List.of("is", "are", "you")),
            java.util.Map.entry("thank", List.of("you")),
            java.util.Map.entry("thanks", List.of("for", "so", "a")),
            java.util.Map.entry("good", List.of("morning", "night", "luck")),
            java.util.Map.entry("how", List.of("are", "do", "much")),
            java.util.Map.entry("what", List.of("is", "are", "do")),
            java.util.Map.entry("where", List.of("is", "are", "did")),
            java.util.Map.entry("when", List.of("you", "we", "is")),
            java.util.Map.entry("why", List.of("not", "did", "is")),
            java.util.Map.entry("see", List.of("you", "the", "if")),
            java.util.Map.entry("can", List.of("you", "I", "we")),
            java.util.Map.entry("could", List.of("you", "we", "be")),
            java.util.Map.entry("would", List.of("you", "be", "like")),
            java.util.Map.entry("should", List.of("be", "we", "I")),
            java.util.Map.entry("will", List.of("be", "you", "have")),
            java.util.Map.entry("let", List.of("me", "us", "you")),
            java.util.Map.entry("let's", List.of("go", "see", "do")),
            java.util.Map.entry("let’s", List.of("go", "see", "do")),
            java.util.Map.entry("did", List.of("you", "not", "we")),
            java.util.Map.entry("do", List.of("you", "not", "we")),
            java.util.Map.entry("don't", List.of("know", "think", "worry")),
            java.util.Map.entry("don’t", List.of("know", "think", "worry")),
            java.util.Map.entry("are", List.of("you", "we", "they")),
            java.util.Map.entry("is", List.of("it", "the", "that")),
            java.util.Map.entry("was", List.of("it", "the", "a")),
            java.util.Map.entry("have", List.of("a", "you", "to")),
            java.util.Map.entry("has", List.of("been", "to", "a")),
            java.util.Map.entry("going", List.of("to", "home", "on")),
            java.util.Map.entry("want", List.of("to", "a", "you")),
            java.util.Map.entry("need", List.of("to", "a", "some")),
            java.util.Map.entry("like", List.of("to", "a", "the")),
            java.util.Map.entry("love", List.of("you", "to", "it")),
            java.util.Map.entry("sorry", List.of("for", "to", "about")),
            java.util.Map.entry("please", List.of("let", "send", "check")),
            java.util.Map.entry("happy", List.of("birthday", "to", "with")),
            java.util.Map.entry("looking", List.of("forward", "for", "at")),
            java.util.Map.entry("sounds", List.of("good", "great", "like")),
            java.util.Map.entry("on", List.of("the", "my", "a")),
            java.util.Map.entry("in", List.of("the", "a", "my")),
            java.util.Map.entry("at", List.of("the", "home", "work")),
            java.util.Map.entry("for", List.of("the", "a", "you")),
            java.util.Map.entry("with", List.of("the", "you", "me")),
            java.util.Map.entry("to", List.of("the", "be", "see")),
            java.util.Map.entry("the", List.of("best", "same", "first")),
            java.util.Map.entry("this", List.of("is", "week", "morning")),
            java.util.Map.entry("no", List.of("problem", "worries", "way")));
    private static final java.util.Map<String, List<String>> FR_NEXT = java.util.Map.ofEntries(
            java.util.Map.entry("je", List.of("suis", "vais", "pense")),
            java.util.Map.entry("j'ai", List.of("fait", "besoin", "été")),
            java.util.Map.entry("j’ai", List.of("fait", "besoin", "été")),
            java.util.Map.entry("tu", List.of("es", "peux", "vas")),
            java.util.Map.entry("il", List.of("est", "y", "a")),
            java.util.Map.entry("elle", List.of("est", "a", "va")),
            java.util.Map.entry("nous", List.of("sommes", "avons", "allons")),
            java.util.Map.entry("vous", List.of("avez", "êtes", "pouvez")),
            java.util.Map.entry("ils", List.of("sont", "ont", "vont")),
            java.util.Map.entry("c'est", List.of("un", "une", "bien")),
            java.util.Map.entry("c’est", List.of("un", "une", "bien")),
            java.util.Map.entry("ce", List.of("n'est", "qui", "que")),
            java.util.Map.entry("ça", List.of("va", "fait", "marche")),
            java.util.Map.entry("on", List.of("va", "peut", "est")),
            java.util.Map.entry("est", List.of("un", "une", "ce")),
            java.util.Map.entry("merci", List.of("beaucoup", "pour", "bien")),
            java.util.Map.entry("bonjour", List.of("à", "tout", "comment")),
            java.util.Map.entry("bonne", List.of("journée", "soirée", "nuit")),
            java.util.Map.entry("bon", List.of("jour", "soir", "matin")),
            java.util.Map.entry("comment", List.of("ça", "vas-tu", "allez-vous")),
            java.util.Map.entry("pourquoi", List.of("pas", "est-ce", "tu")),
            java.util.Map.entry("quand", List.of("est-ce", "tu", "vous")),
            java.util.Map.entry("où", List.of("est", "sont", "vas-tu")),
            java.util.Map.entry("à", List.of("bientôt", "demain", "la")),
            java.util.Map.entry("pour", List.of("le", "la", "les")),
            java.util.Map.entry("avec", List.of("le", "la", "toi")),
            java.util.Map.entry("dans", List.of("le", "la", "les")),
            java.util.Map.entry("sur", List.of("le", "la", "les")),
            java.util.Map.entry("pas", List.of("de", "du", "encore")),
            java.util.Map.entry("plus", List.of("de", "tard", "ou")),
            java.util.Map.entry("très", List.of("bien", "bon", "belle")),
            java.util.Map.entry("bien", List.of("sûr", "fait", "entendu")),
            java.util.Map.entry("d'accord", List.of("avec", "pour", "merci")),
            java.util.Map.entry("d’accord", List.of("avec", "pour", "merci")),
            java.util.Map.entry("désolé", List.of("pour", "de", "je")),
            java.util.Map.entry("s'il", List.of("te", "vous", "plaît")),
            java.util.Map.entry("s’il", List.of("te", "vous", "plaît")));
    private String previousWord = "";
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService languageWorker = Executors.newSingleThreadExecutor();
    final ExecutorService toolsWorker = Executors.newSingleThreadExecutor();
    final ExecutorService mediaWorker = Executors.newFixedThreadPool(3);
    private final ArrayDeque<String> recentClips = new ArrayDeque<>();
    private final StringBuilder composing = new StringBuilder();
    private final BreakIterator clusters = BreakIterator.getCharacterInstance(Locale.ROOT);
    SharedPreferences prefs;
    KeyboardData data;
    MediaShelf media;
    Glass glass;
    private LearnedDictionary learned;
    private ClipboardManager clipboard;
    private LinearLayout root, header;
    private KeyGrid grid;
    private FrameLayout keyArea;
    private ImageButton restoreWidth;
    private ValueAnimator handMotion;
    private ToolsPanel panel;
    private Language language = Language.EN;
    private Lexicon english, french;
    private Bangla bangla = new Bangla();
    private EditorInfo editor;
    private SpeechRecognizer speech;
    private String speechDraft = "";
    private boolean companionNeedsPanel;
    private PendingIntent companionReply;
    private BroadcastReceiver companionReceiver;
    private int dictationRevision;
    private final Runnable expireCompanionReply = this::clearCompanionReply;
    private List<String> candidates = List.of();
    private boolean sensitive, noPersonalizedLearning, privateEditor, literalField, noAutoCapsField;
    private boolean locked, shifted, autoShifted, composingManualCap, cursorWordProperNoun, rail, wasSpace;
    private String spacedWord = "";
    private int spacedWordOrigin = -1, spacedWordEnd = -1;
    private boolean spacedWordWasGlided, spacedWordAcknowledged;
    private String cursorWord = "";
    private int cursorWordBefore, cursorWordAfter;
    private int symbols, side, selectionStart = -1, selectionEnd = -1;
    private boolean compositionAcknowledged;
    private int session;
    private volatile int queryRevision;
    private long shiftTime, spaceTime;
    private String correctedFrom = "", correctedTo = "", correctedRaw = "", correctedTarget = "";
    private String suppressedOnce = "";
    private TextView[] candidateViews;
    private Runnable pendingSuggestions;
    private final float[] tapX = new float[40], tapY = new float[40];
    private final float[] keyX = new float[26], keyY = new float[26];
    private int tapCount;
    private boolean hasTapCoords = true, hasKeyLayout, suppressFeedback;
    private WindowManager windowManager;
    private PopupWindow languagePopup;
    private record TypingKeys(int symbols, boolean shifted, boolean locked, long shiftTime) {}
    private TypingKeys typingKeys;
    private ValueAnimator panelMotion;
    private int motionRevision;
    private final java.util.function.Consumer<Boolean> blurListener = this::applyGlass;

    @Override public void onCreate() {
        super.onCreate();
        if (Build.VERSION.SDK_INT == Build.VERSION_CODES.TIRAMISU) {
            // Android 13 otherwise fits the decor above the inset that the keyboard already reserves.
            getWindow().getWindow().setDecorFitsSystemWindows(false);
        }
        prefs = getSharedPreferences("opaltype", MODE_PRIVATE);
        TextReplacements.ensureDefaults(prefs);
        learned = new LearnedDictionary(this);
        learned.registerListener(() -> main.post(this::updateCandidates));
        data = new KeyboardData(this);
        media = new MediaShelf(this);
        try { language = Language.valueOf(prefs.getString("language", "EN")); }
        catch (IllegalArgumentException ignored) { language = Language.EN; }
        clipboard = getSystemService(ClipboardManager.class);
        clipboard.addPrimaryClipChangedListener(clipboardListener);
        prefs.registerOnSharedPreferenceChangeListener(clipboardPreferenceListener);
        languageWorker.execute(() -> {
            try {
                Lexicon model = data.lexicon("en");
                main.post(() -> { english = model; updateCandidates(); });
            } catch (java.io.IOException exception) { android.util.Log.e("Opaltype", "English data unavailable", exception); }
            try {
                Lexicon model = data.lexicon("fr");
                main.post(() -> { french = model; updateCandidates(); });
            } catch (java.io.IOException exception) { android.util.Log.e("Opaltype", "French data unavailable", exception); }
            try {
                Bangla model = data.bangla();
                main.post(() -> {
                    bangla = model;
                    var connection = getCurrentInputConnection();
                    if (language == Language.BN && composing.length() > 0 && connection != null) {
                        showComposition(connection);
                    }
                    updateCandidates();
                });
            } catch (java.io.IOException exception) { android.util.Log.e("Opaltype", "Bangla data unavailable", exception); }
        });
    }

    @Override public View onCreateInputView() {
        clearPanelMotion();
        cancelHandMotion();
        glass = new Glass(this);
        root = new KeyboardRoot(this);
        root.setMotionEventSplittingEnabled(true);
        GlassMotion.preferSmoothMotion(root);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(glass.dp(6), glass.dp(4), glass.dp(6), glass.dp(2));
        header = new LinearLayout(this);
        root.addView(header, -1, -2);
        panel = new ToolsPanel(this);
        root.addView(panel, -1, -2);
        grid = new KeyGrid(this, glass);
        keyArea = new FrameLayout(this);
        keyArea.setMotionEventSplittingEnabled(true);
        GlassMotion.preferSmoothMotion(keyArea);
        keyArea.addView(grid, -1, -2);
        restoreWidth = glass.icon(R.drawable.keyboard_expand, "Restore full-width keyboard", () -> setTypingSide(0));
        restoreWidth.setImageTintList(android.content.res.ColorStateList.valueOf(glass.dim));
        restoreWidth.setScaleType(ImageView.ScaleType.CENTER);
        restoreWidth.setPadding(glass.dp(24), 0, 0, 0);
        restoreWidth.setVisibility(View.GONE);
        var restorePosition = new FrameLayout.LayoutParams(0, -1);
        keyArea.addView(restoreWidth, restorePosition);
        root.addView(keyArea, -1, -2);
        windowManager = getSystemService(WindowManager.class);
        GlassMotion.preferSmoothMotion(header);
        GlassMotion.preferSmoothMotion(panel);
        reserveNavigationBar(windowManager.getCurrentWindowMetrics().getWindowInsets());
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            reserveNavigationBar(insets);
            return insets;
        });
        windowManager.removeCrossWindowBlurEnabledListener(blurListener);
        windowManager.addCrossWindowBlurEnabledListener(getMainExecutor(), blurListener);
        applyGlass(windowManager.isCrossWindowBlurEnabled());
        drawHeader();
        refreshGrid();
        return root;
    }

    private void reserveNavigationBar(WindowInsets insets) {
        var nav = insets.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars());
        boolean landscape = getResources().getConfiguration().orientation ==
                android.content.res.Configuration.ORIENTATION_LANDSCAPE;
        int footer = landscape ? nav.bottom : Math.max(nav.bottom, glass.dp(26));
        root.setPadding(glass.dp(6) + nav.left, glass.dp(landscape ? 4 : 10),
                glass.dp(6) + nav.right, glass.dp(2) + footer);
    }

    private void applyGlass(boolean enabled) {
        if (root == null) return;
        var dialogue = getWindow();
        if (dialogue == null || dialogue.getWindow() == null) return;
        var window = dialogue.getWindow();
        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        window.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));
        window.setBackgroundBlurRadius(enabled ? glass.dp(24) : 0);
        window.setNavigationBarColor(glass.dark ? 0xff202020 : 0xffeaeaea);
        var bars = window.getInsetsController();
        int lightNav = android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
        if (bars != null) bars.setSystemBarsAppearance(glass.dark ? 0 : lightNav, lightNav);
        root.setBackground(glass.panel(enabled));
    }

    @Override public boolean onEvaluateFullscreenMode() { return false; }

    @Override public void onStartInput(EditorInfo info, boolean restarting) {
        super.onStartInput(info, restarting);
        session++;
        if (privateEditor && editor != null && prefs.getBoolean("clipboard", false)) ignoreCurrentClipboard();
        clearPanelMotion();
        editor = info;
        if (languagePopup != null) languagePopup.dismiss();
        int variation = info.inputType & InputType.TYPE_MASK_VARIATION;
        int type = info.inputType & InputType.TYPE_MASK_CLASS;
        sensitive = (type == InputType.TYPE_CLASS_TEXT && (variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                     variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                     variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD)) ||
                (type == InputType.TYPE_CLASS_NUMBER && variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        noPersonalizedLearning = (info.imeOptions & EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) != 0;
        privateEditor = sensitive || noPersonalizedLearning;
        if (privateEditor) dismissClipboardOffer();
        literalField = info.inputType == InputType.TYPE_NULL || type != InputType.TYPE_CLASS_TEXT ||
                (variation == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS ||
                 variation == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS ||
                 variation == InputType.TYPE_TEXT_VARIATION_URI);
        noAutoCapsField = literalField || (info.inputType & InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS) != 0
                || variation == InputType.TYPE_TEXT_VARIATION_FILTER;
        selectionStart = info.initialSelStart;
        selectionEnd = info.initialSelEnd;
        clearComposition();
        clearCursorWord();
        typingKeys = null;
        locked = false;
        updateAutoShift();
        wasSpace = false;
        symbols = 0;
        rail = false;
        correctedFrom = correctedTo = correctedRaw = correctedTarget = "";
        suppressedOnce = "";
        previousWord = "";
        clearSpacedWord();
        stopSpeech();
        if (panel != null) panel.reset();
        updateCandidates();
        drawHeader();
        refreshGrid();
    }

    @Override public void onStartInputView(EditorInfo info, boolean restarting) {
        super.onStartInputView(info, restarting);
        if (glass != null && glass.dark != Glass.dark(this)) setInputView(onCreateInputView());
        main.post(this::inspectWordAtCursor);
    }

    @Override public void onWindowShown() {
        super.onWindowShown();
        readClipboard();
        String pending = OpalToast.consumeForIme();
        if (pending != null && root != null) root.postDelayed(() -> toast(pending), 120);
    }

    @Override public void onFinishInputView(boolean finishingInput) {
        clearPanelMotion();
        if (handMotion != null) {
            cancelHandMotion();
            placeKeys(handInset());
        }
        if (grid != null) grid.dismissPopups();
        if (languagePopup != null) languagePopup.dismiss();
        OpalToast.dismissIme();
        stopSpeech();
        clearSpacedWord();
        restoreTypingKeys();
        if (panel != null && panel.isOpen()) {
            panel.reset();
            drawHeader();
            refreshGrid();
        }
        clearComposition();
        clearCursorWord();
        super.onFinishInputView(finishingInput);
    }

    @Override public void onFinishInput() {
        if (privateEditor && editor != null && prefs.getBoolean("clipboard", false)) ignoreCurrentClipboard();
        session++;
        clearComposition();
        clearCursorWord();
        stopSpeech();
        editor = null;
        super.onFinishInput();
    }

    @Override public void onDestroy() {
        clearPanelMotion();
        cancelHandMotion();
        if (languagePopup != null) languagePopup.dismiss();
        OpalToast.dismissIme();
        stopSpeech();
        clearCompanionReply();
        if (learned != null) learned.unregisterListener();
        prefs.unregisterOnSharedPreferenceChangeListener(clipboardPreferenceListener);
        clipboard.removePrimaryClipChangedListener(clipboardListener);
        if (windowManager != null) windowManager.removeCrossWindowBlurEnabledListener(blurListener);
        main.removeCallbacksAndMessages(null);
        Choreographer.getInstance().removeFrameCallback(candidateFrame);
        languageWorker.shutdownNow();
        toolsWorker.shutdownNow();
        mediaWorker.shutdownNow();
        super.onDestroy();
    }

    int standardContentHeightPx() {
        var config = getResources().getConfiguration();
        boolean landscape = config.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
        int headerH = glass.dp(31) + 2 * glass.dp(3);
        if (landscape) {
            int rowH = glass.dp(29) + 2 * glass.dp(3.5f);
            return headerH + 4 * rowH;
        }
        int portraitKeyH = Math.max(36, Math.min(47, Math.round(config.screenWidthDp * .109f)));
        float rowMargin = portraitKeyH * .12f;
        int rowH = glass.dp(portraitKeyH) + 2 * glass.dp(rowMargin);
        int accessoryH = glass.dp(36) + glass.dp(2);
        return headerH + 4 * rowH + accessoryH;
    }

    int landscapeInset() {
        return Math.round(getResources().getDisplayMetrics().widthPixels * .075f);
    }

    void drawHeader() {
        if (header == null) return;
        boolean landscape = getResources().getConfiguration().orientation ==
                android.content.res.Configuration.ORIENTATION_LANDSCAPE;
        int inset = landscape && !panel.isOpen() ? landscapeInset() : 0;
        header.setPadding(inset, 0, inset, 0);
        header.removeAllViews();
        candidateViews = null;
        int editorClass = editor == null ? InputType.TYPE_NULL : editor.inputType & InputType.TYPE_MASK_CLASS;
        boolean numberPad = !panel.isOpen()
                && (editorClass == InputType.TYPE_CLASS_NUMBER || editorClass == InputType.TYPE_CLASS_PHONE);
        boolean hidden = numberPad || panel.showingEmoji() || panel.searching();
        header.setVisibility(hidden ? View.GONE : View.VISIBLE);
        if (hidden) return;
        if (panel.isOpen()) {
            var back = inlineAction("‹  Keys", "Return to typing", 1f, () -> panel.open(ToolsPanel.Mode.NONE));
            stylePanelHeaderPill(back);
            var title = glass.text(panel.title(), 15.5f);
            glass.font(title, 620, 16);
            title.setLetterSpacing(-0.02f);
            glass.rowItem(header, title, 31, 2.3f);
            glass.rowItem(header, new View(this), 31, 1f);
            return;
        }
        if (sensitive) {
            glass.rowItem(header, new View(this), 31, 1f);
            return;
        }
        if (noPersonalizedLearning) {
            glass.rowItem(header, new View(this), 31, .52f);
        } else {
            var railBtn = inlineAction(rail ? "‹" : "◇", rail ? "Close tools" : "Open tools", .52f, () -> {
                rail = !rail;
                drawHeader();
                GlassMotion.appear(header, glass.dp(3));
            });
            glass.settingsControl(railBtn, false);
        }
        if (rail && !noPersonalizedLearning) {
            inlineAction("Emoji", null, 1, () -> panel.open(ToolsPanel.Mode.EMOJI));
            inlineAction("GIF", "GIFs and stickers", 1, () -> panel.open(ToolsPanel.Mode.MEDIA));
            inlineAction("Paste", "Clipboard", 1, () -> panel.open(ToolsPanel.Mode.CLIPBOARD));
            inlineAction("EN↔FR", "Bilingual dictionary", 1, () -> panel.open(ToolsPanel.Mode.DICTIONARY));
        } else {
            candidateViews = new TextView[3];
            for (int i=0; i<3; i++) {
                final int index = i;
                candidateViews[i] = inlineAction("", null, 1, () -> {
                    if (index == 0 && offerPaste()) {
                        String value = clipboardOffer;
                        clipboardOffer = null;
                        commitDirect(value);
                        renderCandidates();
                    } else {
                        String automatic = automaticReplacement(activeSuggestionWord());
                        String word = candidateAt(index, automatic);
                        if (!word.isEmpty()) selectCandidate(index, word, automatic);
                    }
                });
                var choice = candidateViews[i];
                glass.selectionPill(choice, 6, 1);
                int size = landscape ? 15 : 17;
                choice.setTextSize(size);
                glass.font(choice, 460, size);
                choice.setSingleLine(true);
                choice.setHorizontallyScrolling(false);
                choice.setAutoSizeTextTypeUniformWithConfiguration(12, size, 1,
                        android.util.TypedValue.COMPLEX_UNIT_SP);
                choice.setEllipsize(TextUtils.TruncateAt.END);
                if (i < 2) {
                    var sep = new View(this);
                    sep.setBackgroundColor(glass.dark ? 0x22ffffff : 0x18000000);
                    var sp = new LinearLayout.LayoutParams(Math.max(1, glass.dp(0.8f)), glass.dp(16));
                    sp.gravity = Gravity.CENTER_VERTICAL;
                    header.addView(sep, sp);
                }
            }
            renderCandidates();
        }
    }

    private TextView inlineAction(String label, String description, float weight, Runnable action) {
        var button = glass.action(label, description, action);
        glass.rowItem(header, button, 31, weight);
        return button;
    }

    private void stylePanelHeaderPill(TextView button) {
        glass.capsulePill(button, true);
        button.setTextSize(13.5f);
        glass.font(button, 550, 14);
        button.setPadding(glass.dp(12), 0, glass.dp(12), 0);
        if (button.getLayoutParams() instanceof LinearLayout.LayoutParams params) {
            params.height = glass.dp(31);
            button.setLayoutParams(params);
        }
    }

    void transitionPanel(Runnable change) {
        int previousHeight = visiblePanelHeight();
        boolean wasOpen = panel.isOpen();
        boolean wasSearching = panel.searching();
        clearPanelMotion();
        change.run();
        boolean searching = panel.searching();
        if (wasOpen) grid.dismissPopups();
        if (wasSearching != searching) {
            if (searching) {
                typingKeys = new TypingKeys(symbols, shifted, locked, shiftTime);
                shiftTime = 0;
            } else {
                restoreTypingKeys();
            }
        }
        if (speech != null) stopSpeech();
        drawHeader();
        boolean keyboardChanged = wasOpen != panel.isOpen() || wasSearching != searching;
        if (keyboardChanged) refreshGrid();
        animatePanel(previousHeight, keyboardChanged && keyArea.isShown(), true);
    }

    private void restoreTypingKeys() {
        if (typingKeys == null) return;
        symbols = typingKeys.symbols();
        shifted = typingKeys.shifted();
        locked = typingKeys.locked();
        shiftTime = typingKeys.shiftTime();
        typingKeys = null;
    }

    void transitionResults(Runnable change) {
        int previousHeight = visiblePanelHeight();
        change.run();
        animatePanel(previousHeight, false, false);
    }

    private int visiblePanelHeight() {
        var clip = root.getClipBounds();
        return root.getHeight() - (clip == null ? 0 : clip.top);
    }

    private void animatePanel(int previousHeight, boolean keysArriving, boolean navigation) {
        if (!navigation || !root.isShown() || !ValueAnimator.areAnimatorsEnabled()) return;
        int revision = motionRevision;
        var tree = root.getViewTreeObserver();
        tree.addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override public boolean onPreDraw() {
                if (tree.isAlive()) tree.removeOnPreDrawListener(this);
                if (revision != motionRevision) return true;
                panelMotion = ValueAnimator.ofFloat(1f, 0f);
                panelMotion.setDuration(165);
                panelMotion.setInterpolator(GlassMotion.EASE);
                panelMotion.addUpdateListener(animator -> {
                    float remaining = (float) animator.getAnimatedValue();
                    float offset = glass.dp(6) * remaining;
                    header.setTranslationY(offset * 0.5f);
                    if (panel.isShown()) {
                        panel.setTranslationY(offset);
                        panel.setAlpha(1f - 0.16f * remaining);
                    }
                    if (keysArriving) {
                        keyArea.setTranslationY(glass.dp(10) * remaining);
                        keyArea.setAlpha(1f - 0.25f * remaining);
                    }
                });
                panelMotion.start();
                return true;
            }
        });
    }

    private void clearPanelMotion() {
        motionRevision++;
        if (panelMotion != null) {
            panelMotion.cancel();
            panelMotion = null;
        }
        if (root == null) return;
        root.setClipBounds(null);
        header.animate().cancel();
        header.setTranslationY(0f);
        header.setAlpha(1f);
        panel.setTranslationY(0f);
        panel.setAlpha(1f);
        keyArea.setTranslationY(0f);
        keyArea.setAlpha(1f);
    }

    void refreshGrid() {
        if (grid == null) return;
        grid.clearNumbersGesture();
        boolean open = panel.isOpen();
        boolean search = panel.searching();
        if (open && !search) {
            panel.setLayoutParams(new LinearLayout.LayoutParams(-1, 0, 1f));
            keyArea.setVisibility(View.GONE);
        } else if (open) {
            panel.setLayoutParams(new LinearLayout.LayoutParams(-1, 0, 1f));
            keyArea.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
            keyArea.setVisibility(View.VISIBLE);
        } else {
            panel.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
            keyArea.setLayoutParams(new LinearLayout.LayoutParams(-1, 0, 1f));
            keyArea.setVisibility(View.VISIBLE);
        }
        if (keyArea.getVisibility() == View.VISIBLE) layoutGrid(symbols, search);
        else cancelHandMotion();
    }

    void previewNumbers() {
        layoutGrid(1, panel.searching());
    }

    private void layoutGrid(int layoutSymbols, boolean search) {
        int inputType = editor == null ? InputType.TYPE_NULL : editor.inputType;
        cancelHandMotion();
        grid.layoutKeys(layoutSymbols, inputType, search);
        placeKeys(handInset());
    }

    private boolean portraitTyping() {
        return getResources().getConfiguration().orientation !=
                android.content.res.Configuration.ORIENTATION_LANDSCAPE;
    }

    private int handInset() {
        return portraitTyping() ? side * glass.dp(getResources().getConfiguration().screenWidthDp * .20f) : 0;
    }

    private void setTypingSide(int value) {
        if (side == value) return;
        side = value;
        cancelHandMotion();
        int inset = handInset();
        if (!grid.isShown() || !ValueAnimator.areAnimatorsEnabled()) {
            placeKeys(inset);
            return;
        }
        grid.dismissPopups();
        handMotion = ValueAnimator.ofInt(grid.handInset(), inset);
        handMotion.setDuration(205);
        handMotion.setInterpolator(GlassMotion.EASE);
        handMotion.addUpdateListener(animator -> placeKeys((int) animator.getAnimatedValue()));
        handMotion.start();
    }

    private void placeKeys(int inset) {
        grid.setHandInset(inset);
        int width = Math.abs(inset);
        if (width < glass.dp(45)) {
            restoreWidth.setVisibility(View.GONE);
            return;
        }
        var position = (FrameLayout.LayoutParams) restoreWidth.getLayoutParams();
        position.width = width;
        position.gravity = inset > 0 ? Gravity.LEFT : Gravity.RIGHT;
        position.bottomMargin = glass.dp(46);
        restoreWidth.setLayoutParams(position);
        restoreWidth.setRotation(inset > 0 ? 180f : 0f);
        restoreWidth.setVisibility(View.VISIBLE);
    }

    private void cancelHandMotion() {
        if (handMotion == null) return;
        handMotion.cancel();
        handMotion = null;
    }

    String decimalSeparator() {
        var hints = editor == null ? null : editor.hintLocales;
        if (hints == null || hints.isEmpty()) return ".";
        return android.icu.text.DecimalFormatSymbols.getInstance(hints.get(0)).getDecimalSeparatorString();
    }

    boolean uppercase() { return shifted || locked; }
    boolean capsLocked() { return locked; }
    String languageLabel() { return language.label; }
    String spaceLabel() { return language.title; }
    boolean glideEnabled() {
        return editor != null && !sensitive && (!literalField || panel.searching()) &&
                prefs.getBoolean("glide", true) && (language == Language.BN || lexicon() != null);
    }

    void shift() {
        long now = SystemClock.uptimeMillis();
        autoShifted = false;
        if (locked) { locked = false; shifted = false; shiftTime = 0; }
        else if (shiftTime != 0 && now - shiftTime < 350) { locked = true; shifted = true; }
        else { shifted = !shifted; shiftTime = now; }
        grid.updateShift();
    }

    void numbers() {
        symbols = symbols == 0 ? 1 : 0;
        refreshGrid();
    }

    void otherSymbols() {
        symbols = symbols == 1 ? 2 : 1;
        refreshGrid();
    }

    void languageMenu(View anchor) {
        if (languagePopup != null) return;
        var options = new LinearLayout(this);
        options.setOrientation(LinearLayout.VERTICAL);
        int padding = glass.dp(8);
        options.setPadding(padding, padding, padding, padding);
        var scroll = new ScrollView(this);
        GlassMotion.preferSmoothMotion(scroll);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(options);
        int width = Math.min(glass.dp(260), root.getWidth() - glass.dp(24));
        var popup = new PopupWindow(scroll, width, -2, true);
        popup.setBackgroundDrawable(glass.popupFace());
        popup.setElevation(glass.dp(10));
        popup.setAnimationStyle(ValueAnimator.areAnimatorsEnabled() ? R.style.GlassPopupAnimation : 0);
        popup.setInputMethodMode(PopupWindow.INPUT_METHOD_NOT_NEEDED);
        popup.setOutsideTouchable(true);
        popup.setOnDismissListener(() -> languagePopup = null);

        var heading = glass.text("Keyboard language", 12);
        heading.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        heading.setPaddingRelative(glass.dp(12), 0, 0, 0);
        heading.setTextColor(glass.dim);
        glass.font(heading, 600, 14);
        heading.setAccessibilityHeading(true);
        options.addView(heading, -1, glass.dp(29));
        for (var lang : Language.values()) {
            var choice = menuAction(options, popup, lang.title, lang == language, () -> setLanguage(lang));
            if (lang == language) {
                choice.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, R.drawable.menu_check, 0);
                choice.setCompoundDrawableTintList(android.content.res.ColorStateList.valueOf(glass.ink));
            }
        }

        if (portraitTyping()) {
            var layouts = new LinearLayout(this);
            layouts.setPadding(0, glass.dp(4), 0, glass.dp(4));
            options.addView(layouts, -1, -2);
            for (int value = -1; value <= 1; value++) {
                final int position = value;
                var choice = glass.action(value < 0 ? "Left" : value > 0 ? "Right" : "Full",
                        value < 0 ? "Left hand" : value > 0 ? "Right hand" : "Full width", () -> {
                    popup.dismiss();
                    setTypingSide(position);
                });
                choice.setSelected(side == position);
                glass.settingsControl(choice, side == position);
                glass.rowItem(layouts, choice, 42, 1, 0);
            }
        }
        menuAction(options, popup, "Android keyboard picker", false, () ->
                getSystemService(android.view.inputmethod.InputMethodManager.class).showInputMethodPicker());
        menuAction(options, popup, "Opaltype settings", false, () -> launch(SetupActivity.class));
        options.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        var bounds = new android.graphics.Rect();
        anchor.getWindowVisibleDisplayFrame(bounds);
        int[] origin = new int[2];
        anchor.getLocationOnScreen(origin);
        int gap = glass.dp(6);
        int height = Math.min(options.getMeasuredHeight(), origin[1] - bounds.top - 2 * gap);
        if (height <= 0) return;
        popup.setHeight(height);
        int left = origin[0] + (anchor.getWidth() - width) / 2;
        left = Math.max(bounds.left + gap, Math.min(left, bounds.right - gap - width));
        languagePopup = popup;
        popup.showAsDropDown(anchor, left - origin[0], -anchor.getHeight() - height - gap);
    }

    private KeyButton menuAction(LinearLayout menu, PopupWindow popup, String label, boolean selected,
                                 Runnable action) {
        var button = glass.action(label, null, () -> {
            popup.dismiss();
            action.run();
        });
        button.setSelected(selected);
        glass.settingsControl(button, selected);
        button.setPaddingRelative(glass.dp(12), 0, glass.dp(12), 0);
        button.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        menu.addView(button, -1, glass.dp(46));
        return button;
    }

    private void setLanguage(Language value) {
        if (language != value) stopSpeech();
        flush(false);
        clearSpacedWord();
        clearCursorWord();
        suppressedOnce = "";
        language = value;
        prefs.edit().putString("language", value.name()).apply();
        inspectWordAtCursor();
        updateCandidates();
        if (grid != null) grid.updateLanguage();
    }

    @Override public void onCurrentInputMethodSubtypeChanged(InputMethodSubtype subtype) {
        if (subtype == null) return;
        var tag = subtype.getLanguageTag();
        if (tag.startsWith("fr")) setLanguage(Language.FR);
        else if (tag.startsWith("bn")) setLanguage(Language.BN);
        else if (tag.startsWith("en")) setLanguage(Language.EN);
    }

    String enterLabel() {
        if (editor == null) return "↵";
        if (!TextUtils.isEmpty(editor.actionLabel)) return editor.actionLabel.toString();
        if ((editor.imeOptions & EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0) return "↵";
        return switch (editor.imeOptions & EditorInfo.IME_MASK_ACTION) {
            case EditorInfo.IME_ACTION_SEARCH -> "Search";
            case EditorInfo.IME_ACTION_SEND -> "Send";
            case EditorInfo.IME_ACTION_NEXT -> "Next";
            case EditorInfo.IME_ACTION_DONE -> "Done";
            case EditorInfo.IME_ACTION_GO -> "Go";
            case EditorInfo.IME_ACTION_PREVIOUS -> "Back";
            default -> "↵";
        };
    }

    void enter() {
        if (panel.searching()) {
            panel.submit();
            return;
        }
        var ic = getCurrentInputConnection();
        if (ic == null || editor == null) return;
        clearSpacedWord();
        clearCursorWord();
        correctedFrom = correctedTo = correctedRaw = correctedTarget = "";
        suppressedOnce = "";
        flush(true);
        feedback();
        if (!(editor.actionId != 0 && ic.performEditorAction(editor.actionId)) &&
                !sendDefaultEditorAction(true)) {
            if (editor.inputType == InputType.TYPE_NULL) sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER);
            else ic.commitText("\n",1);
        }
        updateAutoShift();
        grid.updateShift();
    }

    void character(String token) {
        typeCharacter(uppercase() && !token.startsWith(".") ? token.toUpperCase(Locale.ROOT) : token,
                false, 0f, 0f, null, null);
    }

    void capitalCharacter(String token) {
        typeCharacter(token.toUpperCase(Locale.ROOT), false, 0f, 0f, null, null);
    }

    void typedLetter(String token, boolean forceCapital, float nx, float ny, float[] kx, float[] ky) {
        String text = (forceCapital || uppercase()) ? token.toUpperCase(Locale.ROOT) : token;
        typeCharacter(text, true, nx, ny, kx, ky);
    }

    private void typeCharacter(String text, boolean recordCoords, float nx, float ny, float[] kx, float[] ky) {
        feedback();
        if (panel.searching()) {
            panel.append(text);
            consumeShift();
            return;
        }
        var ic = getCurrentInputConnection();
        if (ic == null) return;
        boolean apostrophe = text.equals("'") || text.equals("’");
        boolean word = text.codePoints().allMatch(Character::isLetter) ||
                (apostrophe && (composing.length() > 0 || !cursorWord.isEmpty() || !smartPunctuation()));
        wasSpace = false;
        correctedFrom = correctedTo = correctedRaw = correctedTarget = "";
        if (!sensitive && !literalField && word && composing.length() < 40) {
            clearSpacedWord();
            if (composing.length() == 0 && !cursorWord.isEmpty()) {
                suppressedOnce = "";
                if (cursorWordAfter > 0) {
                    ic.commitText(text, 1);
                    inspectWordAtCursor();
                    consumeShift();
                    return;
                }
                if (cursorWordBefore > 0 && cursorWord.length() + text.length() <= 40 && reattachCursorWord(ic, text)) {
                    consumeShift();
                    return;
                }
                clearCursorWord();
            }
            if (composing.length() == 0) {
                suppressedOnce = "";
                composingManualCap = !text.isEmpty() && Character.isUpperCase(text.charAt(0))
                        && !autoShifted && !locked;
            }
            if (recordCoords && hasTapCoords && tapCount == composing.length() && tapCount < tapX.length) {
                tapX[tapCount] = nx;
                tapY[tapCount] = ny;
                tapCount++;
                if (kx != null && ky != null) {
                    System.arraycopy(kx, 0, keyX, 0, 26);
                    System.arraycopy(ky, 0, keyY, 0, 26);
                    hasKeyLayout = true;
                }
            } else {
                hasTapCoords = false;
            }
            composing.append(text);
            showComposition(ic);
            updateCandidates();
        } else {
            clearCursorWord();
            suppressedOnce = "";
            flush(!word);
            commitTypedText(ic, text);
        }
        consumeShift();
    }

    private boolean reattachCursorWord(InputConnection ic, String appended) {
        var before = ic.getSurroundingText(cursorWordBefore, 0, 0);
        if (before == null || before.getSelectionStart() != before.getSelectionEnd()) return false;
        int end = before.getSelectionStart();
        if (end < cursorWordBefore) return false;
        String current = before.getText().subSequence(end - cursorWordBefore, end)
                .toString().replace('’', '\'');
        if (!current.equals(cursorWord)) return false;
        boolean manualCap = cursorWordProperNoun;
        ic.beginBatchEdit();
        ic.deleteSurroundingText(cursorWordBefore, 0);
        composing.append(cursorWord).append(appended);
        composingManualCap = manualCap;
        hasTapCoords = false;
        tapCount = 0;
        showComposition(ic);
        ic.endBatchEdit();
        clearCursorWord();
        updateCandidates();
        return true;
    }

    private void consumeShift() {
        autoShifted = false;
        if (shifted && !locked) {
            shifted = false;
            shiftTime = 0;
            grid.updateShift();
        }
    }

    private void updateAutoShift() {
        boolean auto = !sensitive && !noAutoCapsField && wantsCapitals();
        shifted = auto;
        autoShifted = auto;
    }

    private boolean smartPunctuation() {
        return !privateEditor && !noAutoCapsField && prefs.getBoolean("smart_punctuation", true);
    }

    private String displayApostrophes(String text) {
        return text.indexOf('\'') >= 0 && smartPunctuation() && language != Language.BN
                ? text.replace('\'', '’') : text;
    }

    private void commitTypedText(InputConnection ic, String text) {
        if (text.length() == 1 && !sensitive && !literalField) {
            char symbol = text.charAt(0);
            boolean wantsSpaceRemoved = spacedWordEnd >= 0 && ".,!?;:…)]}”’»।".indexOf(symbol) >= 0;
            boolean wantsSmart = (symbol == '\'' || symbol == '"' || symbol == '-') && smartPunctuation();
            if (wantsSpaceRemoved || wantsSmart) {
                var context = ic.getSurroundingText(wantsSpaceRemoved ? spacedWord.length() : 1, 0, 0);
                if (context != null) {
                    var nearby = context.getText();
                    int start = context.getSelectionStart();
                    int before = start > 0 ? Character.codePointBefore(nearby, start) : -1;
                    int remove = 0;
                    if (wantsSpaceRemoved && start == context.getSelectionEnd()
                            && context.getOffset() >= 0 && context.getOffset() + start == spacedWordEnd
                            && TextUtils.equals(nearby.subSequence(0, start), spacedWord)) remove = 1;
                    if (wantsSmart && symbol == '-' && before == '-' && start == context.getSelectionEnd()) {
                        remove = 1;
                        text = "—";
                    } else if (wantsSmart && symbol != '-') {
                        boolean opening = before == -1 || Character.isWhitespace(before)
                                || Character.isSpaceChar(before) || "([{“‘«".indexOf(before) >= 0;
                        if (symbol == '\'') text = opening ? "‘" : "’";
                        else if (language == Language.FR) text = opening ? "«\u00a0" : "\u00a0»";
                        else text = opening ? "“" : "”";
                    }
                    if (remove > 0) {
                        ic.beginBatchEdit();
                        ic.deleteSurroundingText(remove, 0);
                        commitDirect(text);
                        ic.endBatchEdit();
                        return;
                    }
                }
            }
        }
        commitDirect(text);
    }

    private void clearSpacedWord() {
        spacedWord = "";
        spacedWordOrigin = -1;
        spacedWordEnd = -1;
        spacedWordWasGlided = false;
        spacedWordAcknowledged = false;
    }

    private void commitWordAndSpace(InputConnection ic, String word, boolean glided) {
        clearSpacedWord();
        int beforePos = (selectionStart >= 0 && selectionStart == selectionEnd) ? selectionStart : -1;
        String tail = displayApostrophes(word) + " ";
        if (!ic.commitText(tail, 1)) return;
        int expectedAfter = beforePos >= 0 ? beforePos + tail.length() : -1;
        var cursor = ic.getSurroundingText(0, 0, 0);
        int reported = (cursor != null && cursor.getOffset() >= 0
                && cursor.getSelectionStart() == cursor.getSelectionEnd())
                ? cursor.getOffset() + cursor.getSelectionStart() : -1;
        if (beforePos >= 0) {
            spacedWordOrigin = beforePos;
            spacedWordEnd = expectedAfter;
            spacedWordAcknowledged = reported == expectedAfter;
        } else if (reported >= 0) {
            spacedWordOrigin = -1;
            spacedWordEnd = reported;
            spacedWordAcknowledged = false;
        } else {
            spacedWordOrigin = -1;
            spacedWordEnd = -1;
            spacedWordAcknowledged = false;
        }
        spacedWord = tail;
        spacedWordWasGlided = glided;
        wasSpace = false;
    }

    private void commitDirect(String value) {
        clearSpacedWord();
        var ic = getCurrentInputConnection();
        if (ic == null) return;
        if (editor != null && editor.inputType == InputType.TYPE_NULL && value.length() == 1) {
            sendKeyChar(value.charAt(0));
        } else {
            ic.commitText(value, 1);
        }
    }

    void space() {
        feedback();
        if (panel.searching()) { panel.append(" "); return; }
        var ic = getCurrentInputConnection();
        if (ic == null) return;
        clearCursorWord();
        long now = SystemClock.uptimeMillis();
        var before = wasSpace && !sensitive && !noAutoCapsField && now - spaceTime < 440
                ? ic.getTextBeforeCursor(3,0) : null;
        if (before != null && before.length() >= 2 && before.charAt(before.length()-1) == ' '
                && Character.isLetterOrDigit(before.charAt(before.length()-2))) {
            ic.beginBatchEdit();
            ic.deleteSurroundingText(1, 0);
            ic.commitText(". ", 1);
            ic.endBatchEdit();
            wasSpace = false;
            correctedFrom = correctedTo = correctedRaw = correctedTarget = "";
        } else {
            flush(true);
            commitDirect(" ");
            wasSpace = true;
            spaceTime = now;
        }
        clearSpacedWord();
        updateAutoShift();
        grid.updateShift();
        updateCandidates();
    }

    void delete() {
        feedback();
        if (panel.searching()) { panel.erase(); return; }
        var ic = getCurrentInputConnection();
        if (ic == null) return;
        wasSpace = false;
        if (editor != null && editor.inputType == InputType.TYPE_NULL) {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL);
            return;
        }
        if (composing.length() > 0) {
            composing.setLength(composing.offsetByCodePoints(composing.length(), -1));
            tapCount = Math.min(tapCount, composing.length());
            showComposition(ic);
            if (composing.length() == 0) {
                ic.finishComposingText();
                compositionAcknowledged = false;
                tapCount = 0;
                hasTapCoords = true;
            }
            clearSpacedWord();
            updateCandidates();
            return;
        }
        if (selectionStart != selectionEnd) {
            clearSpacedWord();
            clearCursorWord();
            ic.commitText("", 1);
            inspectWordAtCursor();
            return;
        }
        if (sensitive) {
            ic.deleteSurroundingTextInCodePoints(1, 0);
            return;
        }
        int window = Math.max(96, spacedWord.length() + 4);
        var surrounding = ic.getSurroundingText(window, 0, 0);
        if (surrounding == null || surrounding.getSelectionStart() <= 0) {
            var before = surrounding == null ? ic.getTextBeforeCursor(96, 0) : null;
            if (before == null || before.length() == 0) {
                clearSpacedWord();
                ic.deleteSurroundingTextInCodePoints(1, 0);
                inspectWordAtCursor();
                return;
            }
            String prefix = before.toString();
            performSingleDelete(ic, prefix, -1);
            return;
        }
        int selPos = surrounding.getOffset() >= 0 && surrounding.getSelectionStart() == surrounding.getSelectionEnd()
                ? surrounding.getOffset() + surrounding.getSelectionStart() : -1;
        String prefix = surrounding.getText().subSequence(0, surrounding.getSelectionStart()).toString();
        performSingleDelete(ic, prefix, selPos);
    }

    private void performSingleDelete(InputConnection ic, String prefix, int selPos) {
        if (!correctedFrom.isEmpty() && prefix.endsWith(correctedTo + " ")) {
            ic.beginBatchEdit();
            ic.deleteSurroundingText(correctedTo.length() + 1, 0);
            ic.commitText(correctedFrom, 1);
            ic.endBatchEdit();
            if (!privateEditor && !correctedRaw.isEmpty()) {
                learned.recordIgnoredCorrection(language.name(), correctedRaw, correctedTarget);
            }
            suppressedOnce = correctedRaw.toLowerCase(Locale.ROOT);
            correctedFrom = correctedTo = correctedRaw = correctedTarget = "";
        } else if (spacedWordWasGlided && !spacedWord.isEmpty() && prefix.endsWith(spacedWord)
                && (spacedWordEnd < 0 || selPos < 0 || selPos == spacedWordEnd)) {
            ic.deleteSurroundingText(spacedWord.length(), 0);
        } else {
            clusters.setText(prefix);
            int end = clusters.last();
            int start = clusters.previous();
            ic.deleteSurroundingText(end - Math.max(0, start), 0);
        }
        clearSpacedWord();
        updateAutoShift();
        if (grid != null) grid.updateShift();
        inspectWordAtCursor();
    }

    void deleteRepeat(boolean byWord) {
        feedback();
        if (panel.searching()) { panel.erase(); return; }
        var ic = getCurrentInputConnection();
        if (ic == null) return;
        wasSpace = false;
        clearSpacedWord();
        clearCursorWord();
        correctedFrom = correctedTo = correctedRaw = correctedTarget = "";
        suppressedOnce = "";
        if (editor != null && editor.inputType == InputType.TYPE_NULL) {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL);
            return;
        }
        if (sensitive) {
            ic.deleteSurroundingTextInCodePoints(1, 0);
            return;
        }
        if (composing.length() > 0) {
            if (byWord) {
                ic.setComposingText("", 1);
                ic.finishComposingText();
                clearComposition();
            } else {
                composing.setLength(composing.offsetByCodePoints(composing.length(), -1));
                tapCount = Math.min(tapCount, composing.length());
                showComposition(ic);
                if (composing.length() == 0) {
                    ic.finishComposingText();
                    compositionAcknowledged = false;
                    tapCount = 0;
                    hasTapCoords = true;
                }
            }
            return;
        }
        if (selectionStart != selectionEnd) {
            ic.commitText("", 1);
            return;
        }
        var before = ic.getTextBeforeCursor(byWord ? 128 : 96, 0);
        if (before == null || before.length() == 0) {
            ic.deleteSurroundingTextInCodePoints(1, 0);
            return;
        }
        if (byWord) {
            int count = DeleteLogic.wordDeleteLength(before);
            ic.deleteSurroundingText(Math.max(1, count), 0);
        } else {
            clusters.setText(before.toString());
            int end = clusters.last();
            int start = clusters.previous();
            ic.deleteSurroundingText(end - Math.max(0, start), 0);
        }
    }

    void onDeleteHoldFinished() {
        updateAutoShift();
        if (grid != null) grid.updateShift();
        if (composing.length() > 0) updateCandidates();
        else inspectWordAtCursor();
    }

    void moveCursor(int delta, boolean selecting) {
        flush(false);
        clearSpacedWord();
        clearCursorWord();
        correctedFrom = correctedTo = correctedRaw = correctedTarget = "";
        int key = delta > 0 ? KeyEvent.KEYCODE_DPAD_RIGHT : KeyEvent.KEYCODE_DPAD_LEFT;
        for (int n = 0; n < Math.min(10, Math.abs(delta)); n++) cursorEvent(key, selecting);
    }

    void moveCursorLine(boolean forward, boolean selecting) {
        flush(false);
        clearSpacedWord();
        clearCursorWord();
        correctedFrom = correctedTo = correctedRaw = correctedTarget = "";
        cursorEvent(forward ? KeyEvent.KEYCODE_DPAD_DOWN : KeyEvent.KEYCODE_DPAD_UP, selecting);
    }

    private void cursorEvent(int code, boolean selecting) {
        var ic = getCurrentInputConnection();
        if (ic == null) return;
        long now = SystemClock.uptimeMillis();
        int state = selecting ? KeyEvent.META_SHIFT_ON : 0;
        ic.sendKeyEvent(new KeyEvent(now,now,KeyEvent.ACTION_DOWN,code,0,state));
        ic.sendKeyEvent(new KeyEvent(now,now,KeyEvent.ACTION_UP,code,0,state));
    }

    boolean glide(GlidePath path, float[] x, float[] y, float pitchX, float pitchY) {
        if (panel.isOpen() && !panel.searching()) return false;
        var ic = getCurrentInputConnection();
        if (ic == null) return false;
        var model = lexicon();
        String decoded = language == Language.BN ? bangla.glide(path, x, y, pitchX, pitchY)
                : model == null ? "" : model.glide(path, x, y, pitchX, pitchY);
        if (decoded.isEmpty()) return false;
        if (panel.searching()) {
            panel.appendDictation(decoded);
            consumeShift();
            return true;
        }
        boolean afterTypedWord = composing.length() != 0;
        flush(false);
        clearCursorWord();
        suppressedOnce = "";
        correctedFrom = correctedTo = correctedRaw = correctedTarget = "";
        boolean needsLeadingSpace = afterTypedWord;
        if (!needsLeadingSpace && selectionStart == selectionEnd) {
            var before = ic.getTextBeforeCursor(1, 0);
            if (before != null && before.length() > 0) {
                int cp = Character.codePointBefore(before, before.length());
                needsLeadingSpace = Character.isLetterOrDigit(cp) || ".,!?;:…)]}”’»".indexOf(cp) >= 0;
            }
        }
        if (needsLeadingSpace) {
            ic.commitText(" ", 1);
            if (selectionStart >= 0 && selectionStart == selectionEnd) {
                selectionStart++;
                selectionEnd++;
            }
        }
        String value = language != Language.BN && uppercase() ? matchCase("A", decoded) : decoded;
        commitWordAndSpace(ic, value, true);
        previousWord = value.toLowerCase(Locale.ROOT);
        shifted = false;
        autoShifted = false;
        grid.updateShift();
        updateCandidates();
        return true;
    }

    private void showComposition(InputConnection ic) {
        String text = composing.toString();
        String display = language == Language.BN ? bangla.candidates(text).get(0) : displayApostrophes(text);
        ic.setComposingText(display, 1);
    }

    @Override public void onUpdateSelection(int oldStart, int oldEnd, int newStart, int newEnd,
                                             int candStart, int candEnd) {
        super.onUpdateSelection(oldStart,oldEnd,newStart,newEnd,candStart,candEnd);
        selectionStart = newStart;
        selectionEnd = newEnd;
        if (!spacedWord.isEmpty()) {
            if (newStart != newEnd) {
                clearSpacedWord();
            } else if (spacedWordEnd >= 0) {
                if (newStart == spacedWordEnd) {
                    spacedWordAcknowledged = true;
                } else if (spacedWordOrigin < 0 && !spacedWordAcknowledged
                        && newStart == spacedWordEnd + spacedWord.length()) {
                    spacedWordEnd = newStart;
                    spacedWordAcknowledged = true;
                } else if (spacedWordAcknowledged
                        || (spacedWordOrigin >= 0 && newStart != spacedWordOrigin)
                        || (spacedWordOrigin < 0 && newStart != spacedWordEnd)) {
                    clearSpacedWord();
                }
            } else {
                spacedWordEnd = newStart;
                spacedWordAcknowledged = true;
            }
        }
        if (composing.length() > 0) {
            if (newStart == newEnd && candStart >= 0 && candEnd == newEnd) {
                compositionAcknowledged = true;
                return;
            }
            if (compositionAcknowledged) {
                var ic = getCurrentInputConnection();
                if (ic != null && candStart >= 0) ic.finishComposingText();
                clearComposition();
                suppressedOnce = "";
                inspectWordAtCursor();
            }
            return;
        }
        inspectWordAtCursor();
    }

    void flush(boolean allowCorrection) {
        if (composing.length() == 0) return;
        var ic = getCurrentInputConnection();
        String raw = composing.toString();
        String output = raw;
        if (language == Language.BN) {
            output = bangla.candidates(raw).get(0);
        } else if (allowCorrection) {
            String replacement = automaticReplacement(raw);
            var model = lexicon();
            if (replacement == null && model != null && allowsCorrection()
                    && !predictionInput.equals(raw)
                    && !raw.toLowerCase(Locale.ROOT).equals(suppressedOnce)
                    && (privateEditor || !learned.isLearned(language.name(), raw))) {
                boolean coords = hasTapCoords && hasKeyLayout && tapCount == raw.length();
                Set<String> personal = privateEditor ? null : learned.learnedWordsFor(language.name());
                boolean proper = activeProperNoun();
                boolean french = language == Language.FR;
                var suggestion = coords
                        ? model.suggest(raw, tapX, tapY, keyX, keyY, personal, proper, french)
                        : model.suggest(raw, null, null, null, null, personal, proper, french);
                if (suggestion.autoCorrection() != null) {
                    replacement = matchCase(raw, suggestion.autoCorrection());
                }
            }
            if (replacement != null) output = replacement;
            if (!raw.equals(output)) {
                correctedFrom = displayApostrophes(raw);
                correctedTo = displayApostrophes(output);
                correctedRaw = raw;
                correctedTarget = output;
            }
        }
        if (ic != null) ic.commitText(displayApostrophes(output), 1);
        previousWord = output.toLowerCase(Locale.ROOT);
        clearComposition();
        updateCandidates();
    }

    private void selectCandidate(int index, String word, String automatic) {
        var ic = getCurrentInputConnection();
        if (ic == null) return;
        String activeWord = activeSuggestionWord();
        if (index == 0 && automatic != null) {
            if (!privateEditor) learned.recordIgnoredCorrection(language.name(), word, automatic);
            suppressedOnce = word.toLowerCase(Locale.ROOT);
            if (composing.length() > 0) {
                commitWordAndSpace(ic, word, false);
                previousWord = word.toLowerCase(Locale.ROOT);
                clearComposition();
                shifted = false;
                autoShifted = false;
                grid.updateShift();
                updateCandidates();
            } else {
                predictionInput = activeWord;
                predictionCorrection = "";
                renderCandidates();
            }
            return;
        }
        if (!privateEditor && !activeWord.isEmpty() && !word.equalsIgnoreCase(activeWord)) {
            learned.recordAcceptedCorrection(language.name(), activeWord);
        }
        suppressedOnce = "";
        correctedFrom = correctedTo = correctedRaw = correctedTarget = "";
        if (composing.length() > 0) {
            commitWordAndSpace(ic, word, false);
            previousWord = word.toLowerCase(Locale.ROOT);
            clearComposition();
        } else if (!cursorWord.isEmpty()) {
            var surrounding = ic.getSurroundingText(cursorWordBefore, cursorWordAfter + 1, 0);
            boolean appendSpace = cursorWordAfter == 0;
            if (surrounding != null && surrounding.getSelectionStart() == surrounding.getSelectionEnd()
                    && surrounding.getSelectionStart() >= cursorWordBefore
                    && surrounding.getText().length() - surrounding.getSelectionEnd() >= cursorWordAfter) {
                int sel = surrounding.getSelectionStart();
                int afterIdx = sel + cursorWordAfter;
                if (appendSpace && afterIdx < surrounding.getText().length()) {
                    char nextChar = surrounding.getText().charAt(afterIdx);
                    if (Character.isWhitespace(nextChar) || ".,!?;:…)]}”’»।".indexOf(nextChar) >= 0) {
                        appendSpace = false;
                    }
                }
                ic.beginBatchEdit();
                ic.deleteSurroundingText(cursorWordBefore, cursorWordAfter);
                if (appendSpace) commitWordAndSpace(ic, word, false);
                else ic.commitText(displayApostrophes(word), 1);
                ic.endBatchEdit();
                previousWord = word.toLowerCase(Locale.ROOT);
            }
            clearCursorWord();
        } else {
            commitWordAndSpace(ic, word, false);
            previousWord = word.toLowerCase(Locale.ROOT);
        }
        shifted = false;
        autoShifted = false;
        grid.updateShift();
        updateCandidates();
    }

    void insertFromPanel(String text) { insertFromPanel(text, true); }

    void insertFromPanel(String text, boolean close) {
        if (privateEditor) return;
        flush(false);
        clearCursorWord();
        commitDirect(text);
        if (close) panel.open(ToolsPanel.Mode.NONE);
    }

    void insertTranslation(String text) {
        var ic = getCurrentInputConnection();
        if (ic == null || privateEditor) return;
        var before = ic.getTextBeforeCursor(1, 0);
        boolean needsSpace = before != null && before.length() > 0 &&
                Character.isLetterOrDigit(before.charAt(0)) && !text.isEmpty() &&
                Character.isLetterOrDigit(text.codePointAt(0)) && selectionStart == selectionEnd;
        insertFromPanel(needsSpace ? " " + text : text);
    }

    boolean accepts(String type) {
        if (editor == null || privateEditor || editor.contentMimeTypes == null) return false;
        for (String mime : editor.contentMimeTypes) if (ClipDescription.compareMimeTypes(type, mime)) return true;
        return false;
    }

    boolean insertMedia(MediaShelf.Attachment item) {
        var ic = getCurrentInputConnection();
        if (ic == null || !accepts(item.mime())) return false;
        flush(false);
        clearSpacedWord();
        clearCursorWord();
        var info = new InputContentInfo(item.uri(), new ClipDescription(item.title(),
                new String[] {item.mime()}), item.link());
        return ic.commitContent(info, InputConnection.INPUT_CONTENT_GRANT_READ_URI_PERMISSION, null);
    }

    private void clearComposition() {
        composing.setLength(0);
        compositionAcknowledged = false;
        composingManualCap = false;
        predictionInput = predictionCorrection = "";
        tapCount = 0;
        hasTapCoords = true;
        queryRevision++;
    }

    int composingLength() {
        return composing.length();
    }

    boolean fillNextLetters(float[] outWeights, float[] outEndWeight) {
        if (sensitive || literalField || panel.searching()) return false;
        String raw = composing.toString();
        if (language == Language.BN) {
            outEndWeight[0] = raw.isEmpty() ? 0f : bangla.nextLetters(raw, outWeights);
            return true;
        }
        var model = lexicon();
        if (model == null) return false;
        outEndWeight[0] = model.nextLetters(raw, outWeights);
        return true;
    }

    private void clearCursorWord() {
        cursorWord = "";
        cursorWordBefore = 0;
        cursorWordAfter = 0;
        cursorWordProperNoun = false;
    }

    private boolean activeProperNoun() {
        return composing.length() > 0 ? composingManualCap : cursorWordProperNoun;
    }

    private String activeSuggestionWord() {
        return composing.length() > 0 ? composing.toString() : cursorWord;
    }

    private static boolean isWordChar(int cp) {
        if (Character.isLetter(cp)) return true;
        int type = Character.getType(cp);
        return type == Character.NON_SPACING_MARK || type == Character.COMBINING_SPACING_MARK;
    }

    private static boolean isApostrophe(int cp) {
        return cp == '\'' || cp == '’';
    }

    private void inspectWordAtCursor() {
        if (sensitive || literalField || (panel != null && panel.searching()) || composing.length() > 0) return;
        var ic = getCurrentInputConnection();
        if (ic == null) {
            boolean changed = !cursorWord.isEmpty() || !previousWord.isEmpty();
            clearCursorWord();
            if (changed) updateCandidates(false);
            return;
        }
        var surrounding = ic.getSurroundingText(40, 40, 0);
        if (surrounding == null || surrounding.getSelectionStart() != surrounding.getSelectionEnd()) {
            boolean changed = !cursorWord.isEmpty();
            clearCursorWord();
            if (changed) updateCandidates(false);
            return;
        }
        CharSequence text = surrounding.getText();
        int sel = surrounding.getSelectionStart();
        if (sel < 0 || sel > text.length()) {
            boolean changed = !cursorWord.isEmpty();
            clearCursorWord();
            if (changed) updateCandidates(false);
            return;
        }
        int wStart = sel;
        while (wStart > 0) {
            int cp = Character.codePointBefore(text, wStart);
            if (isWordChar(cp)) {
                wStart -= Character.charCount(cp);
            } else if (isApostrophe(cp) && wStart > 1 && isWordChar(Character.codePointBefore(text, wStart - 1))) {
                wStart -= 1;
            } else {
                break;
            }
        }
        int wEnd = sel;
        while (wEnd < text.length()) {
            int cp = Character.codePointAt(text, wEnd);
            if (isWordChar(cp)) {
                wEnd += Character.charCount(cp);
            } else if (isApostrophe(cp) && wEnd + 1 < text.length() && isWordChar(Character.codePointAt(text, wEnd + 1))) {
                wEnd += 1;
            } else {
                break;
            }
        }
        String newWord = "";
        int newBefore = 0;
        int newAfter = 0;
        boolean newProperNoun = false;
        String newPrev;
        if (wEnd > wStart && wEnd - wStart <= 40) {
            newWord = text.subSequence(wStart, wEnd).toString().replace('’', '\'');
            newBefore = sel - wStart;
            newAfter = wEnd - sel;
            newPrev = previousWordBefore(text, wStart);
            boolean startsUpper = Character.isUpperCase(newWord.charAt(0))
                    && (newWord.length() == 1 || newWord.substring(1).codePoints().noneMatch(Character::isUpperCase));
            newProperNoun = startsUpper && isMidSentenceBefore(text, wStart);
        } else {
            newPrev = previousWordBefore(text, sel);
        }
        if (newWord.equals(cursorWord) && newBefore == cursorWordBefore && newAfter == cursorWordAfter
                && newProperNoun == cursorWordProperNoun && newPrev.equals(previousWord)) {
            return;
        }
        cursorWord = newWord;
        cursorWordBefore = newBefore;
        cursorWordAfter = newAfter;
        cursorWordProperNoun = newProperNoun;
        previousWord = newPrev;
        updateCandidates(true);
    }

    private static boolean isMidSentenceBefore(CharSequence text, int wStart) {
        int i = wStart;
        while (i > 0) {
            char c = text.charAt(i - 1);
            if (c == ' ' || c == '\t' || c == '\u00a0') i--;
            else break;
        }
        if (i == 0) return false;
        int prev = Character.codePointBefore(text, i);
        return prev != '\n' && prev != '\r' && ".!?…:".indexOf(prev) < 0;
    }

    private static String previousWordBefore(CharSequence text, int pos) {
        int end = pos;
        while (end > 0) {
            char c = text.charAt(end - 1);
            if (c == ' ' || c == '\t' || c == '\u00a0') end--;
            else break;
        }
        int start = end;
        while (start > 0) {
            int cp = Character.codePointBefore(text, start);
            if (isWordChar(cp)) {
                start -= Character.charCount(cp);
            } else if (isApostrophe(cp) && start > 1 && isWordChar(Character.codePointBefore(text, start - 1))) {
                start -= 1;
            } else {
                break;
            }
        }
        if (end <= start) return "";
        return text.subSequence(start, end).toString().replace('’', '\'').toLowerCase(Locale.ROOT);
    }

    private Lexicon lexicon() { return language == Language.EN ? english : language == Language.FR ? french : null; }
    private String predictionInput = "", predictionCorrection = "";

    private void updateCandidates() {
        updateCandidates(false);
    }

    private void updateCandidates(boolean immediate) {
        if (pendingSuggestions != null) main.removeCallbacks(pendingSuggestions);
        final int revision = ++queryRevision;
        String raw = activeSuggestionWord();
        Lexicon model = lexicon();
        if (sensitive || literalField) {
            candidates = List.of();
        } else if (raw.isEmpty()) {
            candidates = language == Language.BN ? List.of("আমি","তুমি","ভালো")
                    : language == Language.FR ? FR_NEXT.getOrDefault(previousWord, FR_START)
                    : EN_NEXT.getOrDefault(previousWord, EN_START);
        } else if (language == Language.BN) {
            candidates = bangla.candidates(raw);
        } else {
            var completions = model != null ? model.complete(raw) : List.<String>of();
            var learnedCompletions = privateEditor ? List.<String>of() : learned.complete(language.name(), raw, 2);
            String contractionChoice = Lexicon.contractionSuggestion(raw, language == Language.FR);
            candidates = mergeCandidates(raw, List.of(), completions, learnedCompletions, contractionChoice);
            if (model != null) {
                boolean useCoords = composing.length() > 0 && hasTapCoords && hasKeyLayout && tapCount == raw.length();
                final float[] txSnap = useCoords ? java.util.Arrays.copyOf(tapX, tapCount) : null;
                final float[] tySnap = txSnap != null ? java.util.Arrays.copyOf(tapY, tapCount) : null;
                final float[] kxSnap = txSnap != null ? java.util.Arrays.copyOf(keyX, 26) : null;
                final float[] kySnap = txSnap != null ? java.util.Arrays.copyOf(keyY, 26) : null;
                final Set<String> personal = privateEditor ? null : learned.learnedWordsFor(language.name());
                final boolean proper = activeProperNoun();
                final boolean french = language == Language.FR;
                pendingSuggestions = () -> languageWorker.execute(() -> {
                    if (revision != queryRevision) return;
                    var result = model.suggest(raw, txSnap, tySnap, kxSnap, kySnap, personal, proper, french);
                    main.post(() -> {
                        if (revision != queryRevision) return;
                        predictionInput = raw;
                        String auto = result.autoCorrection();
                        predictionCorrection = auto != null && !raw.toLowerCase(Locale.ROOT).equals(suppressedOnce)
                                ? matchCase(raw, auto) : "";
                        if (!result.words().isEmpty()) {
                            candidates = mergeCandidates(raw, result.words(), completions,
                                    learnedCompletions, contractionChoice);
                        }
                        renderCandidates();
                    });
                });
                main.postDelayed(pendingSuggestions, immediate ? 0 : 20);
            }
        }
        renderCandidates();
    }

    private static List<String> mergeCandidates(String raw, List<String> spelling, List<String> completions,
                                                List<String> learnedWords, String contractionChoice) {
        var top = new ArrayList<String>(3);
        top.add(raw);
        if (contractionChoice != null) {
            String output = matchCase(raw, contractionChoice);
            if (!top.contains(output)) top.add(output);
        }
        for (String word : learnedWords) {
            String output = matchCase(raw, word);
            if (!top.contains(output)) top.add(output);
            if (top.size() == 3) return top;
        }
        for (String word : spelling) {
            String output = matchCase(raw, word);
            if (!top.contains(output)) top.add(output);
            if (top.size() == 3) return top;
        }
        for (String word : completions) {
            String output = matchCase(raw, word);
            if (!top.contains(output)) top.add(output);
            if (top.size() == 3) return top;
        }
        return top;
    }

    private String automaticReplacement(String raw) {
        if (raw.isEmpty() || !allowsCorrection()) return null;
        String lower = raw.toLowerCase(Locale.ROOT);
        String replacement = privateEditor ? null : prefs.getString("replace:" + lower, null);
        if (lower.equals(suppressedOnce)) return null;
        if (!privateEditor && learned.isLearned(language.name(), raw)) return null;
        if (replacement == null) {
            String contraction = Lexicon.contraction(raw, language == Language.FR);
            if (contraction != null) replacement = matchCase(raw, contraction);
        }
        if (replacement == null) {
            replacement = Lexicon.properCase(raw, language == Language.FR);
        }
        if (replacement == null && predictionInput.equals(raw) && !predictionCorrection.isEmpty()) {
            replacement = predictionCorrection;
        }
        return raw.equals(replacement) ? null : replacement;
    }

    private boolean allowsCorrection() {
        return !sensitive && !literalField && language != Language.BN && prefs.getBoolean("autocorrect", true);
    }

    private String candidateAt(int index, String automatic) {
        String activeWord = activeSuggestionWord();
        if (automatic != null) {
            if (index == 0) return activeWord;
            if (index == 1) return automatic;
            for (String candidate : candidates) {
                if (!candidate.equals(activeWord) && !candidate.equals(automatic)) return candidate;
            }
            return "";
        }
        return index < candidates.size() ? candidates.get(index) : "";
    }

    private boolean candidateFrameScheduled;
    private final Choreographer.FrameCallback candidateFrame = frameTime -> {
        candidateFrameScheduled = false;
        drawCandidates();
    };

    private void renderCandidates() {
        if (candidateViews == null || candidateFrameScheduled) return;
        candidateFrameScheduled = true;
        Choreographer.getInstance().postFrameCallback(candidateFrame);
    }

    private void drawCandidates() {
        if (candidateViews == null) return;
        String automatic = automaticReplacement(activeSuggestionWord());
        for (int index = 0; index < candidateViews.length; index++) {
            var button = candidateViews[index];
            String value = displayApostrophes(candidateAt(index, automatic));
            boolean selected = index == 1 && automatic != null;
            if (button.isSelected() != selected) {
                button.setSelected(selected);
                button.setStateDescription(selected ? "Auto-correction" : null);
            }
            if (index == 0 && automatic != null) value = "“" + value + "”";
            if (index == 0 && offerPaste()) {
                String excerpt = clipboardOffer.replaceAll("\\s+", " ");
                int length = Math.min(excerpt.length(), 14);
                value = "Paste " + excerpt.substring(0, length) + (length < excerpt.length() ? "…" : "");
            }
            if (!TextUtils.equals(button.getText(), value)) button.setText(value);
            if (button.isEnabled() != !value.isEmpty()) button.setEnabled(!value.isEmpty());
        }
    }

    private static String matchCase(String original, String suggestion) {
        if (original.length() > 1 && original.equals(original.toUpperCase(Locale.ROOT))) {
            return suggestion.toUpperCase(Locale.ROOT);
        }
        if (suggestion.length() > 1 && suggestion.substring(1).codePoints().anyMatch(Character::isUpperCase)) {
            return suggestion;
        }
        if (!original.isEmpty() && !suggestion.isEmpty() && Character.isUpperCase(original.charAt(0))) {
            return Character.toUpperCase(suggestion.charAt(0)) + suggestion.substring(1);
        }
        return suggestion;
    }

    private boolean wantsCapitals() {
        if (!prefs.getBoolean("autocapitalize", true) || noAutoCapsField || sensitive) return false;
        var ic = getCurrentInputConnection();
        if (editor == null || ic == null || (editor.inputType & InputType.TYPE_MASK_CLASS) != InputType.TYPE_CLASS_TEXT) {
            return false;
        }
        return ic.getCursorCapsMode(editor.inputType) != 0;
    }

    void runWithoutFeedback(Runnable action) {
        boolean previous = suppressFeedback;
        suppressFeedback = true;
        try {
            action.run();
        } finally {
            suppressFeedback = previous;
        }
    }

    void feedback() {
        if (suppressFeedback || grid == null) return;
        if (prefs.getBoolean("haptics", true)) grid.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
        if (prefs.getBoolean("sound", false)) {
            getSystemService(android.media.AudioManager.class)
                    .playSoundEffect(android.media.AudioManager.FX_KEYPRESS_STANDARD, .35f);
        }
    }

    List<String> clips() {
        if (privateEditor || !prefs.getBoolean("clipboard", false)) return List.of();
        readClipboard();
        return new ArrayList<>(recentClips);
    }

    void clearClips() {
        recentClips.clear();
        ignoreCurrentClipboard();
        dismissClipboardOffer();
    }

    private final ClipboardManager.OnPrimaryClipChangedListener clipboardListener = () -> {
        if (readClipboard() && panel != null) panel.refreshClipboard();
    };
    private final SharedPreferences.OnSharedPreferenceChangeListener clipboardPreferenceListener = (store, key) -> {
        if ("clipboard".equals(key) && !store.getBoolean(key, false)) clearClips();
    };
    private String clipboardOffer;
    private long handledClipTimestamp, clipboardTime;
    private final Runnable expireClipboardOffer = this::dismissClipboardOffer;

    private void ignoreCurrentClipboard() {
        var description = clipboard.getPrimaryClipDescription();
        if (description != null) handledClipTimestamp = description.getTimestamp();
    }

    private void dismissClipboardOffer() {
        main.removeCallbacks(expireClipboardOffer);
        if (clipboardOffer == null) return;
        clipboardOffer = null;
        renderCandidates();
    }

    private boolean offerPaste() {
        return clipboardOffer != null && composing.length() == 0 && !privateEditor && !noAutoCapsField &&
                prefs.getBoolean("clipboard", false) && SystemClock.uptimeMillis() - clipboardTime < 60_000;
    }

    private static boolean plainPublicClip(ClipDescription description) {
        var extras = description.getExtras();
        return description.hasMimeType(ClipDescription.MIMETYPE_TEXT_PLAIN) &&
                (extras == null || !extras.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE));
    }

    private boolean readClipboard() {
        if (editor == null || !isInputViewShown() || !prefs.getBoolean("clipboard", false)) return false;
        var description = clipboard.getPrimaryClipDescription();
        if (description == null) {
            dismissClipboardOffer();
            return false;
        }
        long timestamp = description.getTimestamp();
        if (timestamp == handledClipTimestamp) return false;
        if (privateEditor || !plainPublicClip(description)) {
            handledClipTimestamp = timestamp;
            dismissClipboardOffer();
            return false;
        }
        var clip = clipboard.getPrimaryClip();
        if (clip == null || clip.getDescription().getTimestamp() != timestamp) return false;

        handledClipTimestamp = timestamp;
        var text = plainPublicClip(clip.getDescription()) && clip.getItemCount() > 0
                ? clip.getItemAt(0).getText() : null;
        if (TextUtils.isEmpty(text) || text.length() > 4096) {
            dismissClipboardOffer();
            return false;
        }
        String value = text.toString();
        recentClips.remove(value);
        recentClips.addFirst(value);
        while (recentClips.size() > 20) recentClips.removeLast();

        clipboardOffer = value;
        clipboardTime = SystemClock.uptimeMillis();
        main.removeCallbacks(expireClipboardOffer);
        main.postDelayed(expireClipboardOffer, 60_050);
        renderCandidates();
        return true;
    }

    void launch(Class<?> activity) {
        startActivity(new Intent(this, activity).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    void post(Runnable work) { main.post(work); }

    void openEmoji() {
        if (!privateEditor) panel.openEmoji();
    }

    void bindEmojiAlternates(KeyButton button, List<KeyboardData.Emoji> choices,
                             java.util.function.Consumer<String> choose) {
        grid.bindEmojiAlternates(button, choices, choose);
    }

    boolean privateInput() { return privateEditor; }
    boolean isDictating() { return speech != null; }
    String speechDraft() { return speechDraft; }

    void toggleSpeech() {
        if (speech != null) {
            speech.stopListening();
            return;
        }
        if (privateEditor || editor == null) return;
        dictationRevision++;
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            toast("Allow microphone access in Opaltype settings");
            launch(SetupActivity.class);
            return;
        }
        boolean system = SpeechRecognizer.isOnDeviceRecognitionAvailable(this);
        var companion = system ? null : OfflineDictation.companion(this);
        if (!system && companion == null) {
            toast("Set up offline dictation in Opaltype settings");
            return;
        }
        boolean search = panel.searching();
        if (!search) flush(false);
        final int generation = session;
        var request = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, language.tag)
                .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, search);
        if (!search && !noAutoCapsField) {
            request.putExtra(RecognizerIntent.EXTRA_ENABLE_FORMATTING, RecognizerIntent.FORMATTING_OPTIMIZE_LATENCY);
        }
        if (!system && companionNeedsPanel) {
            openCompanionPanel(request);
            return;
        }
        final SpeechRecognizer recognizer;
        try {
            recognizer = system ? SpeechRecognizer.createOnDeviceSpeechRecognizer(this)
                    : SpeechRecognizer.createSpeechRecognizer(this, companion);
        } catch (UnsupportedOperationException | SecurityException error) {
            toast("On-device dictation is unavailable on this device");
            return;
        }
        speech = recognizer;
        recognizer.setRecognitionListener(new RecognitionListener() {
            @Override public void onReadyForSpeech(Bundle params) {}
            @Override public void onBeginningOfSpeech() {}
            @Override public void onRmsChanged(float rmsdB) {}
            @Override public void onBufferReceived(byte[] buffer) {}
            @Override public void onEndOfSpeech() {}
            @Override public void onError(int error) {
                if (!current()) return;
                if (!system && error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                    stopSpeech();
                    companionNeedsPanel = true;
                    openCompanionPanel(request);
                    return;
                }
                if (error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE && system) {
                    recognizer.triggerModelDownload(request);
                    // Android 13 queues the request before it can safely destroy this recognizer.
                    main.post(() -> {
                        if (current()) stopSpeech();
                    });
                    toast("Requested the offline speech model for " + language.title + ". Tap the mic again when it’s ready.");
                    return;
                }
                toast(switch (error) {
                    case SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> "Install a speech model in Offline Voice Input";
                    case SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED -> "On-device dictation does not support " + language.title;
                    case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Check microphone access in Opaltype settings";
                    case SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech detected";
                    default -> "On-device dictation is unavailable right now";
                });
                stopSpeech();
            }

            @Override public void onResults(Bundle results) {
                if (!current()) return;
                String utterance = transcript(results);
                stopSpeech();
                if (utterance.isEmpty()) return;
                if (search) panel.appendDictation(utterance);
                else commitDictation(utterance);
            }

            @Override public void onPartialResults(Bundle results) {
                if (!search || !current()) return;
                String draft = transcript(results);
                if (draft.isEmpty() || speechDraft.equals(draft)) return;
                speechDraft = draft;
                panel.showQuery();
            }

            @Override public void onEvent(int eventType, Bundle params) {}

            private boolean current() {
                return speech == recognizer && generation == session && !privateEditor;
            }

            private String transcript(Bundle results) {
                var words = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                String value = words == null || words.isEmpty() ? null : words.get(0);
                return value == null ? "" : value.strip();
            }
        });
        recognizer.startListening(request);
        refreshSpeechUi();
    }

    private record DictationDestination(IBinder client, EditorInfo field, Language language, int revision,
                                        int start, int end, ToolsPanel.Search search) {}

    private void openCompanionPanel(Intent request) {
        var activity = OfflineDictation.panel(this, request);
        var binding = getCurrentInputBinding();
        if (activity == null || binding == null || binding.getConnectionToken() == null
                || privateEditor || editor == null) return;
        if (panel.searching()) activity.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_WEB_SEARCH);
        var target = new DictationDestination(binding.getConnectionToken(), editor, language, dictationRevision,
                selectionStart, selectionEnd, panel.saveSearch());
        clearCompanionReply();
        String action = getPackageName() + ".OFFLINE_DICTATION_RESULT";
        var receiver = new BroadcastReceiver() {
            @Override public void onReceive(Context context, Intent result) {
                var words = result.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
                clearCompanionReply();
                if (words == null || words.isEmpty() || words.get(0) == null) return;
                String text = words.get(0).strip();
                if (!text.isEmpty()) main.postDelayed(() -> finishCompanionDictation(target, text, 15), 200);
            }
        };
        registerReceiver(receiver, new IntentFilter(action), Context.RECEIVER_NOT_EXPORTED);
        companionReceiver = receiver;
        companionReply = PendingIntent.getBroadcast(this, 0, new Intent(action).setPackage(getPackageName()),
                PendingIntent.FLAG_MUTABLE | PendingIntent.FLAG_ONE_SHOT | PendingIntent.FLAG_CANCEL_CURRENT);
        activity.putExtra(RecognizerIntent.EXTRA_RESULTS_PENDINGINTENT, companionReply);
        main.postDelayed(expireCompanionReply, 120_000);
        try {
            startActivity(activity);
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            clearCompanionReply();
            toast("Open Offline Voice Input to set up dictation");
        }
    }

    private void finishCompanionDictation(DictationDestination target, String text, int retries) {
        if (target.revision() != dictationRevision) return;
        var binding = getCurrentInputBinding();
        if (editor == null || binding == null || getCurrentInputConnection() == null) {
            if (retries > 0) main.postDelayed(() -> finishCompanionDictation(target, text, retries - 1), 100);
            return;
        }
        var original = target.field();
        if (privateEditor || !target.client().equals(binding.getConnectionToken()) || target.language() != language
                || !TextUtils.equals(original.packageName, editor.packageName) || original.fieldId != editor.fieldId
                || !TextUtils.equals(original.fieldName, editor.fieldName) || original.inputType != editor.inputType
                || target.start() != selectionStart || target.end() != selectionEnd) return;
        if (target.search() != null) {
            if (!isInputViewShown()) requestShowSelf(android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
            panel.restoreSearch(target.search());
            panel.appendDictation(text);
        } else {
            commitDictation(text);
        }
    }

    private void clearCompanionReply() {
        main.removeCallbacks(expireCompanionReply);
        if (companionReply != null) companionReply.cancel();
        if (companionReceiver != null) unregisterReceiver(companionReceiver);
        companionReply = null;
        companionReceiver = null;
    }

    private void commitDictation(String utterance) {
        var ic = getCurrentInputConnection();
        if (ic == null) return;
        boolean hadWord = composing.length() > 0;
        flush(false);
        clearCursorWord();
        if (!noAutoCapsField && selectionStart == selectionEnd) {
            var surrounding = ic.getSurroundingText(2, 2, 0);
            CharSequence nearby = surrounding == null ? "" : surrounding.getText();
            int start = surrounding == null ? 0 : surrounding.getSelectionStart();
            int end = surrounding == null ? 0 : surrounding.getSelectionEnd();
            boolean spaceBefore = start == end && (hadWord ||
                    (start > 0 && joinsDictation(Character.codePointBefore(nearby, start))));
            boolean spaceAfter = start == end && end < nearby.length() &&
                    Character.isLetterOrDigit(Character.codePointAt(nearby, end)) &&
                    joinsDictation(utterance.codePointBefore(utterance.length()));
            if (spaceBefore && Character.isLetterOrDigit(utterance.codePointAt(0))) utterance = " " + utterance;
            if (spaceAfter) utterance += " ";
        }
        commitDirect(utterance);
        wasSpace = false;
        if (!locked) updateAutoShift();
        grid.updateShift();
    }

    private static boolean joinsDictation(int codePoint) {
        int category = Character.getType(codePoint);
        return Character.isLetterOrDigit(codePoint) || ".,;:!?…।".indexOf(codePoint) >= 0 ||
                category == Character.NON_SPACING_MARK || category == Character.COMBINING_SPACING_MARK;
    }

    private void stopSpeech() {
        if (speech == null) return;
        var recognizer = speech;
        speech = null;
        speechDraft = "";
        recognizer.destroy();
        refreshSpeechUi();
    }

    private void refreshSpeechUi() {
        if (panel != null && panel.searching()) panel.showQuery();
        if (grid != null) grid.updateMicrophone();
    }

    void toast(String message) {
        if (root != null && glass != null) OpalToast.showInIme(root, glass, message);
    }

    private final class KeyboardRoot extends LinearLayout {
        private boolean forwardingToGrid;

        KeyboardRoot(Context context) {
            super(context);
        }

        @Override protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int exactHeight = standardContentHeightPx() + getPaddingTop() + getPaddingBottom();
            super.onMeasure(widthMeasureSpec,
                    View.MeasureSpec.makeMeasureSpec(exactHeight, View.MeasureSpec.EXACTLY));
        }

        @Override public boolean dispatchTouchEvent(android.view.MotionEvent event) {
            int action = event.getActionMasked();
            if (action == android.view.MotionEvent.ACTION_DOWN) {
                forwardingToGrid = false;
                if (grid != null && keyArea != null && keyArea.getVisibility() == View.VISIBLE
                        && grid.getWidth() > 0 && grid.getHeight() > 0) {
                    float x = event.getX();
                    float y = event.getY();
                    int gLeft = keyArea.getLeft() + grid.getLeft();
                    int gTop = keyArea.getTop() + grid.getTop();
                    int gRight = gLeft + grid.getWidth();
                    int gBottom = gTop + grid.getHeight();
                    boolean inLeftGutter = x < gLeft;
                    boolean inRightGutter = x >= gRight;
                    if ((inLeftGutter || inRightGutter) && y >= gTop && y < gBottom) {
                        boolean blockedByRestore = restoreWidth != null
                                && restoreWidth.getVisibility() == View.VISIBLE
                                && ((side > 0 && inLeftGutter) || (side < 0 && inRightGutter));
                        if (!blockedByRestore) forwardingToGrid = true;
                    }
                }
            }
            if (forwardingToGrid) {
                if (grid == null || keyArea == null) {
                    forwardingToGrid = false;
                    return super.dispatchTouchEvent(event);
                }
                int gLeft = keyArea.getLeft() + grid.getLeft();
                int gTop = keyArea.getTop() + grid.getTop();
                var copy = android.view.MotionEvent.obtain(event);
                copy.offsetLocation(-gLeft, -gTop);
                boolean handled = grid.dispatchTouchEvent(copy);
                copy.recycle();
                if (action == android.view.MotionEvent.ACTION_UP
                        || action == android.view.MotionEvent.ACTION_CANCEL) {
                    forwardingToGrid = false;
                }
                return handled;
            }
            return super.dispatchTouchEvent(event);
        }
    }
}
