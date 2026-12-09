// SPDX-License-Identifier: Unlicense
package dev.opaltype.engine;

public final class GlidePath {
    private final float[] x = new float[256], y = new float[256];
    private int count;

    public void clear() {
        count = 0;
    }

    public void add(float nextX, float nextY) {
        int last = count - 1;
        if (last >= 0 && nextX == x[last] && nextY == y[last]) return;
        if (count == x.length) {
            for (int i = 1; i < count / 2; i++) {
                x[i] = x[i * 2];
                y[i] = y[i * 2];
            }
            count /= 2;
        }
        int index = count++;
        x[index] = nextX;
        y[index] = nextY;
    }

    boolean hasMovement() {
        return count >= 2;
    }

    Match match(float[] centresX, float[] centresY, float pitchX, float pitchY) {
        return new Match(centresX, centresY, samples(normalize(x, count, pitchX),
                normalize(y, count, pitchY), count));
    }

    private static float[] normalize(float[] points, int count, float pitch) {
        var result = new float[count];
        for (int i = 0; i < count; i++) result[i] = points[i] / pitch;
        return result;
    }

    private static final int SAMPLES = 24;

    private record Samples(float[] x, float[] y, float length) {}

    private static Samples samples(float[] x, float[] y, int size) {
        var lengths = new float[size];
        for (int i = 1; i < size; i++) {
            lengths[i] = lengths[i - 1] + length(x[i] - x[i - 1], y[i] - y[i - 1]);
        }
        float length = lengths[size - 1];
        var sx = new float[SAMPLES];
        var sy = new float[SAMPLES];
        resample(x, y, lengths, size, sx, sy);
        return new Samples(sx, sy, length);
    }

    // Comparing equal distances along the path makes the match independent of swipe speed.
    private static void resample(float[] x, float[] y, float[] lengths, int size, float[] sx, float[] sy) {
        int edge = 1;
        for (int i = 0; i < SAMPLES; i++) {
            float position = lengths[size - 1] * i / (SAMPLES - 1);
            while (edge < size - 1 && lengths[edge] < position) edge++;
            float segment = lengths[edge] - lengths[edge - 1];
            float fraction = segment == 0 ? 0 : (position - lengths[edge - 1]) / segment;
            sx[i] = x[edge - 1] + fraction * (x[edge] - x[edge - 1]);
            sy[i] = y[edge - 1] + fraction * (y[edge] - y[edge - 1]);
        }
    }

    static final class Match {
        private final float[] x, y;
        private final Samples touch;
        private final float[] wordX = new float[40], wordY = new float[40], lengths = new float[40];
        private final float[] sampleX = new float[SAMPLES], sampleY = new float[SAMPLES];

        Match(float[] x, float[] y, Samples touch) {
            this.x = x;
            this.y = y;
            this.touch = touch;
        }

        float endpoint(int key, boolean first) {
            int index = first ? 0 : SAMPLES - 1;
            return squared(x[key] - touch.x[index], y[key] - touch.y[index]);
        }

        float score(String word) {
            int size = word.length();
            if (size < 2 || size > wordX.length) return Float.POSITIVE_INFINITY;
            for (int i = 0; i < size; i++) {
                int key = word.charAt(i) - 'a';
                wordX[i] = x[key];
                wordY[i] = y[key];
                if (i > 0) lengths[i] = lengths[i - 1]
                        + length(wordX[i] - wordX[i - 1], wordY[i] - wordY[i - 1]);
            }
            float lengthError = Math.abs(lengths[size - 1] - touch.length);
            if (lengthError > touch.length * .55f + 1.1f) return Float.POSITIVE_INFINITY;
            resample(wordX, wordY, lengths, size, sampleX, sampleY);
            float error = 0;
            for (int i = 0; i < SAMPLES; i++) {
                error += squared(sampleX[i] - touch.x[i], sampleY[i] - touch.y[i]);
            }
            return error / SAMPLES + .055f * lengthError;
        }

    }

    private static float squared(float x, float y) {
        return x * x + y * y;
    }

    private static float length(float x, float y) {
        return (float) Math.sqrt(squared(x, y));
    }
}
