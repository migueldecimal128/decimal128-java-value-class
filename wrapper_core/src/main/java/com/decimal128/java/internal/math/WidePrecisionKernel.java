// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.math;

import static com.decimal128.java.Decimal128.D128_QNAN0;
import static com.decimal128.java.internal.core.Finalize.finalize_128_ctxnull;
import static com.decimal128.java.internal.math.FixedPointExpLog.isBelow128;
import static com.decimal128.java.internal.math.FixedPointExpLog.p10hi;
import static com.decimal128.java.internal.math.FixedPointExpLog.p10lo;
import static com.decimal128.java.internal.math.FixedPointExpLog.wordsShiftRight;
import static com.decimal128.java.internal.math.WidePrecisionArithmetic.W12;
import static com.decimal128.java.internal.math.WidePrecisionArithmetic.W6;
import static com.decimal128.java.internal.math.WidePrecisionTables.WIDE_LN2;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_GT_HALF;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_LT_HALF;
import static com.decimal128.java.internal.primitive.U128Arith.fromLoHi_128_64x64;
import static com.decimal128.java.internal.primitive.Verify.verify;

import com.decimal128.java.Decimal128;
import com.decimal128.java.internal.core.Context;
import com.decimal128.java.internal.math.WidePrecisionArithmetic.WideFloat;
import com.decimal128.java.internal.primitive.U128;

// The wide-precision kernel: binary floating point of 6, then 12, 64-bit words, for the results
// the fixed-point paths cannot decide. Slow, simple and right: ported from decimal128-c's
// WidePrecisionKernel.c and WidePrecisionKernelBody.h, themselves from decimal128-c-libbid 648b420
// (src/bid_wide.c, src/bid_wide_impl.h), which checks it against a 20,000-bit oracle: exp, ln, the
// rounding test and the hyperbolic functions; its trig functions follow with their own step.
// Each operation is right to a few last bits; wideSafe leaves 80 bits for all of them.
//
// In Java: the C's BN-word functions name_wBN take the WidePrecisionArithmetic of their word
// count (W6 or W12) as their first argument; the C's WideHyperbolic enum is the int WIDE_*
// constants; a function that returns a bool and a D128 through out returns the result, or null.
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
            s = w.mul(s, s);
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
                WideFloat sq = (fn == WIDE_ACOSH) ? w.mul(less, w.add(x, one)) : w.add(w.mul(x, x), one);
                v = ln(w, w.add(x, w.sqrt(sq)));
            }
            if (v.e() < 0) { // the logarithm of a value near 1
                safe += v.e() - 1;
            }
        }
        v = v.withSign(neg);
        return round(w, v, safe, rounding, ctxnull);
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
}
