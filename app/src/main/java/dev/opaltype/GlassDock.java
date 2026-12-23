// SPDX-License-Identifier: Unlicense
package dev.opaltype;

import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.os.Build;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Floating translucent capsule navigation dock with live edge refraction and a sliding pill. */
@SuppressLint("ViewConstructor")
final class GlassDock extends FrameLayout {
    record Item(int icon, String label) {}

    interface Listener {
        void onSelect(int index);
    }

    private static final String DOCK_SHADER = """
        uniform shader backdrop;
        uniform float2 size;
        uniform float2 overscan;
        uniform float2 captureSize;
        uniform float density;
        uniform float night;

        half4 main(float2 xy) {
            float radius = size.y * 0.5;
            float2 center = overscan + size * 0.5;
            float2 rel = xy - center;
            float2 halfSpan = float2(max(size.x * 0.5 - radius, 0.0), 0.0);
            float2 q = abs(rel) - halfSpan;
            float2 tip = max(q, float2(0.0));
            float sdf = length(tip) + min(max(q.x, q.y), 0.0) - radius;
            if (sdf > 1.5) return half4(0.0);

            float2 rawDir = (length(tip) > 0.001)
                ? normalize(tip)
                : (q.x > q.y ? float2(1.0, 0.0) : float2(0.0, 1.0));
            float2 dir = float2(rel.x >= 0.0 ? rawDir.x : -rawDir.x,
                                rel.y >= 0.0 ? rawDir.y : -rawDir.y);

            float bevelWidth = 14.0 * density;
            float bevel = 1.0 - smoothstep(0.0, bevelWidth, -sdf);
            float lensShift = bevel * bevel * (13.0 * density);
            float2 samplePoint = clamp(xy + dir * lensShift, float2(1.0), captureSize - float2(1.0));
            half3 field = backdrop.eval(samplePoint).rgb;

            // Neutral optical glaze matching Light and Dark surfaces.
            half3 dayGlaze = half3(0.895, 0.898, 0.910);
            half3 darkGlaze = half3(0.155, 0.155, 0.165);
            half3 glaze = mix(dayGlaze, darkGlaze, night);
            float tintMix = mix(0.44, 0.42, night);
            half3 result = mix(field, glaze, tintMix);

            // Soft top-to-bottom internal sheen.
            float v = clamp((xy.y - overscan.y) / max(size.y, 1.0), 0.0, 1.0);
            result += half3((1.0 - v) * mix(0.042, 0.048, night) - v * mix(0.018, 0.014, night));

            // Curved specular rim highlights peaking along upper curve, delicate along sides/bottom.
            float outerStroke = 1.0 - smoothstep(0.0, 1.35 * density, -sdf);
            float topLight = max(0.0, dot(dir, normalize(float2(-0.22, -0.97))));
            float bottomLight = max(0.0, dot(dir, normalize(float2(0.20, 0.98))));
            float innerGlow = bevel * bevel * topLight;

            float rimStrength = mix(0.72, 0.28, night) * outerStroke * (mix(0.22, 0.09, night) + mix(0.78, 0.91, night) * topLight);
            float counterRim = mix(0.28, 0.11, night) * outerStroke * bottomLight;
            result += half3(rimStrength + counterRim + innerGlow * mix(0.068, 0.055, night));

            // Hairline dark definition ring on light glass so capsule edges stay crisp on bright cards.
            float edgeDefine = (1.0 - smoothstep(0.0, 0.85 * density, abs(sdf + 0.45 * density)));
            result -= half3(mix(0.085, 0.0, night) * edgeDefine * (1.0 - 0.55 * topLight));

            float alpha = smoothstep(0.75, -0.75, sdf);
            return half4(clamp(result, 0.0, 1.0) * alpha, alpha);
        }
        """;

    private final Glass glass;
    private final View backdropSource;
    private final Item[] items;
    private final Listener listener;
    private final LinearLayout row;
    private final ImageView[] icons;
    private final TextView[] labels;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF pillRect = new RectF();
    private final int[] sourcePos = new int[2];
    private final int[] dockPos = new int[2];
    private final int overscan;
    private final int dockHeight;
    private final int pillInset;
    private final float blurPx;

    private RenderNode backdropNode;
    private RuntimeShader dockShader;
    private boolean backdropDirty = true;
    private int lastCaptureW;
    private int lastCaptureH;

    private int selectedIndex;
    private float pillPosition;
    private float pillLift;
    private ValueAnimator pillAnimator;
    private boolean dragging;
    private float downX;
    private int dragStartIndex;

    GlassDock(Glass glass, View backdropSource, Item[] items, int initialIndex, Listener listener) {
        super(glass.context);
        this.glass = glass;
        this.backdropSource = backdropSource;
        this.items = items;
        this.listener = listener;
        this.selectedIndex = Math.max(0, Math.min(items.length - 1, initialIndex));
        this.pillPosition = selectedIndex;
        this.overscan = glass.dp(18);
        this.dockHeight = glass.dp(62);
        this.pillInset = glass.dp(4);
        this.blurPx = glass.dp(13);

        setWillNotDraw(false);
        setClipChildren(false);
        setClipToPadding(false);
        GlassMotion.preferSmoothMotion(this);

        // Native capsule outline provides smooth soft ambient elevation shadow.
        setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), view.getHeight() * 0.5f);
            }
        });
        setElevation(glass.dp(glass.dark ? 10 : 8));
        if (Build.VERSION.SDK_INT >= 28) {
            setOutlineAmbientShadowColor(glass.dark ? 0x66000000 : 0x26000000);
            setOutlineSpotShadowColor(glass.dark ? 0x99000000 : 0x33000000);
        }

        row = new LinearLayout(glass.context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(pillInset, pillInset, pillInset, pillInset);
        addView(row, new LayoutParams(-1, -1));

        icons = new ImageView[items.length];
        labels = new TextView[items.length];
        for (int i = 0; i < items.length; i++) {
            final int index = i;
            var tab = new LinearLayout(glass.context);
            tab.setOrientation(LinearLayout.VERTICAL);
            tab.setGravity(Gravity.CENTER);
            tab.setContentDescription(items[i].label());
            tab.setFocusable(true);
            tab.setClickable(true);
            tab.setOnClickListener(view -> select(index, true));

            var icon = new ImageView(glass.context);
            icon.setImageResource(items[i].icon());
            icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            var iconParams = new LinearLayout.LayoutParams(glass.dp(21), glass.dp(21));
            iconParams.bottomMargin = glass.dp(2);
            tab.addView(icon, iconParams);

            var label = glass.text(items[i].label(), 10.5f);
            label.setSingleLine(true);
            label.setLetterSpacing(-0.01f);
            tab.addView(label, new LinearLayout.LayoutParams(-2, -2));

            icons[i] = icon;
            labels[i] = label;
            row.addView(tab, new LinearLayout.LayoutParams(0, -1, 1f));
        }
        applyTabStyles(selectedIndex);
    }

    int dockHeightPx() {
        return dockHeight;
    }

    int selectedIndex() {
        return selectedIndex;
    }

    void invalidateBackdrop() {
        backdropDirty = true;
        invalidate();
    }

    void select(int index, boolean notify) {
        int clamped = Math.max(0, Math.min(items.length - 1, index));
        boolean changed = clamped != selectedIndex;
        selectedIndex = clamped;
        applyTabStyles(clamped);
        animatePillTo(clamped);
        if (changed && notify) {
            listener.onSelect(clamped);
        }
        invalidateBackdrop();
    }

    private void applyTabStyles(int active) {
        int activeInk = glass.dark ? 0xffffffff : 0xff0d0d0f;
        int inactiveInk = glass.dark ? 0xb3e8e8ed : 0xa81c1c1e;
        for (int i = 0; i < items.length; i++) {
            boolean isActive = i == active;
            icons[i].setImageTintList(ColorStateList.valueOf(isActive ? activeInk : inactiveInk));
            labels[i].setTextColor(isActive ? activeInk : inactiveInk);
            glass.font(labels[i], isActive ? 640 : 510, 11);
            ((View) icons[i].getParent()).setSelected(isActive);
        }
    }

    private void animatePillTo(float target) {
        if (pillAnimator != null) {
            pillAnimator.cancel();
            pillAnimator = null;
        }
        if (!ValueAnimator.areAnimatorsEnabled() || Math.abs(pillPosition - target) < 0.002f) {
            pillPosition = target;
            pillLift = 0f;
            invalidate();
            return;
        }
        final float start = pillPosition;
        final float startLift = pillLift;
        pillAnimator = ValueAnimator.ofFloat(0f, 1f);
        pillAnimator.setDuration(260);
        pillAnimator.setInterpolator(GlassMotion.EASE);
        pillAnimator.addUpdateListener(anim -> {
            float t = (float) anim.getAnimatedValue();
            pillPosition = start + (target - start) * t;
            // Subtle optical swell mid-glide that settles back flush at rest.
            pillLift = (1f - t) * startLift + (float) Math.sin(t * Math.PI) * 0.65f;
            invalidate();
        });
        pillAnimator.start();
    }

    @Override protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int maxW = glass.dp(380);
        int sideMargin = glass.dp(20);
        int available = MeasureSpec.getSize(widthMeasureSpec);
        int w = Math.min(maxW, Math.max(glass.dp(220), available - 2 * sideMargin));
        super.onMeasure(
                MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(dockHeight, MeasureSpec.EXACTLY));
    }

    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        invalidateOutline();
        backdropDirty = true;
    }

    @Override public boolean onInterceptTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN -> {
                downX = event.getX();
                dragStartIndex = selectedIndex;
                dragging = false;
            }
            case MotionEvent.ACTION_MOVE -> {
                if (Math.abs(event.getX() - downX) > glass.dp(10)) {
                    dragging = true;
                    return true;
                }
            }
            default -> { }
        }
        return false;
    }

    @Override @SuppressLint("ClickableViewAccessibility")
    public boolean onTouchEvent(MotionEvent event) {
        int innerW = Math.max(1, getWidth() - 2 * pillInset);
        float segW = innerW / (float) items.length;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN -> {
                downX = event.getX();
                dragStartIndex = selectedIndex;
                return true;
            }
            case MotionEvent.ACTION_MOVE -> {
                dragging = true;
                if (pillAnimator != null) {
                    pillAnimator.cancel();
                    pillAnimator = null;
                }
                float raw = (event.getX() - pillInset) / segW - 0.5f;
                pillPosition = Math.max(0f, Math.min(items.length - 1f, raw));
                pillLift = 1f;
                int hover = Math.round(pillPosition);
                applyTabStyles(hover);
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                int target = dragging ? Math.round(pillPosition) : dragStartIndex;
                dragging = false;
                select(target, true);
                return true;
            }
            default -> { return super.onTouchEvent(event); }
        }
    }

    @Override protected void dispatchDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        if (canvas.isHardwareAccelerated()) {
            drawHardwareGlass(canvas, w, h);
        } else {
            drawSoftwareGlass(canvas, w, h);
        }
        drawActivePill(canvas, w, h);
        super.dispatchDraw(canvas);
    }

    private void drawHardwareGlass(Canvas canvas, int w, int h) {
        int capW = w + 2 * overscan;
        int capH = h + 2 * overscan;
        if (backdropNode == null || lastCaptureW != capW || lastCaptureH != capH) {
            backdropNode = new RenderNode("opaltype-dock-backdrop");
            backdropNode.setPosition(0, 0, capW, capH);
            lastCaptureW = capW;
            lastCaptureH = capH;
            backdropDirty = true;
        }
        if (backdropDirty && backdropSource != null && backdropSource.getWidth() > 0) {
            backdropSource.getLocationInWindow(sourcePos);
            getLocationInWindow(dockPos);
            float dx = (dockPos[0] - sourcePos[0]) - overscan;
            float dy = (dockPos[1] - sourcePos[1]) - overscan;

            var rec = backdropNode.beginRecording(capW, capH);
            rec.drawColor(glass.dark ? 0xff131313 : 0xfff2f2f2);
            rec.translate(-dx, -dy);
            backdropSource.draw(rec);
            backdropNode.endRecording();

            if (dockShader == null) dockShader = new RuntimeShader(DOCK_SHADER);
            dockShader.setFloatUniform("size", w, h);
            dockShader.setFloatUniform("overscan", overscan, overscan);
            dockShader.setFloatUniform("captureSize", capW, capH);
            dockShader.setFloatUniform("density", glass.dp(10) / 10f);
            dockShader.setFloatUniform("night", glass.dark ? 1f : 0f);

            var blur = RenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP);
            var lens = RenderEffect.createRuntimeShaderEffect(dockShader, "backdrop");
            backdropNode.setRenderEffect(RenderEffect.createChainEffect(lens, blur));
            backdropDirty = false;
        }

        int save = canvas.save();
        canvas.translate(-overscan, -overscan);
        canvas.drawRenderNode(backdropNode);
        canvas.restoreToCount(save);
    }

    private void drawSoftwareGlass(Canvas canvas, int w, int h) {
        float r = h * 0.5f;
        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(glass.dark ? 0xd9202024 : 0xdbfafafa);
        canvas.drawRoundRect(0, 0, w, h, r, r, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(glass.dp(0.85f));
        paint.setColor(glass.dark ? 0x40ffffff : 0x26000000);
        float half = paint.getStrokeWidth() * 0.5f;
        canvas.drawRoundRect(half, half, w - half, h - half, r - half, r - half, paint);
    }

    private void drawActivePill(Canvas canvas, int w, int h) {
        float innerW = w - 2f * pillInset;
        float segW = innerW / items.length;
        float swell = pillLift * glass.dp(1.5f);
        float left = pillInset + pillPosition * segW - swell;
        float right = left + segW + swell * 2f;
        float top = pillInset - swell * 0.6f;
        float bottom = h - pillInset + swell * 0.6f;
        pillRect.set(left, top, right, bottom);
        float r = pillRect.height() * 0.5f;

        // Luminous pill contrast matching Light and Dark glass indicators.
        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
        if (glass.dark) {
            int alpha = Math.round((0.21f + 0.08f * pillLift) * 255f);
            paint.setColor((alpha << 24) | 0xffffff);
        } else {
            int alpha = Math.round((0.92f + 0.06f * pillLift) * 255f);
            paint.setColor((alpha << 24) | 0xffffff);
        }
        canvas.drawRoundRect(pillRect, r, r, paint);

        // Directional top-to-bottom specular rim inside the active capsule.
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(glass.dp(0.85f));
        float inset = paint.getStrokeWidth() * 0.5f;
        paint.setShader(new LinearGradient(
                0, pillRect.top, 0, pillRect.bottom,
                glass.dark ? 0x3affffff : 0xffffffff,
                glass.dark ? 0x0dffffff : 0x16000000,
                Shader.TileMode.CLAMP));
        canvas.drawRoundRect(
                pillRect.left + inset, pillRect.top + inset,
                pillRect.right - inset, pillRect.bottom - inset,
                r - inset, r - inset, paint);
        paint.setShader(null);
    }
}
