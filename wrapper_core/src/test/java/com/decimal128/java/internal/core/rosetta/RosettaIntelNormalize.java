// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core.rosetta;

import static com.decimal128.java.internal.core.Comparison754.CMP754_EQ;
import static com.decimal128.java.internal.core.Comparison754.CMP754_LT;
import static com.decimal128.java.Decimal128.d128_bitwiseEQ;
import static com.decimal128.java.Decimal128.d128_fromInt64;
import static com.decimal128.java.Decimal128.d128_isNaN;
import static com.decimal128.java.Decimal128.d128_isSignaling;
import static com.decimal128.java.Decimal128.d128_quieted;
import static com.decimal128.java.internal.core.D128ArithCompare.d128_cmp754Quiet;
import static com.decimal128.java.internal.core.D128LogBScaleB.d128_quantumInt_ctxnull;

import com.decimal128.java.Decimal128;
import java.util.List;

//
// Rosetta — Intel expectation-normalize (Rosetta.md §8), gated source == intel
// and applied to the *expected* value. The Intel corpus predates GDAS/IEEE
// 754-2019 on a few choices that don't change the flags, only which equivalent
// representation is "expected"; rewrite Intel's pick to the library's.
//
final class RosettaIntelNormalize {

    private RosettaIntelNormalize() {
    }

    /// Binary NaN payload: Intel "first-NaN-wins" → GDAS "sNaN-prefers". Gated on
    /// `expected` actually equaling Intel's pick, so non-divergent cases pass
    /// through untouched.
    static Decimal128 nanBinary(Decimal128 op1, Decimal128 op2, Decimal128 expected) {
        if (!(d128_isNaN(expected) && d128_isNaN(op1) && d128_isNaN(op2))) {
            return expected;
        }

        Decimal128 intelChoice = d128_quieted(op1);  // first NaN wins, quieted in place
        if (!d128_bitwiseEQ(expected, intelChoice)) {
            return expected;
        }

        // GDAS: sNaN-prefers, quieted in place.
        if (d128_isSignaling(op1)) {
            return d128_quieted(op1);
        }
        if (d128_isSignaling(op2)) {
            return d128_quieted(op2);
        }
        return d128_quieted(op1);
    }

    /// Ternary (fma) NaN payload: Intel first-NaN-wins → GDAS sNaN-prefers,
    /// scanning op1, op2, op3 left to right.
    static Decimal128 nanTernary(Decimal128 op1, Decimal128 op2, Decimal128 op3, Decimal128 expected) {
        if (!d128_isNaN(expected)) {
            return expected;
        }
        boolean anyNaN = d128_isNaN(op1) || d128_isNaN(op2) || d128_isNaN(op3);
        if (!anyNaN) {
            return expected;
        }

        // first-NaN-wins: select the operand (default op3, override bottom-up so
        // op1 wins), then quiet only the chosen one — selecting before quieting
        // matters since op3 may be finite and d128_quieted requires a NaN input.
        Decimal128 src = op3;
        if (d128_isNaN(op2)) {
            src = op2;
        }
        if (d128_isNaN(op1)) {
            src = op1;
        }
        Decimal128 intelChoice = d128_quieted(src);
        if (!d128_bitwiseEQ(expected, intelChoice)) {
            return expected;
        }

        if (d128_isSignaling(op1)) {
            return d128_quieted(op1);
        }
        if (d128_isSignaling(op2)) {
            return d128_quieted(op2);
        }
        if (d128_isSignaling(op3)) {
            return d128_quieted(op3);
        }
        if (d128_isNaN(op1)) {
            return d128_quieted(op1);
        }
        if (d128_isNaN(op2)) {
            return d128_quieted(op2);
        }
        return d128_quieted(op3);
    }

    /// The same rewrites for the public-API (wrapper) runner
    /// (WrapperIntelNormalizeWorkOrder.md WN-2). Only the *expected* value changes.
    /// Chosen by arity and op exactly as the core dispatch does: binary → NaN
    /// payload (then `number` for the min/max Number forms), ternary (fma) →
    /// ternary NaN payload. (Java's public Decimal128 is the core value, so no
    /// interchange-encoding conversion is needed.)
    static Decimal128 publicExpected(CanonicalOp op, List<Decimal128> operands, Decimal128 expected) {
        if (operands.size() == 2) {
            Decimal128 x = operands.get(0);
            Decimal128 y = operands.get(1);
            Decimal128 r = nanBinary(x, y, expected);
            if (op == CanonicalOp.d128_maximumNumber_ctx || op == CanonicalOp.d128_maximumMagnitudeNumber_ctx) {
                r = number(x, y, r, true);
            } else if (op == CanonicalOp.d128_minimumNumber_ctx || op == CanonicalOp.d128_minimumMagnitudeNumber_ctx) {
                r = number(x, y, r, false);
            }
            return r;
        }
        if (operands.size() == 3) {
            return nanTernary(operands.get(0), operands.get(1), operands.get(2), expected);
        }
        return expected;
    }

    private static final Decimal128 ZERO = d128_fromInt64(0);

    /// maxnum/minnum/maxnum_mag/minnum_mag (the *Number forms): reconcile Intel
    /// with GDAS/754-2019. (A) exactly one sNaN → 754-2019 returns the *other*
    /// operand. (B) equal-value, different-cohort tie on finite nonzero operands
    /// → recompute GDAS's sign-asymmetric cohort pick.
    static Decimal128 number(Decimal128 op1, Decimal128 op2, Decimal128 expected, boolean isMax) {
        boolean xNaN = d128_isNaN(op1);
        boolean yNaN = d128_isNaN(op2);

        if (xNaN != yNaN && d128_isNaN(expected)) {
            if (xNaN && d128_isSignaling(op1)) {
                return op2;
            }
            if (yNaN && d128_isSignaling(op2)) {
                return op1;
            }
        }

        if (!xNaN && !yNaN
            && d128_cmp754Quiet(op1, op2) == CMP754_EQ
            && d128_cmp754Quiet(op1, ZERO) != CMP754_EQ
            && !d128_bitwiseEQ(op1, op2)) {
            boolean negative = d128_cmp754Quiet(op1, ZERO) == CMP754_LT;
            boolean wantLargerExponent = isMax ? !negative : negative;
            int e1 = d128_quantumInt_ctxnull(op1, null);
            int e2 = d128_quantumInt_ctxnull(op2, null);
            boolean keepFirst = wantLargerExponent ? (e1 >= e2) : (e1 <= e2);
            return keepFirst ? op1 : op2;
        }

        return expected;
    }
}
