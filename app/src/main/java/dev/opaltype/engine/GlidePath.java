// SPDX-License-Identifier: Unlicense
package dev.opaltype.engine;

public final class GlidePath {
    private final float[] x = new float[256], y = new float[256];
    private final char[] keys = new char[256];
    private final StringBuilder turns = new StringBuilder();
    private int count;

    public void clear() {
        count = 0;
    }

    public void add(float nextX, float nextY, char key) {
        int last = count - 1;
        if (last >= 0 && nextX == x[last] && nextY == y[last] && key == keys[last]) return;
        int index = count < keys.length ? count++ : last;
        x[index] = nextX;
        y[index] = nextY;
        keys[index] = key;
    }

    public String turns(float tolerance) {
        if (count < 3) return "";
        turns.setLength(0);
        turns.append(keys[0]);
        appendBends(0, count - 1, tolerance * tolerance);
        appendKey(keys[count - 1]);
        return turns.length() < 3 || turns.length() > 32 ? "" : turns.toString();
    }

    // Keep bends whose distance from a straight segment exceeds the touch tolerance.
    private void appendBends(int first, int last, float threshold) {
        float dx = x[last] - x[first], dy = y[last] - y[first];
        float length = dx * dx + dy * dy;
        float furthest = threshold;
        int bend = -1;
        for (int i = first + 1; i < last; i++) {
            float px = x[i] - x[first], py = y[i] - y[first];
            float along = length == 0 ? 0 : Math.max(0, Math.min(1, (px * dx + py * dy) / length));
            float offsetX = px - along * dx, offsetY = py - along * dy;
            float distance = offsetX * offsetX + offsetY * offsetY;
            if (distance > furthest) {
                bend = i;
                furthest = distance;
            }
        }
        if (bend < 0) return;
        appendBends(first, bend, threshold);
        appendKey(keys[bend]);
        appendBends(bend, last, threshold);
    }

    private void appendKey(char key) {
        if (turns.charAt(turns.length() - 1) != key) turns.append(key);
    }
}
