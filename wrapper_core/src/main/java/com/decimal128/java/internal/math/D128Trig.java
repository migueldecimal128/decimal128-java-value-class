// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.math;

import static com.decimal128.java.Decimal128.D128_QNAN0;
import static com.decimal128.java.Decimal128.d128_isInfinite;
import static com.decimal128.java.Decimal128.d128_isNaN;
import static com.decimal128.java.Decimal128.d128_isZero;
import static com.decimal128.java.Decimal128.d128_qExp;
import static com.decimal128.java.Decimal128.d128_signFlag;
import static com.decimal128.java.Decimal128.d128_u128;
import static com.decimal128.java.Decimal128.d128_zero;
import static com.decimal128.java.internal.core.Context.ctxNanOperand1_ctxnull;
import static com.decimal128.java.internal.core.Context.ctxSignalInvalidOperation_ctxnull;
import static com.decimal128.java.internal.core.D128LogBScaleB.d128_fromInt64QExp_ctxnull;
import static com.decimal128.java.internal.core.InvalidCause.OUTSIDE_DOMAIN;
import static com.decimal128.java.internal.core.Round.ROUND_05_UP;
import static com.decimal128.java.internal.core.Round.ROUND_TIES_TO_EVEN;
import static com.decimal128.java.internal.core.Round.ROUND_TOWARD_ZERO;
import static com.decimal128.java.internal.core.Round05Up.round05Up_finish_ctxnull;
import static com.decimal128.java.internal.math.FixedPointElementary.fixedNudge;
import static com.decimal128.java.internal.math.FixedPointTrig.fixedPointTrig;
import static com.decimal128.java.internal.math.FixedPointTrig.fixedPointTrigNearZero;
import static com.decimal128.java.internal.math.Base2FloatKernel.TRIG_FUNCTION_COS;
import static com.decimal128.java.internal.math.Base2FloatKernel.TRIG_FUNCTION_SIN;
import static com.decimal128.java.internal.math.Base2FloatKernel.TRIG_FUNCTION_TAN;
import static com.decimal128.java.internal.math.Base2FloatKernel.base2FloatTrig;
import static com.decimal128.java.internal.primitive.CalcBitLenDigitLen.digitLen_int_128;

import com.decimal128.java.Decimal128;
import com.decimal128.java.internal.core.Context;
import com.decimal128.java.internal.primitive.U128;

// IEEE 754-2019 Section 9.2 sin, cos and tan of x in radians, correctly rounded in every
// rounding direction. Only sin(+-0), tan(+-0) (+-0) and cos(+-0) (+1) are exact, with the
// preferred exponent 0 (9.2.1, 9.2.2): the sine, cosine and tangent of a nonzero algebraic number
// are transcendental (Lindemann-Weierstrass). sin, cos and tan of an infinity are invalid.
//
// A port of decimal128-c's D128Trig.c, after decimal128-c-libbid 648b420 (src/bid128_trig.c,
// trig) for the special values and the tiny arguments: for |x| below 10^-20, x nudged toward zero
// (sin, x - x^3/6) or away from it (tan, x + x^3/3), and 1 nudged down (cos, 1 - x^2/2). The rest
// in fixed point (FixedPointTrig) for |x| below 10^38, with a 4-word series behind it for |x|
// below 10^-3, and otherwise, or when its error bound does not decide the rounding, in the
// base-2 float kernel (Base2FloatKernel), whose reduction takes any exponent: correctly
// rounded.
public final class D128Trig {

    private D128Trig() {
    }

    private static Decimal128 trigImpl(int fn, Decimal128 x, int rounding, Context ctxnull) {
        if (rounding == ROUND_05_UP) {
            // Cold route: toward zero, then fix the last digit (Round05Up.java).
            Context tz = new Context(ROUND_TOWARD_ZERO);
            Decimal128 t = trigImpl(fn, x, ROUND_TOWARD_ZERO, tz);
            return round05Up_finish_ctxnull(t, tz.flags, ctxnull);
        }
        if (d128_isNaN(x)) {
            return ctxNanOperand1_ctxnull(ctxnull, x);
        }
        if (d128_isInfinite(x)) {
            return ctxSignalInvalidOperation_ctxnull(ctxnull, OUTSIDE_DOMAIN, D128_QNAN0);
        }
        boolean neg = d128_signFlag(x);
        if (d128_isZero(x)) {
            if (fn == TRIG_FUNCTION_COS) {
                return d128_fromInt64QExp_ctxnull(1, 0, ctxnull);
            }
            return d128_zero(neg, 0);
        }
        U128 cx = d128_u128(x);
        long cLo = cx.dw0, cHi = cx.dw1;
        int q = d128_qExp(x);
        int n = digitLen_int_128(cLo, cHi);
        if (q + n <= -20) { // 1 - x^2/2, or x and a term in x^3
            if (fn == TRIG_FUNCTION_COS) {
                return fixedNudge(false, 1, 0, 0, false, rounding, ctxnull);
            }
            return fixedNudge(neg, cLo, cHi, q, fn == TRIG_FUNCTION_TAN, rounding, ctxnull);
        }
        Decimal128 r;
        if ((q + n <= 38) && ((r = fixedPointTrig(fn, neg, cLo, cHi, q, rounding, ctxnull)) != null)) {
            return r;
        }
        if ((q + n <= -3) && ((r = fixedPointTrigNearZero(fn, neg, cLo, cHi, q, rounding, ctxnull)) != null)) {
            return r;
        }
        return base2FloatTrig(fn, neg, cLo, cHi, q, rounding, ctxnull);
    }

    public static Decimal128 d128_sin_rnd_ctxnull(Decimal128 x, int rounding, Context ctxnull) {
        return trigImpl(TRIG_FUNCTION_SIN, x, rounding, ctxnull);
    }

    public static Decimal128 d128_sin_tte(Decimal128 x) {
        return trigImpl(TRIG_FUNCTION_SIN, x, ROUND_TIES_TO_EVEN, null);
    }

    public static Decimal128 d128_sin_rnd(Decimal128 x, int rnd) {
        return trigImpl(TRIG_FUNCTION_SIN, x, rnd, null);
    }

    public static Decimal128 d128_sin_ctx(Decimal128 x, Context ctx) {
        return trigImpl(TRIG_FUNCTION_SIN, x, ctx.round, ctx);
    }

    public static Decimal128 d128_cos_rnd_ctxnull(Decimal128 x, int rounding, Context ctxnull) {
        return trigImpl(TRIG_FUNCTION_COS, x, rounding, ctxnull);
    }

    public static Decimal128 d128_cos_tte(Decimal128 x) {
        return trigImpl(TRIG_FUNCTION_COS, x, ROUND_TIES_TO_EVEN, null);
    }

    public static Decimal128 d128_cos_rnd(Decimal128 x, int rnd) {
        return trigImpl(TRIG_FUNCTION_COS, x, rnd, null);
    }

    public static Decimal128 d128_cos_ctx(Decimal128 x, Context ctx) {
        return trigImpl(TRIG_FUNCTION_COS, x, ctx.round, ctx);
    }

    public static Decimal128 d128_tan_rnd_ctxnull(Decimal128 x, int rounding, Context ctxnull) {
        return trigImpl(TRIG_FUNCTION_TAN, x, rounding, ctxnull);
    }

    public static Decimal128 d128_tan_tte(Decimal128 x) {
        return trigImpl(TRIG_FUNCTION_TAN, x, ROUND_TIES_TO_EVEN, null);
    }

    public static Decimal128 d128_tan_rnd(Decimal128 x, int rnd) {
        return trigImpl(TRIG_FUNCTION_TAN, x, rnd, null);
    }

    public static Decimal128 d128_tan_ctx(Decimal128 x, Context ctx) {
        return trigImpl(TRIG_FUNCTION_TAN, x, ctx.round, ctx);
    }
}
