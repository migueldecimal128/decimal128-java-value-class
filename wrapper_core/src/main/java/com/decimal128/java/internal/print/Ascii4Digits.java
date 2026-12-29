// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.print;

// ASCII_4_DIGIT_TABLE[n] is the four ASCII digits of n < 10^4 with leading zeros, the
// thousands in the low byte (go-decimal's ascii4DigitTable), built once when the class loads.
// Two entries make the eight ASCII digits of D128Print's ascii8Digits. The array has
// ASCII_4_DIGIT_TABLE_BCE + 1 entries so that an index masked with
// ASCII_4_DIGIT_TABLE_BCE is provably in bounds (no bounds check); for n < 10^4 the mask
// changes nothing, and the entries past 9999 are never read.
final class Ascii4Digits {

    private Ascii4Digits() {
    }

    static final int ASCII_4_DIGIT_TABLE_BCE = 0x3FFF;

    private static final int[] ASCII_4_DIGIT_TABLE = build();

    private static int[] build() {
        int[] t = new int[ASCII_4_DIGIT_TABLE_BCE + 1];
        for (int n = 0; n < 10000; n++) {
            int d0 = n / 1000;
            int d1 = (n / 100) % 10;
            int d2 = (n / 10) % 10;
            int d3 = n % 10;
            t[n] = (0x30 + d0) | ((0x30 + d1) << 8) | ((0x30 + d2) << 16) | ((0x30 + d3) << 24);
        }
        return t;
    }

    // The four ASCII digits of n < 10^4, the first in the low byte.
    static int ascii4Digits(long n) {
        return ASCII_4_DIGIT_TABLE[(int) n & ASCII_4_DIGIT_TABLE_BCE];
    }
}
