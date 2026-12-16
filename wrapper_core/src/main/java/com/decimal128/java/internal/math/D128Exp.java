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
import static com.decimal128.java.Decimal128.d128_sciExp;
import static com.decimal128.java.internal.core.Finalize.finalizeOverflow_ctxnull;
import static com.decimal128.java.internal.core.Finalize.finalizeUnderflowFullySwamped;
import static com.decimal128.java.internal.math.FixedPointElementary.fixedPointExp;
import static com.decimal128.java.internal.math.FixedPointElementary.fixedPointExp10;
import static com.decimal128.java.internal.math.MultiPrecisionElementary.multiPrecisionExp10_128;
import static com.decimal128.java.internal.math.MultiPrecisionElementary.multiPrecisionExp128;
import static com.decimal128.java.internal.math.MultiPrecisionElementary.roundUnroundedResult_ctxnull;
import static com.decimal128.java.internal.math.MultiPrecisionElementary.unpackedFromD128;
import static com.decimal128.java.internal.primitive.Verify.verify;

import com.decimal128.java.Decimal128;
import com.decimal128.java.internal.core.Context;
import com.decimal128.java.internal.math.MultiPrecisionElementary.UnpackedDecimal;
import com.decimal128.java.internal.math.MultiPrecisionElementary.UnroundedResult;
import static com.decimal128.java.internal.core.Round.ROUND_05_UP;
import static com.decimal128.java.internal.core.Round.ROUND_TOWARD_ZERO;
import static com.decimal128.java.internal.core.Round05Up.round05Up_finish_ctxnull;

// exp(x) = e^x and exp10(x) = 10^x. A finite non-zero x is computed in fixed point
// first (FixedPointElementary, decimal128-c-libbid's method), which decides nearly every
// result; the rest are computed in multiple precision to as many digits as the rounding
// needs (MultiPrecisionElementary, Go's math/decimal method). Either way the result is
// rounded once: correctly rounded in every rounding direction.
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

    // IEEE 754-2019 Section 9.2 exp(x) = e^x, correctly rounded.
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
            // |x| >= 10^6: the result overflows (x > 0) or underflows to 0 (x < 0).
            if (d128_sciExp(x) >= 6) {
                return (d128_signFlag(x)) ? finalizeUnderflowFullySwamped(false, rounding, ctxnull)
                                          : finalizeOverflow_ctxnull(false, rounding, ctxnull);
            }
            Decimal128 fixed = isExp10 ? fixedPointExp10(x, rounding, ctxnull) : fixedPointExp(x, rounding, ctxnull);
            if (fixed != null) {
                return fixed;
            }
            UnpackedDecimal d = unpackedFromD128(x);
            UnroundedResult r = (isExp10) ? multiPrecisionExp10_128(d) : multiPrecisionExp128(d);
            return roundUnroundedResult_ctxnull(r, rounding, ctxnull);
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
