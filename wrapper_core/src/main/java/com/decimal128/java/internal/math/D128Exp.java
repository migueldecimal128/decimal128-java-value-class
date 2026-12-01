// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.math;

import static com.decimal128.java.Decimal128.D128_POS_INFINITY;
import static com.decimal128.java.Decimal128.D128_ZERO;
import static com.decimal128.java.Decimal128.d128_fromInt64;
import static com.decimal128.java.Decimal128.d128_isFIN;
import static com.decimal128.java.Decimal128.d128_isINF;
import static com.decimal128.java.Decimal128.d128_isNAN;
import static com.decimal128.java.Decimal128.d128_isZER;
import static com.decimal128.java.Decimal128.d128_signFlag;
import static com.decimal128.java.internal.core.Context.ctxNanOperand1_ctxnull;
import static com.decimal128.java.internal.core.Round.ROUND_TIES_TO_EVEN;
import static com.decimal128.java.internal.math.D128ExpD48.exp10ImplFNZ_d48;
import static com.decimal128.java.internal.math.D128ExpD48.expImplFNZ_d48;
import static com.decimal128.java.internal.primitive.Verify.verify;

import com.decimal128.java.Decimal128;
import com.decimal128.java.internal.core.Context;
import static com.decimal128.java.internal.core.Round.ROUND_05_UP;
import static com.decimal128.java.internal.core.Round.ROUND_TOWARD_ZERO;
import static com.decimal128.java.internal.core.Round05Up.round05Up_finish_ctxnull;

// exp(x) = e^x and exp10(x) = 10^x. The finite non-zero magnitude is computed in the
// 48-digit D48 domain (D128ExpD48: range reduction, a [12/12] Pade approximation,
// three squarings), then rounded once into D128 with the caller's rounding. A
// non-special exp/exp10 result is irrational, hence always INEXACT. Correctly rounded
// except in the documented 1-ulp gap for arguments very close to 0 in directed modes
// (CrossPlatformArchitecture.md Section 12, "Transcendental Accuracy").
public final class D128Exp {

    private D128Exp() {
    }

    public static Decimal128 d128_exp_tte(Decimal128 x) {
        return d128_exp_rnd_ctxnull(x, ROUND_TIES_TO_EVEN, null);
    }

    public static Decimal128 d128_exp_rnd(Decimal128 x, int rnd) {
        return d128_exp_rnd_ctxnull(x, rnd, null);
    }

    public static Decimal128 d128_exp_ctx(Decimal128 x, Context ctx) {
        return d128_exp_rnd_ctxnull(x, ctx.round, ctx);
    }

    // IEEE 754-2019 Section 9.2 exp(x) = e^x. The finite nonzero magnitude is
    // computed in the 48-digit D48 domain (range reduction, a [12/12] Pade
    // approximant, three squarings), then rounded once with the caller's rounding.
    // A non-special result is irrational, hence always inexact. Correctly rounded,
    // except within the documented 1-ulp gap (CrossPlatformArchitecture.md,
    // "Transcendental accuracy").
    public static Decimal128 d128_exp_rnd_ctxnull(Decimal128 x, int rounding, Context ctxnull) {
        if (rounding == ROUND_05_UP) {
            // Cold route: toward zero, then fix the last digit (Round05Up.java).
            Context tz = new Context(ROUND_TOWARD_ZERO);
            Decimal128 t = d128_exp_rnd_ctxnull(x, ROUND_TOWARD_ZERO, tz);
            return round05Up_finish_ctxnull(t, tz.flags, ctxnull);
        }
        return expDispatch(x, false, rounding, ctxnull);
    }

    public static Decimal128 d128_exp10_tte(Decimal128 x) {
        return d128_exp10_rnd_ctxnull(x, ROUND_TIES_TO_EVEN, null);
    }

    public static Decimal128 d128_exp10_rnd(Decimal128 x, int rnd) {
        return d128_exp10_rnd_ctxnull(x, rnd, null);
    }

    public static Decimal128 d128_exp10_ctx(Decimal128 x, Context ctx) {
        return d128_exp10_rnd_ctxnull(x, ctx.round, ctx);
    }

    public static Decimal128 d128_exp10_rnd_ctxnull(Decimal128 x, int rounding, Context ctxnull) {
        if (rounding == ROUND_05_UP) {
            // Cold route: toward zero, then fix the last digit (Round05Up.java).
            Context tz = new Context(ROUND_TOWARD_ZERO);
            Decimal128 t = d128_exp10_rnd_ctxnull(x, ROUND_TOWARD_ZERO, tz);
            return round05Up_finish_ctxnull(t, tz.flags, ctxnull);
        }
        return expDispatch(x, true, rounding, ctxnull);
    }

    private static Decimal128 expDispatch(Decimal128 x, boolean isExp10, int rounding, Context ctxnull) {
        if (d128_isFIN(x)) {
            if (d128_isZER(x)) {
                return d128_fromInt64(1); // exp(+/-0) = 1 exactly
            }
            return (isExp10) ? exp10ImplFNZ_d48(x, rounding, ctxnull) : expImplFNZ_d48(x, rounding, ctxnull);
        }
        if (d128_isNAN(x)) {
            return ctxNanOperand1_ctxnull(ctxnull, x);
        }
        verify("", () -> d128_isINF(x));
        if (d128_signFlag(x)) {
            return D128_ZERO; // exp(-inf) = +0
        }
        return D128_POS_INFINITY; // exp(+inf) = +inf
    }
}
