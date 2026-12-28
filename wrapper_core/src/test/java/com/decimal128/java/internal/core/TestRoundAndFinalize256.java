// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core;

import com.decimal128.java.Decimal128;

import static com.decimal128.java.Decimal128.d128_isInfinite;
import static com.decimal128.java.Decimal128.d128_qExp;
import static com.decimal128.java.Decimal128.d128_signFlag;
import static com.decimal128.java.Decimal128.d128_u128;
import static com.decimal128.java.internal.core.Finalize.finalize_256_ctxnull;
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

// Ported from Swift TestRoundAndFinalize256.swift. Drives finalize_256_ctxnull: the
// hi==0 delegation to the 128-bit path, and the full-width 256->128 path for
// 39..77 digit coefficients (precision truncation, residue merge, rollover,
// overflow/clamping, underflow/subnormal/swamped). Same string-render
// comparison as the 128 test (Decimal128 Print is Phase E).
class TestRoundAndFinalize256 {

    record TC(String tag, boolean sign, int qExpIn, String str256, int residueIn, int rounding, String expected) {
        @Override
        public String toString() {
            return tag;
        }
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
            // hi==0 delegation to the 128-bit path.
            new TC("delegate_one_e1", false, 1, "1", RESIDUE_EXACT, ROUND_TIES_TO_EVEN, "1E+1"),
            new TC("delegate_max34", false, 0, "1234567890123456789012345678901234", RESIDUE_EXACT, ROUND_TIES_TO_EVEN,
                "1234567890123456789012345678901234E+0"),
            new TC("delegate_38digit_trunc", false, 0, "12345678901234567890123456789012345678", RESIDUE_EXACT, ROUND_TIES_TO_EVEN,
                "1234567890123456789012345678901235E+4"),

            // True 256-bit territory: 39+ digits (hi != 0).
            new TC("trunc_5_exact", false, 0, "100000000000000000000000000000000000000", RESIDUE_EXACT, ROUND_TIES_TO_EVEN,
                "1000000000000000000000000000000000E+5"),
            new TC("trunc_half_even", false, 0, "100000000000000000000000000000000050000", RESIDUE_EXACT, ROUND_TIES_TO_EVEN,
                "1000000000000000000000000000000000E+5"),
            new TC("trunc_half_odd", false, 0, "100000000000000000000000000000000150000", RESIDUE_EXACT, ROUND_TIES_TO_EVEN,
                "1000000000000000000000000000000002E+5"),
            new TC("trunc_lthalf", false, 0, "100000000000000000000000000000000000001", RESIDUE_EXACT, ROUND_TIES_TO_EVEN,
                "1000000000000000000000000000000000E+5"),
            new TC("trunc_gthalf", false, 0, "100000000000000000000000000000000070000", RESIDUE_EXACT, ROUND_TIES_TO_EVEN,
                "1000000000000000000000000000000001E+5"),
            new TC("trunc_half_tta", false, 0, "100000000000000000000000000000000050000", RESIDUE_EXACT, ROUND_TIES_TO_AWAY,
                "1000000000000000000000000000000001E+5"),
            new TC("trunc_gthalf_tz", false, 0, "100000000000000000000000000000000070000", RESIDUE_EXACT, ROUND_TOWARD_ZERO,
                "1000000000000000000000000000000000E+5"),
            new TC("trunc_merge_inbound_gthalf", false, 0, "100000000000000000000000000000000000000", RESIDUE_GT_HALF, ROUND_TIES_TO_EVEN,
                "1000000000000000000000000000000000E+5"),
            new TC("trunc_merge_half_half", false, 0, "100000000000000000000000000000000050000", RESIDUE_HALF, ROUND_TIES_TO_EVEN,
                "1000000000000000000000000000000001E+5"),
            new TC("trunc_merge_half_lthalf", false, 0, "100000000000000000000000000000000050000", RESIDUE_LT_HALF, ROUND_TIES_TO_EVEN,
                "1000000000000000000000000000000001E+5"),
            new TC("trunc_50digit", false, 0, "12345678901234567890123456789012345678901234567890", RESIDUE_EXACT, ROUND_TIES_TO_EVEN,
                "1234567890123456789012345678901235E+16"),
            new TC("trunc_77digit_max", false, 0, "9".repeat(77), RESIDUE_EXACT, ROUND_TIES_TO_EVEN,
                "1000000000000000000000000000000000E+44"),

            // Rollover.
            new TC("rollover_via_trunc_gthalf", false, 0, "9".repeat(39), RESIDUE_EXACT, ROUND_TIES_TO_EVEN,
                "1000000000000000000000000000000000E+6"),
            new TC("rollover_40digit", false, 0, "9".repeat(40), RESIDUE_EXACT, ROUND_TIES_TO_EVEN,
                "1000000000000000000000000000000000E+7"),

            // Overflow: qExp > 6111 after normalization.
            new TC("overflow_39digit_tte", false, 6111, "100000000000000000000000000000000000000", RESIDUE_EXACT, ROUND_TIES_TO_EVEN, "Infinity"),
            new TC("overflow_39digit_neg_tte", true, 6111, "100000000000000000000000000000000000000", RESIDUE_EXACT, ROUND_TIES_TO_EVEN, "-Infinity"),
            new TC("overflow_39digit_tz", false, 6111, "100000000000000000000000000000000000000", RESIDUE_EXACT, ROUND_TOWARD_ZERO,
                "9999999999999999999999999999999999E+6111"),
            new TC("overflow_39digit_tp_pos", false, 6111, "100000000000000000000000000000000000000", RESIDUE_EXACT, ROUND_TOWARD_POSITIVE, "Infinity"),
            new TC("overflow_39digit_tp_neg", true, 6111, "100000000000000000000000000000000000000", RESIDUE_EXACT, ROUND_TOWARD_POSITIVE,
                "-9999999999999999999999999999999999E+6111"),
            new TC("overflow_39digit_tn_pos", false, 6111, "100000000000000000000000000000000000000", RESIDUE_EXACT, ROUND_TOWARD_NEGATIVE,
                "9999999999999999999999999999999999E+6111"),
            new TC("overflow_39digit_tn_neg", true, 6111, "100000000000000000000000000000000000000", RESIDUE_EXACT, ROUND_TOWARD_NEGATIVE, "-Infinity"),
            new TC("overflow_via_rollover", false, 6106, "9".repeat(39), RESIDUE_EXACT, ROUND_TIES_TO_EVEN, "Infinity"),

            // Underflow.
            new TC("underflow_39digit_subnormal", false, -6216, "100000000000000000000000000000000000000", RESIDUE_EXACT, ROUND_TIES_TO_EVEN, "0E-6176"),
            new TC("underflow_at_qtiny", false, -6181, "100000000000000000000000000000000000000", RESIDUE_EXACT, ROUND_TIES_TO_EVEN,
                "1000000000000000000000000000000000E-6176"),
            new TC("underflow_40digit", false, -6217, "1000000000000000000000000000000000000000", RESIDUE_EXACT, ROUND_TIES_TO_EVEN, "0E-6176"),

            // Swamped.
            new TC("swamped_39digit", false, -7000, "100000000000000000000000000000000000000", RESIDUE_EXACT, ROUND_TIES_TO_EVEN, "0E-6176"),
            new TC("swamped_39digit_tta", false, -7000, "100000000000000000000000000000000000000", RESIDUE_EXACT, ROUND_TIES_TO_AWAY, "0E-6176"),
            new TC("swamped_39digit_tp_pos", false, -7000, "100000000000000000000000000000000000000", RESIDUE_EXACT, ROUND_TOWARD_POSITIVE, "1E-6176"),
            new TC("swamped_39digit_tn_pos", false, -7000, "100000000000000000000000000000000000000", RESIDUE_EXACT, ROUND_TOWARD_NEGATIVE, "0E-6176"),
            new TC("swamped_39digit_tp_neg", true, -7000, "100000000000000000000000000000000000000", RESIDUE_EXACT, ROUND_TOWARD_POSITIVE, "-0E-6176"),
            new TC("swamped_39digit_tn_neg", true, -7000, "100000000000000000000000000000000000000", RESIDUE_EXACT, ROUND_TOWARD_NEGATIVE, "-1E-6176"));
    }

    @ParameterizedTest
    @MethodSource("tcs")
    void testRoundAndFinalize256(TC tc) {
        U256 u256 = U256.from(tc.str256());
        Decimal128 result = finalize_256_ctxnull(tc.sign(), tc.qExpIn(), u256, tc.residueIn(), tc.rounding(), null);
        assertEquals(tc.expected(), render(result), "expected: " + tc);
    }
}
