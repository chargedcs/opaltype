// SPDX-License-Identifier: Unlicense
package dev.opaltype;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** Rounded neutral dialog matching Opaltype's Light and Dark surface palette. */
final class OpalDialog {
    enum Style { PRIMARY, SECONDARY, DESTRUCTIVE }

    private record ButtonSpec(String label, Style style, boolean dismissOnClick, Runnable action) {}

    private final Activity activity;
    private final Glass glass;
    private final Dialog dialog;
    private CharSequence title;
    private CharSequence message;
    private View content;
    private int contentTopMarginDp = 14;
    private EditText focusField;
    private final List<ButtonSpec> buttons = new ArrayList<>();
    private Runnable onDismiss;
    private Runnable primaryAction;
    private boolean primaryDismiss = true;

    OpalDialog(Activity activity, Glass glass) {
        this.activity = activity;
        this.glass = glass;
        this.dialog = new Dialog(activity);
        this.dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
    }

    OpalDialog title(CharSequence title) {
        this.title = title;
        return this;
    }

    OpalDialog message(CharSequence message) {
        this.message = message;
        return this;
    }

    OpalDialog content(View content) {
        return content(content, 14);
    }

    OpalDialog content(View content, int topMarginDp) {
        this.content = content;
        this.contentTopMarginDp = topMarginDp;
        return this;
    }

    OpalDialog focus(EditText field) {
        this.focusField = field;
        return this;
    }

    OpalDialog button(String label, Style style, Runnable action) {
        return button(label, style, true, action);
    }

    OpalDialog button(String label, Style style, boolean dismissOnClick, Runnable action) {
        buttons.add(new ButtonSpec(label, style, dismissOnClick, action));
        if (style == Style.PRIMARY && action != null) {
            primaryAction = action;
            primaryDismiss = dismissOnClick;
        }
        return this;
    }

    OpalDialog onDismiss(Runnable listener) {
        this.onDismiss = listener;
        return this;
    }

    boolean isShowing() {
        return dialog.isShowing();
    }

    void dismiss() {
        if (dialog.isShowing()) dialog.dismiss();
    }

    OpalDialog show() {
        var wrapper = new FrameLayout(activity);
        int side = glass.dp(20);
        wrapper.setPadding(side, side, side, side);
        wrapper.setOnClickListener(view -> dialog.dismiss());
        wrapper.setOnApplyWindowInsetsListener((view, insets) -> {
            var bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            var keyboard = insets.getInsets(WindowInsets.Type.ime());
            view.setPadding(bars.left + side, bars.top + side, bars.right + side,
                    Math.max(bars.bottom, keyboard.bottom) + side);
            return insets;
        });

        var card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setClickable(true);
        card.setPadding(glass.dp(22), glass.dp(22), glass.dp(22), glass.dp(20));
        var cardBg = new GradientDrawable();
        cardBg.setCornerRadius(glass.dp(24));
        cardBg.setColor(glass.dark ? 0xff232326 : 0xfffafafc);
        cardBg.setStroke(Math.max(1, glass.dp(0.85f)), glass.dark ? 0xff46464b : 0xffd1d1d7);
        card.setBackground(cardBg);
        card.setElevation(glass.dp(18));

        if (title != null && title.length() > 0) {
            var titleView = glass.text(title.toString(), 20f);
            titleView.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            glass.font(titleView, 660, 22);
            titleView.setLetterSpacing(-0.025f);
            titleView.setLineSpacing(glass.dp(2), 1f);
            card.addView(titleView, -1, -2);
        }

        if (message != null && message.length() > 0) {
            var msgView = glass.text(message.toString(), 14.5f);
            msgView.setTextColor(glass.dim);
            msgView.setGravity(Gravity.START);
            glass.font(msgView, 450, 15);
            msgView.setLineSpacing(glass.dp(2.5f), 1f);
            var mp = new LinearLayout.LayoutParams(-1, -2);
            mp.topMargin = glass.dp(title != null && title.length() > 0 ? 8 : 0);
            card.addView(msgView, mp);
        }

        if (content != null) {
            var cp = new LinearLayout.LayoutParams(-1, -2);
            cp.topMargin = glass.dp(contentTopMarginDp);
            card.addView(content, cp);
        }

        if (!buttons.isEmpty()) {
            var row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            int gap = glass.dp(buttons.size() >= 3 ? 8 : 10);
            for (int i = 0; i < buttons.size(); i++) {
                var spec = buttons.get(i);
                var pill = buildButton(spec);
                var bp = new LinearLayout.LayoutParams(0, glass.dp(44), 1f);
                if (i > 0) bp.setMarginStart(gap);
                row.addView(pill, bp);
            }
            var rp = new LinearLayout.LayoutParams(-1, -2);
            rp.topMargin = glass.dp(20);
            card.addView(row, rp);
        }

        int screenW = activity.getResources().getDisplayMetrics().widthPixels;
        int cardW = Math.min(screenW - glass.dp(40), glass.dp(360));
        var cardParams = new FrameLayout.LayoutParams(cardW, -2, Gravity.CENTER);
        wrapper.addView(card, cardParams);

        dialog.setContentView(wrapper);
        dialog.setCanceledOnTouchOutside(true);
        dialog.setCancelable(true);
        if (onDismiss != null) {
            dialog.setOnDismissListener(d -> onDismiss.run());
        }

        var window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(0));
            window.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            window.setDimAmount(glass.dark ? 0.56f : 0.30f);
            window.setWindowAnimations(ValueAnimator.areAnimatorsEnabled() ? R.style.OpalDialogAnimation : 0);
            window.setDecorFitsSystemWindows(false);
            if (focusField != null) {
                window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE
                        | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            }
        }

        if (focusField != null) {
            focusField.setImeOptions(EditorInfo.IME_ACTION_DONE);
            focusField.setOnEditorActionListener((v, actionId, event) -> {
                if (actionId == EditorInfo.IME_ACTION_DONE && primaryAction != null) {
                    if (primaryDismiss) dialog.dismiss();
                    primaryAction.run();
                    return true;
                }
                return false;
            });
        }

        OpalToast.dismiss(activity);
        dialog.show();

        if (focusField != null) {
            focusField.requestFocus();
            focusField.post(() -> {
                var imm = activity.getSystemService(InputMethodManager.class);
                if (imm != null) imm.showSoftInput(focusField, 0);
            });
        }
        return this;
    }

    private TextView buildButton(ButtonSpec spec) {
        var btn = glass.text(spec.label(), buttons.size() >= 3 ? 13.5f : 14.5f);
        glass.font(btn, spec.style() == Style.PRIMARY ? 610 : 560, 15);
        btn.setSingleLine(true);
        btn.setPadding(glass.dp(10), 0, glass.dp(10), 0);
        btn.setClickable(true);
        btn.setFocusable(true);

        int fill;
        int stroke;
        int textColor;
        int ripple;
        switch (spec.style()) {
            case PRIMARY -> {
                fill = glass.dark ? 0xffefeff2 : 0xff1c1c1f;
                stroke = 0;
                textColor = glass.dark ? 0xff141416 : 0xffffffff;
                ripple = glass.dark ? 0x22000000 : 0x2effffff;
            }
            case DESTRUCTIVE -> {
                fill = glass.dark ? 0xff3b2224 : 0xfffdecec;
                stroke = glass.dark ? 0xff6a3438 : 0xffeac2c0;
                textColor = glass.dark ? 0xffff8a8a : 0xffb42323;
                ripple = glass.dark ? 0x24ff8a8a : 0x1ab42323;
            }
            default -> {
                fill = glass.dark ? 0xff323236 : 0xffececf1;
                stroke = glass.dark ? 0xff4a4a50 : 0xffd2d2d8;
                textColor = glass.dark ? 0xfff2f2f5 : 0xff1a1a1d;
                ripple = glass.dark ? 0x22ffffff : 0x14000000;
            }
        }
        btn.setTextColor(textColor);
        var bg = new GradientDrawable();
        bg.setCornerRadius(glass.dp(22));
        bg.setColor(fill);
        if (stroke != 0) bg.setStroke(Math.max(1, glass.dp(0.75f)), stroke);
        btn.setBackground(new RippleDrawable(ColorStateList.valueOf(ripple), bg, bg));
        btn.setOnClickListener(view -> {
            if (spec.dismissOnClick()) dialog.dismiss();
            if (spec.action() != null) spec.action().run();
        });
        return btn;
    }

    static EditText inputField(Glass glass, String initialText, String hint) {
        var input = new EditText(glass.context);
        if (initialText != null) {
            input.setText(initialText);
            input.setSelection(input.getText().length());
        }
        input.setHint(hint);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setTextSize(15.5f);
        input.setTextColor(glass.ink);
        input.setHintTextColor(glass.dim);
        input.setHighlightColor(glass.dark ? 0x44ffffff : 0x26000000);
        input.setPadding(glass.dp(14), glass.dp(11), glass.dp(14), glass.dp(11));
        input.setMinHeight(glass.dp(46));
        glass.font(input, 480, 16);

        var cursor = new GradientDrawable();
        cursor.setSize(Math.max(2, glass.dp(1.8f)), glass.dp(20));
        cursor.setColor(glass.ink);
        input.setTextCursorDrawable(cursor);

        var normal = new GradientDrawable();
        normal.setCornerRadius(glass.dp(14));
        normal.setColor(glass.dark ? 0xff18181b : 0xfff0f0f4);
        normal.setStroke(Math.max(1, glass.dp(0.85f)), glass.dark ? 0xff46464c : 0xffcfd0d6);

        var focused = new GradientDrawable();
        focused.setCornerRadius(glass.dp(14));
        focused.setColor(glass.dark ? 0xff18181b : 0xfff0f0f4);
        focused.setStroke(Math.max(1, glass.dp(1.25f)), glass.dark ? 0xff9a9aa2 : 0xff4a4a52);

        var states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_focused}, focused);
        states.addState(new int[0], normal);
        input.setBackground(states);
        return input;
    }
}
