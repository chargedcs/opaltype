// SPDX-License-Identifier: Unlicense
package dev.opaltype;

import android.app.Activity;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Outline;
import android.graphics.drawable.AnimatedImageDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Manages saved local and online favourites: browse, preview, rename, reorder, import, and delete. */
public final class FavouritesActivity extends Activity {
    private static final int REQ_IMPORT = 301;
    private Glass glass;
    private MediaShelf shelf;
    private TextView summaryView;
    private EditText filterField;
    private LinearLayout gridHost;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private volatile int loadVersion;
    private String filterText = "";

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        glass = new Glass(this);
        shelf = new MediaShelf(this);

        getWindow().getDecorView().setBackgroundColor(glass.dark ? 0xff131313 : 0xfff2f2f2);
        getWindow().setDecorFitsSystemWindows(false);
        getWindow().setStatusBarColor(0);
        getWindow().setNavigationBarColor(0);
        int systemInk = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;

        var root = new FrameLayout(this);
        root.setBackground(new SettingsGlass(root, glass, false));
        var scroll = new ScrollView(this);
        GlassMotion.preferSmoothMotion(scroll);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        scroll.setVerticalScrollBarEnabled(false);

        var column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        int gutter = glass.dp(22);
        column.setPadding(gutter, glass.dp(24), gutter, glass.dp(34));
        scroll.addView(column, -1, -2);
        root.addView(scroll, new FrameLayout.LayoutParams(-1, -1));

        // Top status-bar scrim matches SetupActivity.
        var topScrim = new View(this);
        int scrimBase = glass.dark ? 0x00131313 : 0x00f2f2f2;
        int scrimSolid = glass.dark ? 0xff131313 : 0xfff2f2f2;
        var scrimDrawable = new GradientDrawable();
        scrimDrawable.setOrientation(GradientDrawable.Orientation.TOP_BOTTOM);
        scrimDrawable.setColors(new int[]{scrimSolid, scrimSolid, scrimBase}, new float[]{0f, 0.72f, 1f});
        topScrim.setBackground(scrimDrawable);
        topScrim.setClickable(false);
        topScrim.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        root.addView(topScrim, new FrameLayout.LayoutParams(-1, 0, Gravity.TOP));

        root.setOnApplyWindowInsetsListener((view, insets) -> {
            var controller = view.getWindowInsetsController();
            if (controller != null) controller.setSystemBarsAppearance(glass.dark ? 0 : systemInk, systemInk);
            var bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            var keyboard = insets.getInsets(WindowInsets.Type.ime());
            int scrimH = bars.top + glass.dp(18);
            var sp = (FrameLayout.LayoutParams) topScrim.getLayoutParams();
            if (sp.height != scrimH) {
                sp.height = scrimH;
                topScrim.setLayoutParams(sp);
                float stop = bars.top > 0 ? bars.top / (float) scrimH : 0f;
                scrimDrawable.setColors(new int[]{scrimSolid, scrimSolid, scrimBase},
                        new float[]{0f, Math.max(0.01f, Math.min(0.95f, stop)), 1f});
            }
            scroll.setPadding(bars.left, bars.top, bars.right, Math.max(bars.bottom, keyboard.bottom));
            return insets;
        });
        setContentView(root);

        var headerRow = new LinearLayout(this);
        headerRow.setOrientation(LinearLayout.HORIZONTAL);
        headerRow.setGravity(Gravity.CENTER_VERTICAL);
        var back = glass.action("‹  Media", "Back to Opaltype Media settings", this::finish);
        glass.settingsControl(back, true);
        back.setPaddingRelative(glass.dp(14), 0, glass.dp(16), 0);
        headerRow.addView(back, new LinearLayout.LayoutParams(-2, glass.dp(40)));
        headerRow.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
        var importBtn = glass.action("Import", "Import a favourite image",
                () -> startActivityForResult(new Intent(this, MediaImportActivity.class), REQ_IMPORT));
        glass.settingsControl(importBtn, true);
        importBtn.setPaddingRelative(glass.dp(16), 0, glass.dp(16), 0);
        headerRow.addView(importBtn, new LinearLayout.LayoutParams(-2, glass.dp(40)));
        column.addView(headerRow, -1, -2);

        var title = glass.text("Saved favourites", 32);
        title.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        glass.font(title, 670, 32);
        title.setLetterSpacing(-0.045f);
        var titleParams = new LinearLayout.LayoutParams(-1, -2);
        titleParams.topMargin = glass.dp(14);
        column.addView(title, titleParams);

        summaryView = description("");
        summaryView.setPadding(0, glass.dp(6), 0, glass.dp(12));
        column.addView(summaryView, -1, -2);

        filterField = new EditText(this);
        filterField.setTextColor(glass.ink);
        filterField.setHintTextColor(glass.dim);
        filterField.setTextSize(15);
        filterField.setHint("Filter favourites");
        filterField.setSingleLine(true);
        filterField.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        filterField.setPadding(glass.dp(14), glass.dp(9), glass.dp(14), glass.dp(9));
        filterField.setMinHeight(glass.dp(42));
        glass.font(filterField, 460, 15);
        glass.searchCapsule(filterField);
        filterField.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                filterText = s == null ? "" : s.toString().strip().toLowerCase(Locale.ROOT);
                renderGrid();
            }
        });
        var filterParams = new LinearLayout.LayoutParams(-1, -2);
        filterParams.bottomMargin = glass.dp(14);
        column.addView(filterField, filterParams);

        gridHost = new LinearLayout(this);
        gridHost.setOrientation(LinearLayout.VERTICAL);
        column.addView(gridHost, -1, -2);

        renderGrid();
        GlassMotion.appear(column, glass.dp(9));
    }

    @Override protected void onResume() {
        super.onResume();
        if (gridHost != null) renderGrid();
    }

    @Override protected void onDestroy() {
        loadVersion++;
        worker.shutdownNow();
        super.onDestroy();
    }

    private void renderGrid() {
        int revision = ++loadVersion;
        gridHost.removeAllViews();
        List<MediaShelf.Favourite> all = shelf.favourites();
        summaryView.setText(all.isEmpty() ? "No saved favourites yet"
                : all.size() == 1 ? "1 saved favourite" : all.size() + " saved favourites");
        filterField.setVisibility(all.isEmpty() ? View.GONE : View.VISIBLE);

        if (all.isEmpty()) {
            var emptyCard = new LinearLayout(this);
            emptyCard.setOrientation(LinearLayout.VERTICAL);
            emptyCard.setPadding(glass.dp(16), glass.dp(18), glass.dp(16), glass.dp(18));
            emptyCard.setBackground(new SettingsGlass(emptyCard, glass, true));
            var msg = description("Import a GIF, WebP, PNG, or JPEG from your device, or star a result while searching in the keyboard.");
            emptyCard.addView(msg, -1, -2);
            var add = glass.action("Import a favourite", null,
                    () -> startActivityForResult(new Intent(this, MediaImportActivity.class), REQ_IMPORT));
            glass.settingsControl(add, true);
            var addParams = new LinearLayout.LayoutParams(-1, glass.dp(46));
            addParams.topMargin = glass.dp(12);
            emptyCard.addView(add, addParams);
            gridHost.addView(emptyCard, -1, -2);
            return;
        }

        List<MediaShelf.Favourite> shown = new ArrayList<>();
        for (var item : all) {
            if (filterText.isEmpty() || item.title().toLowerCase(Locale.ROOT).contains(filterText)) {
                shown.add(item);
            }
        }
        if (shown.isEmpty()) {
            var none = description("No favourites match “" + filterText + "”.");
            none.setPadding(glass.dp(4), glass.dp(12), glass.dp(4), glass.dp(12));
            gridHost.addView(none, -1, -2);
            return;
        }

        int columns = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE ? 3 : 2;
        LinearLayout row = null;
        for (int i = 0; i < shown.size(); i++) {
            if (i % columns == 0) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                var rp = new LinearLayout.LayoutParams(-1, -2);
                rp.bottomMargin = glass.dp(10);
                gridHost.addView(row, rp);
            }
            var item = shown.get(i);
            int globalIndex = all.indexOf(item);
            var card = buildCard(item, globalIndex, revision);
            var cp = new LinearLayout.LayoutParams(0, -2, 1f);
            int halfGap = glass.dp(5);
            cp.setMargins(i % columns == 0 ? 0 : halfGap, 0,
                    (i % columns == columns - 1) ? 0 : halfGap, 0);
            row.addView(card, cp);
        }
        int remainder = shown.size() % columns;
        if (row != null && remainder != 0) {
            for (int pad = remainder; pad < columns; pad++) {
                var sp = new LinearLayout.LayoutParams(0, 1, 1f);
                sp.setMarginStart(glass.dp(5));
                row.addView(new View(this), sp);
            }
        }
    }

    private View buildCard(MediaShelf.Favourite item, int globalIndex, int revision) {
        var card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(glass.dp(10), glass.dp(10), glass.dp(10), glass.dp(10));
        card.setBackground(new SettingsGlass(card, glass, true));

        int radius = glass.dp(14);
        var stage = new FrameLayout(this);
        var stageBg = new GradientDrawable();
        stageBg.setColor(glass.dark ? 0xff1c1c1e : 0xfff0f0f3);
        stageBg.setCornerRadius(radius);
        stage.setBackground(stageBg);
        stage.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
            }
        });
        stage.setClipToOutline(true);

        var image = new ImageView(this);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        image.setPadding(glass.dp(6), glass.dp(6), glass.dp(6), glass.dp(6));
        image.setContentDescription(item.title());
        stage.addView(image, new FrameLayout.LayoutParams(-1, -1));
        stage.setOnClickListener(view -> showPreviewDialog(item));
        card.addView(stage, new LinearLayout.LayoutParams(-1, glass.dp(112)));

        var title = glass.text(item.title(), 14f);
        title.setGravity(Gravity.START);
        glass.font(title, 580, 14);
        title.setMaxLines(2);
        title.setMinLines(1);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setPadding(glass.dp(2), glass.dp(8), glass.dp(2), 0);
        card.addView(title, -1, -2);

        String kind = formatLabel(item);
        var subtitle = description(kind);
        subtitle.setTextSize(12f);
        glass.font(subtitle, 450, 12);
        subtitle.setPadding(glass.dp(2), glass.dp(2), glass.dp(2), glass.dp(8));
        card.addView(subtitle, -1, -2);

        var actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);

        var renameBtn = iconPill(R.drawable.ic_edit, "Rename " + item.title(), () -> showRenameDialog(item));
        var renameParams = new LinearLayout.LayoutParams(glass.dp(34), glass.dp(34));
        actions.addView(renameBtn, renameParams);

        if (globalIndex > 0) {
            actions.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
            var topBtn = glass.action("Top", "Move " + item.title() + " to top", () -> {
                shelf.moveToTop(item.id(), item.file());
                OpalToast.show(this, "Moved to top");
                renderGrid();
            });
            glass.capsulePill(topBtn, true);
            topBtn.setTextSize(12f);
            topBtn.setPadding(glass.dp(12), 0, glass.dp(12), 0);
            actions.addView(topBtn, new LinearLayout.LayoutParams(-2, glass.dp(32)));
        }

        actions.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));

        var deleteBtn = iconPill(R.drawable.ic_delete, "Delete " + item.title(), () -> confirmDelete(item));
        actions.addView(deleteBtn, new LinearLayout.LayoutParams(glass.dp(34), glass.dp(34)));

        card.addView(actions, -1, -2);

        if (!item.file().isEmpty()) {
            worker.execute(() -> {
                if (revision != loadVersion) return;
                try {
                    var bmp = shelf.preview(item, null, glass.dp(180));
                    runOnUiThread(() -> {
                        if (revision != loadVersion || bmp == null) return;
                        image.setImageBitmap(bmp);
                    });
                } catch (Exception ignored) { }
            });
        } else {
            var placeholder = description("Online");
            placeholder.setGravity(Gravity.CENTER);
            stage.addView(placeholder, new FrameLayout.LayoutParams(-1, -1));
        }

        return card;
    }

    private View iconPill(int drawable, String description, Runnable action) {
        var btn = glass.icon(drawable, description, action);
        btn.setImageTintList(ColorStateList.valueOf(glass.ink));
        btn.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        btn.setPadding(glass.dp(8), glass.dp(8), glass.dp(8), glass.dp(8));
        glass.circularPill(btn, true);
        return btn;
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_IMPORT && resultCode == RESULT_OK && data != null) {
            String status = data.getStringExtra(MediaImportActivity.EXTRA_STATUS);
            if (status != null && !status.isEmpty()) OpalToast.show(this, status);
            renderGrid();
        }
    }

    private void showPreviewDialog(MediaShelf.Favourite item) {
        if (item.file().isEmpty()) {
            showRenameDialog(item);
            return;
        }
        int radius = glass.dp(16);
        var stage = new FrameLayout(this);
        var stageBg = new GradientDrawable();
        stageBg.setColor(glass.dark ? 0xff18181b : 0xfff0f0f4);
        stageBg.setCornerRadius(radius);
        stage.setBackground(stageBg);
        stage.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
            }
        });
        stage.setClipToOutline(true);
        var image = new ImageView(this);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        image.setPadding(glass.dp(8), glass.dp(8), glass.dp(8), glass.dp(8));
        image.setContentDescription(item.title());
        stage.addView(image, new FrameLayout.LayoutParams(-1, glass.dp(220)));

        var dialog = new OpalDialog(this, glass)
                .title(item.title())
                .content(stage)
                .button("Delete", OpalDialog.Style.DESTRUCTIVE, () -> confirmDelete(item))
                .button("Rename", OpalDialog.Style.SECONDARY, () -> showRenameDialog(item))
                .button("Done", OpalDialog.Style.PRIMARY, null)
                .onDismiss(() -> {
                    if (image.getDrawable() instanceof AnimatedImageDrawable animated) animated.stop();
                    image.setImageDrawable(null);
                })
                .show();

        worker.execute(() -> {
            try {
                var drawable = shelf.animatedPreview(item, null, glass.dp(260));
                runOnUiThread(() -> {
                    if (!dialog.isShowing() || drawable == null) return;
                    image.setImageDrawable(drawable);
                    if (drawable instanceof AnimatedImageDrawable animated) animated.start();
                });
            } catch (Exception ignored) { }
        });
    }

    private void showRenameDialog(MediaShelf.Favourite item) {
        var box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        var input = OpalDialog.inputField(glass, item.title(), "Favourite name");
        box.addView(input, new LinearLayout.LayoutParams(-1, -2));

        var error = glass.text("", 12.5f);
        error.setTextColor(glass.dark ? 0xffff8a8a : 0xffb42323);
        error.setGravity(Gravity.START);
        error.setVisibility(View.GONE);
        error.setPadding(glass.dp(4), glass.dp(6), glass.dp(4), 0);
        box.addView(error, -1, -2);

        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                if (error.getVisibility() == View.VISIBLE) error.setVisibility(View.GONE);
            }
        });

        var holder = new OpalDialog[1];
        holder[0] = new OpalDialog(this, glass)
                .title("Rename favourite")
                .content(box)
                .focus(input)
                .button("Cancel", OpalDialog.Style.SECONDARY, null)
                .button("Save", OpalDialog.Style.PRIMARY, false, () -> {
                    String next = input.getText().toString().strip();
                    if (next.isEmpty()) {
                        error.setText("Enter a name for this favourite");
                        error.setVisibility(View.VISIBLE);
                        return;
                    }
                    holder[0].dismiss();
                    if (shelf.rename(item.id(), item.file(), next)) {
                        OpalToast.show(this, "Favourite renamed");
                        renderGrid();
                    }
                })
                .show();
    }

    private void confirmDelete(MediaShelf.Favourite item) {
        new OpalDialog(this, glass)
                .title("Delete “" + item.title() + "”?")
                .message("This removes the saved favourite from Opaltype.")
                .button("Cancel", OpalDialog.Style.SECONDARY, null)
                .button("Delete", OpalDialog.Style.DESTRUCTIVE, () -> {
                    shelf.remove(item);
                    OpalToast.show(this, "Favourite removed");
                    renderGrid();
                })
                .show();
    }

    private static String formatLabel(MediaShelf.Favourite item) {
        if (item.file().isEmpty()) return "Online favourite";
        String lower = item.file().toLowerCase(Locale.ROOT);
        if (lower.endsWith(".gif")) return "Saved GIF";
        if (lower.endsWith(".webp")) return "Saved WebP";
        if (lower.endsWith(".png")) return "Saved PNG";
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return "Saved JPEG";
        return "Saved image";
    }

    private TextView description(String label) {
        var text = glass.text(label, 14);
        text.setTextColor(glass.dim);
        text.setGravity(Gravity.START);
        text.setLineSpacing(glass.dp(2), 1);
        return text;
    }
}
