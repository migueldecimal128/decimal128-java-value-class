// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core;

import com.decimal128.java.Decimal128;

import static com.decimal128.java.internal.core.Comparison754.CMP754_EQ;
import static com.decimal128.java.internal.core.D128ArithCompare.d128_cmp754Quiet;
import static com.decimal128.java.internal.core.D128ArithMul.d128_multiply_rnd;
import static com.decimal128.java.internal.core.D128NextUpDown.d128_nextDown_ctxnull;
import static com.decimal128.java.internal.core.D128NextUpDown.d128_nextUp_ctxnull;
import static com.decimal128.java.internal.core.D128Parse.d128_parse;
import static com.decimal128.java.internal.core.D128Sqrt.d128_sqrt_tte;
import static com.decimal128.java.internal.core.Round.ROUND_TOWARD_POSITIVE;
import static com.decimal128.java.internal.core.Round.ROUND_TOWARD_ZERO;
import static com.decimal128.java.internal.print.D128Print.FORMAT_AUTO;
import static com.decimal128.java.internal.print.D128Print.d128_format;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

// d128_sqrt — IEEE 754-2019 §5.4.1 squareRoot.
//
// The value/flags coverage — exact perfect squares, the special non-finite /
// negative dispatch, and the correctly-rounded reference table (Python decimal,
// 34-digit ties-to-even) — now lives as native Rosetta cases in
// resources/rosetta/native/sqrt.txt.
//
// What remains here is genuinely structural, not an (op, operands, result)
// tuple: the directed-rounding bracket property over a large pseudo-random
// sweep. (root−1ulp)² rounded toward zero and (root+1ulp)² rounded toward +∞
// must straddle the radicand. Directed rounding only widens the bracket, so a
// correctly-rounded root never false-fails; a root off by >1 ulp is still
// caught.
class TestD128Sqrt {

    private static final String[] BRACKET_CASES = {
        "1", "2", "3", "4", "5", "7", "11", "1.5", "0.5", "0.25",
        "1E-100", "1E+100", "1E-6000", "1E+6000", "7E-5000", "3E+5000",
        "1234567890123456789012345678901234",
        "9999999999999999999999999999999999",
        "1000000000000000000000000000000000",
        "9.999999999999999999999999999999999E+6144", "1E-6143",
    };

    @Test
    void testBracketFixed() {
        for (String s : BRACKET_CASES) {
            bracket(s);
        }
    }

    private long state;

    private long next() {
        state = state * 6364136223846793005L + 1442695040888963407L;
        return state;
    }

    @Test
    void testBracketPseudoRandom() {
        // Deterministic LCG — reproducible.
        state = 0x2545F4914F6CDD1DL;
        for (int i = 0; i < 20000; i++) {
            int digitLen = (int) Long.remainderUnsigned(next(), 34) + 1;
            StringBuilder sb = new StringBuilder();
            sb.append((char) ('1' + Long.remainderUnsigned(next(), 9)));        // 1-9
            for (int d = 1; d < digitLen; d++) {
                sb.append((char) ('0' + Long.remainderUnsigned(next(), 10)));   // 0-9
            }
            long exp = Long.remainderUnsigned(next(), 6111 + 6176) - 6176;
            bracket(sb + "E" + exp);
        }
    }

    /// A correctly-rounded sqrt s of r satisfies (s−1ulp)² ≤ r ≤ (s+1ulp)².
    /// The squares are rounded outward (minus toward zero, plus toward +∞)
    /// so the bracket only ever widens — no false failures, while a root off
    /// by more than 1 ulp still escapes the bracket.
    private static void bracket(String s) {
        Decimal128 radicand = d128_parse(s);
        Decimal128 root = d128_sqrt_tte(radicand);

        Decimal128 minus = d128_nextDown_ctxnull(root, null);
        Decimal128 minusSquared = d128_multiply_rnd(minus, minus, ROUND_TOWARD_ZERO);
        Decimal128 plus = d128_nextUp_ctxnull(root, null);
        Decimal128 plusSquared = d128_multiply_rnd(plus, plus, ROUND_TOWARD_POSITIVE);

        // "≤" is LT or EQ, i.e. compare code ≤ CMP754_EQ (excludes GT, UNORDERED).
        assertTrue(d128_cmp754Quiet(minusSquared, radicand) <= CMP754_EQ,
                () -> "sqrt too high for " + s + ": root=" + d128_format(root, FORMAT_AUTO));
        assertTrue(d128_cmp754Quiet(radicand, plusSquared) <= CMP754_EQ,
                () -> "sqrt too low for " + s + ": root=" + d128_format(root, FORMAT_AUTO));
    }
}
