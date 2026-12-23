// SPDX-License-Identifier: Unlicense
package dev.opaltype;

import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.util.SparseArray;
import android.view.View;
import android.widget.ImageButton;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

final class Glass {
    final Context context;
    final boolean dark;
    final int ink;
    final int dim;
    final int accent;
    private static final SparseArray<Typeface> fonts = new SparseArray<>();

    Glass(Context context) {
        this.context = context;
        dark = dark(context);
        ink = dark ? 0xfff5f5f5 : 0xff171717;
        dim = dark ? 0xffbbbbbb : 0xff555555;
        accent = dark ? 0xffb7b7b7 : 0xff3a3a3a;
    }

    static boolean dark(Context context) {
        var appearance = context.getSharedPreferences("opaltype", Context.MODE_PRIVATE)
                .getString("appearance", "System");
        return switch (appearance) {
            case "Dark" -> true;
            case "Light" -> false;
            default -> (context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                    == Configuration.UI_MODE_NIGHT_YES;
        };
    }

    void font(TextView text, int weight, int optical) {
        int style = weight * 128 + optical;
        var font = fonts.get(style);
        if (font == null) {
            font = new Typeface.Builder(context.getAssets(), "fonts/Inter.ttf").setFallback("sans-serif")
                    .setFontVariationSettings("'wght' " + weight + ", 'opsz' " + optical).build();
            fonts.put(style, font);
        }
        text.setTypeface(font);
    }

    int dp(float value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    GradientDrawable panel(boolean translucent) {
        int fill = dark ? 0x202020 : 0xe9e9e9;
        int opacity = translucent ? 0xf1000000 : 0xff000000;
        var surface = new GradientDrawable();
        surface.setColor(opacity | fill);
        surface.setCornerRadii(new float[] {dp(25),dp(25),dp(25),dp(25),0,0,0,0});
        surface.setStroke(dp(1), dark ? 0xff383838 : 0xffd5d5d5);
        return surface;
    }

    void styleKey(View view, boolean utility, boolean selected) {
        int fill;
        if (selected) {
            fill = dark ? 0xff5a5a5a : 0xffe6e6e6;
        } else if (utility) {
            fill = dark ? 0xff434343 : 0xfffcfcfc;
        } else {
            fill = dark ? 0xff454545 : 0xffffffff;
        }
        int rim = selected ? (dark ? 0xff707070 : 0xffb0b0b0) : dark ? 0xff4c4c4c : 0xffe8e8e8;
        float radius = utility ? 11 : 8.5f;
        var state = new StateListDrawable();
        state.addState(new int[]{android.R.attr.state_pressed},
                keyFace(pressed(fill), rim, radius));
        state.addState(new int[0], keyFace(fill, rim, radius));
        view.setBackground(state);
    }

    private GradientDrawable keyFace(int fill, int rim, float radius) {
        var shape = new GradientDrawable();
        shape.setColor(fill);
        shape.setCornerRadius(dp(radius));
        shape.setStroke(dp(0.65f),rim);
        return shape;
    }

    private int pressed(int grey) {
        int level = Math.max(0,Math.min(255,(grey & 0xff) + (dark ? 18 : -18)));
        return 0xff000000 | level*0x010101;
    }

    GradientDrawable characterPreviewFace() {
        return keyFace(dark ? 0xff454545 : 0xffffffff, dark ? 0xff4c4c4c : 0xffe8e8e8, 13.5f);
    }

    GradientDrawable popupFace() {
        var face = new GradientDrawable();
        face.setColor(dark ? 0xfa262626 : 0xfaf9f9f9);
        face.setCornerRadius(dp(19));
        face.setStroke(dp(1), dark ? 0xff515151 : 0xffd4d4d4);
        return face;
    }

    void selectionPill(View view, int horizontalInset, int verticalInset) {
        var face = new GradientDrawable();
        face.setColor(dark ? 0xff4b4b4b : 0xffdcdcdf);
        face.setCornerRadius(dp(12));
        var pill = new InsetDrawable(face, dp(horizontalInset), dp(verticalInset),
                dp(horizontalInset), dp(verticalInset));
        var states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_selected}, pill);
        states.addState(new int[]{android.R.attr.state_pressed}, pill.getConstantState().newDrawable());
        states.addState(new int[0], new android.graphics.drawable.ColorDrawable(0));
        view.setBackground(states);
        int textInset = dp(horizontalInset + 4);
        view.setPadding(textInset, 0, textInset, 0);
    }

    void settingsControl(View view, boolean filled) {
        var face = new GradientDrawable();
        face.setCornerRadius(dp(12));
        face.setColor(dark ? 0xff303030 : 0xffffffff);
        if (filled) face.setStroke(dp(0.65f), dark ? 0xff494949 : 0xffd5d5d5);
        var feedback = ColorStateList.valueOf(dark ? 0x1affffff : 0x10000000);
        view.setBackground(new RippleDrawable(feedback, filled ? face : null, filled ? null : face));
    }

    void textField(View view) {
        var shape = new GradientDrawable();
        shape.setColor(dark ? 0xff242424 : 0xfff5f5f5);
        shape.setCornerRadius(dp(12));
        shape.setStroke(dp(1), dark ? 0xff474747 : 0xffd5d5d5);
        view.setBackground(shape);
    }

    void searchCapsule(View view) {
        var shape = new GradientDrawable();
        shape.setColor(dark ? 0xff2b2b2e : 0xffe4e4e7);
        shape.setCornerRadius(dp(18));
        shape.setStroke(dp(0.75f), dark ? 0xff3d3d42 : 0xffd2d2d7);
        view.setBackground(shape);
    }

    void capsulePill(View view, boolean filled) {
        var face = new GradientDrawable();
        face.setCornerRadius(dp(18));
        face.setColor(dark ? 0xff38383c : 0xffffffff);
        if (filled) face.setStroke(dp(0.75f), dark ? 0xff4e4e54 : 0xffd4d4d9);
        var feedback = ColorStateList.valueOf(dark ? 0x22ffffff : 0x12000000);
        view.setBackground(new RippleDrawable(feedback, filled ? face : null, filled ? null : face));
    }

    void segmentedTrack(View view) {
        var shape = new GradientDrawable();
        shape.setColor(dark ? 0xff262629 : 0xffdcdce1);
        shape.setCornerRadius(dp(19));
        shape.setStroke(dp(0.75f), dark ? 0xff3b3b40 : 0xffceced4);
        view.setBackground(shape);
    }

    void segmentedThumb(View view, boolean active) {
        var face = new GradientDrawable();
        face.setCornerRadius(dp(16));
        face.setColor(dark ? 0xff48484d : 0xffffffff);
        if (active) face.setStroke(dp(0.75f), dark ? 0xff5a5a60 : 0xffd4d4d9);
        var feedback = ColorStateList.valueOf(dark ? 0x1fffffff : 0x10000000);
        view.setBackground(new RippleDrawable(feedback, active ? face : null, active ? null : face));
        view.setElevation(active ? dp(1.5f) : 0f);
    }

    TextView text(String label, float sp) {
        var text = new TextView(context);
        text.setText(label);
        text.setTextSize(sp);
        font(text, 450, Math.round(sp));
        text.setTextColor(ink);
        text.setGravity(Gravity.CENTER);
        text.setIncludeFontPadding(false);
        return text;
    }

    KeyButton action(String label, String description, Runnable action) {
        var view = new KeyButton(context);
        view.setText(label);
        view.setTextSize(13);
        font(view, 540, 15);
        view.setTextColor(ink);
        view.setAllCaps(false);
        view.setMinWidth(0);
        view.setMinimumWidth(0);
        view.setMinHeight(0);
        view.setMinimumHeight(0);
        view.setPadding(dp(4),0,dp(4),0);
        view.setGravity(Gravity.CENTER);
        if (description != null) view.setContentDescription(description);
        styleKey(view, true, false);
        view.setOnClickListener(value -> action.run());
        return view;
    }

    ImageButton icon(int drawable, String description, Runnable action) {
        var button = new ImageButton(context);
        button.setImageResource(drawable);
        button.setImageTintList(ColorStateList.valueOf(ink));
        button.setBackground(null);
        button.setContentDescription(description);
        button.setOnClickListener(view -> action.run());
        return button;
    }

    void rowItem(LinearLayout row, View item, int height, float weight) {
        rowItem(row, item, height, weight, 3);
    }

    void rowItem(LinearLayout row, View item, int height, float weight, float verticalMargin) {
        var params = new LinearLayout.LayoutParams(0, dp(height), weight);
        params.setMargins(dp(2), dp(verticalMargin), dp(2), dp(verticalMargin));
        row.addView(item, params);
    }
}
