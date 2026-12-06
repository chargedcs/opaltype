// SPDX-License-Identifier: Unlicense
package dev.opaltype;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RuntimeShader;
import android.graphics.drawable.Drawable;
import android.view.View;

/** Refracts the settings screen's shared in-app backdrop at each card's edge. */
final class SettingsGlass extends Drawable {
    private static final String MATERIAL = """
        uniform float2 size;
        uniform float2 world;
        uniform float2 origin;
        uniform float radius;
        uniform float density;
        uniform float night;
        uniform float lens;

        half3 backdrop(float2 point) {
            float2 p = point / max(world, float2(1));
            float light = exp(-7.0 * dot(p - float2(0.12,0.16), p - float2(0.12,0.16)));
            float softShadow = exp(-5.0 * dot(p - float2(0.85,0.62), p - float2(0.85,0.62)));
            float wave = p.y - 0.38 - 0.23 * sin(p.x * 3.0);
            float ribbon = exp(-62.0 * wave * wave);
            float day = 0.941 + 0.036 * light - 0.022 * softShadow + 0.020 * ribbon;
            float dark = 0.057 + 0.047 * light + 0.039 * softShadow + 0.018 * ribbon;
            return half3(mix(day, dark, night));
        }

        half4 main(float2 xy) {
            if (lens < 0.5) return half4(backdrop(origin + xy), 1);
            float2 rel = xy - size * 0.5;
            float2 edge = abs(rel) - (size * 0.5 - radius);
            float2 tip = max(edge, float2(0));
            float sdf = length(tip) + min(max(edge.x, edge.y), 0.0) - radius;
            float2 direction = sign(rel) * (length(tip) > 0.0
                ? normalize(tip) : (edge.x > edge.y ? float2(1, 0) : float2(0, 1)));
            float bevel = 1.0 - smoothstep(0.0, 17.0 * density, -sdf);
            float2 source = origin + xy + direction * bevel * bevel * (13.0 * density);
            half3 field = backdrop(source);
            half3 glaze = half3(mix(0.997, 0.142, night));
            float directionLight = max(0.0, dot(direction, float2(-0.48, -0.88)));
            float rim = (1.0 - smoothstep(0.0, 1.4 * density, -sdf)) * directionLight;
            float shine = bevel * bevel * 0.020 * directionLight;
            half3 result = mix(field, glaze, 0.65);
            result += half3(0.024 * rim + shine);
            return half4(clamp(result, 0.0, 1.0), 1);
        }
        """;

    private final View surface;
    private final Glass glass;
    private final boolean card;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int[] position = new int[2];
    private final int[] rootPosition = new int[2];
    private RuntimeShader shader;

    SettingsGlass(View surface, Glass glass, boolean card) {
        this.surface = surface;
        this.glass = glass;
        this.card = card;
    }

    @Override public void draw(Canvas canvas) {
        var b = getBounds();
        if (b.isEmpty()) return;
        final float radius = card ? glass.dp(24) : 0;
        paint.setShader(null);
        paint.setColor(glass.dark ? (card ? 0xff242424 : 0xff131313) : (card ? 0xfffcfcfc : 0xfff2f2f2));
        paint.setStyle(Paint.Style.FILL);
        if (canvas.isHardwareAccelerated()) {
            if (shader == null) shader = new RuntimeShader(MATERIAL);
            var root = surface.getRootView();
            root.getLocationInWindow(rootPosition);
            surface.getLocationInWindow(position);
            shader.setFloatUniform("size", b.width(), b.height());
            shader.setFloatUniform("world", root.getWidth(), root.getHeight());
            shader.setFloatUniform("origin", position[0] - rootPosition[0], position[1] - rootPosition[1]);
            shader.setFloatUniform("radius", radius);
            shader.setFloatUniform("density", glass.dp(10) / 10f);
            shader.setFloatUniform("night", glass.dark ? 1f : 0f);
            shader.setFloatUniform("lens", card ? 1f : 0f);
            paint.setShader(shader);
        }
        int save = canvas.save();
        canvas.translate(b.left,b.top);
        canvas.drawRoundRect(0,0,b.width(),b.height(),radius,radius,paint);
        if (card) {
            paint.setShader(null);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(glass.dp(1));
            paint.setColor(glass.dark ? 0xff414141 : 0xffd0d0d0);
            float inset = paint.getStrokeWidth() * 0.5f;
            canvas.drawRoundRect(inset,inset,b.width()-inset,b.height()-inset,radius-inset,radius-inset,paint);
        }
        canvas.restoreToCount(save);
    }

    @Override public void setAlpha(int alpha) {}
    @Override public void setColorFilter(ColorFilter filter) {}
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
