// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core;

import static com.decimal128.java.Decimal128.D128_POS_INFINITY;
import static com.decimal128.java.Decimal128.D128_QNAN0;
import static com.decimal128.java.Decimal128.d128_bitwiseEQ;
import static com.decimal128.java.internal.core.Round05Up.round05Up_fromTowardZero;
import static com.decimal128.java.internal.primitive.U128Arith.add_128_128x128;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.decimal128.java.Decimal128;
import com.decimal128.java.internal.primitive.U128;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

// round05Up_fromTowardZero: the last-digit fix that turns a toward-zero result
// into the round-05up result.
class TestRound05Up {

    record DigitCase(long coeff, boolean sign, boolean inexact, boolean expectedUp) {
    }

    // The toward-zero result gains one unit only when it is inexact and its last
    // digit is 0 or 5, either sign.
    static Stream<DigitCase> digitCases() {
        return Stream.of(
            new DigitCase(0, false, true, true),
            new DigitCase(5, true, true, true),
            new DigitCase(10, true, true, true),
            new DigitCase(15, false, true, true),
            new DigitCase(1, false, true, false),
            new DigitCase(4, true, true, false),
            new DigitCase(6, false, true, false),
            new DigitCase(9, true, true, false),
            new DigitCase(0, false, false, false),
            new DigitCase(5, true, false, false),
            new DigitCase(10, true, false, false),
            new DigitCase(15, false, false, false),
            new DigitCase(1, false, false, false),
            new DigitCase(4, true, false, false),
            new DigitCase(6, false, false, false),
            new DigitCase(9, true, false, false));
    }

    @ParameterizedTest
    @MethodSource("digitCases")
    void round05UpLastDigit(DigitCase tc) {
        Decimal128 t = new Decimal128(tc.sign(), -3, new U128(tc.coeff(), 0));
        Decimal128 r = round05Up_fromTowardZero(t, tc.inexact());
        long expected = tc.coeff() + ((tc.expectedUp()) ? 1 : 0);
        assertTrue(d128_bitwiseEQ(r, new Decimal128(tc.sign(), -3, new U128(expected, 0))), tc.toString());
    }

    record WideCase(long dw0, long dw1, boolean multipleOf5) {
    }

    // The last-digit test reads the whole coefficient (dw1:dw0), not just its low
    // word: 2^64 = 1 (mod 5), so the high word changes the answer.
    static Stream<WideCase> wideCases() {
        return Stream.of(
            new WideCase(0x0L, 0x1L, false) /* 2^64 */,
            new WideCase(0x4L, 0x1L, true) /* 2^64 + 4 */,
            new WideCase(0xFFFF_FFFF_FFFF_FFFFL, 0x0L, true) /* 2^64 - 1 */,
            new WideCase(0x5L, 0x3L, false) /* 3*2^64 + 5 */,
            new WideCase(0x2L, 0x3L, true) /* 3*2^64 + 2 */,
            new WideCase(0x35C9_ADC5_DEA0_0000L, 0x36L, true) /* 10^21 */,
            new WideCase(0x35C9_ADC5_DEA0_0001L, 0x36L, false) /* 10^21 + 1 */,
            new WideCase(0x378D_8E63_FFFF_FFFBL, 0x1_ED09_BEAD_87C0L, true) /* 10^34 - 5 */,
            new WideCase(0x378D_8E63_FFFF_FFFFL, 0x1_ED09_BEAD_87C0L, false) /* 10^34 - 1 */);
    }

    @ParameterizedTest
    @MethodSource("wideCases")
    void round05UpWideCoefficient(WideCase tc) {
        U128 c = new U128(tc.dw0(), tc.dw1());
        Decimal128 r = round05Up_fromTowardZero(new Decimal128(false, 0, c), true);
        U128 e = (tc.multipleOf5()) ? add_128_128x128(c.dw0, c.dw1, 1, 0) : c;
        assertTrue(d128_bitwiseEQ(r, new Decimal128(false, 0, e)), tc.toString());
    }

    // Non-finite results pass through, even when inexact.
    @Test
    void round05UpNonFinite() {
        assertTrue(d128_bitwiseEQ(round05Up_fromTowardZero(D128_POS_INFINITY, true), D128_POS_INFINITY));
        assertTrue(d128_bitwiseEQ(round05Up_fromTowardZero(D128_QNAN0, true), D128_QNAN0));
    }
}
