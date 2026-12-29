// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.math;

import static com.decimal128.java.internal.core.Finalize.finalizeOverflow_ctxnull;
import static com.decimal128.java.internal.math.ElementaryTables.FIXED_LN10;
import static com.decimal128.java.internal.math.ElementaryTables.FIXED_LN2;
import static com.decimal128.java.internal.math.FixedPointElementary.fixedDecimal;
import static com.decimal128.java.internal.math.FixedPointElementary.fixedNudge;
import static com.decimal128.java.internal.math.FixedPointElementary.roundFixed;
import static com.decimal128.java.internal.math.FixedPointExpLog.NO_EXPONENT;
import static com.decimal128.java.internal.math.FixedPointExpLog.addMultiple;
import static com.decimal128.java.internal.math.FixedPointExpLog.expCore;
import static com.decimal128.java.internal.math.FixedPointExpLog.expFixed;
import static com.decimal128.java.internal.math.FixedPointExpLog.isBelow128;
import static com.decimal128.java.internal.math.FixedPointExpLog.lnCore;
import static com.decimal128.java.internal.math.FixedPointExpLog.p10hi;
import static com.decimal128.java.internal.math.FixedPointExpLog.p10lo;
import static com.decimal128.java.internal.math.FixedPointExpLog.ofDecimal_fixed64_256;
import static com.decimal128.java.internal.math.Base2FloatArithmetic.BASE2_FLOAT_256;
import static com.decimal128.java.internal.math.Base2FloatKernel.HYPERBOLIC_FUNCTION_ACOSH;
import static com.decimal128.java.internal.math.Base2FloatKernel.HYPERBOLIC_FUNCTION_ASINH;
import static com.decimal128.java.internal.math.Base2FloatKernel.HYPERBOLIC_FUNCTION_COSH;
import static com.decimal128.java.internal.math.Base2FloatKernel.HYPERBOLIC_FUNCTION_SINH;
import static com.decimal128.java.internal.math.Base2FloatKernel.HYPERBOLIC_FUNCTION_TANH;
import static com.decimal128.java.internal.primitive.CalcBitLenDigitLen.digitLen_int_128;

import com.decimal128.java.Decimal128;
import com.decimal128.java.internal.core.Context;
import com.decimal128.java.internal.math.FixedPointExpLog.ExpFixedResult;
import com.decimal128.java.internal.math.Base2FloatArithmetic.Base2Float;

// sinh, cosh and tanh on the fixed-point e^x of FixedPointExpLog (expCore), asinh, acosh and atanh
// on its ln(1 + v) (lnCore), with short series near 0 and a 4-word binary floating point
// (Base2FloatArithmetic.BASE2_FLOAT_256) between them. Like FixedPointElementary's functions, each
// returns the correctly rounded result, with its flags in ctxnull, when its error bound decides the
// rounding, and null, with no flags, when it does not; the caller then takes the base-2 float
// kernel (Base2FloatKernel). A port of decimal128-c's FixedPointHyperbolic.c.
//
// Error bounds. A value v with a relative error below 2^-R, rounded to 34 digits (v below 10^34
// units, 10^34 < 2^113), is off by less than 2^(113 - R) of a unit: fixedDecimal's window is R -
// 114. expCore's e^|x| = y 10^k has y in [1, 10) and an error below 6 of its 188 fraction bits, a
// relative error below 2^-185.4; the 4-word arithmetic adds a few in 2^-250 at each step. lnCore's
// s = ln v has an absolute error below 6 of its 192 fraction bits, 2^-189.4, all told.
final class FixedPointHyperbolic {

    private FixedPointHyperbolic() {
    }

    private static final Base2FloatArithmetic W = BASE2_FLOAT_256;

    private static int bitLen(long w) {
        return 64 - Long.numberOfLeadingZeros(w);
    }

    /// |x| = c 10^q as a 4-word number, from c times or divided by 19 digits at a time: |q| at
    /// most 76.
    private static Base2Float decimalValue(long cLo, long cHi, int q) {
        return W.pow10(W.of128(cLo, cHi), q);
    }

    /// y 10^k from expCore: y has 188 fraction bits.
    private static Base2Float expValue(long[] y, int k) {
        long[] w = {0, 0, y[0], y[1], y[2]};
        return W.pow10(W.norm(w, 5, 4, false), k);
    }

    /// v, at least 10^-42 and below 2^128, rounded, its error being below 2^-window of a unit.
    private static Decimal128 roundValue(Base2Float v, int window, boolean neg, int rounding, Context ctxnull) {
        if (window < 20) {
            return null;
        }
        long[] vw = v.w();
        long[] m = {0, vw[0], vw[1], vw[2], vw[3]}; // v = m / 2^(320 - v.e)
        int guess = (int) Math.floor(((double) v.e() - 1) * 0.30102999566398120);
        ExpFixedResult r = fixedDecimal(m, 5, 320 - v.e(), guess, window);
        if (r == null) {
            return null;
        }
        return roundFixed(neg, r.zLo(), r.zHi(), r.aboveHalf(), r.e10(), rounding, ctxnull);
    }

    /// s = ln v, for v at least 1: 192 fraction bits and a whole word.
    private static void lnOfValue(long[] s, Base2Float v) {
        long[] vw = v.w();
        // v = 2^(e - 1) (1 + f), f being the 192 bits after the first
        long[] f = {(vw[1] << 1) | (vw[0] >>> 63), (vw[2] << 1) | (vw[1] >>> 63), (vw[3] << 1) | (vw[2] >>> 63)};
        s[0] = s[1] = s[2] = s[3] = 0;
        addMultiple(s, FIXED_LN2, 0, v.e() - 1);
        lnCore(f, s);
    }

    /// s = ln 2|x| for |x| = c 10^q at least 10^30, which is asinh |x| and acosh |x| but for
    /// 1/(4x^2), below 2^-199.
    private static void lnOfTwice(long[] s, long cLo, long cHi, int q) {
        int e = ((cHi != 0) ? 64 + bitLen(cHi) : bitLen(cLo)) - 1;
        // cf = c << (128 - e), 0 when e is 0: c = 2^e (1 + v)
        long cfLo = 0, cfHi = 0;
        if (e != 0) {
            int sh = 128 - e; // 1 to 127
            if (sh >= 64) {
                cfHi = cLo << (sh - 64);
            } else {
                cfHi = (cHi << sh) | (cLo >>> (64 - sh));
                cfLo = cLo << sh;
            }
        }
        long[] v = {0, cfLo, cfHi};
        s[0] = s[1] = s[2] = s[3] = 0;
        addMultiple(s, FIXED_LN10, 2, q);
        addMultiple(s, FIXED_LN2, 0, e + 1);
        lnCore(v, s);
    }

    /// s, a logarithm with an absolute error below 2^-189.4 and at least 2^-190, or, when halve,
    /// half of it, rounded.
    private static Decimal128 roundLog(long[] s, boolean halve, boolean neg, int rounding, Context ctxnull) {
        int top = 3;
        while ((top > 0) && (s[top] == 0)) {
            top--;
        }
        int b = 64 * top + bitLen(s[top]); // s is in [2^(b - 193), 2^(b - 192)): R = b - 4
        if (halve) {
            for (int i = 0; i < 3; i++) {
                s[i] = (s[i] >>> 1) | (s[i + 1] << 63);
            }
            s[3] >>>= 1;
            b--;
        }
        int window = b - 118;
        if (window < 20) {
            return null;
        }
        if (window > 100) {
            window = 100;
        }
        int guess = (int) Math.floor((double) (b - 193) * 0.30102999566398120);
        ExpFixedResult r = fixedDecimal(s, 4, 192, guess, window);
        if (r == null) {
            return null;
        }
        return roundFixed(neg, r.zLo(), r.zHi(), r.aboveHalf(), r.e10(), rounding, ctxnull);
    }

    /// The odd series near 0, for |x| below 2^-16: seven terms leave out less than 2^-224 of it.
    /// sinh x / x = 1 + x^2/3! + x^4/5! + ...
    private static Base2Float sinhOverX(Base2Float x2) {
        Base2Float one = W.of(1), s = one;
        for (long n = 7; n >= 1; n--) {
            s = W.add(one, W.divw(W.mul(x2, s), (2 * n) * (2 * n + 1)));
        }
        return s;
    }

    /// cosh x = 1 + x^2/2! + x^4/4! + ...
    private static Base2Float coshSeries(Base2Float x2) {
        Base2Float one = W.of(1), s = one;
        for (long n = 7; n >= 1; n--) {
            s = W.add(one, W.divw(W.mul(x2, s), (2 * n - 1) * (2 * n)));
        }
        return s;
    }

    /// asinh x / x = 1 - x^2/6 + 3x^4/40 - ..., the ratio of the terms being -x^2 (2n - 1)^2 /
    /// (2n (2n + 1))
    private static Base2Float asinhOverX(Base2Float x2) {
        Base2Float one = W.of(1), s = one;
        for (long n = 7; n >= 1; n--) {
            s = W.sub(one, W.divw(W.mulw(W.mul(x2, s), (2 * n - 1) * (2 * n - 1)), (2 * n) * (2 * n + 1)));
        }
        return s;
    }

    /// atanh x / x = 1 + x^2/3 + x^4/5 + ..., the ratio of the terms being x^2 (2n - 1) / (2n + 1)
    private static Base2Float atanhOverX(Base2Float x2) {
        Base2Float one = W.of(1), s = one;
        for (long n = 7; n >= 1; n--) {
            s = W.add(one, W.divw(W.mulw(W.mul(x2, s), 2 * n - 1), 2 * n + 1));
        }
        return s;
    }

    /// The series near 0. Each 4-word step is low by less than 2^-255 of its value, and the
    /// series leave out less than 2^-224: R is above 244, so the window can be 130. It must be
    /// that wide for a short x, whose first terms can be exact in 34 digits: cosh 4E-16 = 1 +
    /// 8E-32 + 6.7E-64.
    private static Decimal128 nearZero(int fn, boolean neg, Base2Float x, int rounding, Context ctxnull) {
        Base2Float x2 = W.sqr(x), v;
        switch (fn) {
            case HYPERBOLIC_FUNCTION_SINH: v = W.mul(x, sinhOverX(x2)); break;
            case HYPERBOLIC_FUNCTION_COSH: v = coshSeries(x2); break;
            case HYPERBOLIC_FUNCTION_TANH: v = W.div(W.mul(x, sinhOverX(x2)), coshSeries(x2)); break;
            case HYPERBOLIC_FUNCTION_ASINH: v = W.mul(x, asinhOverX(x2)); break;
            default: v = W.mul(x, atanhOverX(x2)); break; // atanh
        }
        return roundValue(v, 130, neg, rounding, ctxnull);
    }

    /// sinh, cosh and tanh
    private static Decimal128 expBased(int fn, boolean neg, long cLo, long cHi, int q, int rounding,
                                       Context ctxnull) {
        long[] o = new long[5];
        ofDecimal_fixed64_256(o, cLo, cHi, q); // |x|, below 10^5 here, and at least 10^-20
        if ((o[4] == 0) && ((o[3] >>> 48) == 0)) { // below 2^-16
            return nearZero(fn, neg, decimalValue(cLo, cHi, q), rounding, ctxnull);
        }
        if (fn == HYPERBOLIC_FUNCTION_TANH) {
            if (o[4] >= 40) { // 1 - 2e^-2|x| (1 - ...), and 2e^-80 is below half a unit below 1
                return fixedNudge(neg, 1, 0, 0, false, rounding, ctxnull);
            }
            // tanh |x| = 1 - 2 / (e^2|x| + 1). With t its value, the error is below 2^-185.3 (1 -
            // t): R = 184.3 + t.e.
            for (int i = 4; i > 0; i--) {
                o[i] = (o[i] << 1) | (o[i - 1] >>> 63);
            }
            o[0] <<= 1;
            long[] y = new long[3];
            long k = expCore(y, o, false);
            if (k == NO_EXPONENT) {
                return null;
            }
            Base2Float one = W.of(1), t = W.sub(one, W.scale(W.inv(W.add(expValue(y, (int) k), one)), 1));
            return roundValue(t, 69 + t.e(), neg, rounding, ctxnull);
        }
        if (o[4] >= 70) { // e^|x| / 2 = e^(|x| - ln 2): e^-|x| is below 2^-89 of a unit, and expFixed's error 2^-75
            if (o[4] >= 14200) { // e^14200 / 2 is above 10^6166
                return finalizeOverflow_ctxnull(neg, rounding, ctxnull);
            }
            long b = 0;
            for (int i = 0; i < 4; i++) {
                long d = o[i] - FIXED_LN2[i] - b;
                b = ((~o[i] & FIXED_LN2[i]) | (~(o[i] ^ FIXED_LN2[i]) & d)) >>> 63; // the C's subBorrow64
                o[i] = d;
            }
            o[4] -= b;
            ExpFixedResult r = expFixed(o, false, 0, false, 74);
            if (r == null) {
                return null;
            }
            return roundFixed(neg, r.zLo(), r.zHi(), r.aboveHalf(), r.e10(), rounding, ctxnull);
        }
        // (e^|x| -+ e^-|x|) / 2. The error of each is below 2^-185.4 of it: for the difference d
        // and the sum s, below 2^-185.4 s, so R = 184.4 - (s.e - d.e).
        long[] o2 = {o[0], o[1], o[2], o[3], o[4]};
        long[] y1 = new long[3], y2 = new long[3];
        long k1 = expCore(y1, o, false);
        if (k1 == NO_EXPONENT) {
            return null;
        }
        long k2 = expCore(y2, o2, true);
        if (k2 == NO_EXPONENT) {
            return null;
        }
        Base2Float e1 = expValue(y1, (int) k1), e2 = expValue(y2, (int) k2), sum = W.add(e1, e2);
        if (fn == HYPERBOLIC_FUNCTION_COSH) {
            return roundValue(W.scale(sum, -1), 69, false, rounding, ctxnull);
        }
        Base2Float d = W.sub(e1, e2);
        return roundValue(W.scale(d, -1), 69 - (sum.e() - d.e()), neg, rounding, ctxnull);
    }

    /// asinh, acosh and atanh
    private static Decimal128 lnBased(int fn, boolean neg, long cLo, long cHi, int q, int rounding,
                                      Context ctxnull) {
        int sci = q + digitLen_int_128(cLo, cHi) - 1;
        long[] s = new long[4];
        if (sci >= 30) { // asinh or acosh: ln 2|x|
            lnOfTwice(s, cLo, cHi, q);
            return roundLog(s, false, neg, rounding, ctxnull);
        }
        Base2Float x = decimalValue(cLo, cHi, q), one = W.of(1);
        if ((fn != HYPERBOLIC_FUNCTION_ACOSH) && (x.e() <= -16)) { // below 2^-16
            return nearZero(fn, neg, x, rounding, ctxnull);
        }
        if (fn == HYPERBOLIC_FUNCTION_ASINH) {
            lnOfValue(s, W.add(x, W.sqrt(W.add(W.sqr(x), one)))); // ln(|x| + sqrt(x^2 + 1))
            return roundLog(s, false, neg, rounding, ctxnull);
        }
        // |x - 1|, exactly when q is from -34 to 0
        Base2Float less;
        if ((q <= 0) && (q >= -34)) {
            long oneLo = p10lo(-q), oneHi = p10hi(-q), dLo, dHi;
            if (isBelow128(cLo, cHi, oneLo, oneHi)) {
                dLo = oneLo - cLo;
                dHi = oneHi - cHi - ((Long.compareUnsigned(oneLo, cLo) < 0) ? 1 : 0);
            } else {
                dLo = cLo - oneLo;
                dHi = cHi - oneHi - ((Long.compareUnsigned(cLo, oneLo) < 0) ? 1 : 0);
            }
            less = decimalValue(dLo, dHi, q);
        } else {
            less = W.sub(x, one);
        }
        less = less.withSign(false);
        if ((fn == HYPERBOLIC_FUNCTION_ACOSH) && (less.e() <= -16)) { // d = x - 1 below 2^-16: 2 asinh sqrt(d/2), as nearZero
            Base2Float half = W.scale(less, -1), y = W.sqrt(half);
            return roundValue(W.scale(W.mul(y, asinhOverX(half)), 1), 130, false, rounding, ctxnull);
        }
        if (fn == HYPERBOLIC_FUNCTION_ACOSH) { // ln(1 + d + sqrt(d (d + 2))), d = x - 1
            lnOfValue(s, W.add(one, W.add(less, W.sqrt(W.mul(less, W.add(less, W.of(2)))))));
            return roundLog(s, false, false, rounding, ctxnull);
        }
        lnOfValue(s, W.div(W.add(one, x), less)); // atanh: ln((1 + |x|) / (1 - |x|)) / 2
        return roundLog(s, true, neg, rounding, ctxnull);
    }

    /// fn of x = (-1)^neg c 10^q, for the x that base2FloatHyperbolic takes and with |x| at
    /// least 10^-20 (D128Hyperbolic nudges smaller ones); tanh's |x| is below 100.
    static Decimal128 fixedPointHyperbolic(int fn, boolean neg, long cLo, long cHi, int q, int rounding,
                                           Context ctxnull) {
        if ((fn == HYPERBOLIC_FUNCTION_SINH) || (fn == HYPERBOLIC_FUNCTION_COSH) || (fn == HYPERBOLIC_FUNCTION_TANH)) {
            return expBased(fn, neg, cLo, cHi, q, rounding, ctxnull);
        }
        return lnBased(fn, neg, cLo, cHi, q, rounding, ctxnull);
    }
}
