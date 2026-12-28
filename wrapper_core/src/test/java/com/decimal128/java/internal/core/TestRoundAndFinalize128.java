// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core;

import com.decimal128.java.Decimal128;

import static com.decimal128.java.Decimal128.d128_isInfinite;
import static com.decimal128.java.Decimal128.d128_qExp;
import static com.decimal128.java.Decimal128.d128_signFlag;
import static com.decimal128.java.Decimal128.d128_u128;
import static com.decimal128.java.internal.core.Finalize.finalize_128_ctxnull;
import static com.decimal128.java.internal.core.Finalize.finalize_128_quiet;
import static com.decimal128.java.internal.core.Round.ROUND_TIES_TO_AWAY;
import static com.decimal128.java.internal.core.Round.ROUND_TIES_TO_EVEN;
import static com.decimal128.java.internal.core.Round.ROUND_TOWARD_NEGATIVE;
import static com.decimal128.java.internal.core.Round.ROUND_TOWARD_POSITIVE;
import static com.decimal128.java.internal.core.Round.ROUND_TOWARD_ZERO;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_EXACT;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_GT_HALF;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_HALF;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_LT_HALF;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.decimal128.java.internal.primitive.U128;
import com.decimal128.java.internal.primitive.U256;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

// Ported from Swift TestRoundAndFinalize.swift. Drives finalize_128_ctxnull /
// finalize_128_quiet across the fast path, zero-coeff rounding, in-range
// residue rounding, precision truncation, rollover, overflow/clamping, and the
// underflow/subnormal/swamped regions.
//
// The coefficient is built from a decimal string via U256.from (low 128 bits);
// the result is rendered with a local FORMAT_COEFFICIENT_QEXP-equivalent (Decimal128
// Print is Phase E).
class TestRoundAndFinalize128 {

    private static final String P33 = "1" + "0".repeat(33);   // 10^33
    private static final String P33M1 = "9".repeat(33);       // 10^33 - 1
    private static final String N34 = "9".repeat(34);         // 10^34 - 1

    record TC(String tag, boolean sign, int qExpIn, String coeffIn, int residueIn, int rounding, String expected) {
        @Override
        public String toString() {
            return tag;
        }
    }

    static U128 fromDec(String s) {
        U256 v = U256.from(s);
        return new U128(v.dw0, v.dw1);
    }

    static String render(Decimal128 d) {
        if (d128_isInfinite(d)) {
            return (d128_signFlag(d) ? "-" : "") + "Infinity";
        }
        U128 c = d128_u128(d);
        String coeff = new U256(c.dw0, c.dw1, 0, 0).toString();
        int qExp = d128_qExp(d);
        String exp = qExp < 0 ? ("E" + qExp) : ("E+" + qExp);
        return (d128_signFlag(d) ? "-" : "") + coeff + exp;
    }

    static Stream<TC> tcs() {
        return Stream.of(
            // Fast path: EXACT residue, in-range, no rounding.
            new TC("zero", false, 0, "0", RESIDUE_EXACT, ROUND_TIES_TO_EVEN, "0E+0"),
            new TC("neg_zero", true, 0, "0", RESIDUE_EXACT, ROUND_TIES_TO_EVEN, "-0E+0"),
            new TC("one_e1", false, 1, "1", RESIDUE_EXACT, ROUND_TIES_TO_EVEN, "1E+1"),
            new TC("neg_two_em2", true, -2, "2", RESIDUE_EXACT, ROUND_TIES_TO_EVEN, "-2E-2"),
            new TC("max34_digits", false, 0, "1234567890123456789012345678901234", RESIDUE_EXACT, ROUND_TIES_TO_EVEN,
                "1234567890123456789012345678901234E+0"),
            new TC("qExp_at_eMax", false, 6111, "1", RESIDUE_EXACT, ROUND_TIES_TO_EVEN, "1E+6111"),
            new TC("qExp_at_qTiny", false, -6176, "1", RESIDUE_EXACT, ROUND_TIES_TO_EVEN, "1E-6176"),

            // Zero coefficient + non-EXACT residue (finalizeZero path).
            new TC("zero_lthalf_tte", false, 0, "0", RESIDUE_LT_HALF, ROUND_TIES_TO_EVEN, "0E+0"),
            new TC("zero_half_tte", false, 0, "0", RESIDUE_HALF, ROUND_TIES_TO_EVEN, "0E+0"),
            new TC("zero_gthalf_tte", false, 0, "0", RESIDUE_GT_HALF, ROUND_TIES_TO_EVEN, "1E+0"),
            new TC("zero_lthalf_tta", false, 0, "0", RESIDUE_LT_HALF, ROUND_TIES_TO_AWAY, "0E+0"),
            new TC("zero_half_tta", false, 0, "0", RESIDUE_HALF, ROUND_TIES_TO_AWAY, "1E+0"),
            new TC("zero_gthalf_tta", false, 0, "0", RESIDUE_GT_HALF, ROUND_TIES_TO_AWAY, "1E+0"),
            new TC("zero_lthalf_tz", false, 0, "0", RESIDUE_LT_HALF, ROUND_TOWARD_ZERO, "0E+0"),
            new TC("zero_half_tz", false, 0, "0", RESIDUE_HALF, ROUND_TOWARD_ZERO, "0E+0"),
            new TC("zero_gthalf_tz", false, 0, "0", RESIDUE_GT_HALF, ROUND_TOWARD_ZERO, "0E+0"),
            new TC("zero_lthalf_tp_pos", false, 0, "0", RESIDUE_LT_HALF, ROUND_TOWARD_POSITIVE, "1E+0"),
            new TC("zero_half_tp_pos", false, 0, "0", RESIDUE_HALF, ROUND_TOWARD_POSITIVE, "1E+0"),
            new TC("zero_gthalf_tp_pos", false, 0, "0", RESIDUE_GT_HALF, ROUND_TOWARD_POSITIVE, "1E+0"),
            new TC("zero_lthalf_tp_neg", true, 0, "0", RESIDUE_LT_HALF, ROUND_TOWARD_POSITIVE, "-0E+0"),
            new TC("zero_half_tp_neg", true, 0, "0", RESIDUE_HALF, ROUND_TOWARD_POSITIVE, "-0E+0"),
            new TC("zero_gthalf_tp_neg", true, 0, "0", RESIDUE_GT_HALF, ROUND_TOWARD_POSITIVE, "-0E+0"),
            new TC("zero_lthalf_tn_neg", true, 0, "0", RESIDUE_LT_HALF, ROUND_TOWARD_NEGATIVE, "-1E+0"),
            new TC("zero_gthalf_tn_neg", true, 0, "0", RESIDUE_GT_HALF, ROUND_TOWARD_NEGATIVE, "-1E+0"),
            new TC("zero_qexp_pos", false, 5, "0", RESIDUE_EXACT, ROUND_TIES_TO_EVEN, "0E+5"),
            new TC("zero_qexp_neg", false, -5, "0", RESIDUE_EXACT, ROUND_TIES_TO_EVEN, "0E-5"),

            // Inbound residue with in-range finite coefficient (no truncation).
            new TC("c2_lthalf_tte", false, 0, "2", RESIDUE_LT_HALF, ROUND_TIES_TO_EVEN, "2E+0"),
            new TC("c2_half_tte", false, 0, "2", RESIDUE_HALF, ROUND_TIES_TO_EVEN, "2E+0"),
            new TC("c2_gthalf_tte", false, 0, "2", RESIDUE_GT_HALF, ROUND_TIES_TO_EVEN, "3E+0"),
            new TC("c3_lthalf_tte", false, 0, "3", RESIDUE_LT_HALF, ROUND_TIES_TO_EVEN, "3E+0"),
            new TC("c3_half_tte", false, 0, "3", RESIDUE_HALF, ROUND_TIES_TO_EVEN, "4E+0"),
            new TC("c3_gthalf_tte", false, 0, "3", RESIDUE_GT_HALF, ROUND_TIES_TO_EVEN, "4E+0"),
            new TC("c2_half_tta", false, 0, "2", RESIDUE_HALF, ROUND_TIES_TO_AWAY, "3E+0"),
            new TC("c3_gthalf_tz", false, 0, "3", RESIDUE_GT_HALF, ROUND_TOWARD_ZERO, "3E+0"),

            // Precision truncation (digitLen > 34): step 5.
            new TC("trunc_half_even", false, 0, "12345678901234567890123456789012345", RESIDUE_EXACT, ROUND_TIES_TO_EVEN,
                "1234567890123456789012345678901234E+1"),
            new TC("trunc_half_odd", false, 0, "12345678901234567890123456789012355", RESIDUE_EXACT, ROUND_TIES_TO_EVEN,
                "1234567890123456789012345678901236E+1"),
            new TC("trunc_lthalf", false, 0, "12345678901234567890123456789012341", RESIDUE_EXACT, ROUND_TIES_TO_EVEN,
                "1234567890123456789012345678901234E+1"),
            new TC("trunc_gthalf", false, 0, "12345678901234567890123456789012347", RESIDUE_EXACT, ROUND_TIES_TO_EVEN,
                "1234567890123456789012345678901235E+1"),
            new TC("trunc_merge_inbound", false, 0, "12345678901234567890123456789012340", RESIDUE_GT_HALF, ROUND_TIES_TO_EVEN,
                "1234567890123456789012345678901234E+1"),
            new TC("trunc_merge_half_half", false, 0, "12345678901234567890123456789012345", RESIDUE_HALF, ROUND_TIES_TO_EVEN,
                "1234567890123456789012345678901235E+1"),
            new TC("trunc_half_even_tta", false, 0, "12345678901234567890123456789012345", RESIDUE_EXACT, ROUND_TIES_TO_AWAY,
                "1234567890123456789012345678901235E+1"),

            // Rollover: rounding causes 10^34.
            new TC("rollover_gthalf", false, 0, N34, RESIDUE_GT_HALF, ROUND_TIES_TO_EVEN,
                "1000000000000000000000000000000000E+1"),
            new TC("rollover_half", false, 0, N34, RESIDUE_HALF, ROUND_TIES_TO_EVEN,
                "1000000000000000000000000000000000E+1"),
            new TC("rollover_via_trunc", false, 0, "9".repeat(35), RESIDUE_EXACT, ROUND_TIES_TO_EVEN,
                "1000000000000000000000000000000000E+2"),
            new TC("no_rollover_lthalf", false, 0, N34, RESIDUE_LT_HALF, ROUND_TIES_TO_EVEN,
                "9999999999999999999999999999999999E+0"),

            // Overflow: qExp > 6111 after normalization.
            new TC("clamp_3digit", false, 6113, "123", RESIDUE_EXACT, ROUND_TIES_TO_EVEN, "12300E+6111"),
            new TC("clamp_1digit", false, 6112, "1", RESIDUE_EXACT, ROUND_TIES_TO_EVEN, "10E+6111"),
            new TC("clamp_33digit", false, 6112, P33M1, RESIDUE_EXACT, ROUND_TIES_TO_EVEN,
                "9999999999999999999999999999999990E+6111"),
            new TC("at_max_34digit", false, 6111, P33, RESIDUE_EXACT, ROUND_TIES_TO_EVEN,
                "1000000000000000000000000000000000E+6111"),
            new TC("overflow_tte", false, 6112, P33, RESIDUE_EXACT, ROUND_TIES_TO_EVEN, "Infinity"),
            new TC("overflow_neg_tte", true, 6112, P33, RESIDUE_EXACT, ROUND_TIES_TO_EVEN, "-Infinity"),
            new TC("overflow_tz", false, 6112, P33, RESIDUE_EXACT, ROUND_TOWARD_ZERO,
                "9999999999999999999999999999999999E+6111"),
            new TC("overflow_tp_pos", false, 6112, P33, RESIDUE_EXACT, ROUND_TOWARD_POSITIVE, "Infinity"),
            new TC("overflow_tp_neg", true, 6112, P33, RESIDUE_EXACT, ROUND_TOWARD_POSITIVE,
                "-9999999999999999999999999999999999E+6111"),
            new TC("overflow_tn_pos", false, 6112, P33, RESIDUE_EXACT, ROUND_TOWARD_NEGATIVE,
                "9999999999999999999999999999999999E+6111"),
            new TC("overflow_tn_neg", true, 6112, P33, RESIDUE_EXACT, ROUND_TOWARD_NEGATIVE, "-Infinity"),
            new TC("overflow_via_rollover", false, 6111, N34, RESIDUE_GT_HALF, ROUND_TIES_TO_EVEN, "Infinity"),

            // Underflow: qExp < -6176. Boundary truncationNeeded == digitLen.
            new TC("ub_lthalf_tte", false, -6177, "1", RESIDUE_EXACT, ROUND_TIES_TO_EVEN, "0E-6176"),
            new TC("ub_half_tte", false, -6177, "5", RESIDUE_EXACT, ROUND_TIES_TO_EVEN, "0E-6176"),
            new TC("ub_half_tta", false, -6177, "5", RESIDUE_EXACT, ROUND_TIES_TO_AWAY, "1E-6176"),
            new TC("ub_gthalf_tte", false, -6177, "6", RESIDUE_EXACT, ROUND_TIES_TO_EVEN, "1E-6176"),
            new TC("ub_lthalf_tp_pos", false, -6177, "1", RESIDUE_LT_HALF, ROUND_TOWARD_POSITIVE, "1E-6176"),
            new TC("ub_lthalf_tn_pos", false, -6177, "1", RESIDUE_LT_HALF, ROUND_TOWARD_NEGATIVE, "0E-6176"),

            // Subnormal region: truncationNeeded < digitLen.
            new TC("sub_exact", false, -6177, "10", RESIDUE_EXACT, ROUND_TIES_TO_EVEN, "1E-6176"),
            new TC("sub_half_odd", false, -6177, "15", RESIDUE_EXACT, ROUND_TIES_TO_EVEN, "2E-6176"),
            new TC("sub_half_even", false, -6177, "25", RESIDUE_EXACT, ROUND_TIES_TO_EVEN, "2E-6176"),
            new TC("sub_lthalf", false, -6177, "11", RESIDUE_EXACT, ROUND_TIES_TO_EVEN, "1E-6176"),
            new TC("sub_gthalf", false, -6177, "19", RESIDUE_EXACT, ROUND_TIES_TO_EVEN, "2E-6176"),
            new TC("sub_merge_residue", false, -6177, "10", RESIDUE_GT_HALF, ROUND_TIES_TO_EVEN, "1E-6176"),
            new TC("sub_rollover", false, -6177, "99", RESIDUE_EXACT, ROUND_TIES_TO_EVEN, "10E-6176"),

            // Swamped region: truncationNeeded > digitLen.
            new TC("swamp_tte", false, -6200, "1", RESIDUE_EXACT, ROUND_TIES_TO_EVEN, "0E-6176"),
            new TC("swamp_lthalf_tte", false, -6200, "1", RESIDUE_LT_HALF, ROUND_TIES_TO_EVEN, "0E-6176"),
            new TC("swamp_gthalf_tte", false, -6200, "1", RESIDUE_GT_HALF, ROUND_TIES_TO_EVEN, "0E-6176"),
            new TC("swamp_tp_pos", false, -6200, "1", RESIDUE_EXACT, ROUND_TOWARD_POSITIVE, "1E-6176"),
            new TC("swamp_tn_pos", false, -6200, "1", RESIDUE_EXACT, ROUND_TOWARD_NEGATIVE, "0E-6176"),
            new TC("swamp_tp_neg", true, -6200, "1", RESIDUE_EXACT, ROUND_TOWARD_POSITIVE, "-0E-6176"),
            new TC("swamp_tn_neg", true, -6200, "1", RESIDUE_EXACT, ROUND_TOWARD_NEGATIVE, "-1E-6176"),
            new TC("swamp_tz", false, -6200, "1", RESIDUE_EXACT, ROUND_TOWARD_ZERO, "0E-6176"),
            new TC("swamp_tta", false, -6200, "1", RESIDUE_EXACT, ROUND_TIES_TO_AWAY, "0E-6176"));
    }

    @ParameterizedTest
    @MethodSource("tcs")
    void testRoundAndFinalize128(TC tc) {
        U128 coeff = fromDec(tc.coeffIn());
        Decimal128 result = finalize_128_ctxnull(tc.sign(), tc.qExpIn(), coeff, tc.residueIn(), tc.rounding(), null);
        assertEquals(tc.expected(), render(result), "expected: " + tc);

        if (tc.rounding() != ROUND_TIES_TO_EVEN) {
            return;
        }
        Decimal128 quietResult = finalize_128_quiet(tc.sign(), tc.qExpIn(), coeff, tc.residueIn());
        assertEquals(tc.expected(), render(quietResult), "quiet expected: " + tc);
    }
}
