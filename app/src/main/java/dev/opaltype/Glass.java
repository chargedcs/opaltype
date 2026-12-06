// SPDX-License-Identifier: Unlicense
package dev.opaltype;

import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Typeface;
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
    private static Typeface inter;

    Glass(Context context) {
        this.context = context;
        dark = dark(context);
        ink = dark ? 0xfff5f5f5 : 0xff171717;
        dim = dark ? 0xffbbbbbb : 0xff555555;
        accent = dark ? 0xffb7b7b7 : 0xff3a3a3a;
        if (inter == null) {
            inter = new Typeface.Builder(context.getAssets(), "fonts/Inter.ttf").setFallback("sans-serif").build();
        }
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
        text.setTypeface(inter);
        text.setFontVariationSettings("'wght' " + weight + ", 'opsz' " + optical);
    }

    int dp(float value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    GradientDrawable panel(boolean translucent) {
        int[] stops;
        if (dark) {
            stops = translucent ? new int[] {0xca2e2e2e, 0xed232323, 0xf4202020}
                    : new int[] {0xff2b2b2b, 0xff212121, 0xff202020};
        } else {
            stops = translucent ? new int[] {0xc7f0f0f0, 0xe1e6e6e6, 0xf0eaeaea}
                    : new int[] {0xffeeeeee, 0xffe6e6e6, 0xffeaeaea};
        }
        var surface = new GradientDrawable(GradientDrawable.Orientation.TL_BR, stops);
        surface.setCornerRadii(new float[] {dp(25),dp(25),dp(25),dp(25),0,0,0,0});
        surface.setStroke(dp(1), dark ? 0xff383838 : 0xffd5d5d5);
        return surface;
    }

    void styleKey(View view, boolean utility, boolean selected) {
        int top;
        int bottom;
        if (selected) {
            top = dark ? 0xff636363 : 0xffeeeeee;
            bottom = dark ? 0xff525252 : 0xffdedede;
        } else if (utility) {
            top = dark ? 0xff454545 : 0xfffdfdfd;
            bottom = dark ? 0xff434343 : 0xfffbfbfb;
        } else {
            top = dark ? 0xff494949 : 0xffffffff;
            bottom = dark ? 0xff464646 : 0xfffdfdfd;
        }
        int rim = selected ? (dark ? 0xff707070 : 0xffb0b0b0) : dark ? 0xff535353 : 0xffe8e8e8;
        float radius = utility ? 11 : 8.5f;
        var state = new StateListDrawable();
        state.addState(new int[]{android.R.attr.state_pressed},
                keyFace(pressed(top), pressed(bottom), rim, radius));
        state.addState(new int[0], keyFace(top, bottom, rim, radius));
        view.setBackground(state);
    }

    private GradientDrawable keyFace(int top, int bottom, int rim, float radius) {
        var shape = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{top,bottom});
        shape.setCornerRadius(dp(radius));
        shape.setStroke(dp(0.65f),rim);
        return shape;
    }

    private int pressed(int gray) {
        int level = Math.max(0,Math.min(255,(gray & 0xff) + (dark ? 18 : -18)));
        return 0xff000000 | level*0x010101;
    }

    void floatingControl(View view) {
        int[] fill = dark ? new int[]{0xff383838,0xff303030} : new int[]{0xffffffff,0xfff3f3f3};
        var lens = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, fill);
        lens.setCornerRadius(dp(24));
        lens.setStroke(dp(0.6f), dark ? 0xff4c4c4c : 0xffdedede);
        var touch = new RippleDrawable(ColorStateList.valueOf(dark ? 0x26ffffff : 0x16000000), lens, null);
        view.setBackground(new InsetDrawable(touch, 0, dp(5), 0, dp(5)));
    }

    void textField(View view) {
        var shape = new GradientDrawable();
        shape.setColor(dark ? 0xff242424 : 0xfff5f5f5);
        shape.setCornerRadius(dp(12));
        shape.setStroke(dp(1), dark ? 0xff474747 : 0xffd5d5d5);
        view.setBackground(shape);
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

    void rowItem(LinearLayout row, View item, int height, float weight, int verticalMargin) {
        var params = new LinearLayout.LayoutParams(0, dp(height), weight);
        params.setMargins(dp(2), dp(verticalMargin), dp(2), dp(verticalMargin));
        row.addView(item, params);
    }
}
