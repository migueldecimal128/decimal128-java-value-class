// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.print;

import static com.decimal128.java.Decimal128.d128_zero;
import static com.decimal128.java.Decimal128.decimalFNZ_64x64;
import static com.decimal128.java.internal.print.D128Print.FORMAT_AUTO;
import static com.decimal128.java.internal.print.D128Print.FORMAT_ENGINEERING;
import static com.decimal128.java.internal.print.D128Print.FORMAT_INTO_ROOM;
import static com.decimal128.java.internal.print.D128Print.d128_format;
import static com.decimal128.java.internal.print.D128Print.d128_formatInto;
import static com.decimal128.java.internal.print.D128Print.toFiniteString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.fail;

import com.decimal128.java.Decimal128;
import com.decimal128.java.internal.primitive.U128;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;

// The 8-digit path of d128_format and d128_formatInto (a coefficient below 10^8, qExp
// from -6 to 0, auto and engineering styles) against the general writer
// (toFiniteString), text and length.
class TestFormat8DigitPath {

    private static final int[] STYLES = {FORMAT_AUTO, FORMAT_ENGINEERING};
    private static final int OFF = 3;

    private long checked = 0;

    private void check(long c, int qExp, boolean sign, byte[] dst) {
        Decimal128 x = (c == 0) ? d128_zero(sign, qExp) : decimalFNZ_64x64(sign, qExp, c, 0);
        for (int style : STYLES) {
            AsciiBuffer ascii = new AsciiBuffer();
            String want = ascii.str(toFiniteString(ascii, sign, qExp, new U128(c, 0), style));
            String got = d128_format(x, style);
            if (!want.equals(got)) {
                fail("d128_format(" + (sign ? "-" : "") + c + "E" + qExp + ", " + style + ") = "
                        + got + ", want " + want);
            }
            int end = d128_formatInto(dst, OFF, x, style);
            String into = new String(dst, OFF, end - OFF, StandardCharsets.ISO_8859_1);
            if (!want.equals(into)) {
                fail("d128_formatInto(" + (sign ? "-" : "") + c + "E" + qExp + ", " + style + ") = "
                        + into + ", want " + want);
            }
            checked += 1;
        }
    }

    // Compares both entries with toFiniteString for each coefficient, at every qExp from
    // -7 to 1 (the range and one past each end), both signs, auto and engineering.
    private void compare(long[] coefficients) {
        byte[] dst = new byte[OFF + FORMAT_INTO_ROOM];
        for (int qExp = -7; qExp <= 1; qExp++) {
            for (long c : coefficients) {
                check(c, qExp, false, dst);
                check(c, qExp, true, dst);
            }
        }
    }

    @Test
    void everyCoefficientBelow200000() {
        long[] coefficients = new long[200_000];
        for (int i = 0; i < coefficients.length; i++) {
            coefficients[i] = i;
        }
        compare(coefficients);
        assertEquals(200_000L * 9 * 2 * 2, checked);
    }

    // The edges of each power of ten to 10^9, and pseudo-random coefficients below 10^8.
    @Test
    void powerOfTenEdgesAndRandomCoefficients() {
        long[] coefficients = new long[10 * 7 + 100_000];
        int n = 0;
        long p = 1;
        for (int k = 0; k <= 9; k++) {
            for (long d = -3; d <= 3; d++) {
                if (p + d >= 0) {
                    coefficients[n++] = p + d;
                }
            }
            p *= 10;
        }
        long r = 0x9E3779B97F4A7C15L;
        for (int i = 0; i < 100_000; i++) {
            r ^= r << 13;
            r ^= r >>> 7;
            r ^= r << 17;
            coefficients[n++] = Long.remainderUnsigned(r, 100_000_000L);
        }
        compare(java.util.Arrays.copyOf(coefficients, n));
    }
}
