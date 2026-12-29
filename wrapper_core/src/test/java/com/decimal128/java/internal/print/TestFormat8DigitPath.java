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

// d128_format and d128_formatInto against the general writer (toFiniteString, the
// renderU128 path) over the 8-digit path's range and its edges: every coefficient below
// 200,000, the edges of each power of ten up to 10^9, qExp -8 to 1, both signs, the auto
// and engineering styles. Text and length must match.
class TestFormat8DigitPath {

    private static final int[] STYLES = {FORMAT_AUTO, FORMAT_ENGINEERING};
    private static final int OFF = 3;

    private static long checked = 0;

    private static void check(long c, int qExp, boolean sign, byte[] dst) {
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

    @Test
    void eightDigitRangeMatchesGeneralWriter() {
        byte[] dst = new byte[OFF + FORMAT_INTO_ROOM];
        checked = 0;
        for (int qExp = -8; qExp <= 1; qExp++) {
            for (int s = 0; s < 2; s++) {
                boolean sign = s == 1;
                for (long c = 0; c < 200_000; c++) {
                    check(c, qExp, sign, dst);
                }
                long p = 1;
                for (int k = 0; k <= 9; k++) {
                    for (long d = -3; d <= 3; d++) {
                        if (p + d >= 200_000) {
                            check(p + d, qExp, sign, dst);
                        }
                    }
                    p *= 10;
                }
                check(99_999_999L, qExp, sign, dst);
                check(12_345_678L, qExp, sign, dst);
            }
        }
        assertEquals(10L * 2 * (200_000 + 4 * 7 + 2) * 2, checked);
    }
}
