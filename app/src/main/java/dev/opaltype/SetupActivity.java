// SPDX-License-Identifier: Unlicense
package dev.opaltype;

import android.Manifest;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Outline;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.speech.SpeechRecognizer;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class SetupActivity extends Activity {
    private static final String STATE_TAB = "tab";
    private static final String PREF_MIC_REQUESTED = "mic_requested";
    private static final int REQ_MIC = 101;
    private static final int REQ_EXPORT_BACKUP = 201;
    private static final int REQ_RESTORE_BACKUP = 202;
    private static final int REQ_IMPORT = 301;
    private static String pendingToast;

    private record SearchEntry(
            String title,
            String section,
            int tabIndex,
            String keywords,
            String prefKey,
            boolean prefDefault,
            Switch sourceSwitch,
            View targetView,
            Runnable action
    ) {}

    private Glass glass;
    private SharedPreferences prefs;
    private LearnedDictionary learned;
    private MediaShelf media;
    private ScrollView scroll;
    private GlassDock dock;
    private LinearLayout[] pages;
    private LinearLayout searchPage;
    private LinearLayout searchResults;
    private TextView searchHeaderSub;
    private int activeTab;
    private boolean searchOpen;
    private final List<SearchEntry> searchIndex = new ArrayList<>();
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private volatile int mediaPreviewVersion;

    private TextView status;
    private TextView micStatus;
    private TextView micButton;
    private TextView speechSetup;
    private TextView learnedSummary;
    private TextView clearLearnedButton;
    private TextView replacementsSummary;
    private TextView favouritesSummary;
    private LinearLayout favouritesStrip;
    private HorizontalScrollView favouritesStripScroll;
    private OnBackInvokedCallback backCallback;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        glass = new Glass(this);
        prefs = getSharedPreferences("opaltype", MODE_PRIVATE);
        TextReplacements.ensureDefaults(prefs);
        learned = new LearnedDictionary(this);
        media = new MediaShelf(this);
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
            column.setPadding(gutter, glass.dp(40), gutter, glass.dp(24));
            column.setVisibility(i == activeTab ? View.VISIBLE : View.GONE);
            pages[i] = column;
            pageHost.addView(column, new FrameLayout.LayoutParams(-1, -2));
        }

        searchPage = new LinearLayout(this);
        searchPage.setOrientation(LinearLayout.VERTICAL);
        int gutter = glass.dp(22);
        searchPage.setPadding(gutter, glass.dp(35), gutter, glass.dp(24));
        searchPage.setVisibility(View.GONE);
        pageHeader(searchPage, "Search", "Jump to any setting, shortcut, or action");
        searchHeaderSub = (TextView) searchPage.getChildAt(1);
        searchResults = new LinearLayout(this);
        searchResults.setOrientation(LinearLayout.VERTICAL);
        searchPage.addView(searchResults, -1, -2);
        pageHost.addView(searchPage, new FrameLayout.LayoutParams(-1, -2));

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
        root.addView(topScrim, new FrameLayout.LayoutParams(-1, 0, Gravity.TOP));

        // Soft bottom fade scrim keeps scrolled text from competing inside the dock gap.
        var bottomScrim = new View(this);
        var bottomScrimDrawable = new GradientDrawable();
        bottomScrimDrawable.setOrientation(GradientDrawable.Orientation.BOTTOM_TOP);
        bottomScrimDrawable.setColors(new int[]{
                glass.dark ? 0xf5131313 : 0xf5f2f2f2,
                glass.dark ? 0xe6131313 : 0xe6f2f2f2,
                scrimBase
        }, new float[]{0f, 0.58f, 1f});
        bottomScrim.setBackground(bottomScrimDrawable);
        bottomScrim.setClickable(false);
        bottomScrim.setFocusable(false);
        bottomScrim.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        root.addView(bottomScrim, new FrameLayout.LayoutParams(-1, glass.dp(112), Gravity.BOTTOM));

        var dockItems = new GlassDock.Item[]{
                new GlassDock.Item(R.drawable.ic_tab_keyboard, "Keyboard"),
                new GlassDock.Item(R.drawable.ic_tab_typing, "Typing"),
                new GlassDock.Item(R.drawable.ic_tab_words, "Words"),
                new GlassDock.Item(R.drawable.ic_tab_media, "Media")
        };
        dock = new GlassDock(glass, contentLayer, dockItems, activeTab, new GlassDock.Listener() {
            @Override public void onSelect(int index) {
                switchTab(index);
            }
            @Override public void onSearchOpenChanged(boolean open) {
                setSearchOpen(open);
            }
            @Override public void onSearchQueryChanged(String query) {
                renderSearchResults(query);
            }
        });
        dock.setId(R.id.settings_dock);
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
            boolean keepDockVisible = !imeOpen || searchOpen;
            int dockMargin = imeOpen && searchOpen
                    ? Math.max(bars.bottom, keyboard.bottom) + glass.dp(14)
                    : bars.bottom + glass.dp(10);
            var bp = (FrameLayout.LayoutParams) bottomScrim.getLayoutParams();
            int bOffset = imeOpen && searchOpen ? Math.max(bars.bottom, keyboard.bottom) : 0;
            int bHeight = bOffset > 0 ? glass.dp(106) : bars.bottom + glass.dp(112);
            if (bp.bottomMargin != bOffset || bp.height != bHeight) {
                bp.bottomMargin = bOffset;
                bp.height = bHeight;
                bottomScrim.setLayoutParams(bp);
            }
            bottomScrim.setVisibility(keepDockVisible ? View.VISIBLE : View.GONE);
            var lp = (FrameLayout.LayoutParams) dock.getLayoutParams();
            if (lp.bottomMargin != dockMargin || lp.leftMargin != bars.left || lp.rightMargin != bars.right) {
                lp.bottomMargin = dockMargin;
                lp.leftMargin = bars.left;
                lp.rightMargin = bars.right;
                dock.setLayoutParams(lp);
            }
            dock.setVisibility(keepDockVisible ? View.VISIBLE : View.GONE);
            int bottomPad = imeOpen
                    ? keyboard.bottom + (searchOpen ? dock.dockHeightPx() + glass.dp(42) : glass.dp(12))
                    : bars.bottom + dock.dockHeightPx() + glass.dp(44);
            scroll.setPadding(bars.left, bars.top, bars.right, bottomPad);
            dock.post(dock::invalidateBackdrop);
            return insets;
        });

        backCallback = () -> {
            if (searchOpen && dock != null) dock.closeSearch();
        };

        setContentView(root);
        pages[activeTab].requestFocus();
        GlassMotion.appear(pages[activeTab], glass.dp(9));
        refreshMicStatus();
        refreshFavouritesCard();
        dock.post(dock::invalidateBackdrop);
        if (pendingToast != null) {
            String message = pendingToast;
            pendingToast = null;
            root.post(() -> OpalToast.showLong(this, message));
        }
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
        refreshMicStatus();
        refreshLearnedSummary();
        refreshReplacementsSummary();
        refreshFavouritesCard();
        if (dock != null) dock.post(dock::invalidateBackdrop);
    }

    @Override protected void onDestroy() {
        mediaPreviewVersion++;
        unregisterBackCallback();
        worker.shutdownNow();
        super.onDestroy();
    }

    private void registerBackCallback() {
        if (backCallback == null) return;
        getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                OnBackInvokedDispatcher.PRIORITY_DEFAULT, backCallback);
    }

    private void unregisterBackCallback() {
        if (backCallback == null) return;
        getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(backCallback);
    }

    private void setSearchOpen(boolean open) {
        searchOpen = open;
        var imm = getSystemService(InputMethodManager.class);
        if (open) {
            registerBackCallback();
            for (var page : pages) page.setVisibility(View.GONE);
            searchPage.setVisibility(View.VISIBLE);
            scroll.scrollTo(0, 0);
            renderSearchResults(dock.searchInput().getText().toString());
            dock.searchInput().requestFocus();
            GlassMotion.appear(searchPage, glass.dp(6));
            dock.searchInput().post(() -> {
                dock.searchInput().requestFocus();
                if (imm != null) imm.showSoftInput(dock.searchInput(), InputMethodManager.SHOW_IMPLICIT);
            });
        } else {
            unregisterBackCallback();
            if (imm != null) imm.hideSoftInputFromWindow(dock.searchInput().getWindowToken(), 0);
            searchPage.setVisibility(View.GONE);
            pages[activeTab].setVisibility(View.VISIBLE);
            scroll.scrollTo(0, 0);
            pages[activeTab].requestFocus();
            GlassMotion.appear(pages[activeTab], glass.dp(5));
        }
        scroll.requestApplyInsets();
        dock.post(dock::invalidateBackdrop);
    }

    private void renderSearchResults(String rawQuery) {
        searchResults.removeAllViews();
        String q = rawQuery == null ? "" : rawQuery.strip().toLowerCase(Locale.ROOT);
        var matches = new ArrayList<SearchEntry>();
        for (var entry : searchIndex) {
            if (q.isEmpty()
                    || entry.title().toLowerCase(Locale.ROOT).contains(q)
                    || entry.section().toLowerCase(Locale.ROOT).contains(q)
                    || entry.keywords().toLowerCase(Locale.ROOT).contains(q)) {
                matches.add(entry);
            }
        }
        searchHeaderSub.setText(q.isEmpty()
                ? "All " + matches.size() + " settings and actions"
                : matches.isEmpty() ? "No matching settings" : matches.size() + " matching result" + (matches.size() == 1 ? "" : "s"));

        if (matches.isEmpty()) {
            var card = section(searchResults, "No results");
            var msg = description("Try searching for haptic, glide, theme, dictation, favourites, or backup.");
            card.addView(msg, -1, -2);
            return;
        }

        var card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(glass.dp(16), glass.dp(8), glass.dp(16), glass.dp(8));
        card.setBackground(new SettingsGlass(card, glass, true));
        searchResults.addView(card, -1, -2);

        for (int i = 0; i < matches.size(); i++) {
            var entry = matches.get(i);
            if (entry.prefKey() != null) {
                var toggle = new Switch(this);
                toggle.setText(entry.title() + "\n" + entry.section());
                toggle.setTextColor(glass.ink);
                toggle.setTextSize(14.5f);
                glass.font(toggle, 500, 15);
                toggle.setMinHeight(glass.dp(52));
                toggle.setThumbTintList(ColorStateList.valueOf(glass.dark ? 0xffffffff : 0xffffffff));
                toggle.setTrackTintList(new ColorStateList(new int[][]{
                        new int[]{android.R.attr.state_checked}, new int[0]},
                        new int[]{glass.dark ? 0xffd8d8de : 0xff2c2c2e, glass.dark ? 0xff46464a : 0xffb8b8be}));
                boolean current = prefs.getBoolean(entry.prefKey(), entry.prefDefault());
                toggle.setChecked(current);
                toggle.setOnCheckedChangeListener((button, checked) -> {
                    prefs.edit().putBoolean(entry.prefKey(), checked).apply();
                    if (entry.sourceSwitch() != null && entry.sourceSwitch().isChecked() != checked) {
                        entry.sourceSwitch().setChecked(checked);
                    }
                });
                card.addView(toggle, -1, -2);
            } else {
                var row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(0, glass.dp(11), 0, glass.dp(11));
                row.setClickable(true);
                row.setFocusable(true);
                row.setOnClickListener(view -> {
                    if (entry.action() != null) {
                        entry.action().run();
                    } else {
                        navigateToSetting(entry);
                    }
                });
                var labels = new LinearLayout(this);
                labels.setOrientation(LinearLayout.VERTICAL);
                var titleView = glass.text(entry.title(), 15f);
                titleView.setGravity(Gravity.START);
                glass.font(titleView, 530, 15);
                labels.addView(titleView, -1, -2);
                var metaView = description(entry.section());
                metaView.setTextSize(12.5f);
                metaView.setPadding(0, glass.dp(2), 0, 0);
                labels.addView(metaView, -1, -2);
                row.addView(labels, new LinearLayout.LayoutParams(0, -2, 1f));
                var chevron = new ImageView(this);
                chevron.setImageResource(R.drawable.setup_chevron);
                chevron.setImageTintList(ColorStateList.valueOf(glass.dim));
                row.addView(chevron, new LinearLayout.LayoutParams(glass.dp(18), glass.dp(18)));
                card.addView(row, -1, -2);
            }
            if (i < matches.size() - 1) {
                var rule = new View(this);
                rule.setBackgroundColor(glass.dark ? 0xff393939 : 0xffe4e4e4);
                card.addView(rule, -1, glass.dp(1));
            }
        }
    }

    private void navigateToSetting(SearchEntry entry) {
        dock.closeSearch();
        dock.select(entry.tabIndex(), true);
        if (entry.targetView() != null) {
            scroll.post(() -> scroll.smoothScrollTo(0, Math.max(0, entry.targetView().getTop() - glass.dp(24))));
        }
    }

    private void indexAction(String title, String section, int tabIndex, String keywords, View target, Runnable action) {
        searchIndex.add(new SearchEntry(title, section, tabIndex, keywords, null, false, null, target, action));
    }

    private void indexToggle(String title, String section, int tabIndex, String keywords, String key, boolean def, Switch sw) {
        searchIndex.add(new SearchEntry(title, section, tabIndex, keywords, key, def, sw, sw, null));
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

        indexAction("Enable Opaltype", "Keyboard", 0, "activate turn on input method settings", setup,
                () -> startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)));
        indexAction("Choose keyboard", "Keyboard", 0, "picker switch default ime", setup,
                () -> getSystemService(InputMethodManager.class).showInputMethodPicker());
        indexAction("Try typing here", "Keyboard", 0, "test sandbox sample editor", setup, null);

        var appearance = section(column, "Appearance");
        var names = new String[]{"System", "Light", "Dark"};
        String selected = prefs.getString("appearance", "System");
        int initialIndex = Math.max(0, java.util.List.of(names).indexOf(selected));
        var themeBar = new SegmentedPillBar(glass, names, initialIndex, idx -> {
            String next = names[idx];
            if (next.equals(prefs.getString("appearance", "System"))) return;
            prefs.edit().putString("appearance", next).apply();
            recreate();
        });
        appearance.addView(themeBar, -1, glass.dp(40));
        indexAction("Appearance theme", "Keyboard · Appearance", 0, "dark light system colour mode", appearance, null);

        var backup = section(column, "Backup and restore");
        var backupNote = description("Export or restore all settings, text replacements, learned words, API key, and saved favourites in one archive.");
        backupNote.setPadding(0, 0, 0, glass.dp(4));
        backup.addView(backupNote, -1, -2);
        var backupRow = new LinearLayout(this);
        backupRow.setOrientation(LinearLayout.HORIZONTAL);
        var exportBtn = glass.action("Export backup", "Export Opaltype backup archive", this::startExportBackup);
        glass.settingsControl(exportBtn, true);
        glass.rowItem(backupRow, exportBtn, 46, 1f);
        var restoreBtn = glass.action("Restore backup", "Restore Opaltype backup archive", this::confirmRestoreBackup);
        glass.settingsControl(restoreBtn, true);
        glass.rowItem(backupRow, restoreBtn, 46, 1f);
        backup.addView(backupRow, -1, -2);
        indexAction("Export backup", "Keyboard · Backup and restore", 0, "save zip archive settings favourites", backup, this::startExportBackup);
        indexAction("Restore backup", "Keyboard · Backup and restore", 0, "import recover zip archive", backup, this::confirmRestoreBackup);
    }

    private void buildTypingPage(LinearLayout column) {
        pageHeader(column, "Typing", "Feedback, smart typing, and dictation");
        var feedback = section(column, "Feedback");
        indexToggle("Haptic feedback", "Typing · Feedback", 1, "vibration buzz touch", "haptics", true,
                toggle(feedback, "Haptic feedback", "haptics", true));
        indexToggle("Key clicks", "Typing · Feedback", 1, "sound audio tap", "sound", false,
                toggle(feedback, "Key clicks", "sound", false));
        indexToggle("Character preview", "Typing · Feedback", 1, "popup bubble key zoom", "character_preview", true,
                toggle(feedback, "Character preview", "character_preview", true, false));

        var smart = section(column, "Smart typing");
        indexToggle("Auto-capitalization", "Typing · Smart typing", 1, "shift sentence uppercase caps", "autocapitalize", true,
                toggle(smart, "Auto-capitalization", "autocapitalize", true));
        indexToggle("Automatic correction", "Typing · Smart typing", 1, "autocorrect spelling fix", "autocorrect", true,
                toggle(smart, "Automatic correction", "autocorrect", true));
        indexToggle("Smart punctuation", "Typing · Smart typing", 1, "quotes period guillemets apostrophe", "smart_punctuation", true,
                toggle(smart, "Smart punctuation", "smart_punctuation", true));
        indexToggle("Glide typing", "Typing · Smart typing", 1, "swipe trace path", "glide", true,
                toggle(smart, "Glide typing", "glide", true));
        indexToggle("Clipboard history", "Typing · Smart typing", 1, "paste copy snippets memory", "clipboard", false,
                toggle(smart, "Clipboard history", "clipboard", false, false));

        var dictation = section(column, "Dictation");
        micStatus = description("");
        micStatus.setPadding(0, 0, 0, glass.dp(4));
        dictation.addView(micStatus, -1, -2);
        micButton = action(dictation, "Grant microphone access", this::handleMicButton);
        speechSetup = action(dictation, "", () -> {
            try {
                startActivity(OfflineDictation.setupIntent(this));
            } catch (ActivityNotFoundException unavailable) {
                OpalToast.show(this, "Open the Offline Voice Input project in a browser");
            }
        });
        indexAction("Microphone access", "Typing · Dictation", 1, "voice speech permission record audio mic", dictation, this::handleMicButton);
        indexAction("Offline dictation setup", "Typing · Dictation", 1, "speech model transcribe voice", dictation, null);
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
        indexAction("Manage learned words", "Words · Learned words", 2, "dictionary spelling ignored corrections", learnedCard,
                () -> startActivity(new Intent(this, LearnedWordsActivity.class)));
        indexAction("Delete all learned words", "Words · Learned words", 2, "clear reset dictionary", learnedCard, this::confirmClearLearned);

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
        indexAction("Manage text replacements", "Words · Text replacement", 2, "shortcuts expand omw phrases", replacement,
                () -> startActivity(new Intent(this, TextReplacementsActivity.class)));
    }

    private void buildMediaPage(LinearLayout column) {
        pageHeader(column, "Media", "GIFs, stickers, and saved favourites");

        var favCard = section(column, "Saved favourites");
        favouritesSummary = description("");
        favouritesSummary.setPadding(0, 0, 0, glass.dp(6));
        favCard.addView(favouritesSummary, -1, -2);

        favouritesStripScroll = new HorizontalScrollView(this);
        favouritesStripScroll.setHorizontalScrollBarEnabled(false);
        favouritesStrip = new LinearLayout(this);
        favouritesStrip.setOrientation(LinearLayout.HORIZONTAL);
        favouritesStripScroll.addView(favouritesStrip, -2, -2);
        var stripParams = new LinearLayout.LayoutParams(-1, -2);
        stripParams.bottomMargin = glass.dp(8);
        favCard.addView(favouritesStripScroll, stripParams);

        var manageFav = action(favCard, "Manage favourites",
                () -> startActivity(new Intent(this, FavouritesActivity.class)));
        manageFav.setPaddingRelative(glass.dp(14), 0, glass.dp(14), 0);
        manageFav.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, R.drawable.setup_chevron, 0);
        manageFav.setCompoundDrawableTintList(ColorStateList.valueOf(glass.dim));
        manageFav.setCompoundDrawablePadding(glass.dp(4));
        action(favCard, "Import a favourite", () -> startActivityForResult(new Intent(this, MediaImportActivity.class), REQ_IMPORT));

        indexAction("Manage favourites", "Media · Saved favourites", 3, "rename browse delete reorder gif sticker", favCard,
                () -> startActivity(new Intent(this, FavouritesActivity.class)));
        indexAction("Import a favourite", "Media · Saved favourites", 3, "upload add image gif webp png jpeg", favCard,
                () -> startActivityForResult(new Intent(this, MediaImportActivity.class), REQ_IMPORT));

        var mediaCard = section(column, "GIFs and stickers");
        var note = description("Built-in reaction search works without a key. Add an optional KLIPY API key for live online search.");
        note.setPadding(0, 0, 0, glass.dp(4));
        mediaCard.addView(note, -1, -2);
        var key = field(mediaCard, "KLIPY API key", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        key.setText(prefs.getString("klipy", ""));
        action(mediaCard, "Save API key", () -> {
            prefs.edit().putString("klipy", key.getText().toString().strip()).apply();
            OpalToast.show(this, "GIF search settings saved");
        });
        indexAction("KLIPY API key", "Media · GIFs and stickers", 3, "online search key token", mediaCard, null);
    }

    private void refreshMicStatus() {
        if (micStatus == null || micButton == null) return;
        boolean granted = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
        micStatus.setText(granted
                ? "Microphone access is granted for on-device dictation."
                : "Grant microphone access to use on-device dictation.");
        micButton.setText(granted ? "App microphone settings" : "Grant microphone access");
    }

    private void handleMicButton() {
        boolean granted = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
        if (granted) {
            OpalToast.show(this, "Microphone access is granted");
            openAppSettings();
            return;
        }
        boolean askedBefore = prefs.getBoolean(PREF_MIC_REQUESTED, false);
        if (!askedBefore || shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)) {
            prefs.edit().putBoolean(PREF_MIC_REQUESTED, true).apply();
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_MIC);
        } else {
            OpalToast.show(this, "Enable Microphone in Android app permissions");
            openAppSettings();
        }
    }

    private void openAppSettings() {
        try {
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", getPackageName(), null)));
        } catch (ActivityNotFoundException unavailable) {
            OpalToast.show(this, "Open Android Settings → Apps → Opaltype");
        }
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQ_MIC) return;
        refreshMicStatus();
        boolean granted = grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED;
        if (granted) {
            OpalToast.show(this, "Microphone access granted");
        } else if (!shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)) {
            OpalToast.showLong(this, "Microphone denied — tap again to open app settings");
        } else {
            OpalToast.show(this, "Microphone permission is needed for dictation");
        }
    }

    private void refreshFavouritesCard() {
        if (favouritesSummary == null || favouritesStrip == null || media == null) return;
        int revision = ++mediaPreviewVersion;
        List<MediaShelf.Favourite> all = media.favourites();
        favouritesSummary.setText(all.isEmpty()
                ? "No saved favourites yet. Import images or star reactions in the keyboard."
                : all.size() == 1 ? "1 saved favourite" : all.size() + " saved favourites");
        favouritesStrip.removeAllViews();
        if (all.isEmpty()) {
            favouritesStripScroll.setVisibility(View.GONE);
            return;
        }
        favouritesStripScroll.setVisibility(View.VISIBLE);
        int limit = Math.min(6, all.size());
        int radius = glass.dp(12);
        for (int i = 0; i < limit; i++) {
            var item = all.get(i);
            var cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER_HORIZONTAL);
            cell.setOnClickListener(v -> startActivity(new Intent(this, FavouritesActivity.class)));

            var stage = new FrameLayout(this);
            var bg = new GradientDrawable();
            bg.setColor(glass.dark ? 0xff1c1c1e : 0xfff0f0f3);
            bg.setCornerRadius(radius);
            stage.setBackground(bg);
            stage.setOutlineProvider(new ViewOutlineProvider() {
                @Override public void getOutline(View view, Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
                }
            });
            stage.setClipToOutline(true);
            var img = new ImageView(this);
            img.setScaleType(ImageView.ScaleType.FIT_CENTER);
            img.setPadding(glass.dp(5), glass.dp(5), glass.dp(5), glass.dp(5));
            img.setContentDescription(item.title());
            stage.addView(img, new FrameLayout.LayoutParams(-1, -1));
            cell.addView(stage, new LinearLayout.LayoutParams(glass.dp(62), glass.dp(62)));

            var cap = glass.text(item.title(), 11f);
            cap.setTextColor(glass.dim);
            glass.font(cap, 480, 11);
            cap.setSingleLine(true);
            cap.setEllipsize(TextUtils.TruncateAt.END);
            cap.setPadding(0, glass.dp(4), 0, 0);
            cell.addView(cap, new LinearLayout.LayoutParams(glass.dp(62), -2));

            var cellParams = new LinearLayout.LayoutParams(-2, -2);
            cellParams.setMarginEnd(glass.dp(8));
            favouritesStrip.addView(cell, cellParams);

            if (!item.file().isEmpty()) {
                worker.execute(() -> {
                    if (revision != mediaPreviewVersion) return;
                    try {
                        var bmp = media.preview(item, null, glass.dp(96));
                        runOnUiThread(() -> {
                            if (revision != mediaPreviewVersion || bmp == null) return;
                            img.setImageBitmap(bmp);
                        });
                    } catch (Exception ignored) { }
                });
            }
        }
    }

    private void startExportBackup() {
        var intent = new Intent(Intent.ACTION_CREATE_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/zip")
                .putExtra(Intent.EXTRA_TITLE, "opaltype-backup-" + LocalDate.now() + ".zip");
        startActivityForResult(intent, REQ_EXPORT_BACKUP);
    }

    private void confirmRestoreBackup() {
        new OpalDialog(this, glass)
                .title("Restore backup?")
                .message("This replaces your current settings, text replacements, learned words, and saved favourites with the selected archive.")
                .button("Cancel", OpalDialog.Style.SECONDARY, null)
                .button("Choose file", OpalDialog.Style.PRIMARY, () -> {
                    var intent = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                            .addCategory(Intent.CATEGORY_OPENABLE)
                            .setType("*/*")
                            .putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/zip", "application/x-zip-compressed", "application/octet-stream"});
                    startActivityForResult(intent, REQ_RESTORE_BACKUP);
                })
                .show();
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null) return;
        if (requestCode == REQ_IMPORT) {
            String status = data.getStringExtra(MediaImportActivity.EXTRA_STATUS);
            if (status != null && !status.isEmpty()) OpalToast.show(this, status);
            refreshFavouritesCard();
            return;
        }
        if (data.getData() == null) return;
        Uri uri = data.getData();
        if (requestCode == REQ_EXPORT_BACKUP) {
            worker.execute(() -> {
                String message;
                try (var out = getContentResolver().openOutputStream(uri)) {
                    if (out == null) throw new java.io.IOException("Could not open destination file");
                    var summary = BackupManager.exportBackup(this, out);
                    message = "Backup saved (" + summary.favouriteFiles() + " media file"
                            + (summary.favouriteFiles() == 1 ? "" : "s") + ")";
                } catch (Exception error) {
                    message = error.getMessage() == null ? "Backup export failed" : error.getMessage();
                }
                final String statusText = message;
                runOnUiThread(() -> OpalToast.showLong(this, statusText));
            });
        } else if (requestCode == REQ_RESTORE_BACKUP) {
            worker.execute(() -> {
                boolean ok = false;
                String message;
                try (var in = getContentResolver().openInputStream(uri)) {
                    if (in == null) throw new java.io.IOException("Could not open backup archive");
                    var summary = BackupManager.restoreBackup(this, in);
                    ok = true;
                    message = "Backup restored (" + summary.learnedCount() + " learned, "
                            + summary.favouriteFiles() + " media)";
                } catch (Exception error) {
                    message = error.getMessage() == null ? "Backup restore failed" : error.getMessage();
                }
                final boolean succeeded = ok;
                final String statusText = message;
                runOnUiThread(() -> {
                    if (succeeded) {
                        pendingToast = statusText;
                        learned.reload();
                        recreate();
                    } else {
                        OpalToast.showLong(this, statusText);
                    }
                });
            });
        }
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
        new OpalDialog(this, glass)
                .title("Delete all learned words?")
                .message("Opaltype will forget all learned spellings and ignored correction counts.")
                .button("Cancel", OpalDialog.Style.SECONDARY, null)
                .button("Delete all", OpalDialog.Style.DESTRUCTIVE, () -> {
                    learned.clearAll();
                    refreshLearnedSummary();
                    OpalToast.show(this, "All learned words deleted");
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

    private Switch toggle(LinearLayout parent, String label, String key, boolean fallback) {
        return toggle(parent, label, key, fallback, true);
    }

    private Switch toggle(LinearLayout parent, String label, String key, boolean fallback, boolean divider) {
        var toggle = new Switch(this);
        toggle.setText(label);
        toggle.setTextColor(glass.ink);
        toggle.setTextSize(15);
        glass.font(toggle, 480, 16);
        toggle.setMinHeight(glass.dp(48));
        toggle.setThumbTintList(ColorStateList.valueOf(glass.dark ? 0xffffffff : 0xffffffff));
        toggle.setTrackTintList(new ColorStateList(new int[][]{
                new int[]{android.R.attr.state_checked}, new int[0]},
                new int[]{glass.dark ? 0xffd8d8de : 0xff2c2c2e, glass.dark ? 0xff46464a : 0xffb8b8be}));
        toggle.setChecked(prefs.getBoolean(key, fallback));
        toggle.setOnCheckedChangeListener((button, checked) -> prefs.edit().putBoolean(key, checked).apply());
        parent.addView(toggle, -1, -2);
        if (divider) {
            var rule = new View(this);
            rule.setBackgroundColor(glass.dark ? 0xff393939 : 0xffe4e4e4);
            parent.addView(rule, -1, glass.dp(1));
        }
        return toggle;
    }
}
