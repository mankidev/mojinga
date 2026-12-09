package com.mojinga.search;

import java.util.Arrays;

final class Lex {
    static final int EXACT = 0;
    static final int SUB = 1;
    static final int WORD = 2;
    static final int HEAD = 3;
    static final int ALNUM = 4;
    static final int LWORD = 5;
    static final int LHEAD = 6;
    static final int AHEAD = 7;
    private static final long OFFSET = 0xcbf29ce484222325L;
    private static final long PRIME = 0x100000001b3L;

    private Lex() {
    }

    static long hash(CharSequence s) {
        long h = OFFSET;
        for (int i = 0; i < s.length(); i++) {
            h ^= s.charAt(i);
            h *= PRIME;
        }
        return h;
    }

    static final class Hashes {
        private final long[] sorted;

        Hashes(long[] values) {
            sorted = values.clone();
            Arrays.sort(sorted);
        }

        boolean contains(long h) {
            return Arrays.binarySearch(sorted, h) >= 0;
        }

        boolean contains(String s) {
            return s != null && contains(hash(s));
        }
    }

    static final class Bag {
        private final int kind;
        private final int maxLen;
        private final Hashes set;

        Bag(int kind, int maxLen, long[] hashes) {
            this.kind = kind;
            this.maxLen = maxLen;
            this.set = new Hashes(hashes);
        }

        boolean has(String s) {
            return set.contains(s);
        }

        boolean find(CharSequence text) {
            if (text == null) return false;
            int n = text.length();
            for (int i = 0; i < n; i++) {
                if (!startOk(text, i)) continue;
                long h = OFFSET;
                int stop = Math.min(n, i + maxLen);
                for (int j = i; j < stop; j++) {
                    h ^= text.charAt(j);
                    h *= PRIME;
                    if (set.contains(h) && endOk(text, j + 1)) return true;
                }
            }
            return false;
        }

        private boolean startOk(CharSequence t, int i) {
            switch (kind) {
                case WORD:
                case HEAD:
                    return word(t, i - 1) != word(t, i);
                case AHEAD:
                    return i > 0 && t.charAt(i - 1) == ' ';
                case ALNUM:
                    return i == 0 || !Character.isLetterOrDigit(t.charAt(i - 1));
                case LWORD:
                case LHEAD:
                    return i == 0 || !Character.isLetter(t.charAt(i - 1));
                default:
                    return true;
            }
        }

        private boolean endOk(CharSequence t, int end) {
            switch (kind) {
                case WORD:
                    return word(t, end - 1) != word(t, end);
                case ALNUM:
                    return end >= t.length() || !Character.isLetterOrDigit(t.charAt(end));
                case LWORD:
                    return end >= t.length() || !Character.isLetter(t.charAt(end));
                default:
                    return true;
            }
        }

        private static boolean word(CharSequence t, int i) {
            if (i < 0 || i >= t.length()) return false;
            char c = t.charAt(i);
            return c == '_' || Character.isLetterOrDigit(c);
        }
    }

    static boolean any(CharSequence text, Bag... bags) {
        for (Bag b : bags) if (b.find(text)) return true;
        return false;
    }
}
