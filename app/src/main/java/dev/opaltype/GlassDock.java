// SPDX-License-Identifier: Unlicense
package dev.opaltype;

import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.res.ColorStateList;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Choreographer;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Floating translucent capsule navigation dock with detached expandable search and lens physics. */
@SuppressLint("ViewConstructor")
final class GlassDock extends FrameLayout {
    record Item(int icon, String label) {}

    interface Listener {
        void onSelect(int index);
        void onSearchOpenChanged(boolean open);
        void onSearchQueryChanged(String query);
    }

    private static final String DOCK_SHADER = """
        uniform shader backdrop;
        uniform float2 overscan;
        uniform float2 captureSize;
        uniform float4 leftRect;
        uniform float4 rightRect;
        uniform float density;
        uniform float night;

        float pillSdf(float2 p, float4 rect, out float2 outDir) {
            float2 size = max(rect.zw - rect.xy, float2(1.0));
            float radius = size.y * 0.5;
            float2 center = (rect.xy + rect.zw) * 0.5;
            float2 rel = p - center;
            float2 halfSpan = float2(max(size.x * 0.5 - radius, 0.0), 0.0);
            float2 q = abs(rel) - halfSpan;
            float2 tip = max(q, float2(0.0));
            float d = length(tip) + min(max(q.x, q.y), 0.0) - radius;
            float2 rawDir = (length(tip) > 0.001)
                ? normalize(tip)
                : (q.x > q.y ? float2(1.0, 0.0) : float2(0.0, 1.0));
            outDir = float2(rel.x >= 0.0 ? rawDir.x : -rawDir.x,
                            rel.y >= 0.0 ? rawDir.y : -rawDir.y);
            return d;
        }

        half4 shadeGlass(float2 xy, float sdf, float2 dir) {
            float bevelWidth = 7.5 * density;
            float bevel = 1.0 - smoothstep(0.0, bevelWidth, -sdf);
            float bend = bevel * bevel * bevel * (10.0 * density);
            float chroma = bevel * (0.9 * density);

            float2 uvBase = clamp(xy + dir * bend, float2(1.0), captureSize - float2(1.0));
            float2 uvR = clamp(uvBase + dir * chroma, float2(1.0), captureSize - float2(1.0));
            float2 uvB = clamp(uvBase - dir * chroma, float2(1.0), captureSize - float2(1.0));
            half3 field = half3(
                backdrop.eval(uvR).r,
                backdrop.eval(uvBase).g,
                backdrop.eval(uvB).b
            );

            // Soft shoulder clamp prevents bright toggles/cards from blowing out dark glass.
            field = mix(field, min(field, half3(0.42)), night * 0.85);

            // Calm, uniform neutral optical veil without interior vertical gradients.
            half3 dayVeil = half3(0.922, 0.925, 0.938);
            half3 darkVeil = half3(0.145, 0.148, 0.160);
            half3 veil = mix(dayVeil, darkVeil, night);
            float veilMix = mix(0.76, 0.84, night);
            half3 result = mix(field, veil, veilMix);

            // Razor-thin specular rim hugging the curved edge.
            float stroke = 1.0 - smoothstep(0.0, 1.05 * density, -sdf);
            float vertLight = max(0.0, dot(dir, float2(0.0, -1.0))) * 0.68
                            + max(0.0, dot(dir, float2(0.0, 1.0))) * 0.42;
            float rimGain = mix(0.38, 0.25, night) * stroke * (0.28 + 0.72 * vertLight);
            result += half3(rimGain);

            // Subtle neutral hairline keeps bright Light-mode capsules crisp over white cards.
            float hairline = 1.0 - smoothstep(0.0, 0.72 * density, abs(sdf + 0.35 * density));
            result -= half3(mix(0.095, 0.0, night) * hairline);

            // Whisper-light rim bounce right inside the curved perimeter.
            float micro = bevel * bevel * 0.022;
            result += half3(micro);

            float alpha = smoothstep(0.75, -0.75, sdf);
            return half4(clamp(result, 0.0, 1.0) * alpha, alpha);
        }

        half4 main(float2 xy) {
            float2 p = xy - overscan;
            float2 dirL = float2(0.0, -1.0);
            float2 dirR = float2(0.0, -1.0);
            float dL = pillSdf(p, leftRect, dirL);
            float dR = pillSdf(p, rightRect, dirR);
            float d = min(dL, dR);
            if (d > 1.5) return half4(0.0);
            float2 dir = (dL <= dR) ? dirL : dirR;
            return shadeGlass(xy, d, dir);
        }
        """;

    private static final String LENS_SHADER = """
        uniform shader backdrop;
        uniform float2 overscan;
        uniform float2 captureSize;
        uniform float4 lensRect;
        uniform float lift;
        uniform float density;
        uniform float night;

        half4 main(float2 xy) {
            float2 p = xy - overscan;
            float2 size = max(lensRect.zw - lensRect.xy, float2(1.0));
            float radius = size.y * 0.5;
            float2 center = (lensRect.xy + lensRect.zw) * 0.5;
            float2 rel = p - center;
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

            float bevelW = 11.5 * density;
            float bevel = 1.0 - smoothstep(0.0, bevelW, -sdf);
            float normR = clamp(-sdf / max(radius, 1.0), 0.0, 1.0);
            float mag = 1.0 + 0.14 * lift * normR;
            float2 magLocal = center + rel / mag;
            float2 edgePush = dir * (bevel * bevel * 10.5 * density * lift);
            float2 chroma = dir * (bevel * 1.55 * density * lift);

            float2 bBase = clamp(overscan + magLocal + edgePush, float2(1.0), captureSize - float2(1.0));
            float2 bR = clamp(bBase + chroma, float2(1.0), captureSize - float2(1.0));
            float2 bB = clamp(bBase - chroma, float2(1.0), captureSize - float2(1.0));
            half3 back = half3(backdrop.eval(bR).r, backdrop.eval(bBase).g, backdrop.eval(bB).b);

            half3 glassTint = mix(half3(0.99, 0.995, 1.0), half3(0.32, 0.325, 0.345), night);
            half3 comp = mix(back, glassTint, mix(0.30, 0.24, night) * lift);

            float stroke = 1.0 - smoothstep(0.0, 2.8 * density, -sdf);
            float topArc = max(0.0, dot(dir, normalize(float2(-0.10, -0.995))));
            float botArc = max(0.0, dot(dir, normalize(float2(0.10, 0.995))));
            float rimLight = stroke * (mix(0.42, 0.24, night) * (0.28 + 0.72 * topArc)
                                     + mix(0.20, 0.12, night) * botArc);
            float meniscus = bevel * bevel * mix(0.075, 0.06, night);
            comp += half3(rimLight + meniscus) * lift;

            float outlineDark = 1.0 - smoothstep(0.0, 0.75 * density, abs(sdf + 0.3 * density));
            comp -= half3(mix(0.09, 0.0, night) * outlineDark * lift);

            float alpha = smoothstep(0.75, -0.75, sdf) * clamp(lift * 1.15, 0.0, 1.0);
            return half4(clamp(comp, 0.0, 1.0) * alpha, alpha);
        }
        """;

    private final Glass glass;
    private final View backdropSource;
    private final Item[] items;
    private final Listener listener;

    private final LinearLayout row;
    private final View[] tabViews;
    private final ImageView[] icons;
    private final TextView[] labels;
    private final ImageView collapsedTabIcon;
    private final ImageView searchCircleIcon;
    private final LinearLayout searchContent;
    private final EditText searchInput;
    private final ImageView clearSearch;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF leftRect = new RectF();
    private final RectF rightRect = new RectF();
    private final RectF pillRect = new RectF();
    private final RectF lensRect = new RectF();
    private final int[] sourcePos = new int[2];
    private final int[] dockPos = new int[2];

    private final int overscan;
    private final int dockHeight;
    private final int searchHeight;
    private final int gapPx;
    private final int pillInset;
    private final float blurPx;

    private RenderNode backdropNode;
    private RenderNode rawBackdropNode;
    private RenderNode lensNode;
    private RuntimeShader dockShader;
    private RuntimeShader lensShader;
    private boolean backdropDirty = true;
    private int lastCaptureW;
    private int lastCaptureH;

    private int selectedIndex;
    private float pillPos;
    private float pillTarget;
    private float pillVel;
    private float lensLift;
    private float lensLiftTarget;
    private float searchPressScale = 1f;

    private boolean springActive;
    private long lastFrameNanos;
    private boolean dragging;
    private float downX;
    private float lastDragX;
    private int dragStartIndex;

    private boolean searchExpanded;
    private float searchProgress;
    private ValueAnimator searchAnimator;
    private ValueAnimator searchPressAnimator;

    private final Choreographer.FrameCallback springFrame = new Choreographer.FrameCallback() {
        @Override public void doFrame(long frameTimeNanos) {
            stepSpring(frameTimeNanos);
        }
    };

    GlassDock(Glass glass, View backdropSource, Item[] items, int initialIndex, Listener listener) {
        super(glass.context);
        this.glass = glass;
        this.backdropSource = backdropSource;
        this.items = items;
        this.listener = listener;
        this.selectedIndex = Math.max(0, Math.min(items.length - 1, initialIndex));
        this.pillPos = selectedIndex;
        this.pillTarget = selectedIndex;
        this.overscan = glass.dp(22);
        this.dockHeight = glass.dp(64);
        this.searchHeight = glass.dp(52);
        this.gapPx = glass.dp(10);
        this.pillInset = glass.dp(4);
        this.blurPx = glass.dp(22);

        setWillNotDraw(false);
        setClipChildren(false);
        setClipToPadding(false);
        GlassMotion.preferSmoothMotion(this);
        setOutlineProvider(ViewOutlineProvider.BACKGROUND);

        shadowPaint.setStyle(Paint.Style.FILL);
        shadowPaint.setColor(glass.dark ? 0x66000000 : 0x1b000000);
        shadowPaint.setMaskFilter(new BlurMaskFilter(glass.dp(glass.dark ? 11 : 9), BlurMaskFilter.Blur.NORMAL));

        row = new LinearLayout(glass.context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(pillInset, pillInset, pillInset, pillInset);
        addView(row, new LayoutParams(0, dockHeight));

        tabViews = new View[items.length];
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
            tab.setOnClickListener(view -> {
                if (searchExpanded) return;
                select(index, true);
            });

            var icon = new ImageView(glass.context);
            icon.setImageResource(items[i].icon());
            icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            var iconParams = new LinearLayout.LayoutParams(glass.dp(20), glass.dp(20));
            iconParams.bottomMargin = glass.dp(1);
            tab.addView(icon, iconParams);

            var label = glass.text(items[i].label(), 10.0f);
            label.setSingleLine(true);
            label.setLetterSpacing(-0.01f);
            tab.addView(label, new LinearLayout.LayoutParams(-2, -2));

            tabViews[i] = tab;
            icons[i] = icon;
            labels[i] = label;
            row.addView(tab, new LinearLayout.LayoutParams(0, -1, 1f));
        }

        collapsedTabIcon = new ImageView(glass.context);
        collapsedTabIcon.setImageResource(items[selectedIndex].icon());
        collapsedTabIcon.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        collapsedTabIcon.setImageTintList(ColorStateList.valueOf(glass.ink));
        collapsedTabIcon.setContentDescription("Close search");
        collapsedTabIcon.setClickable(true);
        collapsedTabIcon.setFocusable(true);
        collapsedTabIcon.setAlpha(0f);
        collapsedTabIcon.setVisibility(View.GONE);
        collapsedTabIcon.setOnClickListener(view -> closeSearch());
        addView(collapsedTabIcon, new LayoutParams(searchHeight, searchHeight));

        searchCircleIcon = new ImageView(glass.context);
        searchCircleIcon.setImageResource(R.drawable.ic_dock_search);
        searchCircleIcon.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        searchCircleIcon.setImageTintList(ColorStateList.valueOf(glass.ink));
        searchCircleIcon.setContentDescription("Search settings");
        searchCircleIcon.setClickable(true);
        searchCircleIcon.setFocusable(true);
        searchCircleIcon.setOnClickListener(view -> openSearch());
        searchCircleIcon.setOnTouchListener((view, event) -> {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN -> animateSearchPress(1.08f);
                case MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> animateSearchPress(1f);
                default -> { }
            }
            return false;
        });
        addView(searchCircleIcon, new LayoutParams(dockHeight, dockHeight));

        searchContent = new LinearLayout(glass.context);
        searchContent.setOrientation(LinearLayout.HORIZONTAL);
        searchContent.setGravity(Gravity.CENTER_VERTICAL);
        searchContent.setPadding(glass.dp(15), 0, glass.dp(10), 0);
        searchContent.setAlpha(0f);
        searchContent.setVisibility(View.GONE);

        var leadingIcon = new ImageView(glass.context);
        leadingIcon.setImageResource(R.drawable.ic_dock_search);
        leadingIcon.setImageTintList(ColorStateList.valueOf(glass.dim));
        leadingIcon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        var leadParams = new LinearLayout.LayoutParams(glass.dp(18), glass.dp(18));
        leadParams.setMarginEnd(glass.dp(8));
        searchContent.addView(leadingIcon, leadParams);

        searchInput = new EditText(glass.context);
        searchInput.setBackground(null);
        searchInput.setHint("Search settings");
        searchInput.setHintTextColor(glass.dim);
        searchInput.setTextColor(glass.ink);
        searchInput.setTextSize(15.5f);
        glass.font(searchInput, 460, 16);
        searchInput.setSingleLine(true);
        searchInput.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        searchInput.setPadding(0, 0, glass.dp(6), 0);
        searchInput.setOnEditorActionListener((v, actionId, event) -> actionId == EditorInfo.IME_ACTION_SEARCH);
        searchContent.addView(searchInput, new LinearLayout.LayoutParams(0, -1, 1f));

        clearSearch = new ImageView(glass.context);
        clearSearch.setImageResource(R.drawable.ic_dock_close);
        clearSearch.setImageTintList(ColorStateList.valueOf(glass.dim));
        clearSearch.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        clearSearch.setPadding(glass.dp(7), glass.dp(7), glass.dp(7), glass.dp(7));
        clearSearch.setContentDescription("Clear search");
        clearSearch.setClickable(true);
        clearSearch.setFocusable(true);
        clearSearch.setVisibility(View.GONE);
        clearSearch.setOnClickListener(view -> searchInput.setText(""));
        searchContent.addView(clearSearch, new LinearLayout.LayoutParams(glass.dp(32), glass.dp(32)));

        searchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                String value = s == null ? "" : s.toString();
                clearSearch.setVisibility(value.isEmpty() ? View.GONE : View.VISIBLE);
                listener.onSearchQueryChanged(value);
            }
        });
        addView(searchContent, new LayoutParams(0, searchHeight));

        applyTabStyles(selectedIndex);
    }

    int dockHeightPx() {
        return dockHeight;
    }

    int selectedIndex() {
        return selectedIndex;
    }

    boolean isSearchExpanded() {
        return searchExpanded;
    }

    EditText searchInput() {
        return searchInput;
    }

    void invalidateBackdrop() {
        backdropDirty = true;
        invalidate();
    }

    void openSearch() {
        if (searchExpanded) return;
        searchExpanded = true;
        collapsedTabIcon.setImageResource(items[selectedIndex].icon());
        collapsedTabIcon.setVisibility(View.VISIBLE);
        searchContent.setVisibility(View.VISIBLE);
        animateSearchProgress(1f);
        listener.onSearchOpenChanged(true);
    }

    void closeSearch() {
        if (!searchExpanded) return;
        searchExpanded = false;
        if (searchInput.length() > 0) searchInput.setText("");
        searchInput.clearFocus();
        animateSearchProgress(0f);
        listener.onSearchOpenChanged(false);
    }

    void select(int index, boolean notify) {
        int clamped = Math.max(0, Math.min(items.length - 1, index));
        boolean changed = clamped != selectedIndex;
        selectedIndex = clamped;
        collapsedTabIcon.setImageResource(items[clamped].icon());
        applyTabStyles(clamped);
        pillTarget = clamped;
        if (Math.abs(pillPos - clamped) > 0.02f) {
            lensLiftTarget = 0.85f;
        } else {
            lensLiftTarget = 0f;
        }
        startSpring();
        if (changed && notify) {
            listener.onSelect(clamped);
        }
        invalidateBackdrop();
    }

    private void animateSearchPress(float target) {
        if (searchPressAnimator != null) searchPressAnimator.cancel();
        if (!ValueAnimator.areAnimatorsEnabled()) {
            searchPressScale = target;
            updateGeometry();
            invalidate();
            return;
        }
        searchPressAnimator = ValueAnimator.ofFloat(searchPressScale, target);
        searchPressAnimator.setDuration(target > 1f ? 110 : 180);
        searchPressAnimator.setInterpolator(GlassMotion.EASE);
        searchPressAnimator.addUpdateListener(anim -> {
            searchPressScale = (float) anim.getAnimatedValue();
            updateGeometry();
            invalidate();
        });
        searchPressAnimator.start();
    }

    private void animateSearchProgress(float target) {
        if (searchAnimator != null) {
            searchAnimator.cancel();
            searchAnimator = null;
        }
        if (!ValueAnimator.areAnimatorsEnabled()) {
            searchProgress = target;
            updateGeometry();
            backdropDirty = true;
            invalidate();
            return;
        }
        final float start = searchProgress;
        searchAnimator = ValueAnimator.ofFloat(0f, 1f);
        searchAnimator.setDuration(300);
        searchAnimator.setInterpolator(GlassMotion.EASE);
        searchAnimator.addUpdateListener(anim -> {
            float t = (float) anim.getAnimatedValue();
            searchProgress = start + (target - start) * t;
            updateGeometry();
            backdropDirty = true;
            invalidate();
        });
        searchAnimator.start();
    }

    private void startSpring() {
        if (!ValueAnimator.areAnimatorsEnabled()) {
            pillPos = pillTarget;
            pillVel = 0f;
            lensLift = 0f;
            lensLiftTarget = 0f;
            applyTabHoverScales();
            invalidate();
            return;
        }
        if (!springActive) {
            springActive = true;
            lastFrameNanos = 0L;
            Choreographer.getInstance().postFrameCallback(springFrame);
        }
    }

    private void stepSpring(long frameTimeNanos) {
        if (!springActive) return;
        float dt = lastFrameNanos == 0L ? (1f / 120f) : (frameTimeNanos - lastFrameNanos) * 1e-9f;
        lastFrameNanos = frameTimeNanos;
        dt = Math.max(0.001f, Math.min(0.032f, dt));

        if (!dragging) {
            // Underdamped spring delivers crisp liquid overshoot and smooth settling.
            float stiffness = 340f;
            float damping = 21f;
            float acc = (pillTarget - pillPos) * stiffness - pillVel * damping;
            pillVel += acc * dt;
            pillPos += pillVel * dt;

            float dist = Math.abs(pillTarget - pillPos);
            float speed = Math.abs(pillVel);
            if (dist < 0.08f && speed < 0.35f) {
                lensLiftTarget = 0f;
            }
        }

        float liftSpeed = lensLiftTarget > lensLift ? 18f : 11f;
        lensLift += (lensLiftTarget - lensLift) * Math.min(1f, liftSpeed * dt);

        applyTabHoverScales();
        invalidate();

        boolean settled = !dragging
                && Math.abs(pillTarget - pillPos) < 0.0015f
                && Math.abs(pillVel) < 0.015f
                && Math.abs(lensLift - lensLiftTarget) < 0.004f
                && lensLiftTarget == 0f;
        if (settled) {
            pillPos = pillTarget;
            pillVel = 0f;
            lensLift = 0f;
            springActive = false;
            applyTabHoverScales();
            invalidate();
        } else {
            Choreographer.getInstance().postFrameCallback(springFrame);
        }
    }

    private void applyTabStyles(int active) {
        int activeInk = glass.dark ? 0xffffffff : 0xff0d0d0f;
        int inactiveInk = glass.dark ? 0xb8e8e8ed : 0xbd1c1c1e;
        for (int i = 0; i < items.length; i++) {
            boolean isActive = i == active;
            icons[i].setImageTintList(ColorStateList.valueOf(isActive ? activeInk : inactiveInk));
            labels[i].setTextColor(isActive ? activeInk : inactiveInk);
            glass.font(labels[i], isActive ? 630 : 500, 11);
            tabViews[i].setSelected(isActive);
        }
    }

    private void applyTabHoverScales() {
        for (int i = 0; i < items.length; i++) {
            float proximity = Math.max(0f, 1f - Math.abs(pillPos - i));
            float scale = 1f + 0.09f * proximity * lensLift;
            tabViews[i].setScaleX(scale);
            tabViews[i].setScaleY(scale);
        }
    }

    @Override protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int maxW = glass.dp(420);
        int sideMargin = glass.dp(18);
        int available = MeasureSpec.getSize(widthMeasureSpec);
        int w = Math.min(maxW, Math.max(glass.dp(260), available - 2 * sideMargin));
        super.onMeasure(
                MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(dockHeight, MeasureSpec.EXACTLY));
    }

    @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        updateGeometry();
        int w = right - left;
        if (w <= 0) return;

        int leftW = Math.max(0, Math.round(leftRect.width()));
        int leftH = Math.max(0, Math.round(leftRect.height()));
        int leftX = Math.round(leftRect.left);
        int leftY = Math.round(leftRect.top);
        row.measure(MeasureSpec.makeMeasureSpec(Math.max(1, w - dockHeight - gapPx), MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(dockHeight, MeasureSpec.EXACTLY));
        row.layout(leftX, leftY, leftX + row.getMeasuredWidth(), leftY + row.getMeasuredHeight());

        collapsedTabIcon.measure(MeasureSpec.makeMeasureSpec(leftW, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(leftH, MeasureSpec.EXACTLY));
        collapsedTabIcon.layout(leftX, leftY, leftX + leftW, leftY + leftH);

        int rightW = Math.max(0, Math.round(rightRect.width()));
        int rightH = Math.max(0, Math.round(rightRect.height()));
        int rightX = Math.round(rightRect.left);
        int rightY = Math.round(rightRect.top);
        searchCircleIcon.measure(MeasureSpec.makeMeasureSpec(rightW, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(rightH, MeasureSpec.EXACTLY));
        searchCircleIcon.layout(rightX, rightY, rightX + rightW, rightY + rightH);

        int expandedW = Math.max(1, w - searchHeight - gapPx);
        searchContent.measure(MeasureSpec.makeMeasureSpec(expandedW, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(searchHeight, MeasureSpec.EXACTLY));
        searchContent.layout(rightX, rightY, rightX + expandedW, rightY + searchHeight);
    }

    private void updateGeometry() {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        float p = searchProgress;
        float barH = h + (searchHeight - h) * p;
        float top = (h - barH) * 0.5f;
        float bottom = top + barH;

        float leftRestW = Math.max(dockHeight, w - dockHeight - gapPx);
        float leftW = leftRestW + (searchHeight - leftRestW) * p;
        leftRect.set(0f, top, leftW, bottom);

        float rightLeft = leftW + gapPx;
        rightRect.set(rightLeft, top, w, bottom);

        if (searchPressScale != 1f && p < 0.05f) {
            float cx = rightRect.centerX();
            float cy = rightRect.centerY();
            float hw = rightRect.width() * 0.5f * searchPressScale;
            float hh = rightRect.height() * 0.5f * searchPressScale;
            rightRect.set(cx - hw, cy - hh, cx + hw, cy + hh);
        }

        // Cross-fade resting tabs vs collapsed active icon.
        float tabsAlpha = Math.max(0f, 1f - p * 2.2f);
        row.setAlpha(tabsAlpha);
        row.setVisibility(tabsAlpha > 0.01f ? View.VISIBLE : View.INVISIBLE);

        float collapseAlpha = Math.max(0f, (p - 0.35f) / 0.65f);
        collapsedTabIcon.setAlpha(collapseAlpha);
        collapsedTabIcon.setVisibility(searchExpanded || collapseAlpha > 0.01f ? View.VISIBLE : View.GONE);

        // Cross-fade right search circle vs expanded search field.
        float searchIconAlpha = Math.max(0f, 1f - p * 2.5f);
        searchCircleIcon.setAlpha(searchIconAlpha);
        searchCircleIcon.setVisibility(searchIconAlpha > 0.01f ? View.VISIBLE : View.GONE);

        float fieldAlpha = Math.max(0f, (p - 0.3f) / 0.7f);
        searchContent.setAlpha(fieldAlpha);
        searchContent.setVisibility(searchExpanded || fieldAlpha > 0.01f ? View.VISIBLE : View.GONE);

        int lX = Math.round(leftRect.left);
        int lY = Math.round(leftRect.top);
        int lW = Math.max(1, Math.round(leftRect.width()));
        int lH = Math.max(1, Math.round(leftRect.height()));
        collapsedTabIcon.layout(lX, lY, lX + lW, lY + lH);

        int rX = Math.round(rightRect.left);
        int rY = Math.round(rightRect.top);
        int rW = Math.max(1, Math.round(rightRect.width()));
        int rH = Math.max(1, Math.round(rightRect.height()));
        searchCircleIcon.layout(rX, rY, rX + rW, rY + rH);
        searchContent.layout(rX, rY, rX + Math.max(1, w - searchHeight - gapPx), rY + searchHeight);
    }

    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        updateGeometry();
        backdropDirty = true;
    }

    @Override protected void onDetachedFromWindow() {
        springActive = false;
        Choreographer.getInstance().removeFrameCallback(springFrame);
        if (searchAnimator != null) searchAnimator.cancel();
        if (searchPressAnimator != null) searchPressAnimator.cancel();
        super.onDetachedFromWindow();
    }

    @Override public boolean onInterceptTouchEvent(MotionEvent event) {
        if (searchExpanded || searchProgress > 0.05f) return false;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN -> {
                if (event.getX() <= leftRect.right) {
                    downX = event.getX();
                    lastDragX = downX;
                    dragStartIndex = selectedIndex;
                    dragging = false;
                }
            }
            case MotionEvent.ACTION_MOVE -> {
                if (event.getX() <= leftRect.right + glass.dp(12)
                        && Math.abs(event.getX() - downX) > glass.dp(8)) {
                    dragging = true;
                    lensLiftTarget = 1f;
                    startSpring();
                    return true;
                }
            }
            default -> { }
        }
        return false;
    }

    @Override @SuppressLint("ClickableViewAccessibility")
    public boolean onTouchEvent(MotionEvent event) {
        if (searchExpanded || searchProgress > 0.05f) return super.onTouchEvent(event);
        float innerW = Math.max(1f, leftRect.width() - 2f * pillInset);
        float segW = innerW / items.length;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN -> {
                if (event.getX() > leftRect.right) return false;
                downX = event.getX();
                lastDragX = downX;
                dragStartIndex = selectedIndex;
                lensLiftTarget = 1f;
                startSpring();
                return true;
            }
            case MotionEvent.ACTION_MOVE -> {
                dragging = true;
                float x = event.getX();
                float dx = x - lastDragX;
                lastDragX = x;
                float raw = (x - pillInset) / segW - 0.5f;
                float maxIdx = items.length - 1f;
                // Gentle rubber-band past either end of the capsule.
                if (raw < 0f) pillPos = raw * 0.14f;
                else if (raw > maxIdx) pillPos = maxIdx + (raw - maxIdx) * 0.14f;
                else pillPos = raw;
                pillVel = Math.max(-14f, Math.min(14f, (dx / Math.max(1f, segW)) * 60f));
                lensLiftTarget = 1f;
                int hover = Math.max(0, Math.min(items.length - 1, Math.round(pillPos)));
                applyTabStyles(hover);
                startSpring();
                return true;
            }
            case MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                int target = dragging
                        ? Math.max(0, Math.min(items.length - 1, Math.round(pillPos)))
                        : dragStartIndex;
                dragging = false;
                lensLiftTarget = 0f;
                select(target, true);
                return true;
            }
            default -> {
                return super.onTouchEvent(event);
            }
        }
    }

    @Override protected void dispatchDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;
        updateGeometry();

        // Soft ambient drop shadows under both floating glass pieces.
        float shadowY = glass.dp(glass.dark ? 6 : 5);
        float leftR = leftRect.height() * 0.5f;
        float rightR = rightRect.height() * 0.5f;
        canvas.drawRoundRect(leftRect.left, leftRect.top + shadowY,
                leftRect.right, leftRect.bottom + shadowY, leftR, leftR, shadowPaint);
        canvas.drawRoundRect(rightRect.left, rightRect.top + shadowY,
                rightRect.right, rightRect.bottom + shadowY, rightR, rightR, shadowPaint);

        if (canvas.isHardwareAccelerated()) {
            drawHardwareDock(canvas, w, h);
        } else {
            drawSoftwareDock(canvas);
        }
    }

    private void drawHardwareDock(Canvas canvas, int w, int h) {
        int capW = w + 2 * overscan;
        int capH = h + 2 * overscan;
        if (backdropNode == null || lastCaptureW != capW || lastCaptureH != capH) {
            backdropNode = new RenderNode("opaltype-dock-backdrop");
            backdropNode.setPosition(0, 0, capW, capH);
            rawBackdropNode = new RenderNode("opaltype-dock-raw");
            rawBackdropNode.setPosition(0, 0, capW, capH);
            lensNode = new RenderNode("opaltype-dock-lens");
            lensNode.setPosition(0, 0, capW, capH);
            lastCaptureW = capW;
            lastCaptureH = capH;
            backdropDirty = true;
        }

        if (backdropDirty && backdropSource != null && backdropSource.getWidth() > 0) {
            backdropSource.getLocationInWindow(sourcePos);
            getLocationInWindow(dockPos);
            float dx = (dockPos[0] - sourcePos[0]) - overscan;
            float dy = (dockPos[1] - sourcePos[1]) - overscan;

            var rawRec = rawBackdropNode.beginRecording(capW, capH);
            rawRec.drawColor(glass.dark ? 0xff131313 : 0xfff2f2f2);
            rawRec.translate(-dx, -dy);
            backdropSource.draw(rawRec);
            rawBackdropNode.endRecording();

            var rec = backdropNode.beginRecording(capW, capH);
            rec.drawRenderNode(rawBackdropNode);
            backdropNode.endRecording();
            backdropDirty = false;
        }

        if (dockShader == null) dockShader = new RuntimeShader(DOCK_SHADER);
        dockShader.setFloatUniform("overscan", overscan, overscan);
        dockShader.setFloatUniform("captureSize", capW, capH);
        dockShader.setFloatUniform("leftRect", leftRect.left, leftRect.top, leftRect.right, leftRect.bottom);
        dockShader.setFloatUniform("rightRect", rightRect.left, rightRect.top, rightRect.right, rightRect.bottom);
        dockShader.setFloatUniform("density", glass.dp(10) / 10f);
        dockShader.setFloatUniform("night", glass.dark ? 1f : 0f);
        var blur = RenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP);
        var shell = RenderEffect.createRuntimeShaderEffect(dockShader, "backdrop");
        backdropNode.setRenderEffect(RenderEffect.createChainEffect(shell, blur));

        int save = canvas.save();
        canvas.translate(-overscan, -overscan);
        canvas.drawRenderNode(backdropNode);
        canvas.restoreToCount(save);

        // Resting flat pill inside the left capsule (fades clear as lens droplet rises).
        if (searchProgress < 0.35f) {
            drawActivePill(canvas, Math.max(0f, 1f - searchProgress / 0.35f));
        }

        // Draw tab content outside the lens droplet, then magnified glass droplet + icons inside (no double glyphs).
        boolean showLens = lensLift > 0.01f && searchProgress < 0.05f;
        if (showLens) {
            computeLensRect();
            float r = lensRect.height() * 0.5f;
            var clipPath = new android.graphics.Path();
            clipPath.addRoundRect(lensRect, r, r, android.graphics.Path.Direction.CW);

            int saveBase = canvas.save();
            canvas.clipOutPath(clipPath);
            super.dispatchDraw(canvas);
            canvas.restoreToCount(saveBase);

            drawLensOverlay(canvas, capW, capH, clipPath);
        } else {
            super.dispatchDraw(canvas);
        }
    }

    private void drawLensOverlay(Canvas canvas, int capW, int capH, android.graphics.Path clipPath) {
        // Soft drop shadow cast by the lifted droplet onto the capsule beneath it.
        float r = lensRect.height() * 0.5f;
        float dropY = glass.dp(3.0f) * lensLift;
        int prevShadow = shadowPaint.getColor();
        shadowPaint.setColor(glass.dark
                ? (Math.round(0x50 * lensLift) << 24)
                : (Math.round(0x22 * lensLift) << 24));
        canvas.drawRoundRect(lensRect.left, lensRect.top + dropY,
                lensRect.right, lensRect.bottom + dropY, r, r, shadowPaint);
        shadowPaint.setColor(prevShadow);

        if (lensShader == null) lensShader = new RuntimeShader(LENS_SHADER);
        lensShader.setFloatUniform("overscan", overscan, overscan);
        lensShader.setFloatUniform("captureSize", capW, capH);
        lensShader.setFloatUniform("lensRect", lensRect.left, lensRect.top, lensRect.right, lensRect.bottom);
        lensShader.setFloatUniform("lift", lensLift);
        lensShader.setFloatUniform("density", glass.dp(10) / 10f);
        lensShader.setFloatUniform("night", glass.dark ? 1f : 0f);

        var lensRec = lensNode.beginRecording(capW, capH);
        lensRec.drawRenderNode(rawBackdropNode);
        lensNode.endRecording();
        var slightBlur = RenderEffect.createBlurEffect(glass.dp(2.5f), glass.dp(2.5f), Shader.TileMode.CLAMP);
        var refract = RenderEffect.createRuntimeShaderEffect(lensShader, "backdrop");
        lensNode.setRenderEffect(RenderEffect.createChainEffect(refract, slightBlur));

        int save = canvas.save();
        canvas.translate(-overscan, -overscan);
        canvas.drawRenderNode(lensNode);
        canvas.restoreToCount(save);

        // Magnify the tab icons/labels cleanly once inside the clear lens droplet.
        save = canvas.save();
        canvas.clipPath(clipPath);
        float scale = 1f + 0.11f * lensLift;
        canvas.scale(scale, scale, lensRect.centerX(), lensRect.centerY());
        super.dispatchDraw(canvas);
        canvas.restoreToCount(save);
    }

    private void drawSoftwareDock(Canvas canvas) {
        float leftR = leftRect.height() * 0.5f;
        float rightR = rightRect.height() * 0.5f;
        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(glass.dark ? 0xe6202024 : 0xecfafafc);
        canvas.drawRoundRect(leftRect, leftR, leftR, paint);
        canvas.drawRoundRect(rightRect, rightR, rightR, paint);

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(glass.dp(0.75f));
        paint.setColor(glass.dark ? 0x33ffffff : 0x1e000000);
        float half = paint.getStrokeWidth() * 0.5f;
        canvas.drawRoundRect(leftRect.left + half, leftRect.top + half,
                leftRect.right - half, leftRect.bottom - half, leftR - half, leftR - half, paint);
        canvas.drawRoundRect(rightRect.left + half, rightRect.top + half,
                rightRect.right - half, rightRect.bottom - half, rightR - half, rightR - half, paint);

        if (searchProgress < 0.35f) {
            drawActivePill(canvas, Math.max(0f, 1f - searchProgress / 0.35f));
        }
        super.dispatchDraw(canvas);
    }

    private void computeLensRect() {
        float innerW = Math.max(1f, leftRect.width() - 2f * pillInset);
        float segW = innerW / items.length;
        float stretch = Math.max(-0.22f, Math.min(0.22f, pillVel * 0.018f));
        float swellX = lensLift * glass.dp(4.0f);
        float swellY = lensLift * glass.dp(3.0f);
        float baseLeft = leftRect.left + pillInset + pillPos * segW;
        float extraLeft = Math.max(0f, -stretch * segW * 0.36f);
        float extraRight = Math.max(0f, stretch * segW * 0.36f);
        float anchorPad = glass.dp(2.0f);
        lensRect.set(
                Math.max(leftRect.left - anchorPad, baseLeft - swellX - extraLeft),
                leftRect.top + pillInset - swellY,
                Math.min(leftRect.right + anchorPad, baseLeft + segW + swellX + extraRight),
                leftRect.bottom - pillInset + swellY
        );
    }

    private void drawActivePill(Canvas canvas, float visibilityAlpha) {
        float innerW = Math.max(1f, leftRect.width() - 2f * pillInset);
        float segW = innerW / items.length;
        float swellX = lensLift * glass.dp(2.5f);
        float swellY = lensLift * glass.dp(1.0f);
        float left = leftRect.left + pillInset + pillPos * segW - swellX;
        float right = left + segW + swellX * 2f;
        float top = leftRect.top + pillInset - swellY;
        float bottom = leftRect.bottom - pillInset + swellY;
        pillRect.set(left, top, right, bottom);
        float r = pillRect.height() * 0.5f;

        // Calm, flat resting indicator without vertical gradients or glossy strokes.
        float restFade = Math.max(0f, 1f - lensLift * 0.92f) * visibilityAlpha;
        if (restFade <= 0.01f) return;
        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
        if (glass.dark) {
            int alpha = Math.round(0.24f * restFade * 255f);
            paint.setColor((alpha << 24) | 0xffffff);
            canvas.drawRoundRect(pillRect, r, r, paint);
        } else {
            int alpha = Math.round(0.94f * restFade * 255f);
            paint.setColor((alpha << 24) | 0xffffff);
            canvas.drawRoundRect(pillRect, r, r, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(glass.dp(0.65f));
            paint.setColor(Math.round(0x18 * restFade) << 24);
            canvas.drawRoundRect(pillRect, r, r, paint);
        }
    }
}
