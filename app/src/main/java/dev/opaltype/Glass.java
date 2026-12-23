// SPDX-License-Identifier: Unlicense
package dev.opaltype;

import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.util.SparseArray;
import android.view.View;
import android.widget.ImageButton;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.LayerDrawable;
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
            fill = dark ? 0xff5c5c60 : 0xffe6e6e9;
        } else if (utility) {
            fill = dark ? 0xff464649 : 0xffffffff;
        } else {
            fill = dark ? 0xff464649 : 0xffffffff;
        }
        int rim = selected ? (dark ? 0xff6e6e74 : 0xffc6c6cc) : (dark ? 0x00000000 : 0x00000000);
        float radius = utility ? 11f : 9.5f;
        var state = new StateListDrawable();
        state.addState(new int[]{android.R.attr.state_pressed},
                keyFace(pressed(fill), rim, radius, true));
        state.addState(new int[0], keyFace(fill, rim, radius, false));
        view.setBackground(state);
    }

    private Drawable keyFace(int fill, int rim, float radius, boolean isPressed) {
        float corner = dp(radius);
        var top = new GradientDrawable();
        top.setColor(fill);
        top.setCornerRadius(corner);
        if (rim != 0) top.setStroke(dp(0.65f), rim);
        if (isPressed) return top;
        var lip = new GradientDrawable();
        lip.setColor(dark ? 0x55000000 : 0x26000000);
        lip.setCornerRadius(corner);
        var layers = new LayerDrawable(new Drawable[]{lip, top});
        int shadow = Math.max(1, dp(1f));
        layers.setLayerInset(1, 0, 0, 0, shadow);
        return layers;
    }

    private int pressed(int grey) {
        int r = (grey >> 16) & 0xff;
        int g = (grey >> 8) & 0xff;
        int b = grey & 0xff;
        int delta = dark ? 18 : -18;
        r = Math.max(0, Math.min(255, r + delta));
        g = Math.max(0, Math.min(255, g + delta));
        b = Math.max(0, Math.min(255, b + delta));
        return 0xff000000 | (r << 16) | (g << 8) | b;
    }

    GradientDrawable characterPreviewFace() {
        var shape = new GradientDrawable();
        shape.setColor(dark ? 0xff464649 : 0xffffffff);
        shape.setCornerRadius(dp(13.5f));
        shape.setStroke(dp(0.65f), dark ? 0xff5a5a60 : 0xffd8d8dd);
        return shape;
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
        shape.setColor(dark ? 0xff2c2c30 : 0xffdcdce2);
        shape.setCornerRadius(dp(19));
        view.setBackground(shape);
    }

    void capsulePill(View view, boolean filled) {
        var face = new GradientDrawable();
        face.setCornerRadius(dp(19));
        face.setColor(dark ? 0xff38383c : 0xffffffff);
        if (filled) face.setStroke(dp(0.75f), dark ? 0xff4e4e54 : 0xffd4d4d9);
        var feedback = ColorStateList.valueOf(dark ? 0x22ffffff : 0x12000000);
        view.setBackground(new RippleDrawable(feedback, filled ? face : null, filled ? null : face));
    }

    void circularPill(View view, boolean filled) {
        var face = new GradientDrawable();
        face.setShape(GradientDrawable.OVAL);
        face.setColor(dark ? 0xff38383c : 0xffffffff);
        if (filled) face.setStroke(dp(0.65f), dark ? 0xff4e4e54 : 0xffd8d8dd);
        var feedback = ColorStateList.valueOf(dark ? 0x24ffffff : 0x14000000);
        view.setBackground(new RippleDrawable(feedback, filled ? face : null, filled ? null : face));
    }

    void searchDismissPill(View view) {
        var face = new GradientDrawable();
        face.setShape(GradientDrawable.OVAL);
        face.setColor(dark ? 0xff2c2c30 : 0xffdcdce2);
        var feedback = ColorStateList.valueOf(dark ? 0x24ffffff : 0x14000000);
        view.setBackground(new RippleDrawable(feedback, face, face));
    }

    void segmentedTrack(View view) {
        var shape = new GradientDrawable();
        shape.setColor(dark ? 0xff2c2c2e : 0xffe2e2e7);
        shape.setCornerRadius(dp(20));
        view.setBackground(shape);
    }

    void segmentedThumb(View view, boolean active) {
        var face = new GradientDrawable();
        face.setCornerRadius(dp(17));
        face.setColor(dark ? 0xff636366 : 0xffffffff);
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
        rowItem(row, item, height, weight, 2, verticalMargin);
    }

    void rowItem(LinearLayout row, View item, int height, float weight, float horizontalMargin, float verticalMargin) {
        var params = new LinearLayout.LayoutParams(0, dp(height), weight);
        params.setMargins(dp(horizontalMargin), dp(verticalMargin), dp(horizontalMargin), dp(verticalMargin));
        row.addView(item, params);
    }
}
