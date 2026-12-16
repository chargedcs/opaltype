// SPDX-License-Identifier: Unlicense
package dev.opaltype;

import android.content.res.ColorStateList;
import android.graphics.drawable.AnimatedImageDrawable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.View;
import android.widget.HorizontalScrollView;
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
    private final LinearLayout results;
    private final ScrollView scroll;
    private final TextView queryView;
    private final HorizontalScrollView emojiScroll;
    private final LinearLayout emojiColumns;
    private final LinearLayout emojiCategories;
    private final LinearLayout emojiFooter;
    private final View finishEmojiSearch;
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
        setPadding(glass.dp(2), 0, glass.dp(2), 0);

        tabs = new LinearLayout(ime);
        var tabScroll = new HorizontalScrollView(ime);
        tabScroll.setHorizontalScrollBarEnabled(false);
        tabScroll.addView(tabs, -2, -2);
        addView(tabScroll, -1, -2);

        queryView = glass.text("", 15);
        queryView.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        queryView.setPadding(glass.dp(10), 0, glass.dp(10), 0);
        queryView.setSingleLine(true);
        queryView.setEllipsize(TextUtils.TruncateAt.START);
        queryView.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.panel_search, 0, 0, 0);
        queryView.setCompoundDrawableTintList(ColorStateList.valueOf(glass.dim));
        queryView.setCompoundDrawablePadding(glass.dp(7));
        queryView.setOnClickListener(view -> { if (!searching) toggleSearch(); });
        glass.textField(queryView);
        var queryRow = new LinearLayout(ime);
        queryRow.addView(queryView, new LayoutParams(0, glass.dp(34), 1));
        finishEmojiSearch = glass.action("Done", "Hide search keyboard", this::toggleSearch);
        glass.settingsControl(finishEmojiSearch, false);
        queryRow.addView(finishEmojiSearch, glass.dp(62), glass.dp(34));
        addView(queryRow, -1, -2);

        scroll = new ScrollView(ime) {
            @Override protected void onMeasure(int widthSpec, int heightSpec) {
                int maximum = resultHeightLimit();
                if (MeasureSpec.getMode(heightSpec) != MeasureSpec.UNSPECIFIED) {
                    maximum = Math.min(maximum, MeasureSpec.getSize(heightSpec));
                }
                super.onMeasure(widthSpec, MeasureSpec.makeMeasureSpec(maximum, MeasureSpec.AT_MOST));
            }
        };
        results = new LinearLayout(ime);
        results.setOrientation(VERTICAL);
        results.setPadding(0, glass.dp(3), 0, glass.dp(4));
        scroll.addView(results, -1, -2);
        addView(scroll, -1, -2);

        emojiScroll = new HorizontalScrollView(ime);
        emojiScroll.setHorizontalScrollBarEnabled(false);
        emojiColumns = new LinearLayout(ime);
        emojiScroll.setOnScrollChangeListener((view, x, y, oldX, oldY) -> {
            if (x > oldX && x + emojiScroll.getWidth() + glass.dp(96) >= emojiColumns.getWidth()) {
                appendEmoji();
            }
        });
        emojiScroll.addView(emojiColumns, -2, -1);
        addView(emojiScroll, -1, -2);

        emojiCategories = new LinearLayout(ime);
        addView(emojiCategories, -1, glass.dp(34));
        emojiFooter = new LinearLayout(ime);
        boolean landscape = getResources().getConfiguration().orientation ==
                android.content.res.Configuration.ORIENTATION_LANDSCAPE;
        emojiFooter.setPadding(0, 0, 0, glass.dp(landscape ? 10 : 4));
        var letters = glass.action("ABC", "Return to typing", () -> open(Mode.NONE));
        glass.settingsControl(letters, false);
        emojiFooter.addView(letters, glass.dp(54), -1);
        emojiFooter.addView(new View(ime), new LayoutParams(0, -1, 1));
        var delete = glass.action("", "Delete", ime::delete);
        delete.showGlyph(R.drawable.keyboard_delete, glass.ink);
        glass.settingsControl(delete, false);
        emojiFooter.addView(delete, glass.dp(54), -1);
        addView(emojiFooter, -1, glass.dp(39));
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
            scroll.requestLayout();
            showQuery();
            if (showingEmoji()) renderEmojiGrid();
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
        scroll.setVisibility(showingEmoji() ? GONE : VISIBLE);
        emojiScroll.setVisibility(showingEmoji() ? VISIBLE : GONE);
        ((View) tabs.getParent()).setVisibility(showingEmoji() ? GONE : VISIBLE);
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

    private int resultHeightLimit() {
        boolean landscape = getResources().getConfiguration().orientation ==
                android.content.res.Configuration.ORIENTATION_LANDSCAPE;
        return glass.dp(searching ? landscape ? 70 : 111 : landscape ? 158 : 232);
    }

    private void replaceResults(Runnable content) {
        ime.transitionResults(() -> {
            results.removeAllViews();
            content.run();
        });
    }

    void showQuery() {
        queryView.setVisibility(canSearch() ? VISIBLE : GONE);
        finishEmojiSearch.setVisibility(showingEmoji() && searching ? VISIBLE : GONE);
        emojiCategories.setVisibility(showingEmoji() && !searching ? VISIBLE : GONE);
        emojiFooter.setVisibility(showingEmoji() && !searching ? VISIBLE : GONE);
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
            for (int i = 0; i < GROUPS.size(); i++) {
                String group = GROUPS.get(i);
                var button = glass.action(GROUP_ICONS.get(i), group, () -> {
                    emojiGroup = group;
                    query.setLength(0);
                    render();
                });
                glass.settingsControl(button, false);
                button.setTextSize(17);
                button.setSelected(group.equals(emojiGroup));
                if (button.isSelected()) glass.selectionPill(button, 1, 3);
                button.setPadding(0, 0, 0, 0);
                emojiCategories.addView(button, new LayoutParams(0, -1, 1));
            }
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

    private int emojiRows() { return searching ? 1 : 4; }

    private int emojiCellHeight() {
        var configuration = getResources().getConfiguration();
        return glass.dp(configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
                ? 26 : Math.max(40, Math.min(49, Math.round(configuration.screenWidthDp * .12f))));
    }

    private void renderEmojiGrid() {
        emojiScroll.scrollTo(0, 0);
        emojiColumns.removeAllViews();
        emojiShown = 0;
        var params = emojiScroll.getLayoutParams();
        params.height = searching && query.toString().isBlank() ? 0 : emojiRows() * emojiCellHeight();
        emojiScroll.setLayoutParams(params);
        if (params.height == 0) return;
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
        int screenWidth = getResources().getConfiguration().screenWidthDp;
        int width = glass.dp(Math.max(38, Math.min(height == glass.dp(26) ? 48 : 54, screenWidth / 7.7f)));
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
                button.setTextSize(height == glass.dp(26) ? 19 : 26);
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
        mediaTab("GIFs", !favourites && !stickers, () -> selectMedia(false, false));
        mediaTab("Stickers", !favourites && stickers, () -> selectMedia(false, true));
        mediaTab("Favourites", favourites, () -> selectMedia(true, false));
        tab("Import", () -> ime.launch(MediaImportActivity.class));
        if (favourites) {
            var all = ime.media.favourites();
            if (all.isEmpty()) { message("Import an image or tap the star on an online result."); return; }
            page = Math.min(page, (all.size()-1)/21);
            int pages = (all.size()+20)/21;
            var saved = all.subList(page*21, Math.min(all.size(), (page+1)*21));
            if (page > 0) tab("Previous", () -> { page--; render(); });
            if (page < pages-1) tab("Next", () -> { page++; render(); });
            showMedia(saved, List.of(), Map.of());
            if (saved.stream().noneMatch(item -> item.file().isEmpty())) return;
            ime.mediaWorker.execute(() -> {
                try {
                    var remote = ime.media.restore(saved);
                    ime.post(() -> {
                        if (request != version) return;
                        replaceResults(() -> showMedia(saved, List.of(), remote));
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

    private void mediaTab(String label, boolean selected, Runnable action) {
        var item = tab(label, action);
        item.setSelected(selected);
        glass.settingsControl(item, selected);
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
            message("Powered by KLIPY");
        }
        if (remote.stream().anyMatch(item -> ReactionCatalogue.downloadable(item.id())) ||
                saved.stream().anyMatch(item -> ReactionCatalogue.downloadable(item.id()))) {
            message(ReactionCatalogue.CREDIT);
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
    }

    private void tile(LinearLayout row, MediaShelf.Favourite saved, MediaShelf.Remote remote, int revision) {
        var card = new LinearLayout(ime);
        card.setOrientation(VERTICAL);
        var params = new LinearLayout.LayoutParams(0, -2, 1);
        params.setMargins(glass.dp(3),glass.dp(3),glass.dp(3),glass.dp(3));
        row.addView(card, params);
        String title = saved == null ? remote.title() : saved.title();
        var picture = new ImageView(ime);
        picture.setScaleType(ImageView.ScaleType.FIT_CENTER);
        picture.setBackgroundColor(glass.dark ? 0xff252525 : 0xffeeeeee);
        picture.setContentDescription(title);
        card.addView(picture, -1, glass.dp(64));
        var caption = glass.action(title, null, () -> send(saved, remote));
        caption.setSingleLine(true);
        caption.setEllipsize(TextUtils.TruncateAt.END);
        card.addView(caption, -1, glass.dp(35));
        picture.setOnClickListener(view -> send(saved, remote));
        boolean local = saved != null && !saved.file().isEmpty();
        if (local ? List.of("image/gif", "image/webp").contains(MediaShelf.mime(saved.file()))
                : remote != null && (remote.formats().containsKey("gif") || remote.formats().containsKey("webp"))) {
            picture.setOnLongClickListener(view -> {
                previewMedia(picture, saved, remote, title);
                return true;
            });
        }
        boolean active = saved != null || ime.media.favourite(remote);
        var star = glass.action(active ? "★" : "☆", active ? "Remove favourite" : "Add favourite", () -> {
            if (saved != null && !saved.file().isEmpty()) {
                version++;
                results.removeAllViews();
                message("Remove this saved image?");
                result("Remove " + saved.title(), () -> { ime.media.remove(saved); render(); });
                result("Cancel", this::render);
            } else if (saved != null) {
                ime.media.remove(saved);
                render();
            }
        });
        if (saved == null) star.setOnClickListener(view -> {
            star.setEnabled(false);
            ime.mediaWorker.execute(() -> {
                try {
                    ime.media.toggle(remote);
                    boolean state = ime.media.favourite(remote);
                    ime.post(() -> {
                        if (revision != version) return;
                        star.setText(state ? "★" : "☆");
                        star.setContentDescription(state ? "Remove favourite" : "Add favourite");
                        star.setEnabled(true);
                    });
                } catch (java.io.IOException failure) {
                    ime.post(() -> {
                        if (revision != version) return;
                        star.setEnabled(true);
                        ime.toast("Could not save favourite. Check the connection and available space.");
                    });
                }
            });
        });
        card.addView(star, -1, glass.dp(36));
        if ((saved == null || saved.file().isEmpty()) && remote == null) return;
        ime.mediaWorker.execute(() -> {
            if (revision != version) return;
            try {
                var preview = ime.media.preview(saved, remote, glass.dp(112));
                ime.post(() -> {
                    if (revision != version || preview == null || picture.getParent() == null) return;
                    picture.setImageBitmap(preview);
                });
            } catch (Exception ignored) { }
        });
    }

    private void previewMedia(View anchor, MediaShelf.Favourite saved, MediaShelf.Remote remote, String title) {
        dismissMediaPreview();
        var box = new LinearLayout(ime);
        box.setOrientation(VERTICAL);
        int inset = glass.dp(8);
        box.setPadding(inset, inset, inset, inset);
        var image = new ImageView(ime);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        image.setContentDescription(title);
        box.addView(image, -1, glass.dp(150));
        var status = glass.text("Loading preview…", 14);
        box.addView(status, -1, glass.dp(26));
        var insert = glass.action("Insert", "Insert " + title, () -> {
            dismissMediaPreview();
            send(saved, remote);
        });
        box.addView(insert, -1, glass.dp(42));

        int width = Math.min(glass.dp(220), getWidth());
        int height = glass.dp(218) + 2 * inset;
        var popup = new PopupWindow(box, width, height, true);
        popup.setBackgroundDrawable(glass.popupFace());
        popup.setInputMethodMode(PopupWindow.INPUT_METHOD_NOT_NEEDED);
        popup.setOutsideTouchable(true);
        popup.setElevation(glass.dp(8));
        popup.setOnDismissListener(() -> {
            if (image.getDrawable() instanceof AnimatedImageDrawable animated) animated.stop();
            image.setImageDrawable(null);
            if (mediaPreview == popup) mediaPreview = null;
        });
        mediaPreview = popup;
        popup.showAsDropDown(anchor, (anchor.getWidth() - width) / 2, -anchor.getHeight() - height - inset);
        int pixels = glass.dp(150);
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
        item.setPadding(glass.dp(12), 0, glass.dp(12), 0);
        var params = new LayoutParams(-2, glass.dp(40));
        params.setMargins(glass.dp(2),glass.dp(2),glass.dp(2),glass.dp(2));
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
