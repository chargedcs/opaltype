// SPDX-License-Identifier: Unlicense
package dev.opaltype.engine;

/**
 * Timing curve and word-boundary calculation for accelerated backspace hold deletion.
 */
public final class DeleteLogic {
    public static final int INITIAL_DELAY_MS = 320;
    public static final int CHAR_REPEAT_STEPS = 12;

    private static final int[] WORD_DELAYS = {
            180, 160, 145, 130, 118, 106, 95, 85, 76, 68, 61, 55, 50, 46, 42, 38
    };

    private DeleteLogic() {}

    public static boolean shouldDeleteWord(int repeatCount) {
        return repeatCount > CHAR_REPEAT_STEPS;
    }

    public static int nextDelayMs(int repeatCount) {
        if (repeatCount <= CHAR_REPEAT_STEPS) {
            if (repeatCount <= 3) return 85;
            return Math.max(50, 85 - (repeatCount - 3) * 4);
        }
        int wordStep = repeatCount - CHAR_REPEAT_STEPS;
        int index = Math.min(wordStep - 1, WORD_DELAYS.length - 1);
        return WORD_DELAYS[Math.max(0, index)];
    }

    public static int wordDeleteLength(CharSequence before) {
        if (before == null || before.length() == 0) return 0;
        int len = before.length();
        int i = len;

        char tail = before.charAt(i - 1);
        if (tail == '\n') {
            return (i >= 2 && before.charAt(i - 2) == '\r') ? 2 : 1;
        }
        if (tail == '\r') {
            return 1;
        }

        while (i > 0) {
            int cp = Character.codePointBefore(before, i);
            if (cp == '\n' || cp == '\r') break;
            if (isHorizontalSpace(cp)) {
                i -= Character.charCount(cp);
            } else {
                break;
            }
        }
        if (i == 0) return len;
        char afterSpaces = before.charAt(i - 1);
        if (afterSpaces == '\n' || afterSpaces == '\r') return len - i;

        int cp = Character.codePointBefore(before, i);
        if (isWordCore(cp)) {
            while (i > 0) {
                int prev = Character.codePointBefore(before, i);
                if (isWordCore(prev)) {
                    i -= Character.charCount(prev);
                } else if ((prev == '\'' || prev == '’') && i > 1
                        && isWordCore(Character.codePointBefore(before, i - 1))) {
                    i -= 1;
                } else {
                    break;
                }
            }
        } else if (isComplexSymbol(cp)) {
            i = stepBackEmojiCluster(before, i);
        } else {
            while (i > 0) {
                int prev = Character.codePointBefore(before, i);
                if (prev == '\n' || prev == '\r' || isHorizontalSpace(prev)
                        || isWordCore(prev) || isComplexSymbol(prev)) {
                    break;
                }
                i -= Character.charCount(prev);
            }
        }
        return len - i;
    }

    private static int stepBackEmojiCluster(CharSequence before, int end) {
        int i = end;
        boolean expectBase = true;
        while (i > 0) {
            int cp = Character.codePointBefore(before, i);
            int width = Character.charCount(cp);
            if (cp == 0x200D) {
                if (expectBase) break;
                i -= width;
                expectBase = true;
                continue;
            }
            if (isEmojiModifier(cp) || cp == 0x20E3) {
                i -= width;
                expectBase = true;
                continue;
            }
            if (isRegionalIndicator(cp)) {
                i -= width;
                if (i > 0 && isRegionalIndicator(Character.codePointBefore(before, i))) {
                    i -= Character.charCount(Character.codePointBefore(before, i));
                }
                break;
            }
            if (expectBase && isComplexSymbol(cp) || (expectBase && (cp >= '0' && cp <= '9' || cp == '#' || cp == '*'))) {
                i -= width;
                expectBase = false;
                if (i > 0 && Character.codePointBefore(before, i) == 0x200D) {
                    continue;
                }
                break;
            }
            break;
        }
        return i == end && end > 0 ? end - Character.charCount(Character.codePointBefore(before, end)) : i;
    }

    private static boolean isHorizontalSpace(int cp) {
        return cp == ' ' || cp == '\t' || cp == '\u00a0' || Character.isSpaceChar(cp);
    }

    private static boolean isWordCore(int cp) {
        if (Character.isLetterOrDigit(cp)) return true;
        int type = Character.getType(cp);
        return type == Character.NON_SPACING_MARK
                || type == Character.COMBINING_SPACING_MARK
                || type == Character.ENCLOSING_MARK;
    }

    private static boolean isEmojiModifier(int cp) {
        return cp == 0xFE0F || cp == 0xFE0E || (cp >= 0x1F3FB && cp <= 0x1F3FF);
    }

    private static boolean isRegionalIndicator(int cp) {
        return cp >= 0x1F1E6 && cp <= 0x1F1FF;
    }

    private static boolean isComplexSymbol(int cp) {
        return cp >= 0x2000 || Character.charCount(cp) > 1 || isEmojiModifier(cp);
    }
}
