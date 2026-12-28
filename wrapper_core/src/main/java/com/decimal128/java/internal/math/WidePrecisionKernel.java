// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.math;

import static com.decimal128.java.Decimal128.D128_QNAN0;
import static com.decimal128.java.internal.core.Finalize.finalize_128_ctxnull;
import static com.decimal128.java.internal.math.FixedPointExpLog.isBelow128;
import static com.decimal128.java.internal.math.FixedPointExpLog.p10hi;
import static com.decimal128.java.internal.math.FixedPointExpLog.p10lo;
import static com.decimal128.java.internal.math.FixedPointExpLog.wordsMultiply;
import static com.decimal128.java.internal.math.FixedPointExpLog.wordsNegate;
import static com.decimal128.java.internal.math.FixedPointExpLog.wordsShiftRight;
import static com.decimal128.java.internal.math.WidePrecisionArithmetic.W12;
import static com.decimal128.java.internal.math.WidePrecisionArithmetic.W6;
import static com.decimal128.java.internal.math.WidePrecisionTables.WIDE_INV_PI;
import static com.decimal128.java.internal.math.WidePrecisionTables.WIDE_INV_PI_WORDS;
import static com.decimal128.java.internal.math.WidePrecisionTables.WIDE_LN2;
import static com.decimal128.java.internal.math.WidePrecisionTables.WIDE_PI;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_GT_HALF;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_LT_HALF;
import static com.decimal128.java.internal.primitive.U128Arith.fromLoHi_128_64x64;
import static com.decimal128.java.internal.primitive.Verify.verify;
import static com.decimal128.java.internal.primitive.DivPow10WordReciprocal.udiv128Pow10;

import com.decimal128.java.Decimal128;
import com.decimal128.java.internal.core.Context;
import com.decimal128.java.internal.math.WidePrecisionArithmetic.WideFloat;
import com.decimal128.java.internal.primitive.U128;
import java.util.Arrays;

// The wide-precision kernel: binary floating point of 6, then 12, 64-bit words, for the results
// the fixed-point paths cannot decide. Slow, simple and right: ported from decimal128-c's
// WidePrecisionKernel.c and WidePrecisionKernelBody.h, themselves from decimal128-c-libbid 648b420
// (src/bid_wide.c, src/bid_wide_impl.h), which checks it against a 20,000-bit oracle: exp, ln, the
// rounding test, the hyperbolic functions, its trig functions and its inverse trig functions
// (angle), to which the half-revolution forms are added.
// Each operation is right to a few last bits; wideSafe leaves 80 bits for all of them.
//
// In Java: the C's BN-word functions name_wBN take the WidePrecisionArithmetic of their word
// count (W6 or W12) as their first argument; the C's WideHyperbolic, WideTrigPi, WideTrig and
// WideArc enums are the int WIDE_* constants; a function that returns a bool and a D128 through
// out returns the result, or null; turns returns its outputs in a Turns record.
final class WidePrecisionKernel {

    private WidePrecisionKernel() {
    }

    // The functions (the C's WideHyperbolic).
    static final int WIDE_SINH = 0;
    static final int WIDE_COSH = 1;
    static final int WIDE_TANH = 2;
    static final int WIDE_ASINH = 3;
    static final int WIDE_ACOSH = 4;
    static final int WIDE_ATANH = 5;

    // The half-revolution kernels: sin, cos, tan and cot of pi g, for g in (0, 1/4] after the exact
    // reduction of D128TrigPi (the C's WideTrigPi).
    static final int WIDE_SIN_PI = 0;
    static final int WIDE_COS_PI = 1;
    static final int WIDE_TAN_PI = 2;
    static final int WIDE_COT_PI = 3;

    // The C's WideTrig.
    static final int WIDE_SIN = 0;
    static final int WIDE_COS = 1;
    static final int WIDE_TAN = 2;

    // The C's WideArc.
    static final int WIDE_ATAN2 = 0;
    static final int WIDE_ASIN = 1;
    static final int WIDE_ACOS = 2;

    /// The C's WIDE_SAFE.
    private static int wideSafe(WidePrecisionArithmetic w) {
        return 64 * w.bn - 80;
    }

    private static WideFloat exp(WidePrecisionArithmetic w, WideFloat a) { // |a| below 2^20
        if (w.isZero(a) || (a.e() < -64 * w.bn)) {
            return w.add(w.of(1), a);
        }
        int k = (int) Math.floor(w.toDouble((a.e() < -900) ? w.of(0) : a) * 1.4426950408889634 + 0.5);
        WideFloat r = w.sub(a, w.scale(w.mulw(w.load(WIDE_LN2, 0), (k < 0) ? -k : k), 0));
        if (k < 0) {
            r = w.add(a, w.mulw(w.load(WIDE_LN2, 0), -k));
        }
        r = r.withExponent(r.e() - 12);
        WideFloat s = w.of(1);
        for (int n = 64 * w.bn / 12; n >= 1; n--) {
            s = w.add(w.of(1), w.divw(w.mul(s, r), n));
        }
        for (int i = 0; i < 12; i++) {
            s = w.sqr(s);
        }
        return w.scale(s, k);
    }

    private static WideFloat ln(WidePrecisionArithmetic w, WideFloat a) { // a > 0
        int k = a.e();
        a = a.withExponent(0);
        if (w.toDouble(a) < 0.7) {
            a = a.withExponent(1);
            k--;
        }
        WideFloat y = w.ofDouble(Math.log(w.toDouble(a)));
        WideFloat t = w.sub(w.mul(a, exp(w, w.negate(y))), w.of(1)), s = w.of(0);
        if (!w.isZero(t)) {
            for (int n = 64 * w.bn / -t.e() + 2; n >= 1; n--) {
                s = w.sub(w.divw(w.of(1), n), w.mul(t, s));
            }
            s = w.mul(s, t);
        }
        WideFloat l = w.mulw(w.load(WIDE_LN2, 0), (k < 0) ? -k : k);
        l = l.withSign(k < 0);
        // Near 1, where they would cancel, k is 0.
        return w.add(l, w.add(y, s));
    }

    /// Rounds v, whose error is below 2^(v.e - safe). null when undecided; 12 words take the
    /// result as it is.
    private static Decimal128 round(WidePrecisionArithmetic w, WideFloat v, int safe, int rounding,
                                    Context ctxnull) {
        int bn = w.bn;
        if (w.isZero(v) || ((safe < 130) && (bn != 12))) {
            return null;
        }
        boolean neg = v.neg();
        v = v.withSign(false);
        int d = (int) Math.floor(((double) v.e() - 1) * 0.30102999566398120);
        for (int tries = 0; tries < 4; tries++) {
            WideFloat y = w.pow10(v, 33 - d);
            if ((y.e() < 100) || (y.e() > 127)) { // y is near 10^33 to 10^34
                return null;
            }
            long[] o = new long[6];
            // the value is y.w / 2^(64 bn - y.e): the integer, and the 256 bits below it
            wordsShiftRight(o, 6, y.w(), bn, (64 * bn - y.e() - 256 < 0) ? 0 : 64 * bn - y.e() - 256);
            long zLo = o[4], zHi = o[5];
            if (!isBelow128(zLo, zHi, p10lo(34), p10hi(34))) {
                d++;
                continue;
            }
            if (isBelow128(zLo, zHi, p10lo(33), p10hi(33))) {
                d--;
                continue;
            }
            long[] f = {o[0] << 1, (o[1] << 1) | (o[0] >>> 63), (o[2] << 1) | (o[1] >>> 63), (o[3] << 1) | (o[2] >>> 63)};
            int window = safe - y.e();
            if (window > 250) {
                window = 250;
            }
            long ones = -1L, all0 = 0, all1 = ones;
            for (int left = window - 1, i = 3; (left > 0) && (i >= 0); left -= 64, i--) {
                long mask = (left >= 64) ? ones : ~(ones >>> left);
                all0 |= f[i] & mask;
                all1 &= f[i] | ~mask;
            }
            if (((window < 8) || (all0 == 0) || (all1 == ones)) && (bn != 12)) {
                return null;
            }
            U128 coeff = fromLoHi_128_64x64(zLo, zHi);
            int residue = (o[3] < 0) ? RESIDUE_GT_HALF : RESIDUE_LT_HALF;
            return finalize_128_ctxnull(neg, d - 33, coeff, residue, rounding, ctxnull);
        }
        return null;
    }

    /// |x| = c 10^q, below 10^5 for sinh and cosh.
    private static Decimal128 hyperbolic(WidePrecisionArithmetic w, int fn, boolean neg, long cLo, long cHi, int q,
                                         int rounding, Context ctxnull) {
        WideFloat x = w.pow10(w.of128(cLo, cHi), q), one = w.of(1), v;
        int safe = wideSafe(w);
        if ((fn == WIDE_SINH) || (fn == WIDE_COSH) || (fn == WIDE_TANH)) {
            WideFloat e = exp(w, x), i = w.inv(e), sum = w.add(e, i), diff = w.sub(e, i);
            if (fn != WIDE_COSH) { // for a small x
                safe -= e.e() - diff.e();
            }
            v = (fn == WIDE_TANH) ? w.div(diff, sum) : w.scale((fn == WIDE_SINH) ? diff : sum, -1);
        } else {
            // |x - 1| exactly, for x near 1
            long unitLo = 0, unitHi = 0;
            if ((q <= 0) && (q >= -34)) {
                unitLo = p10lo(-q);
                unitHi = p10hi(-q);
            }
            WideFloat less;
            if ((unitLo | unitHi) != 0) {
                long dLo, dHi;
                if (isBelow128(unitLo, unitHi, cLo, cHi)) {
                    dLo = cLo - unitLo;
                    dHi = cHi - unitHi - ((Long.compareUnsigned(cLo, unitLo) < 0) ? 1 : 0);
                } else {
                    dLo = unitLo - cLo;
                    dHi = unitHi - cHi - ((Long.compareUnsigned(unitLo, cLo) < 0) ? 1 : 0);
                }
                less = w.pow10(w.of128(dLo, dHi), q);
            } else {
                less = w.sub(x, one);
            }
            less = less.withSign(false);
            if (fn == WIDE_ATANH) {
                v = w.scale(ln(w, w.div(w.add(one, x), less)), -1);
            } else {
                WideFloat sq = (fn == WIDE_ACOSH) ? w.mul(less, w.add(x, one)) : w.add(w.sqr(x), one);
                v = ln(w, w.add(x, w.sqrt(sq)));
            }
            if (v.e() < 0) { // the logarithm of a value near 1
                safe += v.e() - 1;
            }
        }
        v = v.withSign(neg);
        return round(w, v, safe, rounding, ctxnull);
    }

    /// sin a, for 0 <= a <= pi/2
    private static WideFloat sin(WidePrecisionArithmetic w, WideFloat a) {
        WideFloat q = w.sqr(a), s = w.of(1);
        for (int n = 12 * w.bn + 12; n >= 1; n--) {
            s = w.sub(w.of(1), w.divw(w.mul(q, s), (long) (2 * n * (2 * n + 1))));
        }
        return w.mul(a, s);
    }

    /// fn of pi g, g = n 10^-k / 2^a in (0, 1/4]: sin pi g, and cos pi g as sin pi (1/2 - g).
    private static Decimal128 trigPi(WidePrecisionArithmetic w, int fn, boolean neg, long nLo, long nHi, int k, int a,
                                     int rounding, Context ctxnull) {
        WideFloat g = w.scale(w.pow10(w.of128(nLo, nHi), -k), -a), pi = w.load(WIDE_PI, 2);
        WideFloat sn = sin(w, w.mul(pi, g)), v = sn;
        if (fn != WIDE_SIN_PI) {
            WideFloat cs = sin(w, w.mul(pi, w.sub(w.scale(w.of(1), -1), g)));
            v = (fn == WIDE_COS_PI) ? cs : (fn == WIDE_TAN_PI) ? w.div(sn, cs) : w.div(cs, sn);
        }
        v = v.withSign(neg);
        return round(w, v, wideSafe(w), rounding, ctxnull);
    }

    /// The outputs of turns: f's distance to the nearest integer, whether k is odd, whether f is
    /// above 1/2, and 1/2 less that distance.
    private record Turns(WideFloat d, boolean odd, boolean above, WideFloat toHalf) {
    }

    /// x / pi, plus 1/2 if asked, is k + f. Returns f's distance to the nearest integer, whether k is
    /// odd, whether f is above 1/2, and 1/2 less that distance. |x| = c 10^q at least 10^-21. The 7
    /// words beyond BN cover 126 bits that a distance can lose, 70 for a small x, and c's 113.
    private static Turns turns(WidePrecisionArithmetic w, long cLo, long cHi, int q, boolean plusHalf) {
        long[] cw = {cLo, cHi};
        int n = w.bn + 7 + ((q > 0) ? q * 10 / 192 + 1 : 0); // log2(10) / 64 is below 10 / 192
        long[] v = new long[n + 2];
        // the C's words_mul(w, WIDE_INV_PI + WIDE_INV_PI_WORDS - n, n, cw, 2)
        wordsMultiply(v, 0, Arrays.copyOfRange(WIDE_INV_PI, WIDE_INV_PI_WORDS - n, WIDE_INV_PI_WORDS), n, cw, 2);
        for (; q < 0; q += 19) {
            int k = (q > -19) ? -q : 19;
            long t = p10lo(k), r = 0;
            for (int i = n + 1; i >= 0; i--) { // the C's udiv128_pow10(r, v[i], k, &r)
                long d = udiv128Pow10(r, v[i], k);
                r = v[i] - d * t;
                v[i] = d;
            }
            if (q > -19) {
                break;
            }
        }
        for (; q > 0; q -= 19) { // only the lowest word of the integer is kept
            long t = p10lo((q < 19) ? q : 19), carry = 0;
            for (int i = 0; i <= n; i++) {
                long lo = v[i] * t + carry;
                carry = Math.unsignedMultiplyHigh(v[i], t) + ((Long.compareUnsigned(lo, carry) < 0) ? 1 : 0);
                v[i] = lo;
            }
        }
        if (plusHalf) {
            long s = v[n - 1] + Long.MIN_VALUE;
            v[n] += (Long.compareUnsigned(s, v[n - 1]) < 0) ? 1 : 0; // the C's addCarry64
            v[n - 1] = s;
        }
        boolean odd = (v[n] & 1) != 0;
        boolean above = v[n - 1] < 0;
        if (above) {
            wordsNegate(v, n);
        }
        WideFloat d = w.norm(v, n, 0, false);
        wordsNegate(v, n);
        v[n - 1] ^= Long.MIN_VALUE;
        return new Turns(d, odd, above, w.norm(v, n, 0, false));
    }

    /// sin, cos or tan of x = (-1)^xneg c 10^q: decimal128-c-libbid's trig.
    private static Decimal128 trig(WidePrecisionArithmetic w, int fn, boolean xneg, long cLo, long cHi, int q,
                                   int rounding, Context ctxnull) {
        Turns t = turns(w, cLo, cHi, q, fn == WIDE_COS);
        WideFloat pi = w.load(WIDE_PI, 2), v = sin(w, w.mul(pi, t.d()));
        if (fn == WIDE_TAN) {
            v = w.div(v, sin(w, w.mul(pi, t.toHalf())));
        }
        v = v.withSign((fn == WIDE_SIN) ? (xneg != t.odd()) : (fn == WIDE_COS) ? t.odd() : (xneg != t.above()));
        return round(w, v, wideSafe(w), rounding, ctxnull);
    }

    /// atan t, for 0 <= t <= 1: y + atan((t cos y - sin y) / (cos y + t sin y)), y = atan t in double.
    /// A t below 2^-64 BN is its own arctangent to more than BN words (atan t = t - t^3/3 + ...).
    private static WideFloat atan(WidePrecisionArithmetic w, WideFloat t) {
        if (w.isZero(t) || (t.e() < -64 * w.bn)) {
            return t;
        }
        WideFloat y = w.ofDouble(Math.atan(w.toDouble(t)));
        if (!w.isZero(y)) {
            WideFloat sn = sin(w, y), cs = sin(w, w.sub(w.load(WIDE_PI, 1), y));
            t = w.div(w.sub(w.mul(t, cs), sn), w.add(cs, w.mul(t, sn)));
        }
        if (w.isZero(t)) {
            return y;
        }
        WideFloat q = w.sqr(t), s = w.of(0); // t is below 2^-45
        for (int n = 64 * w.bn / (-2 * t.e()) + 2; n >= 0; n--) {
            s = w.sub(w.divw(w.of(1), 2 * n + 1), w.mul(q, s));
        }
        return w.add(y, w.mul(t, s));
    }

    /// The angle of the point (xc 10^xq, yc 10^yq), or of (-xc 10^xq, yc 10^yq) if left, in radians,
    /// or divided by pi if pi. Not both are 0. For asin and acos, where one of them is at most 1 (the
    /// other's c and q are not used), the other is the root of 1 less its square, which is exact for
    /// an argument near 1.
    private static Decimal128 angle(WidePrecisionArithmetic w, int fn, boolean pi, boolean neg, boolean left,
                                    long ycLo, long ycHi, int yq, long xcLo, long xcHi, int xq, int rounding,
                                    Context ctxnull) {
        WideFloat y = w.pow10(w.of128(ycLo, ycHi), yq), x = w.pow10(w.of128(xcLo, xcHi), xq), one = w.of(1);
        if (fn != WIDE_ATAN2) {
            WideFloat a = (fn == WIDE_ASIN) ? y : x;
            long cLo = (fn == WIDE_ASIN) ? ycLo : xcLo, cHi = (fn == WIDE_ASIN) ? ycHi : xcHi;
            int q = (fn == WIDE_ASIN) ? yq : xq;
            WideFloat less = w.sub(one, a);
            if ((q <= 0) && (q >= -34)) { // exact, near 1
                long tLo = p10lo(-q), tHi = p10hi(-q);
                long dLo = tLo - cLo, dHi = tHi - cHi - ((Long.compareUnsigned(tLo, cLo) < 0) ? 1 : 0);
                less = w.pow10(w.of128(dLo, dHi), q);
            }
            WideFloat root = w.sqrt(w.mul(less, w.add(one, a)));
            if (fn == WIDE_ASIN) {
                x = root;
            } else {
                y = root;
            }
        }
        WideFloat d = w.sub(x, y), v, half = w.load(WIDE_PI, 1);
        if (d.neg()) {
            v = w.sub(half, atan(w, w.div(x, y)));
        } else {
            v = atan(w, w.div(y, x));
        }
        if (left) {
            v = w.sub(w.load(WIDE_PI, 2), v);
        }
        if (pi) {
            v = w.div(v, w.load(WIDE_PI, 2));
        }
        v = v.withSign(neg);
        return round(w, v, wideSafe(w), rounding, ctxnull);
    }

    /// fn of x = (-1)^neg c 10^q, correctly rounded, with every flag. |x| below 10^5 for sinh
    /// and cosh; not 0, and inside the domain (acosh: x > 1; atanh: |x| < 1); not an exact
    /// result.
    static Decimal128 widePrecisionHyperbolic(int fn, boolean neg, long cLo, long cHi, int q, int rounding,
                                              Context ctxnull) {
        Decimal128 r = hyperbolic(W6, fn, neg, cLo, cHi, q, rounding, ctxnull);
        if (r != null) {
            return r;
        }
        r = hyperbolic(W12, fn, neg, cLo, cHi, q, rounding, ctxnull);
        if (r != null) {
            return r;
        }
        verify("12 words round every result", () -> false);
        return D128_QNAN0;
    }

    /// fn of pi g, g = n 10^-k / 2^a (n nonzero, k at least 1, a 0 or 1) in (0, 1/4], with the sign
    /// neg, correctly rounded, with every flag. Never an exact result (D128TrigPi takes those), and
    /// for cos, g at least 10^-18 (D128TrigPi nudges 1 below that).
    static Decimal128 widePrecisionTrigPi(int fn, boolean neg, long nLo, long nHi, int k, int a, int rounding,
                                          Context ctxnull) {
        Decimal128 r = trigPi(W6, fn, neg, nLo, nHi, k, a, rounding, ctxnull);
        if (r != null) {
            return r;
        }
        r = trigPi(W12, fn, neg, nLo, nHi, k, a, rounding, ctxnull);
        if (r != null) {
            return r;
        }
        verify("12 words round every result", () -> false);
        return D128_QNAN0;
    }

    /// sin, cos or tan of x = (-1)^xneg c 10^q, c nonzero and |x| at least 10^-21, correctly
    /// rounded, with every flag.
    static Decimal128 widePrecisionTrig(int fn, boolean xneg, long cLo, long cHi, int q, int rounding,
                                        Context ctxnull) {
        Decimal128 r = trig(W6, fn, xneg, cLo, cHi, q, rounding, ctxnull);
        if (r != null) {
            return r;
        }
        r = trig(W12, fn, xneg, cLo, cHi, q, rounding, ctxnull);
        if (r != null) {
            return r;
        }
        verify("12 words round every result", () -> false);
        return D128_QNAN0;
    }

    /// The angle of the point (x, y), x = (-1)^left xc 10^xq and y = yc 10^yq, in radians, or in
    /// half-revolutions if pi, with the sign neg, correctly rounded, with every flag: atan2 (atan is
    /// atan2(y, 1)); for asin, y = c 10^q is the argument and x the root of 1 - y^2; for acos, x is
    /// |argument| and y the root of 1 - x^2. Not both of x and y are 0; asin and acos of an argument
    /// below 1 in magnitude; never an exact result.
    static Decimal128 widePrecisionAngle(int fn, boolean pi, boolean neg, boolean left, long ycLo, long ycHi, int yq,
                                         long xcLo, long xcHi, int xq, int rounding, Context ctxnull) {
        Decimal128 r = angle(W6, fn, pi, neg, left, ycLo, ycHi, yq, xcLo, xcHi, xq, rounding, ctxnull);
        if (r != null) {
            return r;
        }
        r = angle(W12, fn, pi, neg, left, ycLo, ycHi, yq, xcLo, xcHi, xq, rounding, ctxnull);
        if (r != null) {
            return r;
        }
        verify("12 words round every result", () -> false);
        return D128_QNAN0;
    }
}
