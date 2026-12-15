// SPDX-License-Identifier: Unlicense
package dev.opaltype.engine;

import java.util.Arrays;

/**
 * Pure-Java key hit-testing model with zero per-touch allocations.
 * Bridges inter-key/inter-row dead zones via continuous Voronoi cells,
 * ergonomic downward thumb parallax correction, and anchored dynamic hit targets.
 */
public final class TouchModel {
    public static final byte ROLE_LETTER = 0;
    public static final byte ROLE_SYMBOL = 1;
    public static final byte ROLE_SHIFT = 2;
    public static final byte ROLE_DELETE = 3;
    public static final byte ROLE_SPACE = 4;
    public static final byte ROLE_NUMBERS = 5;
    public static final byte ROLE_ACTION = 6;

    private float[] left = new float[64];
    private float[] top = new float[64];
    private float[] right = new float[64];
    private float[] bottom = new float[64];
    private float[] cx = new float[64];
    private float[] cy = new float[64];
    private float[] halfUnit = new float[64];
    private byte[] role = new byte[64];
    private char[] letter = new char[64];
    private float[] widthScratch = new float[64];

    private int count;
    private float pitchX = 1f;
    private float pitchY = 1f;
    private float keyHeight = 1f;
    private float yBias;

    public void clear() {
        count = 0;
    }

    public void add(float l, float t, float r, float b, byte keyRole, char keyLetter) {
        if (count == left.length) grow();
        int i = count++;
        left[i] = l;
        top[i] = t;
        right[i] = r;
        bottom[i] = b;
        role[i] = keyRole;
        letter[i] = keyLetter;
    }

    private void grow() {
        int next = left.length * 2;
        left = Arrays.copyOf(left, next);
        top = Arrays.copyOf(top, next);
        right = Arrays.copyOf(right, next);
        bottom = Arrays.copyOf(bottom, next);
        cx = Arrays.copyOf(cx, next);
        cy = Arrays.copyOf(cy, next);
        halfUnit = Arrays.copyOf(halfUnit, next);
        role = Arrays.copyOf(role, next);
        letter = Arrays.copyOf(letter, next);
        widthScratch = Arrays.copyOf(widthScratch, next);
    }

    public void finish(float pitchX, float pitchY, float keyHeight, boolean landscape) {
        this.pitchX = Math.max(1f, pitchX);
        this.pitchY = Math.max(1f, pitchY);
        this.keyHeight = Math.max(1f, keyHeight);
        float rowGap = Math.max(0f, this.pitchY - this.keyHeight);
        this.yBias = Math.min((landscape ? 0.05f : 0.08f) * this.keyHeight, rowGap * 0.40f);

        int unitCount = 0;
        for (int i = 0; i < count; i++) {
            if (role[i] == ROLE_LETTER) widthScratch[unitCount++] = right[i] - left[i];
        }
        if (unitCount == 0) {
            for (int i = 0; i < count; i++) {
                if (role[i] == ROLE_SYMBOL) widthScratch[unitCount++] = right[i] - left[i];
            }
        }
        float unitWidth;
        if (unitCount > 0) {
            Arrays.sort(widthScratch, 0, unitCount);
            unitWidth = widthScratch[unitCount / 2];
        } else {
            unitWidth = this.pitchX * 0.88f;
        }

        for (int i = 0; i < count; i++) {
            cx[i] = (left[i] + right[i]) * 0.5f;
            cy[i] = (top[i] + bottom[i]) * 0.5f;
            halfUnit[i] = Math.min((right[i] - left[i]) * 0.5f, unitWidth * 0.5f);
        }
    }

    public int resolve(float x, float y, float[] nextWeights, float endWeight, boolean dynamic, boolean midWord) {
        if (count == 0) return -1;

        if (dynamic) {
            for (int i = 0; i < count; i++) {
                float w = right[i] - left[i];
                float h = bottom[i] - top[i];
                if (role[i] == ROLE_LETTER) {
                    if (x > left[i] + 0.16f * w && x < right[i] - 0.16f * w
                            && y > top[i] + 0.16f * h && y < bottom[i] - 0.16f * h) {
                        return i;
                    }
                } else {
                    if (x > left[i] + 0.12f * w && x < right[i] - 0.12f * w
                            && y > top[i] + 0.15f * h && y < bottom[i] - 0.15f * h) {
                        return i;
                    }
                }
            }
        }

        float ey = y - yBias;
        int best = -1;
        float bestCost = Float.POSITIVE_INFINITY;
        for (int i = 0; i < count; i++) {
            float rx = Math.max(left[i] + halfUnit[i], Math.min(x, right[i] - halfUnit[i]));
            float dx = (x - rx) / pitchX;
            float dy = (ey - cy[i]) / pitchY;
            float cost = dx * dx + dy * dy;
            if (dynamic && nextWeights != null) {
                byte r = role[i];
                if (r == ROLE_LETTER) {
                    char ch = letter[i];
                    if (ch >= 'a' && ch <= 'z') {
                        float maxBonus = midWord ? 0.24f : 0.12f;
                        cost -= maxBonus * nextWeights[ch - 'a'];
                    }
                } else if (r == ROLE_SPACE && midWord && endWeight > 0f) {
                    cost -= 0.10f * endWeight;
                } else if ((r == ROLE_SHIFT || r == ROLE_DELETE) && midWord) {
                    cost += 0.04f;
                }
            }
            if (cost < bestCost) {
                bestCost = cost;
                best = i;
            }
        }
        return best;
    }

    public int resolveLetter(float x, float y) {
        float ey = y - yBias;
        int best = -1;
        float bestDist = Float.POSITIVE_INFINITY;
        for (int i = 0; i < count; i++) {
            if (role[i] != ROLE_LETTER) continue;
            float dx = (x - cx[i]) / pitchX;
            float dy = (ey - cy[i]) / pitchY;
            float d = dx * dx + dy * dy;
            if (d < bestDist) {
                bestDist = d;
                best = i;
            }
        }
        return best;
    }

    public int count() { return count; }
    public float keyHeight() { return keyHeight; }
    public float pitchX() { return pitchX; }
    public float pitchY() { return pitchY; }
    public float yBias() { return yBias; }
    public float left(int i) { return left[i]; }
    public float top(int i) { return top[i]; }
    public float right(int i) { return right[i]; }
    public float bottom(int i) { return bottom[i]; }
    public float cx(int i) { return cx[i]; }
    public float cy(int i) { return cy[i]; }
    public byte role(int i) { return role[i]; }
    public char letter(int i) { return letter[i]; }
}
