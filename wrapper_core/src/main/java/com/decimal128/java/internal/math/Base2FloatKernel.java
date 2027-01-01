// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.math;

import static com.decimal128.java.Decimal128.D128_QNAN0;
import static com.decimal128.java.internal.core.Finalize.finalize_128_ctxnull;
import static com.decimal128.java.internal.math.FixedPointExpLog.isBelow128;
import static com.decimal128.java.internal.math.FixedPointExpLog.p10hi;
import static com.decimal128.java.internal.math.FixedPointExpLog.p10lo;
import static com.decimal128.java.internal.math.FixedPointExpLog.mul_u64Array;
import static com.decimal128.java.internal.math.FixedPointExpLog.neg_u64Array;
import static com.decimal128.java.internal.math.FixedPointExpLog.shr_u64Array;
import static com.decimal128.java.internal.math.Base2FloatArithmetic.BASE2_FLOAT_768;
import static com.decimal128.java.internal.math.Base2FloatArithmetic.BASE2_FLOAT_384;
import static com.decimal128.java.internal.math.Base2FloatTables.BASE2_FLOAT_INV_PI;
import static com.decimal128.java.internal.math.Base2FloatTables.BASE2_FLOAT_INV_PI_WORDS;
import static com.decimal128.java.internal.math.Base2FloatTables.BASE2_FLOAT_LN2;
import static com.decimal128.java.internal.math.Base2FloatTables.BASE2_FLOAT_PI;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_GT_HALF;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_LT_HALF;
import static com.decimal128.java.internal.primitive.U128Arith.fromLoHi_128_64x64;
import static com.decimal128.java.internal.primitive.Verify.verify;
import static com.decimal128.java.internal.primitive.DivPow10U64Reciprocal.udiv128Pow10;

import com.decimal128.java.Decimal128;
import com.decimal128.java.internal.core.Context;
import com.decimal128.java.internal.math.Base2FloatArithmetic.Base2Float;
import com.decimal128.java.internal.primitive.U128;
import java.util.Arrays;

// The base-2 float kernel: Base2Float384, then Base2Float768, for the results the fixed-point paths
// cannot decide. Slow, simple and right: ported from decimal128-c's Base2FloatKernel.c and
// Base2FloatKernelBody.h, themselves from decimal128-c-libbid 648b420 (src/bid_wide.c,
// src/bid_wide_impl.h), which checks it against a 20,000-bit oracle: exp, ln, the rounding test,
// the hyperbolic functions, its trig functions and its inverse trig functions (angle), to which the
// half-revolution forms are added.
// Each operation is right to a few last bits; base2FloatSafeBitCount leaves 80 bits for all of
// them.
//
// In Java: the C's functions name_base2Float<bits> take the Base2FloatArithmetic of their width
// (BASE2_FLOAT_384 or BASE2_FLOAT_768) as their first argument; the C's HyperbolicFunction,
// TrigPiFunction, TrigFunction and ArcFunction enums are int constants with the C enum constants'
// names; a function that returns a bool and a D128 through out returns the result, or null; turns
// returns its outputs in a Turns record.
final class Base2FloatKernel {

    private Base2FloatKernel() {
    }

    // The functions (the C's HyperbolicFunction).
    static final int HYPERBOLIC_FUNCTION_SINH = 0;
    static final int HYPERBOLIC_FUNCTION_COSH = 1;
    static final int HYPERBOLIC_FUNCTION_TANH = 2;
    static final int HYPERBOLIC_FUNCTION_ASINH = 3;
    static final int HYPERBOLIC_FUNCTION_ACOSH = 4;
    static final int HYPERBOLIC_FUNCTION_ATANH = 5;

    // The half-revolution kernels: sin, cos, tan and cot of pi g, for g in (0, 1/4] after the exact
    // reduction of D128TrigPi (the C's TrigPiFunction).
    static final int TRIG_PI_FUNCTION_SIN = 0;
    static final int TRIG_PI_FUNCTION_COS = 1;
    static final int TRIG_PI_FUNCTION_TAN = 2;
    static final int TRIG_PI_FUNCTION_COT = 3;

    // The C's TrigFunction.
    static final int TRIG_FUNCTION_SIN = 0;
    static final int TRIG_FUNCTION_COS = 1;
    static final int TRIG_FUNCTION_TAN = 2;

    // The C's ArcFunction.
    static final int ARC_FUNCTION_ATAN2 = 0;
    static final int ARC_FUNCTION_ASIN = 1;
    static final int ARC_FUNCTION_ACOS = 2;

    /// The bits of a bn-word result that are right: 80 are left for the error of the operations.
    private static int base2FloatSafeBitCount(Base2FloatArithmetic w) {
        return 64 * w.bn - 80;
    }

    private static Base2Float exp(Base2FloatArithmetic w, Base2Float a) { // |a| below 2^20
        if (w.isZero(a) || (a.e() < -64 * w.bn)) {
            return w.add(w.of(1), a);
        }
        int k = (int) Math.floor(w.toDouble((a.e() < -900) ? w.of(0) : a) * 1.4426950408889634 + 0.5);
        Base2Float r = w.sub(a, w.scale(w.mulw(w.load(BASE2_FLOAT_LN2, 0), (k < 0) ? -k : k), 0));
        if (k < 0) {
            r = w.add(a, w.mulw(w.load(BASE2_FLOAT_LN2, 0), -k));
        }
        r = r.withExponent(r.e() - 12);
        Base2Float s = w.of(1);
        for (int n = 64 * w.bn / 12; n >= 1; n--) {
            s = w.add(w.of(1), w.divw(w.mul(s, r), n));
        }
        for (int i = 0; i < 12; i++) {
            s = w.sqr(s);
        }
        return w.scale(s, k);
    }

    private static Base2Float ln(Base2FloatArithmetic w, Base2Float a) { // a > 0
        int k = a.e();
        a = a.withExponent(0);
        if (w.toDouble(a) < 0.7) {
            a = a.withExponent(1);
            k--;
        }
        Base2Float y = w.ofDouble(Math.log(w.toDouble(a)));
        Base2Float t = w.sub(w.mul(a, exp(w, w.negate(y))), w.of(1)), s = w.of(0);
        if (!w.isZero(t)) {
            for (int n = 64 * w.bn / -t.e() + 2; n >= 1; n--) {
                s = w.sub(w.divw(w.of(1), n), w.mul(t, s));
            }
            s = w.mul(s, t);
        }
        Base2Float l = w.mulw(w.load(BASE2_FLOAT_LN2, 0), (k < 0) ? -k : k);
        l = l.withSign(k < 0);
        // Near 1, where they would cancel, k is 0.
        return w.add(l, w.add(y, s));
    }

    /// Rounds v, whose error is below 2^(v.e - safe). null when undecided; 12 words take the
    /// result as it is.
    private static Decimal128 round(Base2FloatArithmetic w, Base2Float v, int safe, int rounding,
                                    Context ctxnull) {
        int bn = w.bn;
        if (w.isZero(v) || ((safe < 130) && (bn != 12))) {
            return null;
        }
        boolean neg = v.neg();
        v = v.withSign(false);
        int d = (int) Math.floor(((double) v.e() - 1) * 0.30102999566398120);
        for (int tries = 0; tries < 4; tries++) {
            Base2Float y = w.pow10(v, 33 - d);
            if ((y.e() < 100) || (y.e() > 127)) { // y is near 10^33 to 10^34
                return null;
            }
            long[] o = new long[6];
            // the value is y.w / 2^(64 bn - y.e): the integer, and the 256 bits below it
            shr_u64Array(o, 6, y.w(), bn, (64 * bn - y.e() - 256 < 0) ? 0 : 64 * bn - y.e() - 256);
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
    private static Decimal128 hyperbolic(Base2FloatArithmetic w, int fn, boolean neg, long cLo, long cHi, int q,
                                         int rounding, Context ctxnull) {
        Base2Float x = w.pow10(w.of128(cLo, cHi), q), one = w.of(1), v;
        int safe = base2FloatSafeBitCount(w);
        if ((fn == HYPERBOLIC_FUNCTION_SINH) || (fn == HYPERBOLIC_FUNCTION_COSH) || (fn == HYPERBOLIC_FUNCTION_TANH)) {
            Base2Float e = exp(w, x), i = w.inv(e), sum = w.add(e, i), diff = w.sub(e, i);
            if (fn != HYPERBOLIC_FUNCTION_COSH) { // for a small x
                safe -= e.e() - diff.e();
            }
            v = (fn == HYPERBOLIC_FUNCTION_TANH) ? w.div(diff, sum) : w.scale((fn == HYPERBOLIC_FUNCTION_SINH) ? diff : sum, -1);
        } else {
            // |x - 1| exactly, for x near 1
            long unitLo = 0, unitHi = 0;
            if ((q <= 0) && (q >= -34)) {
                unitLo = p10lo(-q);
                unitHi = p10hi(-q);
            }
            Base2Float less;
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
            if (fn == HYPERBOLIC_FUNCTION_ATANH) {
                v = w.scale(ln(w, w.div(w.add(one, x), less)), -1);
            } else {
                Base2Float sq = (fn == HYPERBOLIC_FUNCTION_ACOSH) ? w.mul(less, w.add(x, one)) : w.add(w.sqr(x), one);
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
    private static Base2Float sin(Base2FloatArithmetic w, Base2Float a) {
        Base2Float q = w.sqr(a), s = w.of(1);
        for (int n = 12 * w.bn + 12; n >= 1; n--) {
            s = w.sub(w.of(1), w.divw(w.mul(q, s), (long) (2 * n * (2 * n + 1))));
        }
        return w.mul(a, s);
    }

    /// fn of pi g, g = n 10^-k / 2^a in (0, 1/4]: sin pi g, and cos pi g as sin pi (1/2 - g).
    private static Decimal128 trigPi(Base2FloatArithmetic w, int fn, boolean neg, long nLo, long nHi, int k, int a,
                                     int rounding, Context ctxnull) {
        Base2Float g = w.scale(w.pow10(w.of128(nLo, nHi), -k), -a), pi = w.load(BASE2_FLOAT_PI, 2);
        Base2Float sn = sin(w, w.mul(pi, g)), v = sn;
        if (fn != TRIG_PI_FUNCTION_SIN) {
            Base2Float cs = sin(w, w.mul(pi, w.sub(w.scale(w.of(1), -1), g)));
            v = (fn == TRIG_PI_FUNCTION_COS) ? cs : (fn == TRIG_PI_FUNCTION_TAN) ? w.div(sn, cs) : w.div(cs, sn);
        }
        v = v.withSign(neg);
        return round(w, v, base2FloatSafeBitCount(w), rounding, ctxnull);
    }

    /// The outputs of turns: f's distance to the nearest integer, whether k is odd, whether f is
    /// above 1/2, and 1/2 less that distance.
    private record Turns(Base2Float d, boolean odd, boolean above, Base2Float toHalf) {
    }

    /// x / pi, plus 1/2 if asked, is k + f. Returns f's distance to the nearest integer, whether k is
    /// odd, whether f is above 1/2, and 1/2 less that distance. |x| = c 10^q at least 10^-21. The 7
    /// words beyond BN cover 126 bits that a distance can lose, 70 for a small x, and c's 113.
    private static Turns turns(Base2FloatArithmetic w, long cLo, long cHi, int q, boolean plusHalf) {
        long[] cw = {cLo, cHi};
        int n = w.bn + 7 + ((q > 0) ? q * 10 / 192 + 1 : 0); // log2(10) / 64 is below 10 / 192
        long[] v = new long[n + 2];
        // the C's mul_u64Array(w, BASE2_FLOAT_INV_PI + BASE2_FLOAT_INV_PI_WORDS - n, n, cw, 2)
        mul_u64Array(v, 0, Arrays.copyOfRange(BASE2_FLOAT_INV_PI, BASE2_FLOAT_INV_PI_WORDS - n, BASE2_FLOAT_INV_PI_WORDS), n, cw, 2);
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
            neg_u64Array(v, n);
        }
        Base2Float d = w.norm(v, n, 0, false);
        neg_u64Array(v, n);
        v[n - 1] ^= Long.MIN_VALUE;
        return new Turns(d, odd, above, w.norm(v, n, 0, false));
    }

    /// sin, cos or tan of x = (-1)^xneg c 10^q: decimal128-c-libbid's trig.
    private static Decimal128 trig(Base2FloatArithmetic w, int fn, boolean xneg, long cLo, long cHi, int q,
                                   int rounding, Context ctxnull) {
        Turns t = turns(w, cLo, cHi, q, fn == TRIG_FUNCTION_COS);
        Base2Float pi = w.load(BASE2_FLOAT_PI, 2), v = sin(w, w.mul(pi, t.d()));
        if (fn == TRIG_FUNCTION_TAN) {
            v = w.div(v, sin(w, w.mul(pi, t.toHalf())));
        }
        v = v.withSign((fn == TRIG_FUNCTION_SIN) ? (xneg != t.odd()) : (fn == TRIG_FUNCTION_COS) ? t.odd() : (xneg != t.above()));
        return round(w, v, base2FloatSafeBitCount(w), rounding, ctxnull);
    }

    /// atan t, for 0 <= t <= 1: y + atan((t cos y - sin y) / (cos y + t sin y)), y = atan t in double.
    /// A t below 2^-64 BN is its own arctangent to more than BN words (atan t = t - t^3/3 + ...).
    private static Base2Float atan(Base2FloatArithmetic w, Base2Float t) {
        if (w.isZero(t) || (t.e() < -64 * w.bn)) {
            return t;
        }
        Base2Float y = w.ofDouble(Math.atan(w.toDouble(t)));
        if (!w.isZero(y)) {
            Base2Float sn = sin(w, y), cs = sin(w, w.sub(w.load(BASE2_FLOAT_PI, 1), y));
            t = w.div(w.sub(w.mul(t, cs), sn), w.add(cs, w.mul(t, sn)));
        }
        if (w.isZero(t)) {
            return y;
        }
        Base2Float q = w.sqr(t), s = w.of(0); // t is below 2^-45
        for (int n = 64 * w.bn / (-2 * t.e()) + 2; n >= 0; n--) {
            s = w.sub(w.divw(w.of(1), 2 * n + 1), w.mul(q, s));
        }
        return w.add(y, w.mul(t, s));
    }

    /// The angle of the point (xc 10^xq, yc 10^yq), or of (-xc 10^xq, yc 10^yq) if left, in radians,
    /// or divided by pi if pi. Not both are 0. For asin and acos, where one of them is at most 1 (the
    /// other's c and q are not used), the other is the root of 1 less its square, which is exact for
    /// an argument near 1.
    private static Decimal128 angle(Base2FloatArithmetic w, int fn, boolean pi, boolean neg, boolean left,
                                    long ycLo, long ycHi, int yq, long xcLo, long xcHi, int xq, int rounding,
                                    Context ctxnull) {
        Base2Float y = w.pow10(w.of128(ycLo, ycHi), yq), x = w.pow10(w.of128(xcLo, xcHi), xq), one = w.of(1);
        if (fn != ARC_FUNCTION_ATAN2) {
            Base2Float a = (fn == ARC_FUNCTION_ASIN) ? y : x;
            long cLo = (fn == ARC_FUNCTION_ASIN) ? ycLo : xcLo, cHi = (fn == ARC_FUNCTION_ASIN) ? ycHi : xcHi;
            int q = (fn == ARC_FUNCTION_ASIN) ? yq : xq;
            Base2Float less = w.sub(one, a);
            if ((q <= 0) && (q >= -34)) { // exact, near 1
                long tLo = p10lo(-q), tHi = p10hi(-q);
                long dLo = tLo - cLo, dHi = tHi - cHi - ((Long.compareUnsigned(tLo, cLo) < 0) ? 1 : 0);
                less = w.pow10(w.of128(dLo, dHi), q);
            }
            Base2Float root = w.sqrt(w.mul(less, w.add(one, a)));
            if (fn == ARC_FUNCTION_ASIN) {
                x = root;
            } else {
                y = root;
            }
        }
        Base2Float d = w.sub(x, y), v, half = w.load(BASE2_FLOAT_PI, 1);
        if (d.neg()) {
            v = w.sub(half, atan(w, w.div(x, y)));
        } else {
            v = atan(w, w.div(y, x));
        }
        if (left) {
            v = w.sub(w.load(BASE2_FLOAT_PI, 2), v);
        }
        if (pi) {
            v = w.div(v, w.load(BASE2_FLOAT_PI, 2));
        }
        v = v.withSign(neg);
        return round(w, v, base2FloatSafeBitCount(w), rounding, ctxnull);
    }

    /// fn of x = (-1)^neg c 10^q, correctly rounded, with every flag. |x| below 10^5 for sinh
    /// and cosh; not 0, and inside the domain (acosh: x > 1; atanh: |x| < 1); not an exact
    /// result.
    static Decimal128 base2FloatHyperbolic(int fn, boolean neg, long cLo, long cHi, int q, int rounding,
                                              Context ctxnull) {
        Decimal128 r = hyperbolic(BASE2_FLOAT_384, fn, neg, cLo, cHi, q, rounding, ctxnull);
        if (r != null) {
            return r;
        }
        r = hyperbolic(BASE2_FLOAT_768, fn, neg, cLo, cHi, q, rounding, ctxnull);
        if (r != null) {
            return r;
        }
        verify("12 words round every result", () -> false);
        return D128_QNAN0;
    }

    /// fn of pi g, g = n 10^-k / 2^a (n nonzero, k at least 1, a 0 or 1) in (0, 1/4], with the sign
    /// neg, correctly rounded, with every flag. Never an exact result (D128TrigPi takes those), and
    /// for cos, g at least 10^-18 (D128TrigPi nudges 1 below that).
    static Decimal128 base2FloatTrigPi(int fn, boolean neg, long nLo, long nHi, int k, int a, int rounding,
                                          Context ctxnull) {
        Decimal128 r = trigPi(BASE2_FLOAT_384, fn, neg, nLo, nHi, k, a, rounding, ctxnull);
        if (r != null) {
            return r;
        }
        r = trigPi(BASE2_FLOAT_768, fn, neg, nLo, nHi, k, a, rounding, ctxnull);
        if (r != null) {
            return r;
        }
        verify("12 words round every result", () -> false);
        return D128_QNAN0;
    }

    /// sin, cos or tan of x = (-1)^xneg c 10^q, c nonzero and |x| at least 10^-21, correctly
    /// rounded, with every flag.
    static Decimal128 base2FloatTrig(int fn, boolean xneg, long cLo, long cHi, int q, int rounding,
                                        Context ctxnull) {
        Decimal128 r = trig(BASE2_FLOAT_384, fn, xneg, cLo, cHi, q, rounding, ctxnull);
        if (r != null) {
            return r;
        }
        r = trig(BASE2_FLOAT_768, fn, xneg, cLo, cHi, q, rounding, ctxnull);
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
    static Decimal128 base2FloatAngle(int fn, boolean pi, boolean neg, boolean left, long ycLo, long ycHi, int yq,
                                         long xcLo, long xcHi, int xq, int rounding, Context ctxnull) {
        Decimal128 r = angle(BASE2_FLOAT_384, fn, pi, neg, left, ycLo, ycHi, yq, xcLo, xcHi, xq, rounding, ctxnull);
        if (r != null) {
            return r;
        }
        r = angle(BASE2_FLOAT_768, fn, pi, neg, left, ycLo, ycHi, yq, xcLo, xcHi, xq, rounding, ctxnull);
        if (r != null) {
            return r;
        }
        verify("12 words round every result", () -> false);
        return D128_QNAN0;
    }
}
