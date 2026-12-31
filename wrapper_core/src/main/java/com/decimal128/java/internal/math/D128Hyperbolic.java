// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.math;

import static com.decimal128.java.Decimal128.D128_NEG_INFINITY;
import static com.decimal128.java.Decimal128.D128_POS_INFINITY;
import static com.decimal128.java.Decimal128.D128_QNAN0;
import static com.decimal128.java.Decimal128.d128_isInfinite;
import static com.decimal128.java.Decimal128.d128_isNaN;
import static com.decimal128.java.Decimal128.d128_isZero;
import static com.decimal128.java.Decimal128.d128_qExp;
import static com.decimal128.java.Decimal128.d128_signFlag;
import static com.decimal128.java.Decimal128.d128_u128;
import static com.decimal128.java.Decimal128.d128_zero;
import static com.decimal128.java.internal.core.Context.ctxNanOperand1_ctxnull;
import static com.decimal128.java.internal.core.Context.ctxSignalDivByZero_ctxnull;
import static com.decimal128.java.internal.core.Context.ctxSignalInvalidOperation_ctxnull;
import static com.decimal128.java.internal.core.D128LogBScaleB.d128_fromInt64QExp_ctxnull;
import static com.decimal128.java.internal.core.Finalize.finalizeOverflow_ctxnull;
import static com.decimal128.java.internal.core.InvalidCause.OUTSIDE_DOMAIN;
import static com.decimal128.java.internal.core.Round.ROUND_05_UP;
import static com.decimal128.java.internal.core.Round.ROUND_TIES_TO_EVEN;
import static com.decimal128.java.internal.core.Round.ROUND_TOWARD_ZERO;
import static com.decimal128.java.internal.core.Round05Up.round05Up_finish_ctxnull;
import static com.decimal128.java.internal.math.FixedPointElementary.fixedNudge;
import static com.decimal128.java.internal.math.FixedPointExpLog.p10hi;
import static com.decimal128.java.internal.math.FixedPointExpLog.p10lo;
import static com.decimal128.java.internal.math.FixedPointHyperbolic.fixedPointHyperbolic;
import static com.decimal128.java.internal.math.Base2FloatKernel.HYPERBOLIC_FUNCTION_ACOSH;
import static com.decimal128.java.internal.math.Base2FloatKernel.HYPERBOLIC_FUNCTION_ASINH;
import static com.decimal128.java.internal.math.Base2FloatKernel.HYPERBOLIC_FUNCTION_ATANH;
import static com.decimal128.java.internal.math.Base2FloatKernel.HYPERBOLIC_FUNCTION_COSH;
import static com.decimal128.java.internal.math.Base2FloatKernel.HYPERBOLIC_FUNCTION_SINH;
import static com.decimal128.java.internal.math.Base2FloatKernel.HYPERBOLIC_FUNCTION_TANH;
import static com.decimal128.java.internal.math.Base2FloatKernel.base2FloatHyperbolic;
import static com.decimal128.java.internal.primitive.CalcBitLenDigitLen.digitLen_int_128;

import com.decimal128.java.Decimal128;
import com.decimal128.java.internal.core.Context;
import com.decimal128.java.internal.primitive.U128;

// IEEE 754-2019 Section 9.2 sinh, cosh, tanh, asinh, acosh and atanh, correctly rounded in every
// rounding direction. Each result is inexact except at the 9.2.1 values (0, 1, infinities); an
// exact zero takes the preferred exponent 0 (9.2.2).
//
// A port of decimal128-c's D128Hyperbolic.c, itself ported from decimal128-c-libbid 648b420
// (src/bid128_trig.c, hyper): the special values of IEEE 754-2019 9.2.1; for |x| below 10^-20,
// x (or 1 for cosh) nudged by the next term of the series; tanh of |x| from 100 up, 1 nudged
// down; sinh and cosh of |x| from 10^5 up, overflow; the rest in fixed point
// (FixedPointHyperbolic) or, when its error bound does not decide the rounding, in the
// base-2 float kernel (Base2FloatKernel): correctly rounded. None of these values is exact:
// a function of a nonzero algebraic number with a transcendental value (Lindemann-Weierstrass).
public final class D128Hyperbolic {

    private D128Hyperbolic() {
    }

    private static Decimal128 hyperbolicImpl(int fn, Decimal128 x, int rounding, Context ctxnull) {
        if (rounding == ROUND_05_UP) {
            // Cold route: toward zero, then fix the last digit (Round05Up.java).
            Context tz = new Context(ROUND_TOWARD_ZERO);
            Decimal128 t = hyperbolicImpl(fn, x, ROUND_TOWARD_ZERO, tz);
            return round05Up_finish_ctxnull(t, tz.flags, ctxnull);
        }
        if (d128_isNaN(x)) {
            return ctxNanOperand1_ctxnull(ctxnull, x);
        }
        boolean neg = d128_signFlag(x);
        if (d128_isInfinite(x)) {
            if ((fn == HYPERBOLIC_FUNCTION_ATANH) || ((fn == HYPERBOLIC_FUNCTION_ACOSH) && neg)) {
                return ctxSignalInvalidOperation_ctxnull(ctxnull, OUTSIDE_DOMAIN, D128_QNAN0);
            }
            if (fn == HYPERBOLIC_FUNCTION_TANH) {
                return d128_fromInt64QExp_ctxnull(neg ? -1 : 1, 0, ctxnull);
            }
            return ((fn == HYPERBOLIC_FUNCTION_COSH) || !neg) ? D128_POS_INFINITY : D128_NEG_INFINITY;
        }
        if (d128_isZero(x)) {
            if (fn == HYPERBOLIC_FUNCTION_COSH) {
                return d128_fromInt64QExp_ctxnull(1, 0, ctxnull);
            }
            if (fn == HYPERBOLIC_FUNCTION_ACOSH) {
                return ctxSignalInvalidOperation_ctxnull(ctxnull, OUTSIDE_DOMAIN, D128_QNAN0);
            }
            return d128_zero(neg, 0);
        }
        U128 cx = d128_u128(x);
        long cLo = cx.dw0, cHi = cx.dw1;
        int q = d128_qExp(x);
        int n = digitLen_int_128(cLo, cHi);
        if ((fn == HYPERBOLIC_FUNCTION_ACOSH) || (fn == HYPERBOLIC_FUNCTION_ATANH)) {
            boolean one = (q + n == 1) && (cLo == p10lo(n - 1)) && (cHi == p10hi(n - 1));
            boolean below = q + n < 1;
            if (one && (fn == HYPERBOLIC_FUNCTION_ATANH)) {
                return ctxSignalDivByZero_ctxnull(ctxnull, neg);
            }
            if (one && !neg) { // acosh(1)
                return d128_zero(false, 0);
            }
            if ((fn == HYPERBOLIC_FUNCTION_ATANH) ? !below : (below || neg)) {
                return ctxSignalInvalidOperation_ctxnull(ctxnull, OUTSIDE_DOMAIN, D128_QNAN0);
            }
        }
        if (q + n <= -20) { // 1 + x^2/2, or x and a term in x^3
            if (fn == HYPERBOLIC_FUNCTION_COSH) {
                return fixedNudge(false, 1, 0, 0, true, rounding, ctxnull);
            }
            return fixedNudge(neg, cLo, cHi, q, (fn == HYPERBOLIC_FUNCTION_SINH) || (fn == HYPERBOLIC_FUNCTION_ATANH), rounding, ctxnull);
        }
        if ((fn == HYPERBOLIC_FUNCTION_TANH) && (q + n > 2)) { // 1 - 2e^-2|x|
            return fixedNudge(neg, 1, 0, 0, false, rounding, ctxnull);
        }
        if (fn == HYPERBOLIC_FUNCTION_COSH) {
            neg = false;
        }
        if (((fn == HYPERBOLIC_FUNCTION_SINH) || (fn == HYPERBOLIC_FUNCTION_COSH)) && (q + n > 5)) {
            return finalizeOverflow_ctxnull(neg, rounding, ctxnull);
        }
        Decimal128 r = fixedPointHyperbolic(fn, neg, cLo, cHi, q, rounding, ctxnull);
        if (r != null) {
            return r;
        }
        return base2FloatHyperbolic(fn, neg, cLo, cHi, q, rounding, ctxnull);
    }

    public static Decimal128 d128_sinh_rnd_ctxnull(Decimal128 x, int rounding, Context ctxnull) {
        return hyperbolicImpl(HYPERBOLIC_FUNCTION_SINH, x, rounding, ctxnull);
    }

    public static Decimal128 d128_sinh_tte(Decimal128 x) {
        return hyperbolicImpl(HYPERBOLIC_FUNCTION_SINH, x, ROUND_TIES_TO_EVEN, null);
    }

    public static Decimal128 d128_sinh_rnd(Decimal128 x, int rnd) {
        return hyperbolicImpl(HYPERBOLIC_FUNCTION_SINH, x, rnd, null);
    }

    public static Decimal128 d128_sinh_ctx(Decimal128 x, Context ctx) {
        return hyperbolicImpl(HYPERBOLIC_FUNCTION_SINH, x, ctx.round, ctx);
    }

    public static Decimal128 d128_cosh_rnd_ctxnull(Decimal128 x, int rounding, Context ctxnull) {
        return hyperbolicImpl(HYPERBOLIC_FUNCTION_COSH, x, rounding, ctxnull);
    }

    public static Decimal128 d128_cosh_tte(Decimal128 x) {
        return hyperbolicImpl(HYPERBOLIC_FUNCTION_COSH, x, ROUND_TIES_TO_EVEN, null);
    }

    public static Decimal128 d128_cosh_rnd(Decimal128 x, int rnd) {
        return hyperbolicImpl(HYPERBOLIC_FUNCTION_COSH, x, rnd, null);
    }

    public static Decimal128 d128_cosh_ctx(Decimal128 x, Context ctx) {
        return hyperbolicImpl(HYPERBOLIC_FUNCTION_COSH, x, ctx.round, ctx);
    }

    public static Decimal128 d128_tanh_rnd_ctxnull(Decimal128 x, int rounding, Context ctxnull) {
        return hyperbolicImpl(HYPERBOLIC_FUNCTION_TANH, x, rounding, ctxnull);
    }

    public static Decimal128 d128_tanh_tte(Decimal128 x) {
        return hyperbolicImpl(HYPERBOLIC_FUNCTION_TANH, x, ROUND_TIES_TO_EVEN, null);
    }

    public static Decimal128 d128_tanh_rnd(Decimal128 x, int rnd) {
        return hyperbolicImpl(HYPERBOLIC_FUNCTION_TANH, x, rnd, null);
    }

    public static Decimal128 d128_tanh_ctx(Decimal128 x, Context ctx) {
        return hyperbolicImpl(HYPERBOLIC_FUNCTION_TANH, x, ctx.round, ctx);
    }

    public static Decimal128 d128_asinh_rnd_ctxnull(Decimal128 x, int rounding, Context ctxnull) {
        return hyperbolicImpl(HYPERBOLIC_FUNCTION_ASINH, x, rounding, ctxnull);
    }

    public static Decimal128 d128_asinh_tte(Decimal128 x) {
        return hyperbolicImpl(HYPERBOLIC_FUNCTION_ASINH, x, ROUND_TIES_TO_EVEN, null);
    }

    public static Decimal128 d128_asinh_rnd(Decimal128 x, int rnd) {
        return hyperbolicImpl(HYPERBOLIC_FUNCTION_ASINH, x, rnd, null);
    }

    public static Decimal128 d128_asinh_ctx(Decimal128 x, Context ctx) {
        return hyperbolicImpl(HYPERBOLIC_FUNCTION_ASINH, x, ctx.round, ctx);
    }

    public static Decimal128 d128_acosh_rnd_ctxnull(Decimal128 x, int rounding, Context ctxnull) {
        return hyperbolicImpl(HYPERBOLIC_FUNCTION_ACOSH, x, rounding, ctxnull);
    }

    public static Decimal128 d128_acosh_tte(Decimal128 x) {
        return hyperbolicImpl(HYPERBOLIC_FUNCTION_ACOSH, x, ROUND_TIES_TO_EVEN, null);
    }

    public static Decimal128 d128_acosh_rnd(Decimal128 x, int rnd) {
        return hyperbolicImpl(HYPERBOLIC_FUNCTION_ACOSH, x, rnd, null);
    }

    public static Decimal128 d128_acosh_ctx(Decimal128 x, Context ctx) {
        return hyperbolicImpl(HYPERBOLIC_FUNCTION_ACOSH, x, ctx.round, ctx);
    }

    public static Decimal128 d128_atanh_rnd_ctxnull(Decimal128 x, int rounding, Context ctxnull) {
        return hyperbolicImpl(HYPERBOLIC_FUNCTION_ATANH, x, rounding, ctxnull);
    }

    public static Decimal128 d128_atanh_tte(Decimal128 x) {
        return hyperbolicImpl(HYPERBOLIC_FUNCTION_ATANH, x, ROUND_TIES_TO_EVEN, null);
    }

    public static Decimal128 d128_atanh_rnd(Decimal128 x, int rnd) {
        return hyperbolicImpl(HYPERBOLIC_FUNCTION_ATANH, x, rnd, null);
    }

    public static Decimal128 d128_atanh_ctx(Decimal128 x, Context ctx) {
        return hyperbolicImpl(HYPERBOLIC_FUNCTION_ATANH, x, ctx.round, ctx);
    }
}
