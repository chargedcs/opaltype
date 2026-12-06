// SPDX-License-Identifier: Unlicense
package dev.opaltype;

import android.text.TextUtils;
import android.view.Gravity;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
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
    private final StringBuilder query = new StringBuilder();
    private final ArrayList<String> recentEmoji = new ArrayList<>();
    private Mode mode = Mode.NONE;
    private boolean searching, french, stickers, favourites;
    private volatile int version;
    private int page;
    private String emojiGroup = "Smileys & Emotion";
    private static final List<String> GROUPS = List.of("Recent", "Smileys & Emotion", "People & Body",
            "Animals & Nature", "Food & Drink", "Travel & Places", "Activities", "Objects", "Symbols", "Flags");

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
        glass.textField(queryView);
        addView(queryView, -1, glass.dp(34));

        scroll = new ScrollView(ime);
        results = new LinearLayout(ime);
        results.setOrientation(VERTICAL);
        results.setPadding(0, glass.dp(3), 0, glass.dp(4));
        scroll.addView(results, -1, -2);
        addView(scroll, -1, glass.dp(230));
        setVisibility(GONE);
    }

    boolean isOpen() { return mode != Mode.NONE; }
    boolean searching() { return isOpen() && searching; }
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

    void open(Mode requested) {
        reset();
        if (requested != Mode.NONE) {
            ime.flush(false);
            mode = requested;
            searching = requested == Mode.DICTIONARY;
            favourites = requested == Mode.MEDIA;
            french = false;
            page = 0;
            setVisibility(VISIBLE);
            render();
        }
        ime.drawHeader();
        ime.refreshGrid();
    }

    void reset() {
        version++;
        mode = Mode.NONE;
        searching = false;
        query.setLength(0);
        results.removeAllViews();
        setVisibility(GONE);
    }

    void toggleSearch() {
        if (!canSearch()) return;
        searching = !searching;
        if (!searching && mode != Mode.MEDIA) query.setLength(0);
        ime.drawHeader();
        ime.refreshGrid();
        render();
    }

    void append(String text) {
        if (query.length() + text.length() > 80) return;
        query.append(text);
        showQuery();
        if (mode != Mode.MEDIA) { page = 0; render(); }
    }

    void erase() {
        if (query.length() == 0) return;
        query.setLength(query.offsetByCodePoints(query.length(), -1));
        showQuery();
        if (mode != Mode.MEDIA) { page = 0; render(); }
    }

    void submit() {
        if (mode != Mode.MEDIA) { render(); return; }
        String value = query.toString().strip();
        if (value.isEmpty()) return;
        searching = false;
        ime.drawHeader();
        ime.refreshGrid();
        configureHeight();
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
                    results.removeAllViews();
                    if (found.isEmpty()) message("No results");
                    else showMedia(List.of(), found, Map.of());
                });
            } catch (Exception failure) {
                ime.post(() -> { if (request == version) error("Search failed. Check your connection and media settings."); });
            }
        });
    }

    private void render() {
        final int request = ++version;
        configureHeight();
        showQuery();
        tabs.removeAllViews();
        results.removeAllViews();
        switch (mode) {
            case EMOJI -> emoji(request);
            case DICTIONARY -> dictionary(request);
            case CLIPBOARD -> clipboard();
            case MEDIA -> media(request);
            default -> { }
        }
    }

    private void configureHeight() {
        boolean landscape = getResources().getConfiguration().orientation ==
                android.content.res.Configuration.ORIENTATION_LANDSCAPE;
        var params = scroll.getLayoutParams();
        params.height = glass.dp(searching ? landscape ? 70 : 111 : landscape ? 158 : 232);
        scroll.setLayoutParams(params);
        scroll.scrollTo(0, 0);
    }

    private void showQuery() {
        queryView.setVisibility(searching || (mode == Mode.MEDIA && !favourites) ? VISIBLE : GONE);
        queryView.setText(query.length() == 0 ? switch (mode) {
            case MEDIA -> ime.media.configured() ? "Search KLIPY" : stickers ? "Search stickers" : "Search GIFs";
            case DICTIONARY -> "Type one word";
            default -> "Find an emoji";
        } : query.toString());
        queryView.setContentDescription(queryView.getText());
        queryView.setOnClickListener(view -> {
            if (!searching) toggleSearch();
        });
    }

    private void dictionary(int request) {
        tab(french ? "French → English" : "English → French", () -> { french = !french; render(); });
        tab("Clear", () -> { query.setLength(0); render(); });
        tab("FreeDict", () -> ime.toast("Offline bilingual data by FreeDict"));
        String word = query.toString().strip();
        if (word.isEmpty()) { message("Tap a translation to insert it."); return; }
        if (!word.matches("[\\p{L}\\p{M}]+(?:['’-][\\p{L}\\p{M}]+)*")) {
            message("Enter a single word."); return;
        }
        final boolean direction = french;
        ime.toolsWorker.execute(() -> {
            try {
                var entries = ime.data.translate(direction, word);
                ime.post(() -> {
                    if (request != version) return;
                    results.removeAllViews();
                    if (entries.isEmpty()) message("No entry for " + word);
                    for (var entry : entries) {
                        String label = entry.partOfSpeech().isEmpty() ? entry.text()
                                : entry.text() + "  ·  " + entry.partOfSpeech();
                        result(label, () -> ime.insertTranslation(entry.text()));
                    }
                });
            } catch (java.io.IOException exception) {
                ime.post(() -> { if (request == version) error("Dictionary data unavailable"); });
            }
        });
    }

    private void emoji(int request) {
        for (String group : GROUPS) {
            String label = switch (group) {
                case "Recent" -> "Recent";
                case "Smileys & Emotion" -> "Faces";
                case "People & Body" -> "People";
                case "Animals & Nature" -> "Nature";
                case "Food & Drink" -> "Food";
                case "Travel & Places" -> "Travel";
                default -> group;
            };
            tab(label, () -> { emojiGroup = group; query.setLength(0); page = 0; render(); });
        }
        String search = query.toString().strip().toLowerCase(Locale.ROOT);
        String group = emojiGroup;
        var recents = List.copyOf(recentEmoji);
        final int currentPage = page;
        ime.toolsWorker.execute(() -> {
            try {
                var items = ime.data.emoji();
                var filtered = new ArrayList<KeyboardData.Emoji>();
                if (search.isEmpty() && group.equals("Recent")) {
                    for (String symbol : recents) {
                        for (var item : items) if (item.symbol().equals(symbol)) {
                            filtered.add(item);
                            break;
                        }
                    }
                } else {
                    for (var item : items) {
                        if (search.isEmpty() ? item.group().equals(group) :
                                item.name().toLowerCase(Locale.ROOT).contains(search)) filtered.add(item);
                    }
                }
                int start = Math.min(filtered.size(), currentPage*56);
                int end = Math.min(filtered.size(), start+56);
                ime.post(() -> {
                    if (request != version) return;
                    var font = new android.graphics.Paint();
                    for (int i=start; i<end; i+=8) {
                        var row = line();
                        for (int k=i; k<Math.min(i+8, end); k++) {
                            var item = filtered.get(k);
                            if (!font.hasGlyph(item.symbol())) continue;
                            var button = glass.action(item.symbol(),item.name(), () -> pickEmoji(item.symbol()));
                            button.setTextSize(22);
                            glass.rowItem(row, button, 38, 1);
                        }
                    }
                    if (filtered.isEmpty()) message("No emoji found");
                    if (currentPage > 0 || end < filtered.size()) {
                        var row = line();
                        if (currentPage > 0) glass.rowItem(row, glass.action("Previous",null,() -> {page--; render();}),35,1);
                        if (end < filtered.size()) glass.rowItem(row, glass.action("Next",null,() -> {page++; render();}),35,1);
                    }
                });
            } catch (java.io.IOException exception) {
                ime.post(() -> { if (request == version) error("Emoji data unavailable"); });
            }
        });
    }

    private void pickEmoji(String symbol) {
        recentEmoji.remove(symbol);
        recentEmoji.add(0, symbol);
        if (recentEmoji.size() > 32) recentEmoji.remove(32);
        ime.prefs.edit().putString("emoji_recents", String.join("\t", recentEmoji)).apply();
        ime.insertFromPanel(symbol);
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
        tab("Favourites", () -> selectMedia(true, false));
        tab("GIFs", () -> selectMedia(false, false));
        tab("Stickers", () -> selectMedia(false, true));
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
                        results.removeAllViews();
                        showMedia(saved, List.of(), remote);
                    });
                } catch (Exception ignored) {
                    ime.post(() -> { if (request == version) message("Online favourites are unavailable."); });
                }
            });
        } else {
            if (ime.media.configured()) message("Search KLIPY to find " + (stickers ? "stickers." : "GIFs."));
            else message("Try laugh, wave, or happy. " + ReactionCatalog.CREDIT);
        }
    }

    private void selectMedia(boolean saved, boolean stickersOnly) {
        favourites = saved;
        page = 0;
        stickers = stickersOnly;
        searching = !saved;
        query.setLength(0);
        ime.drawHeader();
        ime.refreshGrid();
        render();
    }

    private void showMedia(List<MediaShelf.Favourite> saved, List<MediaShelf.Remote> remote,
                           Map<String, MediaShelf.Remote> restored) {
        final int revision = version;
        if (remote.stream().anyMatch(item -> !ReactionCatalog.downloadable(item.id())) || !restored.isEmpty()) {
            message("Powered by KLIPY");
        }
        if (remote.stream().anyMatch(item -> ReactionCatalog.downloadable(item.id())) ||
                saved.stream().anyMatch(item -> ReactionCatalog.downloadable(item.id()))) {
            message(ReactionCatalog.CREDIT);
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

    private void send(MediaShelf.Favourite saved, MediaShelf.Remote remote) {
        var attachment = saved != null && !saved.file().isEmpty() ? ime.media.attachment(saved)
                : remote != null ? ime.media.attachment(remote, ime::accepts) : null;
        if (attachment != null && ime.insertMedia(attachment)) {
            if (remote != null) trackShare(remote);
            open(Mode.NONE);
        } else if (remote != null && remote.link() != null) {
            var source = remote;
            result("Insert link to " + source.title(), () -> {
                ime.insertFromPanel(source.link().toString());
                trackShare(source);
            });
            ime.toast("This text field cannot attach that image. You can insert its link.");
        } else {
            ime.toast(remote == null && saved != null && saved.file().isEmpty()
                    ? "This online favourite is unavailable" : "This text field does not accept this image type");
        }
    }

    private void trackShare(MediaShelf.Remote remote) {
        if (ReactionCatalog.downloadable(remote.id())) return;
        ime.mediaWorker.execute(() -> {
            try { ime.media.registerShare(remote); }
            catch (java.io.IOException ignored) { }
        });
    }

    private void tab(String label, Runnable action) {
        var item = glass.action(label, null, action);
        item.setPadding(glass.dp(12), 0, glass.dp(12), 0);
        var params = new LayoutParams(-2, glass.dp(40));
        params.setMargins(glass.dp(2),glass.dp(2),glass.dp(2),glass.dp(2));
        tabs.addView(item, params);
    }

    private LinearLayout line() {
        var row = new LinearLayout(ime);
        row.setGravity(Gravity.CENTER);
        results.addView(row, -1, -2);
        return row;
    }

    private void result(String label, Runnable action) {
        var item = glass.action(label, null, action);
        item.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        item.setPadding(glass.dp(12),0,glass.dp(12),0);
        item.setSingleLine(true);
        item.setEllipsize(TextUtils.TruncateAt.END);
        var params = new LayoutParams(-1, glass.dp(41));
        params.setMargins(glass.dp(2),glass.dp(2),glass.dp(2),glass.dp(2));
        results.addView(item, params);
    }

    private void error(String status) {
        results.removeAllViews();
        message(status);
    }

    private void message(String label) {
        var item = glass.text(label,13);
        item.setTextColor(glass.dim);
        item.setPadding(glass.dp(9),glass.dp(6),glass.dp(9),glass.dp(6));
        results.addView(item, -1, -2);
    }
}
