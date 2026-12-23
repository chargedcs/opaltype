// SPDX-License-Identifier: Unlicense
package dev.opaltype;

import android.content.res.ColorStateList;
import android.graphics.Outline;
import android.graphics.drawable.AnimatedImageDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@android.annotation.SuppressLint("ViewConstructor")
final class ToolsPanel extends LinearLayout {
    enum Mode { NONE, EMOJI, MEDIA, CLIPBOARD, DICTIONARY }
    private final OpalIme ime;
    private final Glass glass;
    private final LinearLayout tabs;
    private final HorizontalScrollView tabScroll;
    private final LinearLayout mediaBar;
    private final SegmentedPillBar mediaSegmentBar;
    private final LinearLayout results;
    private final ScrollView scroll;
    private final LinearLayout queryRow;
    private final LinearLayout queryCapsule;
    private final TextView queryView;
    private final ImageButton clearQuery;
    private final HorizontalScrollView emojiScroll;
    private final LinearLayout emojiColumns;
    private final LinearLayout emojiCategories;
    private final LinearLayout emojiFooter;
    private final ImageButton emojiMic;
    private final ImageButton dismissSearch;
    private List<KeyboardData.Emoji> emojiMatches = List.of();
    private Map<String, List<KeyboardData.Emoji>> emojiTones = Map.of();
    private int emojiShown;
    private PopupWindow mediaPreview;
    private final StringBuilder query = new StringBuilder();
    private final ArrayList<String> recentEmoji = new ArrayList<>();
    private Mode mode = Mode.NONE;
    private boolean searching, french, stickers, favourites;
    private String submittedQuery = "";
    private volatile int version;
    private int page;
    private String emojiGroup = "Smileys & Emotion";
    private static final List<String> GROUPS = List.of("Recent", "Smileys & Emotion", "People & Body",
            "Animals & Nature", "Food & Drink", "Activities", "Travel & Places", "Objects", "Symbols", "Flags");
    private static final List<String> GROUP_ICONS = List.of(
            "◷", "☺︎", "♙", "♧", "♨", "⚽︎", "✈︎", "♢", "♡", "⚐");

    ToolsPanel(OpalIme ime) {
        super(ime);
        this.ime = ime;
        glass = ime.glass;
        String saved = ime.prefs.getString("emoji_recents", "");
        if (!saved.isEmpty()) recentEmoji.addAll(List.of(saved.split("\t")));
        setOrientation(VERTICAL);
        setPadding(glass.dp(2), 0, glass.dp(2), glass.dp(2));

        tabs = new LinearLayout(ime);
        tabScroll = new HorizontalScrollView(ime);
        tabScroll.setHorizontalScrollBarEnabled(false);
        tabScroll.addView(tabs, -2, -2);
        addView(tabScroll, -1, -2);

        mediaBar = new LinearLayout(ime);
        mediaBar.setOrientation(HORIZONTAL);
        mediaBar.setGravity(Gravity.CENTER_VERTICAL);
        mediaBar.setPadding(glass.dp(4), glass.dp(3), glass.dp(4), glass.dp(5));
        mediaSegmentBar = new SegmentedPillBar(glass, new String[]{"GIFs", "Stickers", "Favourites"}, 0, index -> {
            if (index == 0) selectMedia(false, false);
            else if (index == 1) selectMedia(false, true);
            else selectMedia(true, false);
        });
        mediaBar.addView(mediaSegmentBar, new LayoutParams(0, glass.dp(34), 1));
        var importBtn = glass.icon(R.drawable.ic_import, "Import", () -> ime.startActivity(
                new android.content.Intent(ime, MediaImportActivity.class)
                        .putExtra(MediaImportActivity.EXTRA_TARGET_IME, true)
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)));
        importBtn.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        importBtn.setPadding(glass.dp(7), glass.dp(7), glass.dp(7), glass.dp(7));
        glass.circularPill(importBtn, true);
        var importParams = new LayoutParams(glass.dp(34), glass.dp(34));
        importParams.setMarginStart(glass.dp(8));
        mediaBar.addView(importBtn, importParams);
        mediaBar.setVisibility(GONE);
        addView(mediaBar, -1, -2);

        queryCapsule = new LinearLayout(ime);
        queryCapsule.setOrientation(HORIZONTAL);
        queryCapsule.setGravity(Gravity.CENTER_VERTICAL);
        glass.searchCapsule(queryCapsule);

        queryView = glass.text("", 14.5f);
        queryView.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        queryView.setPadding(glass.dp(12), 0, glass.dp(4), 0);
        queryView.setSingleLine(true);
        queryView.setEllipsize(TextUtils.TruncateAt.START);
        queryView.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.panel_search, 0, 0, 0);
        queryView.setCompoundDrawableTintList(ColorStateList.valueOf(glass.dim));
        queryView.setCompoundDrawablePadding(glass.dp(7));
        queryView.setOnClickListener(view -> { if (!searching) toggleSearch(); });
        queryCapsule.addView(queryView, new LayoutParams(0, -1, 1));

        clearQuery = glass.icon(R.drawable.ic_clear_query, "Clear search", () -> {
            query.setLength(0);
            submittedQuery = "";
            queryChanged();
            if (mode == Mode.MEDIA && !favourites) render();
        });
        clearQuery.setImageTintList(ColorStateList.valueOf(glass.dim));
        clearQuery.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        clearQuery.setPadding(glass.dp(5), glass.dp(5), glass.dp(5), glass.dp(5));
        clearQuery.setVisibility(GONE);
        var clearParams = new LayoutParams(glass.dp(28), glass.dp(28));
        clearParams.setMarginEnd(glass.dp(3));
        queryCapsule.addView(clearQuery, clearParams);

        boolean landscape = getResources().getConfiguration().orientation ==
                android.content.res.Configuration.ORIENTATION_LANDSCAPE;
        int qHeight = glass.dp(landscape ? 30 : 34);
        queryRow = new LinearLayout(ime);
        queryRow.setGravity(Gravity.CENTER_VERTICAL);
        var capsuleParams = new LayoutParams(0, qHeight, 1);
        capsuleParams.setMargins(glass.dp(4), glass.dp(3), glass.dp(4), glass.dp(3));
        queryRow.addView(queryCapsule, capsuleParams);
        dismissSearch = glass.icon(R.drawable.ic_dock_close, "Close search", this::toggleSearch);
        dismissSearch.setImageTintList(ColorStateList.valueOf(glass.ink));
        dismissSearch.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        dismissSearch.setPadding(glass.dp(8), glass.dp(8), glass.dp(8), glass.dp(8));
        glass.searchDismissPill(dismissSearch);
        var dismissParams = new LayoutParams(qHeight, qHeight);
        dismissParams.setMarginEnd(glass.dp(4));
        queryRow.addView(dismissSearch, dismissParams);
        addView(queryRow, -1, -2);

        scroll = new ScrollView(ime);
        scroll.setFillViewport(true);
        scroll.setVerticalFadingEdgeEnabled(true);
        scroll.setFadingEdgeLength(glass.dp(10));
        results = new LinearLayout(ime);
        results.setOrientation(VERTICAL);
        results.setPadding(0, glass.dp(2), 0, glass.dp(4));
        scroll.addView(results, -1, -2);
        addView(scroll, new LayoutParams(-1, 0, 1f));

        emojiScroll = new HorizontalScrollView(ime);
        emojiScroll.setHorizontalScrollBarEnabled(false);
        emojiColumns = new LinearLayout(ime);
        emojiScroll.setOnScrollChangeListener((view, x, y, oldX, oldY) -> {
            if (x > oldX && x + emojiScroll.getWidth() + glass.dp(96) >= emojiColumns.getWidth()) {
                appendEmoji();
            }
        });
        emojiScroll.addView(emojiColumns, -2, -1);
        addView(emojiScroll, new LayoutParams(-1, 0, 1f));

        emojiCategories = new LinearLayout(ime);
        emojiCategories.setGravity(Gravity.CENTER_VERTICAL);
        addView(emojiCategories, -1, glass.dp(landscape ? 26 : 32));
        emojiFooter = new LinearLayout(ime);
        emojiFooter.setGravity(Gravity.CENTER_VERTICAL);
        emojiFooter.setPadding(glass.dp(5), 0, glass.dp(5), glass.dp(2));
        var letters = glass.action("ABC", "Return to typing", () -> open(Mode.NONE));
        glass.settingsControl(letters, false);
        letters.setTextSize(14f);
        glass.font(letters, 560, 14);
        glass.rowItem(emojiFooter, letters, landscape ? 28 : 36, 1f, 0);
        glass.rowItem(emojiFooter, new View(ime), landscape ? 28 : 36, 4.2f, 0);
        emojiMic = glass.icon(R.drawable.keyboard_mic, "Dictation", ime::toggleSpeech);
        emojiMic.setVisibility(ime.privateInput() ? GONE : VISIBLE);
        glass.rowItem(emojiFooter, emojiMic, landscape ? 28 : 36, 1f, 0);
        addView(emojiFooter, -1, glass.dp(landscape ? 28 : 36));
        setVisibility(GONE);
    }

    boolean isOpen() { return mode != Mode.NONE; }
    boolean searching() { return isOpen() && searching; }
    record Search(Mode mode, String query, boolean french, boolean stickers) {}

    Search saveSearch() {
        return searching() ? new Search(mode, query.toString(), french, stickers) : null;
    }

    void restoreSearch(Search state) {
        if (state.equals(saveSearch())) return;
        open(state.mode());
        french = state.french();
        stickers = state.stickers();
        toggleSearch();
        append(state.query());
    }

    boolean showingEmoji() { return mode == Mode.EMOJI; }
    boolean canSearch() { return mode == Mode.DICTIONARY || mode == Mode.EMOJI || (mode == Mode.MEDIA && !favourites); }
    String title() {
        return switch (mode) {
            case EMOJI -> "Emoji";
            case MEDIA -> "GIFs & stickers";
            case CLIPBOARD -> "Clipboard";
            case DICTIONARY -> "Dictionary";
            default -> "";
        };
    }

    void openEmoji() {
        if (mode == Mode.EMOJI && searching) toggleSearch();
        else open(Mode.EMOJI);
    }

    void open(Mode requested) {
        ime.transitionPanel(() -> {
            reset();
            if (requested == Mode.NONE) return;
            ime.flush(false);
            mode = requested;
            french = false;
            favourites = false;
            stickers = false;
            page = 0;
            mediaSegmentBar.setSelectedIndex(0, false);
            setVisibility(VISIBLE);
            render();
        });
    }

    void reset() {
        dismissMediaPreview();
        version++;
        mode = Mode.NONE;
        searching = false;
        query.setLength(0);
        submittedQuery = "";
        results.removeAllViews();
        emojiMatches = List.of();
        emojiColumns.removeAllViews();
        setVisibility(GONE);
    }

    void toggleSearch() {
        if (!canSearch()) return;
        ime.transitionPanel(() -> {
            searching = !searching;
            showQuery();
            updateChromeVisibility();
            if (showingEmoji()) renderEmojiGrid();
            else if (mode == Mode.MEDIA && searching) renderMediaSearchChips();
            else if (mode == Mode.MEDIA) render();
        });
    }

    void append(String text) {
        if (query.length() + text.length() > 80) return;
        query.append(text);
        queryChanged();
    }

    void appendDictation(String text) {
        if (searching) append(dictationSuffix(text));
    }

    private String dictationSuffix(String text) {
        boolean separator = query.length() > 0 && !Character.isWhitespace(query.charAt(query.length() - 1));
        return separator ? " " + text : text;
    }

    void erase() {
        if (query.length() == 0) return;
        query.setLength(query.offsetByCodePoints(query.length(), -1));
        queryChanged();
    }

    private void queryChanged() {
        if (mode != Mode.MEDIA) {
            page = 0;
            render();
        } else if (!submittedQuery.isEmpty() && !submittedQuery.equals(query.toString().strip())) {
            submittedQuery = "";
            render();
        } else {
            showQuery();
        }
    }

    void submit() {
        if (mode != Mode.MEDIA) { toggleSearch(); return; }
        String value = query.toString().strip();
        if (value.isEmpty()) return;
        submittedQuery = value;
        if (searching) toggleSearch();
        scroll.scrollTo(0, 0);
        final int request = ++version;
        final boolean type = stickers;
        boolean frenchLocale = ime.languageLabel().equals("FR");
        results.removeAllViews();
        message("Searching…");
        ime.mediaWorker.execute(() -> {
            try {
                var found = ime.media.search(value, type, frenchLocale);
                ime.post(() -> {
                    if (request != version) return;
                    replaceResults(() -> {
                        if (found.isEmpty()) message("No results");
                        else showMedia(List.of(), found, Map.of());
                    });
                });
            } catch (Exception failure) {
                ime.post(() -> { if (request == version) error("Search failed. Check your connection and media settings."); });
            }
        });
    }

    private void render() {
        final int request = ++version;
        scroll.scrollTo(0, 0);
        showQuery();
        updateChromeVisibility();
        tabs.removeAllViews();
        if (mode == Mode.CLIPBOARD || mode == Mode.MEDIA) results.removeAllViews();
        switch (mode) {
            case EMOJI -> emoji(request);
            case DICTIONARY -> dictionary(request);
            case CLIPBOARD -> clipboard();
            case MEDIA -> media(request);
            default -> { }
        }
    }

    private void updateChromeVisibility() {
        scroll.setVisibility(showingEmoji() ? GONE : VISIBLE);
        emojiScroll.setVisibility(showingEmoji() ? VISIBLE : GONE);
        tabScroll.setVisibility(showingEmoji() || mode == Mode.MEDIA || searching ? GONE : VISIBLE);
        mediaBar.setVisibility(mode == Mode.MEDIA && !searching ? VISIBLE : GONE);
        emojiCategories.setVisibility(showingEmoji() && !searching ? VISIBLE : GONE);
        emojiFooter.setVisibility(showingEmoji() && !searching ? VISIBLE : GONE);
        if (emojiMic != null) {
            boolean listening = ime.isDictating();
            emojiMic.setVisibility(ime.privateInput() ? GONE : VISIBLE);
            emojiMic.setImageResource(listening ? R.drawable.keyboard_stop : R.drawable.keyboard_mic);
            emojiMic.setContentDescription(listening ? "Stop dictation" : "Dictation");
        }
    }

    private void renderMediaSearchChips() {
        results.removeAllViews();
        var strip = new HorizontalScrollView(ime);
        strip.setHorizontalScrollBarEnabled(false);
        var row = new LinearLayout(ime);
        row.setOrientation(HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(glass.dp(4), glass.dp(1), glass.dp(4), glass.dp(1));
        for (String term : List.of("laugh", "wave", "happy", "thanks", "thumbs up", "party")) {
            var chip = glass.action(term, "Search " + term, () -> {
                query.setLength(0);
                query.append(term);
                submit();
            });
            glass.capsulePill(chip, true);
            chip.setTextSize(12.5f);
            chip.setPadding(glass.dp(12), 0, glass.dp(12), 0);
            var cp = new LayoutParams(-2, glass.dp(29));
            cp.setMarginEnd(glass.dp(6));
            row.addView(chip, cp);
        }
        strip.addView(row, -2, -2);
        results.addView(strip, -1, -2);
    }

    private void replaceResults(Runnable content) {
        ime.transitionResults(() -> {
            results.removeAllViews();
            content.run();
        });
    }

    void showQuery() {
        boolean searchable = canSearch();
        queryRow.setVisibility(searchable ? VISIBLE : GONE);
        queryCapsule.setVisibility(searchable ? VISIBLE : GONE);
        clearQuery.setVisibility(searchable && query.length() > 0 ? VISIBLE : GONE);
        dismissSearch.setVisibility(searchable && searching ? VISIBLE : GONE);
        if (emojiMic != null) {
            boolean listening = ime.isDictating();
            emojiMic.setImageResource(listening ? R.drawable.keyboard_stop : R.drawable.keyboard_mic);
            emojiMic.setContentDescription(listening ? "Stop dictation" : "Dictation");
        }
        String hint = switch (mode) {
            case MEDIA -> ime.media.configured() ? "Search KLIPY" : stickers ? "Search stickers" : "Search GIFs";
            case DICTIONARY -> "Look up one word";
            default -> "Search emoji";
        };
        boolean listening = searching && ime.isDictating();
        boolean empty = query.length() == 0;
        String draft = listening ? ime.speechDraft() : "";
        CharSequence label = empty ? hint : query.toString();
        if (!draft.isEmpty()) {
            var preview = new SpannableString(dictationSuffix(draft));
            preview.setSpan(new ForegroundColorSpan(glass.dim), 0, preview.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            label = TextUtils.concat(query.toString(), preview);
        }
        queryView.setText(label);
        queryView.setTextColor(empty ? glass.dim : glass.ink);
        queryView.setContentDescription(empty && draft.isEmpty() ? hint : hint + ", " + label);
    }

    private void dictionary(int request) {
        tab(french ? "French → English" : "English → French", () -> { french = !french; render(); });
        tab("Clear", () -> { query.setLength(0); render(); });
        tab("FreeDict", () -> ime.toast("Offline bilingual data by FreeDict"));
        String word = query.toString().strip();
        if (word.isEmpty()) {
            results.removeAllViews();
            message("Tap a translation to insert it.");
            return;
        }
        if (!word.matches("[\\p{L}\\p{M}]+(?:['’-][\\p{L}\\p{M}]+)*")) {
            results.removeAllViews();
            message("Enter a single word.");
            return;
        }
        final boolean direction = french;
        ime.toolsWorker.execute(() -> {
            try {
                var entries = ime.data.translate(direction, word);
                ime.post(() -> {
                    if (request != version) return;
                    replaceResults(() -> {
                        if (entries.isEmpty()) message("No entry for " + word);
                        for (var entry : entries) {
                            String label = entry.partOfSpeech().isEmpty() ? entry.text()
                                    : entry.text() + "  ·  " + entry.partOfSpeech();
                            result(label, () -> { if (request == version) ime.insertTranslation(entry.text()); });
                        }
                    });
                });
            } catch (java.io.IOException exception) {
                ime.post(() -> { if (request == version) error("Dictionary data unavailable"); });
            }
        });
    }

    private void emoji(int request) {
        if (!searching) {
            emojiCategories.removeAllViews();
            int badgeSize = glass.dp(getResources().getConfiguration().orientation ==
                    android.content.res.Configuration.ORIENTATION_LANDSCAPE ? 22 : 26);
            for (int i = 0; i < GROUPS.size(); i++) {
                String group = GROUPS.get(i);
                boolean active = group.equals(emojiGroup);
                var button = glass.action(GROUP_ICONS.get(i), group, () -> {
                    emojiGroup = group;
                    query.setLength(0);
                    render();
                });
                glass.settingsControl(button, false);
                button.setTextSize(15.5f);
                button.setTextColor(active ? glass.ink : glass.dim);
                button.setSelected(active);
                if (active) {
                    var circle = new GradientDrawable();
                    circle.setShape(GradientDrawable.OVAL);
                    circle.setColor(glass.dark ? 0xff46464a : 0xffd5d5da);
                    var holder = new FrameLayout(ime);
                    holder.addView(button, new FrameLayout.LayoutParams(badgeSize, badgeSize, Gravity.CENTER));
                    button.setBackground(circle);
                    button.setPadding(0, 0, 0, 0);
                    emojiCategories.addView(holder, new LayoutParams(0, -1, 1));
                } else {
                    button.setPadding(0, 0, 0, 0);
                    emojiCategories.addView(button, new LayoutParams(0, -1, 1));
                }
            }
            var delete = glass.action("", "Delete", ime::delete);
            delete.showGlyph(R.drawable.keyboard_delete, glass.ink);
            glass.settingsControl(delete, false);
            delete.setPadding(0, 0, 0, 0);
            emojiCategories.addView(delete, new LayoutParams(glass.dp(38), -1));
        }
        String search = query.toString().strip().toLowerCase(Locale.ROOT);
        String group = emojiGroup;
        var recents = List.copyOf(recentEmoji);
        ime.toolsWorker.execute(() -> {
            if (request != version) return;
            try {
                var items = ime.data.emoji();
                var tones = ime.data.emojiSkinTones();
                var filtered = new ArrayList<KeyboardData.Emoji>();
                var font = new android.graphics.Paint();
                if (search.isEmpty() && group.equals("Recent")) {
                    for (String symbol : recents) {
                        for (var item : items) if (item.symbol().equals(symbol) && font.hasGlyph(symbol)) {
                            filtered.add(item);
                            break;
                        }
                    }
                } else {
                    for (var item : items) {
                        boolean match = search.isEmpty() ? item.group().equals(group)
                                : item.name().toLowerCase(Locale.ROOT).contains(search);
                        if (!match || !font.hasGlyph(item.symbol())) continue;
                        var choices = tones.get(item.symbol());
                        if (choices == null) {
                            filtered.add(item);
                            continue;
                        }
                        var base = choices.get(0);
                        if (item.equals(base)) {
                            String preferred = ime.prefs.getString("emoji_tone:" + base.symbol(), base.symbol());
                            filtered.add(choices.stream()
                                    .filter(choice -> choice.symbol().equals(preferred) && font.hasGlyph(preferred))
                                    .findFirst().orElse(base));
                        } else if (!search.isEmpty() && !base.name().contains(search)) {
                            filtered.add(item);
                        }
                    }
                }
                ime.post(() -> {
                    if (request != version) return;
                    emojiMatches = filtered;
                    emojiTones = tones;
                    ime.transitionResults(this::renderEmojiGrid);
                });
            } catch (java.io.IOException exception) {
                ime.post(() -> {
                    if (request != version) return;
                    emojiMatches = List.of();
                    renderEmojiGrid();
                    if (emojiColumns.getChildAt(0) instanceof TextView empty) {
                        empty.setText("Emoji data unavailable");
                    }
                });
            }
        });
    }

    private int emojiRows() {
        if (searching) return 1;
        boolean landscape = getResources().getConfiguration().orientation ==
                android.content.res.Configuration.ORIENTATION_LANDSCAPE;
        return landscape ? 3 : 4;
    }

    private int emojiCellHeight() {
        boolean landscape = getResources().getConfiguration().orientation ==
                android.content.res.Configuration.ORIENTATION_LANDSCAPE;
        int rows = emojiRows();
        int available = emojiScroll.getHeight();
        if (available <= 0) {
            int total = ime.standardContentHeightPx();
            int queryH = glass.dp(landscape ? 34 : 38);
            int chromeH = searching ? glass.dp(landscape ? 112 : 200) : glass.dp(landscape ? 54 : 68);
            available = Math.max(glass.dp(28), total - queryH - chromeH);
        }
        return Math.max(glass.dp(landscape ? 24 : 34), available / rows);
    }

    private void renderEmojiGrid() {
        emojiScroll.scrollTo(0, 0);
        emojiColumns.removeAllViews();
        emojiShown = 0;
        if (searching && query.toString().isBlank()) {
            var hint = glass.text("Type to search emoji", 13.5f);
            hint.setTextColor(glass.dim);
            hint.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
            hint.setPadding(glass.dp(16), 0, 0, 0);
            emojiColumns.addView(hint, -2, -1);
            return;
        }
        if (emojiMatches.isEmpty()) {
            var empty = glass.text(query.length() == 0 ? "No recent emoji" : "No emoji found", 14);
            empty.setTextColor(glass.dim);
            empty.setPadding(glass.dp(12), 0, 0, 0);
            emojiColumns.addView(empty, -2, -1);
        } else {
            appendEmoji();
        }
    }

    private void appendEmoji() {
        int rows = emojiRows();
        int height = emojiCellHeight();
        boolean landscape = getResources().getConfiguration().orientation ==
                android.content.res.Configuration.ORIENTATION_LANDSCAPE;
        int screenWidth = getResources().getConfiguration().screenWidthDp;
        int width = glass.dp(Math.max(38, Math.min(landscape ? 48 : 52, screenWidth / 7.5f)));
        int glyphSize = landscape ? 21 : (searching ? 24 : 28);
        int request = version;
        int end = Math.min(emojiShown + rows * 24, emojiMatches.size());
        while (emojiShown < end) {
            var column = new LinearLayout(ime);
            column.setOrientation(VERTICAL);
            emojiColumns.addView(column, width, -1);
            for (int i = 0; i < rows && emojiShown < end; i++) {
                int index = emojiShown++;
                var item = emojiMatches.get(index);
                var button = glass.action(item.symbol(), item.name(), () -> {
                    if (request == version) pickEmoji(emojiMatches.get(index).symbol());
                });
                button.setTypeface(android.graphics.Typeface.DEFAULT);
                button.setFontVariationSettings(null);
                var choices = emojiTones.getOrDefault(item.symbol(), List.of()).stream()
                        .filter(choice -> button.getPaint().hasGlyph(choice.symbol()))
                        .collect(java.util.stream.Collectors.toList());
                if (choices.size() > 1) {
                    ime.bindEmojiAlternates(button, choices, symbol -> {
                        if (request != version) return;
                        var selection = choices.stream().filter(choice -> choice.symbol().equals(symbol))
                                .findFirst().orElse(item);
                        emojiMatches.set(index, selection);
                        button.setText(selection.symbol());
                        button.setContentDescription(selection.name());
                        pickEmoji(selection.symbol());
                    });
                }
                button.setTextSize(glyphSize);
                button.setIncludeFontPadding(false);
                glass.settingsControl(button, false);
                button.setPadding(0, 0, 0, 0);
                column.addView(button, -1, height);
            }
        }
    }

    private void pickEmoji(String symbol) {
        recentEmoji.remove(symbol);
        recentEmoji.add(0, symbol);
        if (recentEmoji.size() > 32) recentEmoji.remove(32);
        var changes = ime.prefs.edit().putString("emoji_recents", String.join("\t", recentEmoji));
        var choices = emojiTones.get(symbol);
        if (choices != null) {
            String base = choices.get(0).symbol();
            if (base.equals(symbol)) changes.remove("emoji_tone:" + base);
            else changes.putString("emoji_tone:" + base, symbol);
        }
        changes.apply();
        ime.insertFromPanel(symbol, false);
        if (searching) toggleSearch();
        else if (emojiGroup.equals("Recent")) render();
    }

    void refreshClipboard() {
        if (mode == Mode.CLIPBOARD) ime.transitionResults(this::render);
    }

    private void clipboard() {
        var clips = ime.clips();
        if (!ime.prefs.getBoolean("clipboard",false)) {
            message("Clipboard history is off.");
            result("Enable on this device", () -> {
                ime.prefs.edit().putBoolean("clipboard",true).apply();
                render();
            });
            return;
        }
        tab("Clear history", () -> { ime.clearClips(); render(); });
        if (clips.isEmpty()) message("Text copied while the keyboard is open appears here.");
        for (String clip : clips) result(clip, () -> ime.insertFromPanel(clip));
    }

    private void media(int request) {
        if (searching) {
            renderMediaSearchChips();
            return;
        }
        int targetIndex = favourites ? 2 : (stickers ? 1 : 0);
        if (mediaSegmentBar.selectedIndex() != targetIndex) {
            mediaSegmentBar.setSelectedIndex(targetIndex, false);
        }

        if (favourites) {
            var all = ime.media.favourites();
            if (all.isEmpty()) { message("Import an image or tap the star on an online result."); return; }
            page = Math.min(page, (all.size()-1)/21);
            int pages = (all.size()+20)/21;
            var saved = all.subList(page*21, Math.min(all.size(), (page+1)*21));
            showMedia(saved, List.of(), Map.of());
            if (pages > 1) paginationFooter(pages);
            if (saved.stream().noneMatch(item -> item.file().isEmpty())) return;
            ime.mediaWorker.execute(() -> {
                try {
                    var remote = ime.media.restore(saved);
                    ime.post(() -> {
                        if (request != version) return;
                        replaceResults(() -> {
                            showMedia(saved, List.of(), remote);
                            if (pages > 1) paginationFooter(pages);
                        });
                    });
                } catch (Exception ignored) {
                    ime.post(() -> { if (request == version) message("Online favourites are unavailable."); });
                }
            });
        } else {
            if (ime.media.configured()) message("Search KLIPY to find " + (stickers ? "stickers." : "GIFs."));
            else message("Try laugh, wave, or happy. " + ReactionCatalogue.CREDIT);
        }
    }

    private void paginationFooter(int pages) {
        var footer = new LinearLayout(ime);
        footer.setOrientation(HORIZONTAL);
        footer.setGravity(Gravity.CENTER);
        footer.setPadding(glass.dp(6), glass.dp(8), glass.dp(6), glass.dp(4));

        var prev = glass.action("‹ Previous", "Previous page", () -> {
            if (page > 0) { page--; render(); }
        });
        prev.setEnabled(page > 0);
        prev.setAlpha(page > 0 ? 1f : 0.42f);
        prev.setPadding(glass.dp(12), 0, glass.dp(12), 0);
        prev.setTextSize(12.5f);
        glass.capsulePill(prev, true);
        footer.addView(prev, new LayoutParams(-2, glass.dp(32)));

        var label = glass.text("Page " + (page + 1) + " / " + pages, 12);
        label.setTextColor(glass.dim);
        glass.font(label, 500, 12);
        label.setPadding(glass.dp(12), 0, glass.dp(12), 0);
        footer.addView(label, new LayoutParams(-2, -2));

        var next = glass.action("Next ›", "Next page", () -> {
            if (page < pages - 1) { page++; render(); }
        });
        next.setEnabled(page < pages - 1);
        next.setAlpha(page < pages - 1 ? 1f : 0.42f);
        next.setPadding(glass.dp(12), 0, glass.dp(12), 0);
        next.setTextSize(12.5f);
        glass.capsulePill(next, true);
        footer.addView(next, new LayoutParams(-2, glass.dp(32)));

        results.addView(footer, -1, -2);
    }

    private void selectMedia(boolean saved, boolean stickersOnly) {
        if (favourites == saved && stickers == stickersOnly) return;
        ime.transitionPanel(() -> {
            favourites = saved;
            page = 0;
            stickers = stickersOnly;
            searching = false;
            query.setLength(0);
            submittedQuery = "";
            render();
        });
    }

    private void showMedia(List<MediaShelf.Favourite> saved, List<MediaShelf.Remote> remote,
                           Map<String, MediaShelf.Remote> restored) {
        final int revision = version;
        if (remote.stream().anyMatch(item -> !ReactionCatalogue.downloadable(item.id())) || !restored.isEmpty()) {
            creditLine("Powered by KLIPY");
        }
        if (remote.stream().anyMatch(item -> ReactionCatalogue.downloadable(item.id())) ||
                saved.stream().anyMatch(item -> ReactionCatalogue.downloadable(item.id()))) {
            creditLine(ReactionCatalogue.CREDIT);
        }
        LinearLayout row = null;
        int idx = 0;
        for (var item : saved) {
            if (idx++ % 3 == 0) row = line();
            tile(row, item, restored.get(item.id()), revision);
        }
        for (var item : remote) {
            if (idx++ % 3 == 0) row = line();
            tile(row, null, item, revision);
        }
        while (row != null && idx % 3 != 0) {
            idx++;
            var spacer = new View(ime);
            var params = new LinearLayout.LayoutParams(0, 1, 1);
            params.setMargins(glass.dp(3), glass.dp(3), glass.dp(3), glass.dp(3));
            row.addView(spacer, params);
        }
    }

    private void creditLine(String label) {
        var item = glass.text(label, 11.5f);
        item.setTextColor(glass.dim);
        glass.font(item, 470, 12);
        item.setPadding(glass.dp(8), glass.dp(3), glass.dp(8), glass.dp(3));
        results.addView(item, -1, -2);
    }

    private void tile(LinearLayout row, MediaShelf.Favourite saved, MediaShelf.Remote remote, int revision) {
        boolean landscape = getResources().getConfiguration().orientation ==
                android.content.res.Configuration.ORIENTATION_LANDSCAPE;
        var card = new LinearLayout(ime);
        card.setOrientation(VERTICAL);
        var params = new LinearLayout.LayoutParams(0, -2, 1);
        params.setMargins(glass.dp(3), glass.dp(3), glass.dp(3), glass.dp(3));
        row.addView(card, params);
        String title = saved == null ? remote.title() : saved.title();

        int stageRadius = glass.dp(14);
        var stage = new FrameLayout(ime);
        var stageBg = new GradientDrawable();
        stageBg.setColor(glass.dark ? 0xff2a2a2d : 0xfff6f6f8);
        stageBg.setCornerRadius(stageRadius);
        stageBg.setStroke(glass.dp(0.75f), glass.dark ? 0xff3d3d42 : 0xffdcdce0);
        stage.setBackground(stageBg);
        var rippleMask = new GradientDrawable();
        rippleMask.setColor(0xffffffff);
        rippleMask.setCornerRadius(stageRadius);
        stage.setForeground(new RippleDrawable(
                ColorStateList.valueOf(glass.dark ? 0x1fffffff : 0x12000000), null, rippleMask));
        stage.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), stageRadius);
            }
        });
        stage.setClipToOutline(true);

        var picture = new ImageView(ime);
        picture.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int pad = glass.dp(6);
        picture.setPadding(pad, pad, pad, pad);
        picture.setContentDescription(title);
        stage.addView(picture, new FrameLayout.LayoutParams(-1, -1));

        boolean active = saved != null || ime.media.favourite(remote);
        var starHit = new FrameLayout(ime);
        starHit.setContentDescription(active ? "Remove favourite" : "Add favourite");
        starHit.setClickable(true);
        starHit.setFocusable(true);
        var badge = new FrameLayout(ime);
        var badgeBg = new GradientDrawable();
        badgeBg.setShape(GradientDrawable.OVAL);
        badgeBg.setColor(glass.dark ? 0xc01d1d20 : 0xdeffffff);
        badgeBg.setStroke(glass.dp(0.75f), glass.dark ? 0x55ffffff : 0x22000000);
        badge.setBackground(badgeBg);
        var starIcon = new ImageView(ime);
        starIcon.setImageResource(active ? R.drawable.ic_star_filled : R.drawable.ic_star_outline);
        starIcon.setImageTintList(ColorStateList.valueOf(active ? glass.ink : glass.dim));
        badge.addView(starIcon, new FrameLayout.LayoutParams(glass.dp(14), glass.dp(14), Gravity.CENTER));
        var badgeParams = new FrameLayout.LayoutParams(glass.dp(26), glass.dp(26), Gravity.TOP | Gravity.END);
        badgeParams.setMargins(0, glass.dp(5), glass.dp(5), 0);
        starHit.addView(badge, badgeParams);
        stage.addView(starHit, new FrameLayout.LayoutParams(glass.dp(36), glass.dp(36), Gravity.TOP | Gravity.END));

        card.addView(stage, new LayoutParams(-1, glass.dp(landscape ? 56 : 82)));

        var caption = glass.text(title, 11.5f);
        caption.setTextColor(glass.dim);
        glass.font(caption, 470, 12);
        caption.setSingleLine(true);
        caption.setEllipsize(TextUtils.TruncateAt.END);
        caption.setGravity(Gravity.CENTER);
        caption.setPadding(glass.dp(2), glass.dp(3), glass.dp(2), glass.dp(2));
        card.addView(caption, -1, -2);

        OnClickListener sendClick = view -> send(saved, remote);
        card.setOnClickListener(sendClick);
        stage.setOnClickListener(sendClick);
        boolean local = saved != null && !saved.file().isEmpty();
        if (local ? List.of("image/gif", "image/webp").contains(MediaShelf.mime(saved.file()))
                : remote != null && (remote.formats().containsKey("gif") || remote.formats().containsKey("webp"))) {
            OnLongClickListener previewClick = view -> {
                previewMedia(stage, saved, remote, title);
                return true;
            };
            card.setOnLongClickListener(previewClick);
            stage.setOnLongClickListener(previewClick);
        }

        starHit.setOnClickListener(view -> {
            if (saved != null && !saved.file().isEmpty()) {
                showRemoveFavouriteCard(saved);
            } else if (saved != null) {
                ime.media.remove(saved);
                render();
            } else {
                starHit.setEnabled(false);
                ime.mediaWorker.execute(() -> {
                    try {
                        ime.media.toggle(remote);
                        boolean state = ime.media.favourite(remote);
                        ime.post(() -> {
                            if (revision != version) return;
                            starIcon.setImageResource(state ? R.drawable.ic_star_filled : R.drawable.ic_star_outline);
                            starIcon.setImageTintList(ColorStateList.valueOf(state ? glass.ink : glass.dim));
                            starHit.setContentDescription(state ? "Remove favourite" : "Add favourite");
                            starHit.setEnabled(true);
                        });
                    } catch (java.io.IOException failure) {
                        ime.post(() -> {
                            if (revision != version) return;
                            starHit.setEnabled(true);
                            ime.toast("Could not save favourite. Check the connection and available space.");
                        });
                    }
                });
            }
        });

        if ((saved == null || saved.file().isEmpty()) && remote == null) return;
        ime.mediaWorker.execute(() -> {
            if (revision != version) return;
            try {
                var preview = ime.media.preview(saved, remote, glass.dp(136));
                ime.post(() -> {
                    if (revision != version || preview == null || picture.getParent() == null) return;
                    picture.setImageBitmap(preview);
                });
            } catch (Exception ignored) { }
        });
    }

    private void showRemoveFavouriteCard(MediaShelf.Favourite saved) {
        version++;
        results.removeAllViews();
        var card = new LinearLayout(ime);
        card.setOrientation(VERTICAL);
        var bg = new GradientDrawable();
        bg.setColor(glass.dark ? 0xff2c2c30 : 0xffffffff);
        bg.setCornerRadius(glass.dp(14));
        bg.setStroke(glass.dp(0.75f), glass.dark ? 0xff45454b : 0xffd5d5da);
        card.setBackground(bg);
        int pad = glass.dp(14);
        card.setPadding(pad, pad, pad, pad);

        var prompt = glass.text("Remove “" + saved.title() + "”?", 14);
        glass.font(prompt, 560, 14);
        prompt.setGravity(Gravity.START);
        prompt.setPadding(0, 0, 0, glass.dp(12));
        card.addView(prompt, -1, -2);

        var actions = new LinearLayout(ime);
        actions.setOrientation(HORIZONTAL);
        var cancel = glass.action("Cancel", null, this::render);
        glass.capsulePill(cancel, false);
        cancel.setTextSize(13.5f);
        var cancelParams = new LayoutParams(0, glass.dp(36), 1);
        cancelParams.setMarginEnd(glass.dp(6));
        actions.addView(cancel, cancelParams);

        var remove = glass.action("Remove", "Remove " + saved.title(), () -> {
            ime.media.remove(saved);
            render();
        });
        glass.capsulePill(remove, true);
        remove.setTextSize(13.5f);
        glass.font(remove, 590, 14);
        var removeParams = new LayoutParams(0, glass.dp(36), 1);
        removeParams.setMarginStart(glass.dp(6));
        actions.addView(remove, removeParams);

        card.addView(actions, -1, -2);
        var cardParams = new LayoutParams(-1, -2);
        cardParams.setMargins(glass.dp(6), glass.dp(8), glass.dp(6), glass.dp(8));
        results.addView(card, cardParams);
    }

    private void previewMedia(View anchor, MediaShelf.Favourite saved, MediaShelf.Remote remote, String title) {
        dismissMediaPreview();
        var box = new LinearLayout(ime);
        box.setOrientation(VERTICAL);
        int inset = glass.dp(10);
        box.setPadding(inset, inset, inset, inset);

        int imgRadius = glass.dp(16);
        var frame = new FrameLayout(ime);
        var frameBg = new GradientDrawable();
        frameBg.setColor(glass.dark ? 0xff222225 : 0xfff3f3f5);
        frameBg.setCornerRadius(imgRadius);
        frame.setBackground(frameBg);
        frame.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), imgRadius);
            }
        });
        frame.setClipToOutline(true);

        var image = new ImageView(ime);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        image.setPadding(glass.dp(6), glass.dp(6), glass.dp(6), glass.dp(6));
        image.setContentDescription(title);
        frame.addView(image, new FrameLayout.LayoutParams(-1, -1));
        box.addView(frame, -1, glass.dp(156));

        var status = glass.text("Loading preview…", 14);
        glass.font(status, 580, 14);
        status.setSingleLine(true);
        status.setEllipsize(TextUtils.TruncateAt.END);
        status.setPadding(glass.dp(4), glass.dp(8), glass.dp(4), glass.dp(8));
        box.addView(status, -1, -2);

        var insert = glass.action("Insert", "Insert " + title, () -> {
            dismissMediaPreview();
            send(saved, remote);
        });
        glass.capsulePill(insert, true);
        insert.setTextSize(14);
        glass.font(insert, 580, 14);
        box.addView(insert, -1, glass.dp(38));

        int width = Math.min(glass.dp(224), getWidth());
        int height = glass.dp(228) + 2 * inset;
        var popupFace = glass.popupFace();
        popupFace.setColor(glass.dark ? 0xff262629 : 0xfffafafa);
        var popup = new PopupWindow(box, width, height, true);
        popup.setBackgroundDrawable(popupFace);
        popup.setInputMethodMode(PopupWindow.INPUT_METHOD_NOT_NEEDED);
        popup.setOutsideTouchable(true);
        popup.setElevation(glass.dp(10));
        popup.setOnDismissListener(() -> {
            if (image.getDrawable() instanceof AnimatedImageDrawable animated) animated.stop();
            image.setImageDrawable(null);
            if (mediaPreview == popup) mediaPreview = null;
        });
        mediaPreview = popup;
        popup.showAsDropDown(anchor, (anchor.getWidth() - width) / 2, -anchor.getHeight() - height - inset);
        int pixels = glass.dp(156);
        ime.mediaWorker.execute(() -> {
            try {
                var drawable = ime.media.animatedPreview(saved, remote, pixels);
                ime.post(() -> {
                    if (mediaPreview != popup) return;
                    image.setImageDrawable(drawable);
                    status.setText(drawable == null ? "Preview unavailable" : title);
                    if (drawable instanceof AnimatedImageDrawable animated) animated.start();
                });
            } catch (java.io.IOException | RuntimeException failure) {
                ime.post(() -> { if (mediaPreview == popup) status.setText("Preview unavailable"); });
            }
        });
    }

    private void dismissMediaPreview() {
        if (mediaPreview != null) mediaPreview.dismiss();
    }

    @Override protected void onDetachedFromWindow() {
        dismissMediaPreview();
        super.onDetachedFromWindow();
    }

    private void send(MediaShelf.Favourite saved, MediaShelf.Remote remote) {
        var attachment = saved != null && !saved.file().isEmpty() ? ime.media.attachment(saved)
                : remote != null ? ime.media.attachment(remote, ime::accepts) : null;
        if (attachment != null && ime.insertMedia(attachment)) {
            if (remote != null) trackShare(remote);
            open(Mode.NONE);
        } else if (remote != null && remote.link() != null) {
            ime.transitionResults(() -> {
                var previous = results.findViewWithTag("mediaLink");
                if (previous != null) results.removeView(previous);
                var link = result("Insert link to " + remote.title(), () -> {
                    ime.insertFromPanel(remote.link().toString());
                    trackShare(remote);
                }, 0);
                link.setTag("mediaLink");
                scroll.scrollTo(0, 0);
            });
            ime.toast("This text field cannot attach that image. You can insert its link.");
        } else {
            ime.toast(remote == null && saved != null && saved.file().isEmpty()
                    ? "This online favourite is unavailable" : "This text field does not accept this image type");
        }
    }

    private void trackShare(MediaShelf.Remote remote) {
        if (ReactionCatalogue.downloadable(remote.id())) return;
        ime.mediaWorker.execute(() -> {
            try { ime.media.registerShare(remote); }
            catch (java.io.IOException ignored) { }
        });
    }

    private KeyButton tab(String label, Runnable action) {
        var item = glass.action(label, null, action);
        item.setPadding(glass.dp(14), 0, glass.dp(14), 0);
        item.setTextSize(13);
        glass.capsulePill(item, true);
        var params = new LayoutParams(-2, glass.dp(34));
        params.setMargins(glass.dp(3), glass.dp(3), glass.dp(3), glass.dp(3));
        tabs.addView(item, params);
        return item;
    }

    private LinearLayout line() {
        var row = new LinearLayout(ime);
        row.setGravity(Gravity.CENTER);
        results.addView(row, -1, -2);
        return row;
    }

    private void result(String label, Runnable action) {
        result(label, action, -1);
    }

    private KeyButton result(String label, Runnable action, int position) {
        var item = glass.action(label, null, action);
        item.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        item.setPadding(glass.dp(12),0,glass.dp(12),0);
        item.setSingleLine(true);
        item.setEllipsize(TextUtils.TruncateAt.END);
        var params = new LayoutParams(-1, glass.dp(41));
        params.setMargins(glass.dp(2),glass.dp(2),glass.dp(2),glass.dp(2));
        results.addView(item, position, params);
        return item;
    }

    private void error(String status) {
        replaceResults(() -> message(status));
    }

    private void message(String label) {
        var item = glass.text(label,13);
        item.setTextColor(glass.dim);
        item.setPadding(glass.dp(9),glass.dp(6),glass.dp(9),glass.dp(6));
        results.addView(item, -1, -2);
    }
}
