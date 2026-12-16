// SPDX-License-Identifier: Unlicense
package dev.opaltype;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

/**
 * Lets the user add, edit, and remove local text-replacement shortcuts.
 */
public final class TextReplacementsActivity extends Activity {
    private Glass glass;
    private SharedPreferences prefs;
    private EditText shortcutField;
    private EditText phraseField;
    private LinearLayout listCard;
    private TextView deleteAllButton;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        glass = new Glass(this);
        prefs = getSharedPreferences("opaltype", MODE_PRIVATE);
        TextReplacements.ensureDefaults(prefs);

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
        column.addView(back, new LinearLayout.LayoutParams(-2, glass.dp(40)));

        var title = glass.text("Text replacements", 32);
        title.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        glass.font(title, 670, 32);
        title.setLetterSpacing(-0.045f);
        var titleParams = new LinearLayout.LayoutParams(-1, -2);
        titleParams.topMargin = glass.dp(14);
        column.addView(title, titleParams);

        var subtitle = description("Expand short words into phrases as you type. Tap a saved shortcut to edit it.");
        subtitle.setPadding(0, glass.dp(6), 0, glass.dp(14));
        column.addView(subtitle, -1, -2);

        var editorCard = new LinearLayout(this);
        editorCard.setOrientation(LinearLayout.VERTICAL);
        editorCard.setPadding(glass.dp(16), glass.dp(13), glass.dp(16), glass.dp(16));
        editorCard.setBackground(new SettingsGlass(editorCard, glass, true));
        var cardTitle = glass.text("Add or edit shortcut", 19);
        cardTitle.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        cardTitle.setLetterSpacing(-0.025f);
        glass.font(cardTitle, 650, 22);
        editorCard.addView(cardTitle, -1, glass.dp(36));

        shortcutField = field(editorCard, "Shortcut",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        phraseField = field(editorCard, "Replacement phrase",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);

        var save = glass.action("Save replacement", null, this::saveShortcut);
        glass.settingsControl(save, true);
        var saveParams = new LinearLayout.LayoutParams(-1, glass.dp(46));
        saveParams.topMargin = glass.dp(8);
        editorCard.addView(save, saveParams);

        var editorParams = new LinearLayout.LayoutParams(-1, -2);
        editorParams.bottomMargin = glass.dp(12);
        column.addView(editorCard, editorParams);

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
        renderEntries();
    }

    private void saveShortcut() {
        String word = TextReplacements.normalizeShortcut(shortcutField.getText().toString());
        if (!TextReplacements.isValidShortcut(word)) {
            Toast.makeText(this, "Use one word for the shortcut", Toast.LENGTH_SHORT).show();
            return;
        }
        String text = phraseField.getText().toString().strip();
        TextReplacements.save(prefs, word, text);
        shortcutField.setText("");
        phraseField.setText("");
        renderEntries();
        Toast.makeText(this, text.isEmpty() ? "Shortcut removed" : "Shortcut saved", Toast.LENGTH_SHORT).show();
    }

    private void renderEntries() {
        if (listCard == null) return;
        listCard.removeAllViews();
        List<TextReplacements.Entry> items = TextReplacements.list(prefs);
        deleteAllButton.setVisibility(items.isEmpty() ? View.GONE : View.VISIBLE);

        if (items.isEmpty()) {
            var empty = description("No text replacements saved yet.");
            empty.setPadding(0, glass.dp(10), 0, glass.dp(10));
            listCard.addView(empty, -1, -2);
            return;
        }

        for (int i = 0; i < items.size(); i++) {
            TextReplacements.Entry entry = items.get(i);
            var row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, glass.dp(10), 0, glass.dp(10));

            var labels = new LinearLayout(this);
            labels.setOrientation(LinearLayout.VERTICAL);
            labels.setClickable(true);
            labels.setFocusable(true);
            labels.setContentDescription("Edit " + entry.shortcut());
            labels.setOnClickListener(view -> {
                shortcutField.setText(entry.shortcut());
                phraseField.setText(entry.phrase());
                phraseField.requestFocus();
                phraseField.setSelection(phraseField.getText().length());
            });

            var shortcutView = glass.text(entry.shortcut(), 16);
            shortcutView.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            glass.font(shortcutView, 540, 16);
            shortcutView.setSingleLine(true);
            shortcutView.setEllipsize(TextUtils.TruncateAt.END);
            labels.addView(shortcutView, -1, -2);

            var phraseView = description("→ " + entry.phrase());
            phraseView.setTextSize(13);
            glass.font(phraseView, 450, 13);
            phraseView.setMaxLines(2);
            phraseView.setEllipsize(TextUtils.TruncateAt.END);
            phraseView.setPadding(0, glass.dp(2), 0, 0);
            labels.addView(phraseView, -1, -2);

            var labelParams = new LinearLayout.LayoutParams(0, -2, 1f);
            labelParams.setMarginEnd(glass.dp(12));
            row.addView(labels, labelParams);

            var remove = glass.action("Remove", "Remove " + entry.shortcut(), () -> {
                TextReplacements.remove(prefs, entry.shortcut());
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
                .setTitle("Delete all text replacements?")
                .setMessage("Opaltype will remove all saved shortcuts and replacement phrases.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Delete all", (dialog, which) -> {
                    TextReplacements.clearAll(prefs);
                    renderEntries();
                    Toast.makeText(this, "All text replacements deleted", Toast.LENGTH_SHORT).show();
                })
                .show();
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

    private TextView description(String label) {
        var text = glass.text(label, 14);
        text.setTextColor(glass.dim);
        text.setGravity(Gravity.START);
        text.setLineSpacing(glass.dp(2), 1);
        return text;
    }
}
