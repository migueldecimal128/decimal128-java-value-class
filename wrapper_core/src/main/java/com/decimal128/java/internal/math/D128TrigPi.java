// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.math;

import static com.decimal128.java.Decimal128.D128_QNAN0;
import static com.decimal128.java.Decimal128.d128_isInfinite;
import static com.decimal128.java.Decimal128.d128_isNaN;
import static com.decimal128.java.Decimal128.d128_qExp;
import static com.decimal128.java.Decimal128.d128_signFlag;
import static com.decimal128.java.Decimal128.d128_u128;
import static com.decimal128.java.Decimal128.d128_zero;
import static com.decimal128.java.internal.core.Context.ctxNanOperand1_ctxnull;
import static com.decimal128.java.internal.core.Context.ctxSignalDivByZero_ctxnull;
import static com.decimal128.java.internal.core.Context.ctxSignalInvalidOperation_ctxnull;
import static com.decimal128.java.internal.core.D128LogBScaleB.d128_fromInt64QExp_ctxnull;
import static com.decimal128.java.internal.core.InvalidCause.OUTSIDE_DOMAIN;
import static com.decimal128.java.internal.core.Round.ROUND_05_UP;
import static com.decimal128.java.internal.core.Round.ROUND_TIES_TO_EVEN;
import static com.decimal128.java.internal.core.Round.ROUND_TOWARD_ZERO;
import static com.decimal128.java.internal.core.Round05Up.round05Up_finish_ctxnull;
import static com.decimal128.java.internal.math.FixedPointElementary.fixedNudge;
import static com.decimal128.java.internal.math.FixedPointExpLog.isBelow128;
import static com.decimal128.java.internal.math.FixedPointExpLog.p10hi;
import static com.decimal128.java.internal.math.FixedPointExpLog.p10lo;
import static com.decimal128.java.internal.math.FixedPointTrig.fixedFractionOfTen;
import static com.decimal128.java.internal.math.FixedPointTrig.fixedPointTrigPi;
import static com.decimal128.java.internal.math.Base2FloatKernel.TRIG_PI_FUNCTION_COS;
import static com.decimal128.java.internal.math.Base2FloatKernel.TRIG_PI_FUNCTION_COT;
import static com.decimal128.java.internal.math.Base2FloatKernel.TRIG_PI_FUNCTION_SIN;
import static com.decimal128.java.internal.math.Base2FloatKernel.TRIG_PI_FUNCTION_TAN;
import static com.decimal128.java.internal.math.Base2FloatKernel.base2FloatTrigPi;
import static com.decimal128.java.internal.primitive.CalcBitLenDigitLen.digitLen_int_128;

import com.decimal128.java.Decimal128;
import com.decimal128.java.internal.core.Context;
import com.decimal128.java.internal.math.FixedPointTrig.FractionOfTen;
import com.decimal128.java.internal.primitive.U128;

// IEEE 754-2019 Section 9.2 sinPi, cosPi and tanPi: sin, cos and tan of pi x, x in
// half-revolutions, correctly rounded in every rounding direction. The exact results are the zeros
// and poles of 9.2.1 and the values 1 and -1, with the preferred exponent 0 (9.2.2). Every other
// result is inexact: for a rational x, sin pi x is rational only at 0, +-1/2 and +-1 (Niven), and
// +-1/2 needs an x of the form n + 1/6, which is not a decimal; tan pi x likewise only at 0 and +-1.
//
// A port of decimal128-c's D128TrigPi.c. x = c 10^-k is reduced exactly, in integers: its fraction
// of a revolution (2 half-revolutions; 1 for tanPi) is N / 10^k, which the symmetries fold to g in
// (0, 1/4], and the result is sin, cos, tan or cot of pi g. An integer x (k at most 0) and the
// folds that land on 0, 1/4 or 1/2 are the exact results; the rest go to the fixed-point kernels
// (FixedPointTrig) or, when their error bound does not decide the rounding, to the base-2 float
// kernel (Base2FloatKernel).
public final class D128TrigPi {

    private D128TrigPi() {
    }

    // The functions (the C's TrigPi).
    private static final int TRIG_SIN_PI = 0;
    private static final int TRIG_COS_PI = 1;
    private static final int TRIG_TAN_PI = 2;

    private static Decimal128 kernel(int fn, boolean neg, long nLo, long nHi, int k, int a, int rounding,
                                     Context ctxnull) {
        if ((fn == TRIG_PI_FUNCTION_COS) && (digitLen_int_128(nLo, nHi) - k <= -18)) {
            // cos pi g = 1 - (pi g)^2/2 + ..., g below 10^-18: less than a tenth of a unit below 1
            return fixedNudge(neg, 1, 0, 0, false, rounding, ctxnull);
        }
        Decimal128 r = fixedPointTrigPi(fn, neg, nLo, nHi, k, a, rounding, ctxnull);
        if (r != null) {
            return r;
        }
        return base2FloatTrigPi(fn, neg, nLo, nHi, k, a, rounding, ctxnull);
    }

    private static Decimal128 one(boolean neg, Context ctxnull) {
        return d128_fromInt64QExp_ctxnull(neg ? -1 : 1, 0, ctxnull);
    }

    private static boolean isEqual128(long aLo, long aHi, long bLo, long bHi) {
        return (aLo == bLo) && (aHi == bHi);
    }

    private static Decimal128 trigPi(int fn, Decimal128 x, int rounding, Context ctxnull) {
        if (rounding == ROUND_05_UP) {
            // Cold route: toward zero, then fix the last digit (Round05Up.java).
            Context tz = new Context(ROUND_TOWARD_ZERO);
            Decimal128 t = trigPi(fn, x, ROUND_TOWARD_ZERO, tz);
            return round05Up_finish_ctxnull(t, tz.flags, ctxnull);
        }
        if (d128_isNaN(x)) {
            return ctxNanOperand1_ctxnull(ctxnull, x);
        }
        if (d128_isInfinite(x)) {
            return ctxSignalInvalidOperation_ctxnull(ctxnull, OUTSIDE_DOMAIN, D128_QNAN0);
        }
        boolean xneg = d128_signFlag(x);
        U128 cx = d128_u128(x);
        long cLo = cx.dw0, cHi = cx.dw1;
        int k = -d128_qExp(x);
        if (((cLo | cHi) == 0) || (k <= 0)) { // an integer: its multiples of 10 are even
            boolean odd = (k == 0) && ((cLo & 1) != 0);
            if (fn == TRIG_COS_PI) {
                return one(odd, ctxnull);
            }
            return d128_zero((fn == TRIG_TAN_PI) ? (xneg != odd) : xneg, 0); // 9.2.1
        }
        if (k > 34) { // |x| below 1/10
            int kn = (fn == TRIG_SIN_PI) ? TRIG_PI_FUNCTION_SIN : (fn == TRIG_COS_PI) ? TRIG_PI_FUNCTION_COS : TRIG_PI_FUNCTION_TAN;
            return kernel(kn, (fn == TRIG_COS_PI) ? false : xneg, cLo, cHi, k, 0, rounding, ctxnull);
        }
        // |x| = m + lo / 10^k, m odd or even
        long dLo = p10lo(k), dHi = p10hi(k);
        FractionOfTen f = fixedFractionOfTen(cLo, cHi, k);
        boolean odd = f.odd();
        long lo = f.lo(), hi = f.hi();
        if ((lo | hi) == 0) {
            if (fn == TRIG_COS_PI) {
                return one(odd, ctxnull);
            }
            return d128_zero((fn == TRIG_TAN_PI) ? (xneg != odd) : xneg, 0);
        }
        long lo2Lo = lo << 1, lo2Hi = (hi << 1) | (lo >>> 63);
        if (fn == TRIG_TAN_PI) {
            if (isEqual128(lo2Lo, lo2Hi, dLo, dHi)) { // 9.2.1
                return ctxSignalDivByZero_ctxnull(ctxnull, xneg != odd);
            }
            boolean neg = xneg;
            if (isBelow128(dLo, dHi, lo2Lo, lo2Hi)) { // tan pi (1 - f) = -tan pi f
                long nLo = dLo - lo;
                hi = dHi - hi - ((Long.compareUnsigned(dLo, lo) < 0) ? 1 : 0);
                lo = nLo;
                lo2Lo = lo << 1;
                lo2Hi = (hi << 1) | (lo >>> 63);
                neg = !neg;
            }
            long lo4Lo = lo2Lo << 1, lo4Hi = (lo2Hi << 1) | (lo2Lo >>> 63);
            if (isEqual128(lo4Lo, lo4Hi, dLo, dHi)) {
                return one(neg, ctxnull);
            }
            if (isBelow128(lo4Lo, lo4Hi, dLo, dHi)) {
                return kernel(TRIG_PI_FUNCTION_TAN, neg, lo, hi, k, 0, rounding, ctxnull);
            }
            // tan pi f = cot pi (1/2 - f)
            long gLo = dLo - lo2Lo, gHi = dHi - lo2Hi - ((Long.compareUnsigned(dLo, lo2Lo) < 0) ? 1 : 0);
            return kernel(TRIG_PI_FUNCTION_COT, neg, gLo, gHi, k, 1, rounding, ctxnull);
        }
        // sin pi (m + f) = (-1)^m sin pi f, cos pi (m + f) = (-1)^m cos pi f
        boolean neg = (fn == TRIG_SIN_PI) ? (xneg != odd) : odd;
        if (isBelow128(dLo, dHi, lo2Lo, lo2Hi)) { // sin pi (1 - f) = sin pi f, cos pi (1 - f) = -cos pi f
            long nLo = dLo - lo;
            hi = dHi - hi - ((Long.compareUnsigned(dLo, lo) < 0) ? 1 : 0);
            lo = nLo;
            lo2Lo = lo << 1;
            lo2Hi = (hi << 1) | (lo >>> 63);
            if (fn == TRIG_COS_PI) {
                neg = !neg;
            }
        }
        if (!isBelow128(lo2Lo, lo2Hi, dLo, dHi)) { // f = 1/2
            return (fn == TRIG_SIN_PI) ? one(neg, ctxnull) : d128_zero(false, 0);
        }
        long lo4Lo = lo2Lo << 1, lo4Hi = (lo2Hi << 1) | (lo2Lo >>> 63);
        boolean near = !isBelow128(dLo, dHi, lo4Lo, lo4Hi); // f at most 1/4: the kernel of the function itself
        int kn = ((fn == TRIG_SIN_PI) == near) ? TRIG_PI_FUNCTION_SIN : TRIG_PI_FUNCTION_COS;
        if (near) {
            return kernel(kn, neg, lo, hi, k, 0, rounding, ctxnull);
        }
        // sin pi f = cos pi (1/2 - f)
        long gLo = dLo - lo2Lo, gHi = dHi - lo2Hi - ((Long.compareUnsigned(dLo, lo2Lo) < 0) ? 1 : 0);
        return kernel(kn, neg, gLo, gHi, k, 1, rounding, ctxnull);
    }

    public static Decimal128 d128_sinPi_rnd_ctxnull(Decimal128 x, int rounding, Context ctxnull) {
        return trigPi(TRIG_SIN_PI, x, rounding, ctxnull);
    }

    public static Decimal128 d128_sinPi_tte(Decimal128 x) {
        return trigPi(TRIG_SIN_PI, x, ROUND_TIES_TO_EVEN, null);
    }

    public static Decimal128 d128_sinPi_rnd(Decimal128 x, int rnd) {
        return trigPi(TRIG_SIN_PI, x, rnd, null);
    }

    public static Decimal128 d128_sinPi_ctx(Decimal128 x, Context ctx) {
        return trigPi(TRIG_SIN_PI, x, ctx.round, ctx);
    }

    public static Decimal128 d128_cosPi_rnd_ctxnull(Decimal128 x, int rounding, Context ctxnull) {
        return trigPi(TRIG_COS_PI, x, rounding, ctxnull);
    }

    public static Decimal128 d128_cosPi_tte(Decimal128 x) {
        return trigPi(TRIG_COS_PI, x, ROUND_TIES_TO_EVEN, null);
    }

    public static Decimal128 d128_cosPi_rnd(Decimal128 x, int rnd) {
        return trigPi(TRIG_COS_PI, x, rnd, null);
    }

    public static Decimal128 d128_cosPi_ctx(Decimal128 x, Context ctx) {
        return trigPi(TRIG_COS_PI, x, ctx.round, ctx);
    }

    public static Decimal128 d128_tanPi_rnd_ctxnull(Decimal128 x, int rounding, Context ctxnull) {
        return trigPi(TRIG_TAN_PI, x, rounding, ctxnull);
    }

    public static Decimal128 d128_tanPi_tte(Decimal128 x) {
        return trigPi(TRIG_TAN_PI, x, ROUND_TIES_TO_EVEN, null);
    }

    public static Decimal128 d128_tanPi_rnd(Decimal128 x, int rnd) {
        return trigPi(TRIG_TAN_PI, x, rnd, null);
    }

    public static Decimal128 d128_tanPi_ctx(Decimal128 x, Context ctx) {
        return trigPi(TRIG_TAN_PI, x, ctx.round, ctx);
    }
}
