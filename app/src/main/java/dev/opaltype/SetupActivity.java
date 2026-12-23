// SPDX-License-Identifier: Unlicense
package dev.opaltype;

import android.Manifest;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.provider.Settings;
import android.speech.SpeechRecognizer;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

public final class SetupActivity extends Activity {
    private static final String STATE_TAB = "tab";

    private Glass glass;
    private SharedPreferences prefs;
    private LearnedDictionary learned;
    private ScrollView scroll;
    private GlassDock dock;
    private LinearLayout[] pages;
    private int activeTab;
    private TextView status;
    private TextView speechSetup;
    private TextView learnedSummary;
    private TextView clearLearnedButton;
    private TextView replacementsSummary;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        glass = new Glass(this);
        prefs = getSharedPreferences("opaltype", MODE_PRIVATE);
        TextReplacements.ensureDefaults(prefs);
        learned = new LearnedDictionary(this);
        activeTab = state == null ? 0 : Math.max(0, Math.min(3, state.getInt(STATE_TAB, 0)));

        getWindow().getDecorView().setBackgroundColor(glass.dark ? 0xff131313 : 0xfff2f2f2);
        getWindow().setDecorFitsSystemWindows(false);
        getWindow().setStatusBarColor(0);
        getWindow().setNavigationBarColor(0);
        int systemInk = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;

        getSplashScreen().setOnExitAnimationListener(splashView -> {
            if (!ValueAnimator.areAnimatorsEnabled()) {
                splashView.remove();
                return;
            }
            splashView.animate()
                    .alpha(0f)
                    .scaleX(1.03f)
                    .scaleY(1.03f)
                    .setDuration(160)
                    .setInterpolator(GlassMotion.EASE)
                    .withEndAction(splashView::remove)
                    .start();
        });

        var root = new FrameLayout(this);
        root.setClipChildren(false);
        root.setClipToPadding(false);

        // Sibling backdrop layer lets the floating glass dock sample and refract scrolling cards.
        var contentLayer = new FrameLayout(this);
        contentLayer.setBackground(new SettingsGlass(contentLayer, glass, false));
        scroll = new ScrollView(this);
        GlassMotion.preferSmoothMotion(scroll);
        scroll.setId(R.id.settings_scroll);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        scroll.setVerticalScrollBarEnabled(false);

        var pageHost = new FrameLayout(this);
        scroll.addView(pageHost, new FrameLayout.LayoutParams(-1, -2));
        contentLayer.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
        root.addView(contentLayer, new FrameLayout.LayoutParams(-1, -1));

        pages = new LinearLayout[4];
        for (int i = 0; i < pages.length; i++) {
            var column = new LinearLayout(this);
            column.setOrientation(LinearLayout.VERTICAL);
            column.setFocusableInTouchMode(true);
            int gutter = glass.dp(22);
            column.setPadding(gutter, glass.dp(35), gutter, glass.dp(24));
            column.setVisibility(i == activeTab ? View.VISIBLE : View.GONE);
            pages[i] = column;
            pageHost.addView(column, new FrameLayout.LayoutParams(-1, -2));
        }

        buildKeyboardPage(pages[0]);
        buildTypingPage(pages[1]);
        buildWordsPage(pages[2]);
        buildMediaPage(pages[3]);

        // Solid-to-transparent top fade keeps status bar icons legible over scrolled content.
        var topScrim = new View(this);
        int scrimBase = glass.dark ? 0x00131313 : 0x00f2f2f2;
        int scrimSolid = glass.dark ? 0xff131313 : 0xfff2f2f2;
        var scrimDrawable = new GradientDrawable();
        scrimDrawable.setOrientation(GradientDrawable.Orientation.TOP_BOTTOM);
        scrimDrawable.setColors(new int[]{scrimSolid, scrimSolid, scrimBase}, new float[]{0f, 0.72f, 1f});
        topScrim.setBackground(scrimDrawable);
        topScrim.setClickable(false);
        topScrim.setFocusable(false);
        topScrim.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        var scrimParams = new FrameLayout.LayoutParams(-1, 0, Gravity.TOP);
        root.addView(topScrim, scrimParams);

        var dockItems = new GlassDock.Item[]{
                new GlassDock.Item(R.drawable.ic_tab_keyboard, "Keyboard"),
                new GlassDock.Item(R.drawable.ic_tab_typing, "Typing"),
                new GlassDock.Item(R.drawable.ic_tab_words, "Words"),
                new GlassDock.Item(R.drawable.ic_tab_media, "Media")
        };
        dock = new GlassDock(glass, contentLayer, dockItems, activeTab, this::switchTab);
        var dockParams = new FrameLayout.LayoutParams(-1, dock.dockHeightPx(),
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        dockParams.bottomMargin = glass.dp(12);
        root.addView(dock, dockParams);

        scroll.setOnScrollChangeListener((view, sx, sy, oldX, oldY) -> dock.invalidateBackdrop());
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            var controller = view.getWindowInsetsController();
            if (controller != null) controller.setSystemBarsAppearance(glass.dark ? 0 : systemInk, systemInk);
            var bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            var keyboard = insets.getInsets(WindowInsets.Type.ime());
            boolean imeOpen = keyboard.bottom > 0;
            int scrimH = bars.top + glass.dp(22);
            var sp = (FrameLayout.LayoutParams) topScrim.getLayoutParams();
            if (sp.height != scrimH) {
                sp.height = scrimH;
                topScrim.setLayoutParams(sp);
                float stop = bars.top > 0 ? bars.top / (float) scrimH : 0f;
                scrimDrawable.setColors(new int[]{scrimSolid, scrimSolid, scrimBase},
                        new float[]{0f, Math.max(0.01f, Math.min(0.95f, stop)), 1f});
            }
            int dockMargin = bars.bottom + glass.dp(10);
            var lp = (FrameLayout.LayoutParams) dock.getLayoutParams();
            if (lp.bottomMargin != dockMargin || lp.leftMargin != bars.left || lp.rightMargin != bars.right) {
                lp.bottomMargin = dockMargin;
                lp.leftMargin = bars.left;
                lp.rightMargin = bars.right;
                dock.setLayoutParams(lp);
            }
            dock.setVisibility(imeOpen ? View.GONE : View.VISIBLE);
            int bottomPad = imeOpen
                    ? keyboard.bottom + glass.dp(12)
                    : bars.bottom + dock.dockHeightPx() + glass.dp(28);
            scroll.setPadding(bars.left, bars.top, bars.right, bottomPad);
            dock.post(dock::invalidateBackdrop);
            return insets;
        });

        setContentView(root);
        pages[activeTab].requestFocus();
        GlassMotion.appear(pages[activeTab], glass.dp(9));
        dock.post(dock::invalidateBackdrop);
    }

    @Override protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(STATE_TAB, activeTab);
    }

    @Override public void onResume() {
        super.onResume();
        if (status == null) return;
        boolean active = "dev.opaltype/.OpalIme".equals(
                Settings.Secure.getString(getContentResolver(), Settings.Secure.DEFAULT_INPUT_METHOD));
        status.setText(active ? "Opaltype is your active keyboard"
                : "Enable Opaltype, then select it in the Android keyboard picker.");
        speechSetup.setVisibility(SpeechRecognizer.isOnDeviceRecognitionAvailable(this) ? View.GONE : View.VISIBLE);
        speechSetup.setText(OfflineDictation.companion(this) == null
                ? "Set up offline dictation" : "Open Offline Voice Input");
        refreshLearnedSummary();
        refreshReplacementsSummary();
        if (dock != null) dock.post(dock::invalidateBackdrop);
    }

    private void switchTab(int index) {
        if (index == activeTab) return;
        activeTab = index;
        for (int i = 0; i < pages.length; i++) {
            pages[i].setVisibility(i == index ? View.VISIBLE : View.GONE);
        }
        scroll.scrollTo(0, 0);
        pages[index].requestFocus();
        GlassMotion.appear(pages[index], glass.dp(6));
        dock.post(dock::invalidateBackdrop);
    }

    private void buildKeyboardPage(LinearLayout column) {
        brandHeader(column);
        var setup = section(column, "Keyboard");
        status = description("");
        setup.addView(status, -1, -2);
        status.setPadding(0, 0, 0, glass.dp(9));
        var activate = new LinearLayout(this);
        setup.addView(activate, -1, -2);
        var enable = glass.action("Enable", "Enable Opaltype in Android settings",
                () -> startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)));
        glass.settingsControl(enable, true);
        glass.rowItem(activate, enable, 48, 1);
        var choose = glass.action("Choose keyboard", null,
                () -> getSystemService(InputMethodManager.class).showInputMethodPicker());
        glass.settingsControl(choose, true);
        choose.setPaddingRelative(glass.dp(12), 0, glass.dp(12), 0);
        choose.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, R.drawable.setup_chevron, 0);
        choose.setCompoundDrawableTintList(ColorStateList.valueOf(glass.dim));
        choose.setCompoundDrawablePadding(glass.dp(4));
        glass.rowItem(activate, choose, 48, 1.5f);
        int sampleType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE;
        var sample = field(setup, "Try typing here", sampleType);
        sample.setId(R.id.typing_sample);
        sample.setMinLines(2);
        sample.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_ENTER_ACTION);

        var appearance = section(column, "Appearance");
        var themes = new LinearLayout(this);
        themes.setOrientation(LinearLayout.HORIZONTAL);
        themes.setGravity(Gravity.CENTER_VERTICAL);
        themes.setPadding(glass.dp(3), glass.dp(3), glass.dp(3), glass.dp(3));
        glass.segmentedTrack(themes);
        appearance.addView(themes, -1, glass.dp(42));
        var names = new String[]{"System", "Light", "Dark"};
        String selected = prefs.getString("appearance", "System");
        for (String name : names) {
            var choice = glass.action(name, null, () -> {
                if (name.equals(selected)) return;
                prefs.edit().putString("appearance", name).apply();
                recreate();
            });
            boolean active = name.equals(selected);
            choice.setSelected(active);
            choice.setTextSize(13.5f);
            choice.setTextColor(active ? glass.ink : glass.dim);
            glass.font(choice, active ? 590 : 490, 15);
            glass.segmentedThumb(choice, active);
            themes.addView(choice, new LinearLayout.LayoutParams(0, -1, 1f));
        }
    }

    private void buildTypingPage(LinearLayout column) {
        pageHeader(column, "Typing", "Feedback, smart typing, and dictation");
        var feedback = section(column, "Feedback");
        toggle(feedback, "Haptic feedback", "haptics", true);
        toggle(feedback, "Key clicks", "sound", false);
        toggle(feedback, "Character preview", "character_preview", true, false);

        var smart = section(column, "Smart typing");
        toggle(smart, "Auto-capitalization", "autocapitalize", true);
        toggle(smart, "Automatic correction", "autocorrect", true);
        toggle(smart, "Smart punctuation", "smart_punctuation", true);
        toggle(smart, "Glide typing", "glide", true);
        toggle(smart, "Clipboard history", "clipboard", false, false);

        var dictation = section(column, "Dictation");
        action(dictation, "Microphone access", () ->
                requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 1));
        speechSetup = action(dictation, "", () -> {
            try {
                startActivity(OfflineDictation.setupIntent(this));
            } catch (ActivityNotFoundException unavailable) {
                Toast.makeText(this, "Open the Offline Voice Input project in a browser", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void buildWordsPage(LinearLayout column) {
        pageHeader(column, "Words", "Personal dictionary and text shortcuts");
        var learnedCard = section(column, "Learned words");
        learnedSummary = description("");
        learnedCard.addView(learnedSummary, -1, -2);
        learnedSummary.setPadding(0, 0, 0, glass.dp(6));
        var manageLearned = action(learnedCard, "Manage learned words",
                () -> startActivity(new Intent(this, LearnedWordsActivity.class)));
        manageLearned.setPaddingRelative(glass.dp(14), 0, glass.dp(14), 0);
        manageLearned.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, R.drawable.setup_chevron, 0);
        manageLearned.setCompoundDrawableTintList(ColorStateList.valueOf(glass.dim));
        manageLearned.setCompoundDrawablePadding(glass.dp(4));
        clearLearnedButton = action(learnedCard, "Delete all learned words", this::confirmClearLearned);

        var replacement = section(column, "Text replacement");
        replacementsSummary = description("");
        replacement.addView(replacementsSummary, -1, -2);
        replacementsSummary.setPadding(0, 0, 0, glass.dp(6));
        var manageReplacements = action(replacement, "Manage text replacements",
                () -> startActivity(new Intent(this, TextReplacementsActivity.class)));
        manageReplacements.setPaddingRelative(glass.dp(14), 0, glass.dp(14), 0);
        manageReplacements.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, R.drawable.setup_chevron, 0);
        manageReplacements.setCompoundDrawableTintList(ColorStateList.valueOf(glass.dim));
        manageReplacements.setCompoundDrawablePadding(glass.dp(4));
    }

    private void buildMediaPage(LinearLayout column) {
        pageHeader(column, "Media", "GIFs, stickers, and saved favourites");
        var media = section(column, "GIFs and stickers");
        var note = description("Built-in reaction search works without a key. Add an optional KLIPY API key for live online search.");
        note.setPadding(0, 0, 0, glass.dp(4));
        media.addView(note, -1, -2);
        var key = field(media, "KLIPY API key", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        key.setText(prefs.getString("klipy", ""));
        action(media, "Save API key", () -> {
            prefs.edit().putString("klipy", key.getText().toString().strip()).apply();
            Toast.makeText(this, "GIF search settings saved", Toast.LENGTH_SHORT).show();
        });
        action(media, "Import a favourite", () -> startActivity(new Intent(this, MediaImportActivity.class)));
    }

    private void refreshReplacementsSummary() {
        if (prefs == null || replacementsSummary == null) return;
        int count = TextReplacements.count(prefs);
        replacementsSummary.setText(count == 0 ? "No saved shortcuts"
                : count == 1 ? "1 saved shortcut" : count + " saved shortcuts");
    }

    private void refreshLearnedSummary() {
        if (learned == null || learnedSummary == null) return;
        learned.reload();
        int count = learned.size();
        learnedSummary.setText(count == 0 ? "No learned words yet"
                : count == 1 ? "1 learned word" : count + " learned words");
        clearLearnedButton.setVisibility(count > 0 ? View.VISIBLE : View.GONE);
    }

    private void confirmClearLearned() {
        int style = glass.dark
                ? android.R.style.Theme_Material_Dialog_Alert
                : android.R.style.Theme_Material_Light_Dialog_Alert;
        new AlertDialog.Builder(this, style)
                .setTitle("Delete all learned words?")
                .setMessage("Opaltype will forget all learned spellings and ignored correction counts.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Delete all", (dialog, which) -> {
                    learned.clearAll();
                    refreshLearnedSummary();
                    Toast.makeText(this, "All learned words deleted", Toast.LENGTH_SHORT).show();
                })
                .show();
    }

    private void brandHeader(LinearLayout column) {
        var image = new ImageView(this);
        image.setImageResource(R.drawable.opaltype);
        column.addView(image, glass.dp(52), glass.dp(52));
        var title = glass.text("Opaltype", 46);
        title.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        glass.font(title, 670, 32);
        title.setLetterSpacing(-0.055f);
        column.addView(title, -1, glass.dp(66));
        var languages = description("English  ·  Français  ·  বাংলা");
        languages.setPadding(0, 0, 0, glass.dp(15));
        column.addView(languages, -1, -2);
    }

    private void pageHeader(LinearLayout column, String heading, String subtitle) {
        var title = glass.text(heading, 38);
        title.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        glass.font(title, 670, 32);
        title.setLetterSpacing(-0.048f);
        column.addView(title, -1, glass.dp(54));
        var detail = description(subtitle);
        detail.setPadding(0, 0, 0, glass.dp(12));
        column.addView(detail, -1, -2);
    }

    private LinearLayout section(LinearLayout column, String label) {
        var card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(glass.dp(16), glass.dp(13), glass.dp(16), glass.dp(16));
        card.setBackground(new SettingsGlass(card, glass, true));
        var params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = glass.dp(12);
        column.addView(card, params);
        var title = glass.text(label, 19);
        title.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        title.setLetterSpacing(-0.025f);
        glass.font(title, 650, 22);
        card.addView(title, -1, glass.dp(36));
        return card;
    }

    private TextView description(String label) {
        var text = glass.text(label, 14);
        text.setTextColor(glass.dim);
        text.setGravity(Gravity.START);
        text.setLineSpacing(glass.dp(2), 1);
        return text;
    }

    private EditText field(LinearLayout parent, String hint, int input) {
        var field = new EditText(this);
        field.setTextColor(glass.ink);
        field.setHintTextColor(glass.dim);
        field.setTextSize(15);
        field.setHint(hint);
        field.setInputType(input);
        field.setPadding(glass.dp(12), glass.dp(9), glass.dp(12), glass.dp(9));
        field.setMinHeight(glass.dp(43));
        glass.font(field, 450, 15);
        glass.textField(field);
        var params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = glass.dp(8);
        parent.addView(field, params);
        return field;
    }

    private TextView action(LinearLayout parent, String label, Runnable action) {
        var params = new LinearLayout.LayoutParams(-1, glass.dp(46));
        params.topMargin = glass.dp(7);
        var button = glass.action(label, null, action);
        glass.settingsControl(button, true);
        parent.addView(button, params);
        return button;
    }

    private void toggle(LinearLayout parent, String label, String key, boolean fallback) {
        toggle(parent, label, key, fallback, true);
    }

    private void toggle(LinearLayout parent, String label, String key, boolean fallback, boolean divider) {
        var toggle = new Switch(this);
        toggle.setText(label);
        toggle.setTextColor(glass.ink);
        toggle.setTextSize(15);
        glass.font(toggle, 480, 16);
        toggle.setMinHeight(glass.dp(48));
        toggle.setThumbTintList(ColorStateList.valueOf(glass.dark ? 0xffe6e6e6 : 0xfffcfcfc));
        toggle.setTrackTintList(new ColorStateList(new int[][]{
                new int[]{android.R.attr.state_checked}, new int[0]},
                new int[]{glass.accent, glass.dark ? 0xff575757 : 0xffa6a6a6}));
        toggle.setChecked(prefs.getBoolean(key, fallback));
        toggle.setOnCheckedChangeListener((button, checked) -> prefs.edit().putBoolean(key, checked).apply());
        parent.addView(toggle, -1, -2);
        if (divider) {
            var rule = new View(this);
            rule.setBackgroundColor(glass.dark ? 0xff393939 : 0xffe4e4e4);
            parent.addView(rule, -1, glass.dp(1));
        }
    }
}
