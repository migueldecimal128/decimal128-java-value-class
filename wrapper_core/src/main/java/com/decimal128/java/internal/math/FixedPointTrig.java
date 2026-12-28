// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.math;

import static com.decimal128.java.internal.math.ElementaryTables.FIXED_FACT;
import static com.decimal128.java.internal.math.ElementaryTables.FIXED_P10;
import static com.decimal128.java.internal.math.ElementaryTables.FIXED_P10_SHIFT;
import static com.decimal128.java.internal.math.FixedPointElementary.fixedDecimal;
import static com.decimal128.java.internal.math.FixedPointElementary.fixedNudge;
import static com.decimal128.java.internal.math.FixedPointElementary.roundFixed;
import static com.decimal128.java.internal.math.FixedPointExpLog.fixedAdd;
import static com.decimal128.java.internal.math.FixedPointExpLog.fixedMultiply;
import static com.decimal128.java.internal.math.FixedPointExpLog.fixedSquare;
import static com.decimal128.java.internal.math.FixedPointExpLog.fixedSubtract;
import static com.decimal128.java.internal.math.FixedPointExpLog.p10hi;
import static com.decimal128.java.internal.math.FixedPointExpLog.p10lo;
import static com.decimal128.java.internal.math.FixedPointExpLog.wordsDecimal;
import static com.decimal128.java.internal.math.FixedPointExpLog.wordsMultiply;
import static com.decimal128.java.internal.math.FixedPointExpLog.wordsShiftRight;
import static com.decimal128.java.internal.math.FixedPointTrigTables.TRIG_ATAN_MID;
import static com.decimal128.java.internal.math.FixedPointTrigTables.TRIG_INV_PI;
import static com.decimal128.java.internal.math.FixedPointTrigTables.TRIG_ODD_INV;
import static com.decimal128.java.internal.math.FixedPointTrigTables.TRIG_PI_OVER_4;
import static com.decimal128.java.internal.math.FixedPointTrigTables.TRIG_SIN;
import static com.decimal128.java.internal.math.FixedPointTrigTables.TRIG_VERS;
import static com.decimal128.java.internal.math.MultiPrecisionElementary.unsignedToDouble;
import static com.decimal128.java.internal.math.Base2FloatArithmetic.BASE2_FLOAT_256;
import static com.decimal128.java.internal.math.Base2FloatKernel.TRIG_FUNCTION_COS;
import static com.decimal128.java.internal.math.Base2FloatKernel.TRIG_PI_FUNCTION_COS;
import static com.decimal128.java.internal.math.Base2FloatKernel.TRIG_PI_FUNCTION_COT;
import static com.decimal128.java.internal.math.Base2FloatKernel.TRIG_FUNCTION_SIN;
import static com.decimal128.java.internal.math.Base2FloatKernel.TRIG_PI_FUNCTION_SIN;
import static com.decimal128.java.internal.math.Base2FloatKernel.TRIG_PI_FUNCTION_TAN;
import static com.decimal128.java.internal.math.Base2FloatTables.BASE2_FLOAT_PI;
import static com.decimal128.java.internal.primitive.CalcBitLenDigitLen.digitLen_int_128;
import static com.decimal128.java.internal.primitive.DivPow10WordReciprocal.udiv128Pow10;

import com.decimal128.java.Decimal128;
import com.decimal128.java.internal.core.Context;
import com.decimal128.java.internal.math.FixedPointExpLog.ExpFixedResult;
import com.decimal128.java.internal.math.Base2FloatArithmetic.Base2Float;
import java.util.Arrays;

// The half-revolution kernels in fixed point: sin and cos of pi g from a table of step 1/1024 and
// short series in 192 bits; for g below 2^-12 the series alone, on pi g normalized; tan and cot as
// sin times a Newton reciprocal of cos, and the reverse. sin, cos and tan of x through |x| / pi
// with 512 bits of 1/pi, and near 0 a 4-word series. The inverse functions: the angle of a point
// (x, y) from a table of atan((2j + 1)/128), j from 0 to 63, one division and a short series; for
// y/x below 2^-11 the series alone; asin and acos through the root of 1 - a^2 by a Newton
// reciprocal root. Like FixedPointHyperbolic's functions, each returns the correctly rounded
// result, with its flags in ctxnull, when its error bound decides the rounding, and null, with no
// result and no flags, when it does not; the caller then takes the base-2 float kernel
// (Base2FloatKernel). A port of decimal128-c's FixedPointTrig.c.
//
// In Java: a FixedThreeWords is a long[3], and the helpers here return a new one; the C's u128 is two longs,
// low and high; the C's FixedThreeWords tables are long[][] rows, never written.
final class FixedPointTrig {

    private FixedPointTrig() {
    }

    private static final Base2FloatArithmetic W = BASE2_FLOAT_256;

    /// 1/pi in 192 bits, low by below 1: the C's TRIG_INV_PI + 5.
    private static final long[] TRIG_INV_PI_TOP = Arrays.copyOfRange(TRIG_INV_PI, 5, 8);

    private static int bitLen(long w) {
        return 64 - Long.numberOfLeadingZeros(w);
    }

    /// The C's (uint64_t) of a double from 0 to below 2^64: truncated.
    private static long doubleToUnsigned(double v) {
        return (v < 0x1p63) ? (long) v : ((long) (v - 0x1p63) | Long.MIN_VALUE);
    }

    // MARK: - Three-word fractions

    private static long[] mul(long[] a, long[] b) {
        long[] r = new long[3];
        fixedMultiply(r, a, b);
        return r;
    }

    private static long[] sqr(long[] a) { // the C's fixedSquare
        long[] r = new long[3];
        fixedSquare(r, a);
        return r;
    }

    private static long[] sub(long[] a, long[] b) {
        long[] r = new long[3];
        fixedSubtract(r, a, b);
        return r;
    }

    private static long[] add(long[] a, long[] b) { // the carry is dropped
        long[] r = new long[3];
        fixedAdd(r, a, b);
        return r;
    }

    private static final long[] ZERO = {0, 0, 0};

    /// The 192-bit fraction a shifted left by 2, its top 2 bits being 0.
    private static long[] fixedShiftLeft2(long[] a) {
        return new long[] {a[0] << 2, (a[1] << 2) | (a[0] >>> 62), (a[2] << 2) | (a[1] >>> 62)};
    }

    private static long[] fixedShiftLeft1(long[] a) {
        return new long[] {a[0] << 1, (a[1] << 1) | (a[0] >>> 63), (a[2] << 1) | (a[1] >>> 63)};
    }

    /// a shifted left by z, 0 <= z < 64, its top z bits being 0.
    private static long[] fixedShiftLeft(long[] a, int z) {
        if (z == 0) {
            return a;
        }
        return new long[] {a[0] << z, (a[1] << z) | (a[0] >>> (64 - z)), (a[2] << z) | (a[1] >>> (64 - z))};
    }

    private static long[] fixedShiftRight(long[] a, int s) { // s at least 0
        long[] r = new long[3];
        wordsShiftRight(r, 3, a, 3, s);
        return r;
    }

    private static boolean fixedIsZero(long[] a) {
        return (a[0] | a[1] | a[2]) == 0;
    }

    /// v times 10^e10, v at least 10^-42 and below 2^128, rounded, its relative error being below
    /// 2^-(window + 114) (a 34-digit value is below 2^113 units).
    private static Decimal128 roundValue(Base2Float v, int e10, int window, boolean neg, int rounding,
                                         Context ctxnull) {
        long[] vw = v.w();
        long[] m = {0, vw[0], vw[1], vw[2], vw[3]}; // v = m / 2^(320 - v.e)
        int guess = (int) Math.floor(((double) v.e() - 1) * 0.30102999566398120);
        ExpFixedResult r = fixedDecimal(m, 5, 320 - v.e(), guess, window);
        if (r == null) {
            return null;
        }
        return roundFixed(neg, r.zLo(), r.zHi(), r.aboveHalf(), r.e10() + e10, rounding, ctxnull);
    }

    /// sin t / t = 1 - t^2/3! + t^4/5! - ..., for t below 2^-9.9: ten terms leave out less than 2^-250.
    private static Base2Float sinOverT(Base2Float t2) {
        Base2Float one = W.of(1), s = one;
        for (long n = 10; n >= 1; n--) {
            s = W.sub(one, W.divw(W.mul(t2, s), (2 * n) * (2 * n + 1)));
        }
        return s;
    }

    /// cos t = 1 - t^2/2! + t^4/4! - ...
    private static Base2Float cosSeries(Base2Float t2) {
        Base2Float one = W.of(1), s = one;
        for (long n = 10; n >= 1; n--) {
            s = W.sub(one, W.divw(W.mul(t2, s), (2 * n - 1) * (2 * n)));
        }
        return s;
    }

    /// 1/(2d) for d in [0.5, 1), in (0.5, 1): two Newton steps from a double, 53 -> 106 -> 212 bits.
    /// Each step is at most the true value (1/d (1 - (1 - dY)^2)), and the products are low, so Y
    /// never passes 1. The result is low by below 4 last bits.
    private static long[] halfReciprocal(long[] d) {
        double y = 0.5 / (unsignedToDouble(d[2]) * 0x1p-64 + unsignedToDouble(d[1]) * 0x1p-128);
        long[] r = {0, 0, (y >= 1) ? -1L : doubleToUnsigned(y * 0x1p64)}, half = {0, 0, Long.MIN_VALUE};
        for (int i = 0; i < 2; i++) { // r += 2 r (1/2 - d r)
            long[] p = mul(d, r);
            if (p[2] < 0) {
                r = sub(r, fixedShiftLeft1(mul(r, sub(p, half))));
            } else {
                r = add(r, fixedShiftLeft1(mul(r, sub(half, p))));
            }
        }
        return r;
    }

    /// From s2 = s^2, below 2^-16.7: p = 1/3! - s^2/5! + ... + s^14/17! and q = 1/2! - s^2/4! + ...
    /// + s^14/16!, so that sin s = s - s s^2 p and vers s = 1 - cos s = s^2 q. They leave out
    /// s^19/19! and s^18/18!, below 2^-215 and 2^-202, and are low by below 4 last bits. Returns
    /// {p, q}.
    private static long[][] sinVersSeries(long[] s2) {
        long[] p = FIXED_FACT[17], q = FIXED_FACT[16];
        for (int i = 15; i >= 3; i -= 2) {
            p = sub(FIXED_FACT[i], mul(s2, p));
        }
        for (int i = 14; i >= 2; i -= 2) {
            q = sub(FIXED_FACT[i], mul(s2, q));
        }
        return new long[][] {p, q};
    }

    /// The rotation by an angle A of the table: from sin s and vers s = 1 - cos s to sin(A + s) and
    /// vers(A + s), with sin A and vers A from the table. Returns {sin, vers}.
    ///   sin(A + s) = sin A - sin A vers s + sin s - vers A sin s
    ///   vers(A + s) = vers A + vers s - vers A vers s + sin A sin s
    /// Every term is in [0, 1), and the sums are too; FixedThreeWords arithmetic wraps, so the order is free.
    private static long[][] rotate(long[] sa, long[] va, long[] sn, long[] vs) {
        long[] s = add(sub(sa, mul(sa, vs)), sub(sn, mul(va, sn)));
        long[] v = add(sub(add(va, vs), mul(va, vs)), mul(sa, sn));
        return new long[][] {s, v};
    }

    /// m / 2^sh times 10^e10, m three words, rounded: sh at least 0 is made at least 192 by three
    /// words below m. A negative sh (from a large tan or cot) leaves m / 2^sh a whole number, with no
    /// fraction bits to round by: fixedDecimal, which cannot take that shift, would decline it, below
    /// 10^34 as within any window of 0 and above it as more than 34 digits. It is declined here.
    private static Decimal128 roundWords(long[] m, int sh, int e10, int window, boolean neg, int rounding,
                                         Context ctxnull) {
        if (sh < 0) {
            return null;
        }
        long[] w = {0, 0, 0, m[0], m[1], m[2]};
        int top = (m[2] != 0) ? 128 + bitLen(m[2]) : (m[1] != 0) ? 64 + bitLen(m[1]) : bitLen(m[0]);
        int guess = (int) Math.floor((double) (top - sh - 1) * 0.30102999566398120);
        ExpFixedResult r = fixedDecimal(w, 6, sh + 192, guess, window);
        if (r == null) {
            return null;
        }
        return roundFixed(neg, r.zLo(), r.zHi(), r.aboveHalf(), r.e10() + e10, rounding, ctxnull);
    }

    /// fn of pi g for the g that base2FloatTrigPi takes: for cos, at least 10^-18.
    static Decimal128 fixedPointTrigPi(int fn, boolean neg, long nLo, long nHi, int k, int a, int rounding,
                                       Context ctxnull) {
        int sci = digitLen_int_128(nLo, nHi) - k; // g is below 10^sci
        if (sci <= -40) { // the series' second term is below 10^-79 of the first
            if ((fn != TRIG_PI_FUNCTION_SIN) && (fn != TRIG_PI_FUNCTION_TAN)) { // not taken: see the caller
                return null;
            }
            // pi n / 2^a / 100, times 10^(2 - k), below 10^33 for fixedDecimal: sin a little below,
            // tan a little above
            Base2Float v = W.divPow10w(W.scale(W.mul(W.load(BASE2_FLOAT_PI, 2), W.of128(nLo, nHi)), -a), 2);
            return roundValue(v, 2 - k, 130, neg, rounding, ctxnull);
        }
        long[] o = new long[7];
        int sh = wordsDecimal(o, nLo, nHi, -k) + a; // g = o / 2^sh, o at least 2^255
        return trigPiOfWords(fn, neg, o, 7, sh, 250, rounding, ctxnull);
    }

    /// fn of pi g, g = o / 2^sh in (0, 1/4], o of no words (at most 10) and at least 2^255, its
    /// relative error below 2^-rel.
    private static Decimal128 trigPiOfWords(int fn, boolean neg, long[] o, int no, int sh, int rel, int rounding,
                                            Context ctxnull) {
        // sin pi g = sn / 2^(192 + zs), vers pi g = vs / 2^192
        long[] sn, vs;
        int zs;
        int top = no - 1;
        while (o[top] == 0) {
            top--;
        }
        int bits = 64 * top + bitLen(o[top]); // g in [2^(bits - 1 - sh), 2^(bits - sh))
        int zg = sh - bits; // g = G 2^-zg, G in [1/2, 1)
        if ((fn == TRIG_PI_FUNCTION_COS) && (zg >= 61)) { // 1 - (pi g)^2/2, below a tenth of a unit from 1
            return fixedNudge(neg, 1, 0, 0, false, rounding, ctxnull);
        }
        if (zg >= 13) { // g below 2^-12: t = pi g = T 2^(2 - zg), T = (pi/4) G in [0.39, 0.79)
            long[] gw = new long[3], t2 = new long[3];
            wordsShiftRight(gw, 3, o, no, bits - 192); // G's 192 bits, low by below 1
            long[] t = mul(TRIG_PI_OVER_4, gw);
            long[] tt = sqr(t); // t^2 = tt 2^(4 - 2 zg), 2 zg - 4 at least 22
            wordsShiftRight(t2, 3, tt, 3, 2 * zg - 4);
            long[][] pq = sinVersSeries(t2);
            sn = sub(t, mul(t, mul(t2, pq[0])));
            vs = mul(t2, pq[1]);
            zs = zg - 2;
        } else {
            // g = j/1024 + h, h below 2^-10, and s = pi h below 2^-8.3
            long[] f = new long[4];
            wordsShiftRight(f, 4, o, no, sh - 256); // g's 256 fraction bits
            int j = (int) (f[3] >>> 54);
            long[] h = {f[1], f[2], f[3] & ((1L << 54) - 1)};
            long[] s = mul(TRIG_PI_OVER_4, fixedShiftLeft2(h)), s2 = sqr(s);
            long[][] pq = sinVersSeries(s2);
            sn = sub(s, mul(s, mul(s2, pq[0])));
            vs = mul(s2, pq[1]);
            long[][] sv = rotate(TRIG_SIN[j], TRIG_VERS[j], sn, vs);
            sn = sv[0];
            vs = sv[1];
            zs = 0;
        }
        // Error. Table: g's 192 bits are low by below 1 last bit (2^-192), so s is by below 1 + pi/4
        // + 1; the series are low by below 4; the rotation adds 0.5 for each table value and below 1
        // for each product: sin and vers are within 16 last bits, 2^-188, and sin is at least
        // sin(pi 2^-12), above 2^-10.4: within 2^-177.6 of it. Series: T is within 3 of its last bits
        // and T at least 0.39, so sin is within 2^-188 of it, vers within 2^-190. cos = 1 - vers is
        // at least cos(pi/4), above 2^-0.6: within 2^-187.4 of it. The reciprocals are low by below 4
        // last bits of 1/2 and the products by 1: tan and cot are within 2^-177.4 of them.
        // Windows: R - 114, R being 177 or 187. An error of g below 2^-rel of it adds below 2^(1 - rel)
        // to each result (sin pi g, cos pi g, tan pi g and cot pi g change by at most 1.6 times as much
        // as g, relatively, for g in (0, 1/4]): the windows are at most rel - 116.
        int cap = rel - 116;
        if (cap < 20) {
            return null;
        }
        // 1 - vers; for a g below about 2^-96 vers is 0 in 192 bits, and 1 - 2^-192 stands for 1
        long[] c = fixedIsZero(vs) ? new long[] {-1L, -1L, -1L} : sub(ZERO, vs);
        switch (fn) {
            case TRIG_PI_FUNCTION_SIN:
                return roundWords(sn, 192 + zs, 0, (cap < 62) ? cap : 62, neg, rounding, ctxnull);
            case TRIG_PI_FUNCTION_COS:
                return roundWords(c, 192, 0, (cap < 72) ? cap : 72, neg, rounding, ctxnull);
            case TRIG_PI_FUNCTION_TAN: // sin / cos = 2 sin (1/(2 cos))
                return roundWords(mul(sn, halfReciprocal(c)), 191 + zs, 0, (cap < 62) ? cap : 62, neg, rounding,
                                  ctxnull);
            default: { // cos / sin, sin normalized to [1/2, 1) by z
                int z = 64 - bitLen(sn[2]);
                return roundWords(mul(c, halfReciprocal(fixedShiftLeft(sn, z))), 191 - z - zs, 0, (cap < 62) ? cap : 62, neg,
                                  rounding, ctxnull);
            }
        }
    }

    /// c mod 10^k (lo, hi), and whether c / 10^k, rounded down, is odd.
    record FractionOfTen(long lo, long hi, boolean odd) {
    }

    /// c mod 10^k, and whether c / 10^k, rounded down, is odd: k from 1 to 34, c below 10^34.
    static FractionOfTen fixedFractionOfTen(long cLo, long cHi, int k) {
        int kt = (k < 19) ? k : 19;
        long t = p10lo(kt);
        // the C's unsignedDividePow10(c, kt)
        long qHi = udiv128Pow10(0, cHi, kt);
        long qLo = udiv128Pow10(cHi - qHi * t, cLo, kt);
        long r = cLo - qLo * t; // below t, so its low word is all of it
        if (k <= 19) {
            return new FractionOfTen(r, 0, (qLo & 1) != 0);
        }
        long q2 = udiv128Pow10(0, qLo, k - 19); // q is below 10^15
        long m = qLo - q2 * p10lo(k - 19), lo = m * t, hi = Math.unsignedMultiplyHigh(m, t);
        long s = lo + r;
        return new FractionOfTen(s, hi + ((Long.compareUnsigned(s, r) < 0) ? 1 : 0), (q2 & 1) != 0);
    }

    // Ten-word numbers, least significant word first.
    private static void tenWordsShiftLeft1(long[] r, long[] a) {
        for (int i = 9; i > 0; i--) {
            r[i] = (a[i] << 1) | (a[i - 1] >>> 63);
        }
        r[0] = a[0] << 1;
    }

    private static boolean tenWordsLess(long[] a, long[] b) {
        for (int i = 9; i >= 0; i--) {
            if (a[i] != b[i]) {
                return Long.compareUnsigned(a[i], b[i]) < 0;
            }
        }
        return false;
    }

    private static void tenWordsSubtract(long[] r, long[] a, long[] b) {
        long borrow = 0;
        for (int i = 0; i < 10; i++) {
            long ai = a[i], bi = b[i], d = ai - bi - borrow;
            borrow = ((~ai & bi) | (~(ai ^ bi) & d)) >>> 63; // the C's subBorrow64
            r[i] = d;
        }
    }

    /// fn of pi g for g = G / (2^(512 + a) 10^k), G of ten words, whose error is below 2^(128 + a) of
    /// its last places: G scaled by 10^-k as wordsDecimal does (FixedPointExpLog), its relative
    /// error then 2^-250 more.
    private static Decimal128 trigPiOfFraction(int fn, boolean neg, long[] g, int a, int k, int rounding,
                                               Context ctxnull) {
        int top = 9;
        while ((top >= 0) && (g[top] == 0)) {
            top--;
        }
        if (top < 0) {
            return null;
        }
        int bits = 64 * top + bitLen(g[top]);
        if (bits < 256) { // too near a multiple of pi/2 for 192 bits
            return null;
        }
        int rel = bits - 1 - 128 - a;
        if (rel > 250) {
            rel = 250;
        }
        long[] a4 = new long[4], o = new long[9];
        wordsShiftRight(a4, 4, g, 10, bits - 256); // the top 256 bits, low by below 2^-255 of them
        if (k == 0) {
            return trigPiOfWords(fn, neg, a4, 4, 768 + a - bits, rel, rounding, ctxnull);
        }
        int j = (15 + k) >> 4;
        long[] m = {p10lo(16 * j - k)}, t5 = new long[5];
        wordsMultiply(t5, 0, a4, 4, m, 1);
        wordsMultiply(o, 0, t5, 5, FIXED_P10[j], 4);
        return trigPiOfWords(fn, neg, o, 9, FIXED_P10_SHIFT[j] + 768 + a - bits, rel, rounding, ctxnull);
    }

    /// sin, cos or tan of x = (-1)^xneg c 10^q, |x| at least 10^-20 and, for q above 0, c 10^q below
    /// 2^128: |x| / pi with 512 bits of 1/pi, its integer part split off exactly and its fraction
    /// folded as fixedPointTrigPi's caller does, then the same kernels. The bits a fraction loses
    /// near a multiple of pi/2 narrow the rounding window, so that a result it cannot decide goes to
    /// the base-2 float kernel (base2FloatTrig).
    static Decimal128 fixedPointTrig(int fn, boolean xneg, long cLo, long cHi, int q, int rounding, Context ctxnull) {
        // |x| / pi = c 10^q / pi = y / (2^512 10^k): y low by below X 2^-512 of a unit, below 2^128
        // last places.
        long xLo = cLo, xHi = cHi;
        for (int i = q; i > 0; i -= 19) {
            long t = p10lo((i < 19) ? i : 19);
            long hi = Math.unsignedMultiplyHigh(xLo, t) + xHi * t;
            xLo *= t;
            xHi = hi;
        }
        int k = (q < 0) ? -q : 0;
        long[] y = new long[10], xw = {xLo, xHi};
        wordsMultiply(y, 0, TRIG_INV_PI, 8, xw, 2);
        if (k > 34) { // |x| below 1/10: g = |x| / pi
            int kn = (fn == TRIG_FUNCTION_SIN) ? TRIG_PI_FUNCTION_SIN : (fn == TRIG_FUNCTION_COS) ? TRIG_PI_FUNCTION_COS : TRIG_PI_FUNCTION_TAN;
            return trigPiOfFraction(kn, (fn == TRIG_FUNCTION_COS) ? false : xneg, y, 0, k, rounding, ctxnull);
        }
        // |x| / pi = m + N / D, D = 10^k 2^512, m odd or even: the integer part of y, below 2^112,
        // split exactly by 10^k
        boolean odd;
        long riLo = 0, riHi = 0;
        if (k == 0) {
            odd = (y[8] & 1) != 0;
        } else {
            FractionOfTen ri = fixedFractionOfTen(y[8], y[9], k);
            riLo = ri.lo();
            riHi = ri.hi();
            odd = ri.odd();
        }
        long[] n = {y[0], y[1], y[2], y[3], y[4], y[5], y[6], y[7], riLo, riHi};
        long[] d = {0, 0, 0, 0, 0, 0, 0, 0, p10lo(k), p10hi(k)}, n2 = new long[10], n4 = new long[10];
        // sin pi (m + f) = (-1)^m sin pi f, cos likewise; tan has the period 1
        boolean neg = (fn == TRIG_FUNCTION_SIN) ? (xneg != odd) : (fn == TRIG_FUNCTION_COS) ? odd : xneg;
        tenWordsShiftLeft1(n2, n);
        if (tenWordsLess(d, n2)) { // f above 1/2: sin pi (1 - f) = sin pi f, cos and tan change sign
            tenWordsSubtract(n, d, n);
            tenWordsShiftLeft1(n2, n);
            if (fn != TRIG_FUNCTION_SIN) {
                neg = !neg;
            }
        }
        tenWordsShiftLeft1(n4, n2);
        boolean near = !tenWordsLess(d, n4); // f at most 1/4
        int kn;
        switch (fn) {
            case TRIG_FUNCTION_SIN: kn = near ? TRIG_PI_FUNCTION_SIN : TRIG_PI_FUNCTION_COS; break;
            case TRIG_FUNCTION_COS: kn = near ? TRIG_PI_FUNCTION_COS : TRIG_PI_FUNCTION_SIN; break;
            default: kn = near ? TRIG_PI_FUNCTION_TAN : TRIG_PI_FUNCTION_COT; break;
        }
        if (near) {
            return trigPiOfFraction(kn, neg, n, 0, k, rounding, ctxnull);
        }
        long[] g = new long[10];
        tenWordsSubtract(g, d, n2); // 1/2 - f, times 2
        return trigPiOfFraction(kn, neg, g, 1, k, rounding, ctxnull);
    }

    /// The same for |x| from 10^-20 to below 10^-3, in a 4-word binary floating point and a window
    /// of 130 bits, for the short x whose series' first terms are exact in 34 digits and so leave
    /// the result too near a rounding boundary for fixedPointTrig.
    static Decimal128 fixedPointTrigNearZero(int fn, boolean xneg, long cLo, long cHi, int q, int rounding,
                                             Context ctxnull) {
        // The series in x itself, each 4-word step within 2^-252 of it: R above 244, so the window
        // can be 130, as for the hyperbolic functions near 0. It must be that wide for a short x,
        // whose first terms can be exact in 34 digits: cos 1E-15 = 1 - 5E-31 + 4.2E-62.
        Base2Float x = W.pow10(W.of128(cLo, cHi), q), x2 = W.sqr(x), v;
        switch (fn) {
            case TRIG_FUNCTION_SIN: v = W.mul(x, sinOverT(x2)); break;
            case TRIG_FUNCTION_COS: v = cosSeries(x2); break;
            default: v = W.div(W.mul(x, sinOverT(x2)), cosSeries(x2)); break;
        }
        return roundValue(v, 0, 130, (fn == TRIG_FUNCTION_COS) ? false : xneg, rounding, ctxnull);
    }

    // MARK: - The inverse functions: the angle of a point (x, y), from atan((2j + 1)/128) and one division.

    // The terms of the arctangent series: for r below 2^-6.9 (the table's steps), 14 leave out below
    // r^31/31 < 2^-216 of r; for t below 2^-11 (the small arguments), 9 leave out below t^20 < 2^-220.
    private static final int ATAN_TABLE_TERMS = 14;
    private static final int ATAN_SMALL_TERMS = 9;

    /// atan r = r - r r^2 (1/3 - r^2/5 + ...), from r and r^2, low by below 4 last bits.
    private static long[] atanSeries(long[] r, long[] r2, int terms) {
        long[] p = TRIG_ODD_INV[terms];
        for (int k = terms - 1; k >= 1; k--) {
            p = sub(TRIG_ODD_INV[k], mul(r2, p));
        }
        return sub(r, mul(r, mul(r2, p)));
    }

    /// m 2^(e - 192), m's top bit set.
    private record Binary(long[] m, int e) {
    }

    /// c 10^q, c nonzero and q from -80 to 76, as m 2^(e - 192), m's top bit set: within 2^-189 of
    /// it.
    private static Binary decimalToBinary(long cLo, long cHi, int q) {
        long[] m = new long[3];
        if (q < 0) { // c 10^q = p / 2^sh, p at least 2^255 (c at least 1, 10^q's words normalized)
            long[] p = new long[7];
            int sh = wordsDecimal(p, cLo, cHi, q), top = 6;
            while (p[top] == 0) {
                top--;
            }
            int bits = 64 * top + bitLen(p[top]);
            wordsShiftRight(m, 3, p, 7, bits - 192);
            return new Binary(m, bits - sh);
        }
        if ((q == 0) && (cHi == 0) && (cLo == 1)) { // 1, as atan's x
            m[2] = Long.MIN_VALUE;
            return new Binary(m, 1);
        }
        long[] w = new long[9]; // the value is w / 2^192: three zero words, then c 10^q
        int tk = (q < 38) ? q : 38;
        long[] cw = {cLo, cHi}, tw = {p10lo(tk), p10hi(tk)};
        wordsMultiply(w, 3, cw, 2, tw, 2);
        if (q > 38) {
            long[] u = {w[3], w[4], w[5], w[6]};
            tw[0] = p10lo(q - 38);
            tw[1] = p10hi(q - 38);
            wordsMultiply(w, 3, u, 4, tw, 2);
        }
        int top = 8;
        while (w[top] == 0) {
            top--;
        }
        int bits = 64 * top + bitLen(w[top]);
        wordsShiftRight(m, 3, w, 9, bits - 192);
        return new Binary(m, bits - 192);
    }

    /// atan(y/x) for y/x from 2^-12 to 1 (and a little beyond, from a rounded y or x), x in [1/4, 1/2)
    /// and y at most x, in 192 fraction bits: j from the doubles of y/x, c = (2j + 1)/128 and
    /// atan(y/x) = atan c + atan r, r = (y - c x)/(x + c y), |r| at most 1/128 and a little.
    private static long[] atanOfTable(long[] y, long[] x) {
        double t = (unsignedToDouble(y[2]) + unsignedToDouble(y[1]) * 0x1p-64)
                   / (unsignedToDouble(x[2]) + unsignedToDouble(x[1]) * 0x1p-64);
        int j = (int) (t * 64);
        if (j > 63) {
            j = 63;
        }
        long[] c = {0, 0, ((long) (2 * j + 1)) << 57};
        long[] num = sub(y, mul(c, x));
        boolean below = num[2] < 0; // y/x below c
        if (below) {
            num = sub(ZERO, num);
        }
        long[] den = add(x, mul(c, y)); // in [1/4, 1)
        int s = 1;
        if (den[2] >= 0) {
            den = fixedShiftLeft1(den);
            s = 2;
        }
        long[] r = fixedShiftLeft(mul(num, halfReciprocal(den)), s), a = atanSeries(r, sqr(r), ATAN_TABLE_TERMS);
        return below ? sub(TRIG_ATAN_MID[j], a) : add(TRIG_ATAN_MID[j], a);
    }

    /// The angle of the point (x, y) or, if left, (-x, y), x = xm 2^(ex - 192) and y = ym 2^(ey -
    /// 192) above 0, xm and ym with their top bits set, each within 2^-186 of it; in radians, or
    /// divided by pi if pi; times 10^e10, with the sign neg, rounded.
    private static Decimal128 angleRound(boolean pi, boolean neg, boolean left, long[] ym, int ey, long[] xm, int ex,
                                         int e10, int rounding, Context ctxnull) {
        boolean swap = (ey > ex) || ((ey == ex) && ((Long.compareUnsigned(ym[2], xm[2]) > 0)
                                                    || ((ym[2] == xm[2]) && ((Long.compareUnsigned(ym[1], xm[1]) > 0)
                                                    || ((ym[1] == xm[1]) && (Long.compareUnsigned(ym[0], xm[0]) > 0))))));
        if (swap) { // the angle is pi/2 less atan(x/y)
            long[] tm = ym;
            ym = xm;
            xm = tm;
            int te = ey;
            ey = ex;
            ex = te;
        }
        int d = ey - ex, zt; // y/x below 2^(d + 1)
        long[] phi;          // atan(y/x) = phi 2^-(192 + zt)
        if (d <= -12) {      // below 2^-11: the series alone, on y/x normalized
            long[] t = mul(ym, halfReciprocal(xm)); // ym / (2 xm) in (1/4, 1)
            int s = (t[2] < 0) ? 0 : 1;
            t = fixedShiftLeft(t, s);
            zt = s - d - 1; // y/x = t 2^-zt, zt at least 11
            phi = atanSeries(t, fixedShiftRight(sqr(t), 2 * zt), ATAN_SMALL_TERMS);
        } else {
            phi = atanOfTable(fixedShiftRight(ym, 1 - d), fixedShiftRight(xm, 1));
            zt = 0;
        }
        long[] v;
        int sh;
        if (!swap && !left) {
            v = phi;
            sh = 192 + zt;
        } else { // 190 fraction bits: TRIG_PI_OVER_4 is pi in them
            long[] pi190 = TRIG_PI_OVER_4, p = fixedShiftRight(phi, zt + 2);
            v = swap ? sub(fixedShiftRight(pi190, 1), p) : p;
            if (left) {
                v = sub(pi190, v);
            }
            sh = 190;
        }
        if (pi) { // 1/pi in 192 bits, low by below 1
            v = mul(v, TRIG_INV_PI_TOP);
        }
        // Error. y/x is within 2^-185 of it (each part within 2^-186), and atan changes relatively
        // less than its argument; the series and the reductions add below 8 last bits of 2^-192 and of
        // the table value, and phi is at least atan 2^-12 on the table: phi is within 2^-172.9 of it.
        // After a subtraction from pi/2 or pi, at least pi/4, below 2^-185; the product by 1/pi adds
        // 2^-189: R is at least 172, and the window, R - 114, 56 leaves a margin.
        return roundWords(v, sh, e10, 56, neg, rounding, ctxnull);
    }

    /// The angle of the point (xc, yc 10^q) or, if left, (-xc, yc 10^q), yc and xc nonzero, in
    /// radians or, if pi, in half-revolutions, times 10^e10, with the sign neg. q from -73 to 73.
    static Decimal128 fixedPointAngle(boolean pi, boolean neg, boolean left, long ycLo, long ycHi, long xcLo,
                                      long xcHi, int q, int e10, int rounding, Context ctxnull) {
        Binary y = decimalToBinary(ycLo, ycHi, q), x = decimalToBinary(xcLo, xcHi, 0);
        return angleRound(pi, neg, left, y.m(), y.e(), x.m(), x.e(), e10, rounding, ctxnull);
    }

    /// 1/(2 sqrt v) for v in [1/4, 1), in (1/2, 1]: two Newton steps from a double, 53 -> 106 -> 212
    /// bits, s += 2 s (1/4 - v s^2). Within 4 last bits.
    private static long[] halfRootReciprocal(long[] v) {
        double y = 0.5 / Math.sqrt(unsignedToDouble(v[2]) * 0x1p-64 + unsignedToDouble(v[1]) * 0x1p-128);
        long[] s = {0, 0, (y >= 1) ? -1L : doubleToUnsigned(y * 0x1p64)}, quarter = {0, 0, 1L << 62};
        for (int i = 0; i < 2; i++) {
            long[] e = sub(mul(v, sqr(s)), quarter); // v s^2 - 1/4, small
            if (e[2] < 0) {
                s = add(s, fixedShiftLeft1(mul(s, sub(ZERO, e))));
            } else {
                s = sub(s, fixedShiftLeft1(mul(s, e)));
            }
        }
        return s;
    }

    /// asin (or acos, if acos) of a = (-1)^neg c 10^q, |a| from 10^-74 to below 1, in radians or, if
    /// pi, in half-revolutions.
    static Decimal128 fixedPointArcSinCos(boolean acos, boolean pi, boolean neg, long cLo, long cHi, int q,
                                          int rounding, Context ctxnull) {
        Binary a = decimalToBinary(cLo, cHi, q);
        long[] vm;
        int ev;
        // 1 - a^2 = vm 2^(ev - 192)
        if (q + digitLen_int_128(cLo, cHi) == 0) { // a from 1/10 to 1: (1 - a)(1 + a), 1 - a exact
            long oneLo = p10lo(-q), oneHi = p10hi(-q);
            long uLo = oneLo - cLo, uHi = oneHi - cHi - ((Long.compareUnsigned(oneLo, cLo) < 0) ? 1 : 0);
            long wLo = oneLo + cLo, wHi = oneHi + cHi + ((Long.compareUnsigned(wLo, cLo) < 0) ? 1 : 0);
            Binary u = decimalToBinary(uLo, uHi, q), w = decimalToBinary(wLo, wHi, q);
            vm = mul(u.m(), w.m());
            ev = u.e() + w.e();
            if (vm[2] >= 0) {
                vm = fixedShiftLeft1(vm);
                ev--;
            }
        } else { // a below 1/10, a^2 below 1/100; for an a below about 2^-96, a^2 is 0 in 192 bits,
                 // and 1 - 2^-192 stands for 1
            long[] a2 = fixedShiftRight(sqr(a.m()), -2 * a.e());
            vm = fixedIsZero(a2) ? new long[] {-1L, -1L, -1L} : sub(ZERO, a2);
            ev = 0;
        }
        // its root, rm 2^(er - 192): v in [1/4, 1) times 2^(an even power)
        if ((ev & 1) != 0) {
            vm = fixedShiftRight(vm, 1);
            ev++;
        }
        long[] rm = fixedShiftLeft1(mul(vm, halfRootReciprocal(vm))); // 2 v / (2 sqrt v), in [1/2, 1)
        int er = ev / 2;
        if (rm[2] >= 0) { // only for a v of 1/4 less its last bits
            rm = fixedShiftLeft1(rm);
            er--;
        }
        // asin a = atan2(a, root), acos a = atan2(root, a)
        if (acos) {
            return angleRound(pi, false, neg, rm, er, a.m(), a.e(), 0, rounding, ctxnull);
        }
        return angleRound(pi, neg, false, a.m(), a.e(), rm, er, 0, rounding, ctxnull);
    }

    /// asin (if asin) or atan of t = (yc / xc) 10^q, |t| from 10^-41 to below 10^-3, with the sign
    /// neg, in a 4-word binary floating point and a window of 130 bits, for the short t that leave
    /// the result too near a rounding boundary for fixedPointAngle and fixedPointArcSinCos.
    static Decimal128 fixedPointArcNearZero(boolean asin, boolean neg, long ycLo, long ycHi, long xcLo, long xcHi,
                                            int q, int rounding, Context ctxnull) {
        // As fixedPointTrigNearZero: the series in t = y/x itself, for a short t whose first terms can
        // be exact in 34 digits (asin 6E-16 = 6E-16 + 3.6E-47 + ...). t below 10^-3: 13 terms leave out
        // below t^28 < 2^-279 of it; each 4-word step is within 2^-252, so R is above 244 and the
        // window 130.
        Base2Float t = W.div(W.pow10(W.of128(ycLo, ycHi), q), W.of128(xcLo, xcHi)), t2 = W.sqr(t), one = W.of(1), s;
        if (asin) { // asin t = t (1 + t^2/6 (1 + 9 t^2/20 (1 + ...))), the ratios (2k - 1)^2 / (2k (2k + 1))
            s = one;
            for (long k = 13; k >= 1; k--) {
                s = W.add(one, W.divw(W.mulw(W.mul(t2, s), (2 * k - 1) * (2 * k - 1)), (2 * k) * (2 * k + 1)));
            }
        } else { // atan t = t (1 - t^2/3 + t^4/5 - ...)
            s = W.divw(one, 27);
            for (long k = 12;; k--) {
                s = W.sub(W.divw(one, 2 * k + 1), W.mul(t2, s));
                if (k == 0) {
                    break;
                }
            }
        }
        return roundValue(W.mul(t, s), 0, 130, neg, rounding, ctxnull);
    }
}
