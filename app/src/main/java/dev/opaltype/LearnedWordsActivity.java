// SPDX-License-Identifier: Unlicense
package dev.opaltype;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import dev.opaltype.engine.LearningStore;

import java.util.List;

/**
 * Displays spellings learned from ignored automatic corrections and allows removing them.
 */
public final class LearnedWordsActivity extends Activity {
    private Glass glass;
    private LearnedDictionary learned;
    private LinearLayout listCard;
    private TextView deleteAllButton;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        glass = new Glass(this);
        learned = new LearnedDictionary(this);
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
        column.setPadding(gutter, glass.dp(24), gutter, glass.dp(30));
        scroll.addView(column, -1, -2);
        root.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            var controller = view.getWindowInsetsController();
            if (controller != null) controller.setSystemBarsAppearance(glass.dark ? 0 : systemInk, systemInk);
            var bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            var keyboard = insets.getInsets(WindowInsets.Type.ime());
            scroll.setPadding(bars.left, bars.top, bars.right, Math.max(bars.bottom, keyboard.bottom));
            return insets;
        });
        setContentView(root);

        var back = glass.action("‹  Settings", "Back to Opaltype settings", this::finish);
        glass.settingsControl(back, true);
        back.setPaddingRelative(glass.dp(14), 0, glass.dp(16), 0);
        var backParams = new LinearLayout.LayoutParams(-2, glass.dp(40));
        column.addView(back, backParams);

        var title = glass.text("Learned words", 32);
        title.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        glass.font(title, 670, 32);
        title.setLetterSpacing(-0.045f);
        var titleParams = new LinearLayout.LayoutParams(-1, -2);
        titleParams.topMargin = glass.dp(14);
        column.addView(title, titleParams);

        var subtitle = description(
                "Words Opaltype learned not to auto-correct after you ignored suggestions. Stored only on this device.");
        subtitle.setPadding(0, glass.dp(6), 0, glass.dp(14));
        column.addView(subtitle, -1, -2);

        deleteAllButton = glass.action("Delete all", null, this::confirmDeleteAll);
        glass.settingsControl(deleteAllButton, true);
        var deleteAllParams = new LinearLayout.LayoutParams(-1, glass.dp(46));
        deleteAllParams.bottomMargin = glass.dp(12);
        column.addView(deleteAllButton, deleteAllParams);

        listCard = new LinearLayout(this);
        listCard.setOrientation(LinearLayout.VERTICAL);
        listCard.setPadding(glass.dp(16), glass.dp(8), glass.dp(16), glass.dp(8));
        listCard.setBackground(new SettingsGlass(listCard, glass, true));
        column.addView(listCard, -1, -2);

        renderEntries();
        GlassMotion.appear(column, glass.dp(9));
    }

    @Override protected void onResume() {
        super.onResume();
        if (learned != null) {
            learned.reload();
            renderEntries();
        }
    }

    private void renderEntries() {
        if (listCard == null) return;
        listCard.removeAllViews();
        List<LearningStore.Entry> items = learned.entries();
        deleteAllButton.setVisibility(items.isEmpty() ? View.GONE : View.VISIBLE);

        if (items.isEmpty()) {
            var empty = description(
                    "No learned words yet. When you ignore an automatic correction several times, Opaltype remembers your spelling here.");
            empty.setPadding(0, glass.dp(10), 0, glass.dp(10));
            listCard.addView(empty, -1, -2);
            return;
        }

        for (int i = 0; i < items.size(); i++) {
            LearningStore.Entry entry = items.get(i);
            var row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, glass.dp(10), 0, glass.dp(10));

            var labels = new LinearLayout(this);
            labels.setOrientation(LinearLayout.VERTICAL);

            var wordView = glass.text(entry.word(), 16);
            wordView.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            glass.font(wordView, 540, 16);
            wordView.setSingleLine(true);
            wordView.setEllipsize(TextUtils.TruncateAt.END);
            labels.addView(wordView, -1, -2);

            String detail = languageTitle(entry.language());
            if (!entry.ignoredCorrection().isEmpty()) {
                detail += " · ignores “" + entry.ignoredCorrection() + "”";
            } else {
                detail += " · learned spelling";
            }
            var detailView = description(detail);
            detailView.setTextSize(13);
            glass.font(detailView, 450, 13);
            detailView.setSingleLine(true);
            detailView.setEllipsize(TextUtils.TruncateAt.END);
            detailView.setPadding(0, glass.dp(2), 0, 0);
            labels.addView(detailView, -1, -2);

            var labelParams = new LinearLayout.LayoutParams(0, -2, 1f);
            labelParams.setMarginEnd(glass.dp(12));
            row.addView(labels, labelParams);

            var remove = glass.action("Remove", "Remove " + entry.word(), () -> {
                learned.remove(entry.language(), entry.word());
                renderEntries();
            });
            glass.settingsControl(remove, false);
            remove.setPaddingRelative(glass.dp(12), 0, glass.dp(12), 0);
            row.addView(remove, new LinearLayout.LayoutParams(-2, glass.dp(40)));

            listCard.addView(row, -1, -2);

            if (i < items.size() - 1) {
                var rule = new View(this);
                rule.setBackgroundColor(glass.dark ? 0xff393939 : 0xffe4e4e4);
                listCard.addView(rule, -1, glass.dp(1));
            }
        }
    }

    private void confirmDeleteAll() {
        int style = glass.dark
                ? android.R.style.Theme_Material_Dialog_Alert
                : android.R.style.Theme_Material_Light_Dialog_Alert;
        new AlertDialog.Builder(this, style)
                .setTitle("Delete all learned words?")
                .setMessage("Opaltype will forget all learned spellings and ignored correction counts.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Delete all", (dialog, which) -> {
                    learned.clearAll();
                    renderEntries();
                    Toast.makeText(this, "All learned words deleted", Toast.LENGTH_SHORT).show();
                })
                .show();
    }

    private static String languageTitle(String code) {
        if ("FR".equalsIgnoreCase(code)) return "Français";
        if ("BN".equalsIgnoreCase(code)) return "বাংলা";
        return "English";
    }

    private TextView description(String label) {
        var text = glass.text(label, 14);
        text.setTextColor(glass.dim);
        text.setGravity(Gravity.START);
        text.setLineSpacing(glass.dp(2), 1);
        return text;
    }
}
