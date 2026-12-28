// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core;

import static com.decimal128.java.internal.core.DivPow10.div_256_pow10_q128res;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_EXACT;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_GT_HALF;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_HALF;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_LT_HALF;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.decimal128.java.internal.primitive.Quot128Residue;
import com.decimal128.java.internal.primitive.U256;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

// Ported from Swift TestU256DivPow10.swift. Exercises the Core div_256_pow10
// dispatch (barrett single-step, barrett-loop, and the 128-bit fall-through)
// across all four residue cases and dividends up to 77 digits.
//
// The 128-bit quotient is rendered for comparison by wrapping it in a U256 and
// using U256's decimal toString (Java U128.toString is hex, not decimal).
class TestU256DivPow10 {

    record TC(String dividend, int pow10, String quotient, int residue) {
        @Override
        public String toString() {
            return "dividend=" + dividend + " pow10=" + pow10
                + " quotient=" + quotient + " residue=" + residue;
        }
    }

    static String nines(int n) {
        return "9".repeat(n);
    }

    static String zeros(int n) {
        return "0".repeat(n);
    }

    static Stream<TC> tcs() {
        return Stream.of(
            // pow10 == 0: divisor is 1, remainder always 0 -> always exact.
            new TC("0", 0, "0", RESIDUE_EXACT),
            new TC("1234", 0, "1234", RESIDUE_EXACT),

            // pow10 == 1: divisor 10, half = 5.
            new TC("1230", 1, "123", RESIDUE_EXACT),
            new TC("1231", 1, "123", RESIDUE_LT_HALF),
            new TC("1234", 1, "123", RESIDUE_LT_HALF),
            new TC("1235", 1, "123", RESIDUE_HALF),
            new TC("1236", 1, "123", RESIDUE_GT_HALF),
            new TC("1239", 1, "123", RESIDUE_GT_HALF),

            // pow10 == 3: divisor 1000, half = 500.
            new TC("1234000", 3, "1234", RESIDUE_EXACT),
            new TC("1234001", 3, "1234", RESIDUE_LT_HALF),
            new TC("1234499", 3, "1234", RESIDUE_LT_HALF),
            new TC("1234500", 3, "1234", RESIDUE_HALF),
            new TC("1234501", 3, "1234", RESIDUE_GT_HALF),
            new TC("1234999", 3, "1234", RESIDUE_GT_HALF),

            // pow10 == 19: 38-digit dividends -> 19-digit quotients. Half = 5*10^18.
            new TC("12345678901234567890000000000000000000", 19, "1234567890123456789", RESIDUE_EXACT),
            new TC("12345678901234567890000000000000000001", 19, "1234567890123456789", RESIDUE_LT_HALF),
            new TC("12345678901234567895000000000000000000", 19, "1234567890123456789", RESIDUE_HALF),
            new TC("12345678901234567899999999999999999999", 19, "1234567890123456789", RESIDUE_GT_HALF),

            // pow10 == 1: 40-digit dividends -> 39-digit quotients (just under U128 max).
            new TC("1234567890123456789012345678901234567890", 1,
                "123456789012345678901234567890123456789", RESIDUE_EXACT),
            new TC("1234567890123456789012345678901234567895", 1,
                "123456789012345678901234567890123456789", RESIDUE_HALF),
            new TC("1234567890123456789012345678901234567899", 1,
                "123456789012345678901234567890123456789", RESIDUE_GT_HALF),

            // Large U256 dividends up to 77 digits.
            new TC(nines(57), 19, nines(38), RESIDUE_GT_HALF),
            new TC(nines(38) + "5" + zeros(18), 19, nines(38), RESIDUE_HALF),
            new TC(nines(38) + zeros(19), 19, nines(38), RESIDUE_EXACT),

            // pow10 > 19 (barrett-loop paths).
            new TC(nines(58), 20, nines(38), RESIDUE_GT_HALF),
            new TC(nines(77), 39, nines(38), RESIDUE_GT_HALF),
            new TC(nines(77), 43, nines(34), RESIDUE_GT_HALF),
            new TC(nines(34) + "5" + zeros(42), 43, nines(34), RESIDUE_HALF),
            new TC(nines(34) + zeros(43), 43, nines(34), RESIDUE_EXACT));
    }

    @ParameterizedTest
    @MethodSource("tcs")
    void testU256DivPow10(TC tc) {
        U256 dividend = U256.from(tc.dividend());
        Quot128Residue qr = div_256_pow10_q128res(dividend, tc.pow10());
        String quotient = new U256(qr.quotDw0, qr.quotDw1, 0, 0).toString();
        assertEquals(tc.quotient(), quotient, "quotient mismatch: " + tc);
        assertEquals(tc.residue(), qr.residue, "residue mismatch: " + tc);
    }
}
