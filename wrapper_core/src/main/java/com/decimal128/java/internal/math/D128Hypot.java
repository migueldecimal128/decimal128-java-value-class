// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.math;

import static com.decimal128.java.Decimal128.D128_POS_INFINITY;
import static com.decimal128.java.Decimal128.d128_isFiniteNonzero;
import static com.decimal128.java.Decimal128.d128_isInfinite;
import static com.decimal128.java.Decimal128.d128_isNaN;
import static com.decimal128.java.Decimal128.d128_isQuietNaN;
import static com.decimal128.java.Decimal128.d128_isZero;
import static com.decimal128.java.Decimal128.d128_qExp;
import static com.decimal128.java.Decimal128.d128_u128;
import static com.decimal128.java.Decimal128.d128_zero;
import static com.decimal128.java.Decimal128.decimalFNZ_64x64;
import static com.decimal128.java.internal.core.Context.ctxNanOperand2_ctxnull;
import static com.decimal128.java.internal.core.Finalize.finalize_128_ctxnull;
import static com.decimal128.java.internal.core.Round.ROUND_05_UP;
import static com.decimal128.java.internal.core.Round.ROUND_TIES_TO_EVEN;
import static com.decimal128.java.internal.core.Round.ROUND_TOWARD_ZERO;
import static com.decimal128.java.internal.core.Round05Up.round05Up_finish_ctxnull;
import static com.decimal128.java.internal.math.FixedPointExpLog.add_fixed192;
import static com.decimal128.java.internal.math.FixedPointExpLog.mul_fixed192;
import static com.decimal128.java.internal.math.FixedPointExpLog.sqr_fixed192;
import static com.decimal128.java.internal.math.FixedPointExpLog.sub_fixed192;
import static com.decimal128.java.internal.math.FixedPointExpLog.p10lo;
import static com.decimal128.java.internal.math.FixedPointExpLog.pow10U64Array;
import static com.decimal128.java.internal.math.FixedPointExpLog.mul_u64Array;
import static com.decimal128.java.internal.math.FixedPointExpLog.shr_u64Array;
import static com.decimal128.java.internal.math.FixedPointExpLog.sqr_u64Array;
import static com.decimal128.java.internal.math.MultiPrecisionElementary.unsignedToDouble;
import static com.decimal128.java.internal.primitive.CalcBitLenDigitLen.digitLen_int_128;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_EXACT;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_LT_HALF;
import static com.decimal128.java.internal.primitive.DivPow10U64Reciprocal.udiv128Pow10;

import com.decimal128.java.Decimal128;
import com.decimal128.java.internal.core.Context;
import com.decimal128.java.internal.primitive.U128;

// hypot(x, y) = sqrt(x^2 + y^2), ported from decimal128-c's D128Hypot.c, itself ported from
// decimal128-c-libbid 7180e91 (src/bid128_hypot.c, d128bid_hypot): both operands as whole
// numbers of a common power of ten, below 10^54, their squares summed exactly, and the
// whole-number square root of the sum with whether it is exact. That decides every result,
// rounded once: correctly rounded in every rounding direction. An exact result takes the
// preferred exponent min(Q(x), Q(y)) (IEEE 754-2019 9.2.2), or as near to it as 34 digits
// allow.
//
// In Java: the C's u128 values are their two words, low and high; its addCarry64 and
// subBorrow64 are addWithCarry and subtractWithBorrow below, which write the 64-bit result
// into an array and return the carry or borrow.
public final class D128Hypot {

    private D128Hypot() {
    }

    public static Decimal128 d128_hypot_tte(Decimal128 x, Decimal128 y) {
        return d128_hypot_rnd_ctxnull(x, y, ROUND_TIES_TO_EVEN, null);
    }

    public static Decimal128 d128_hypot_rnd(Decimal128 x, Decimal128 y, int rnd) {
        return d128_hypot_rnd_ctxnull(x, y, rnd, null);
    }

    public static Decimal128 d128_hypot_ctx(Decimal128 x, Decimal128 y, Context ctx) {
        return d128_hypot_rnd_ctxnull(x, y, ctx.round, ctx);
    }

    // IEEE 754-2019 Section 9.2 hypot(x, y) = sqrt(x^2 + y^2), correctly rounded.
    public static Decimal128 d128_hypot_rnd_ctxnull(Decimal128 x, Decimal128 y, int rounding, Context ctxnull) {
        if (rounding == ROUND_05_UP) {
            // Cold route: toward zero, then fix the last digit (Round05Up.java).
            Context tz = new Context(ROUND_TOWARD_ZERO);
            Decimal128 t = d128_hypot_rnd_ctxnull(x, y, ROUND_TOWARD_ZERO, tz);
            return round05Up_finish_ctxnull(t, tz.flags, ctxnull);
        }
        if (d128_isFiniteNonzero(x) && d128_isFiniteNonzero(y)) {
            return hypotFnzFnz(x, y, rounding, ctxnull);
        }
        return hypotSpecial(x, y, ctxnull);
    }

    // NaNs, infinities and zeros (IEEE 754-2019 9.2.1): hypot(+-inf, qNaN) and hypot(qNaN, +-inf)
    // are +inf; a signaling NaN signals invalid; hypot(+-0, +-0) is +0. A zero gives the other
    // operand's magnitude, exactly.
    private static Decimal128 hypotSpecial(Decimal128 x, Decimal128 y, Context ctxnull) {
        if (d128_isNaN(x) || d128_isNaN(y)) {
            if ((d128_isInfinite(x) && d128_isQuietNaN(y)) || (d128_isQuietNaN(x) && d128_isInfinite(y))) {
                return D128_POS_INFINITY;
            }
            return ctxNanOperand2_ctxnull(ctxnull, x, y);
        }
        if (d128_isInfinite(x) || d128_isInfinite(y)) {
            return D128_POS_INFINITY;
        }
        // A zero: the other operand's magnitude, with the smaller of the two exponents, or as near
        // to it as 34 digits allow.
        int qx = d128_qExp(x), qy = d128_qExp(y), low = (qx < qy) ? qx : qy;
        if (d128_isZero(x) && d128_isZero(y)) {
            return d128_zero(false, low);
        }
        Decimal128 other = d128_isZero(x) ? y : x;
        U128 c = d128_u128(other);
        int q = d128_qExp(other), pad = q - low, room = 34 - digitLen_int_128(c.dw0, c.dw1);
        pad = (pad > room) ? room : pad;
        long paddedLo = c.dw0, paddedHi = c.dw1;
        if (pad > 0) {
            long[] t = new long[4];
            timesPow10(t, paddedLo, paddedHi, pad);
            paddedLo = t[0];
            paddedHi = t[1];
        }
        return decimalFNZ_64x64(false, q - pad, paddedLo, paddedHi);
    }

    // r = (cHi:cLo) * 10^k, below 2^256.
    private static void timesPow10(long[] r, long cLo, long cHi, int k) {
        long[] t = new long[4];
        long[] p = new long[6];
        long[] cw = {cLo, cHi};
        pow10U64Array(k, t);
        mul_u64Array(p, 0, t, 4, cw, 2);
        for (int i = 0; i < 4; i++) {
            r[i] = p[i];
        }
    }

    // r[i] = a + b + carry (carry 0 or 1); returns the carry out (the C's addCarry64).
    private static long addWithCarry(long carry, long a, long b, long[] r, int i) {
        long s = a + b + carry;
        r[i] = s;
        return ((a & b) | ((a | b) & ~s)) >>> 63;
    }

    // r[i] = a - b - borrow (borrow 0 or 1); returns the borrow out (the C's subBorrow64).
    private static long subtractWithBorrow(long borrow, long a, long b, long[] r, int i) {
        long d = a - b - borrow;
        r[i] = d;
        return ((~a & b) | (~(a ^ b) & d)) >>> 63;
    }

    // r = floor(sqrt(n)), of at most 188 bits, and whether it is exact.
    private static boolean rootExact(long[] r, long[] n) {
        int top = 5;
        while (n[top] == 0) {
            top--;
        }
        int sh = (384 - 64 * top - (64 - Long.numberOfLeadingZeros(n[top]))) & ~1; // n 2^sh / 2^384 is in [1/4, 1)
        long[] m = new long[6];
        for (int i = 5; i >= 0; i--) {
            int ws = sh >> 6, bs = sh & 63;
            long hi = (i >= ws) ? n[i - ws] : 0, lo = (i - 1 >= ws) ? n[i - ws - 1] : 0;
            m[i] = (bs == 0) ? hi : ((hi << bs) | (lo >>> (64 - bs)));
        }
        long[] a = {m[3], m[4], m[5]};
        // q = 1 / (2 sqrt a), in (1/2, 1]: from 50 bits by two Newton steps
        double d = 0.5 / Math.sqrt(unsignedToDouble(a[2]) * 0x1p-64);
        long[] q = {0, 0, (d >= 0.99999999999999) ? ~0L : doubleToUnsigned(d * 0x1p64)};
        long[] quarter = {0, 0, 1L << 62};
        long[] u = new long[3];
        long[] t = new long[3];
        for (int i = 0; i < 2; i++) {
            sqr_fixed192(u, q);
            mul_fixed192(u, u, a); // near 1/4
            boolean low = Long.compareUnsigned(u[2], quarter[2]) < 0;
            if (low) {
                sub_fixed192(t, quarter, u);
            } else {
                sub_fixed192(t, u, quarter);
            }
            mul_fixed192(t, t, q);
            add_fixed192(t, t, t);
            if (low) {
                add_fixed192(q, q, t);
            } else {
                sub_fixed192(q, q, t);
            }
        }
        long[] s = new long[3];
        mul_fixed192(s, a, q); // sqrt(a) / 2, low by a few last bits
        shr_u64Array(r, 3, s, 3, sh / 2 - 1);
        long[] p = new long[6];
        long[] e = new long[6];
        for (;;) { // r is right, or off by one
            sqr_u64Array(p, 0, r, 3);
            long b = 0, any = 0;
            for (int i = 0; i < 6; i++) {
                b = subtractWithBorrow(b, n[i], p[i], e, i);
                any |= e[i];
            }
            if (b != 0) {
                b = subtractWithBorrow(0, r[0], 1, r, 0);
                b = subtractWithBorrow(b, r[1], 0, r, 1);
                r[2] -= b;
                continue;
            }
            if (any == 0) {
                return true;
            }
            long[] two = {r[0] << 1, (r[1] << 1) | (r[0] >>> 63), (r[2] << 1) | (r[1] >>> 63)};
            if ((e[5] | e[4] | e[3]) == 0) {
                boolean more = (e[2] != two[2]) ? (Long.compareUnsigned(e[2], two[2]) > 0)
                                                : ((e[1] != two[1]) ? (Long.compareUnsigned(e[1], two[1]) > 0)
                                                                    : (Long.compareUnsigned(e[0], two[0]) > 0));
                if (!more) {
                    return false;
                }
            }
            b = addWithCarry(0, r[0], 1, r, 0);
            b = addWithCarry(b, r[1], 0, r, 1);
            r[2] += b;
        }
    }

    // The C's (uint64_t) v for a double v in [0, 2^64).
    private static long doubleToUnsigned(double v) {
        return (v < 0x1p63) ? (long) v : ((long) (v - 0x1p63) ^ Long.MIN_VALUE);
    }

    // (zHi:zLo) * 10^e, and residue for what follows it, rounded.
    private static Decimal128 hypotResult(long zLo, long zHi, int e, int residue, int rounding, Context ctxnull) {
        return finalize_128_ctxnull(false, e, new U128(zLo, zHi), residue, rounding, ctxnull);
    }

    private static Decimal128 hypotFnzFnz(Decimal128 x, Decimal128 y, int rounding, Context ctxnull) {
        U128 cx = d128_u128(x), cy = d128_u128(y);
        long aLo = cx.dw0, aHi = cx.dw1, bLo = cy.dw0, bHi = cy.dw1;
        int qa = d128_qExp(x), qb = d128_qExp(y);
        // The power of ten just above each operand's first digit.
        int sa = qa + digitLen_int_128(cx.dw0, cx.dw1);
        int sb = qb + digitLen_int_128(cy.dw0, cy.dw1);
        if (sa < sb) {
            long w = aLo;
            aLo = bLo;
            bLo = w;
            w = aHi;
            aHi = bHi;
            bHi = w;
            int i = qa;
            qa = qb;
            qb = i;
            i = sa;
            sa = sb;
            sb = i;
        }
        if (sa - sb >= 20) { // a, and a relative 10^-38 at most
            int k = 34 - (sa - qa);
            long[] t = new long[4];
            timesPow10(t, aLo, aHi, k);
            return hypotResult(t[0], t[1], qa - k, RESIDUE_LT_HALF, rounding, ctxnull);
        }
        // Both as whole numbers of 10^e, below 10^54, with at least 36 digits in the larger.
        int low = (qa < qb) ? qa : qb, e = low;
        if (sa - e < 36) {
            e = sa - 36;
        }
        long[] u = new long[4], v = new long[4], p = new long[6], s = new long[6], r = new long[3];
        long c = 0;
        timesPow10(u, aLo, aHi, qa - e);
        timesPow10(v, bLo, bHi, qb - e);
        sqr_u64Array(p, 0, u, 3);
        sqr_u64Array(s, 0, v, 3);
        for (int i = 0; i < 6; i++) {
            c = addWithCarry(c, p[i], s[i], s, i);
        }
        boolean exact = rootExact(r, s);
        int drop = sa - e - 36; // the root has sa - e or sa - e + 1 digits; keep 36 or 37
        if (exact && (drop == 0)) {
            // Back to the exponent 10^low, or as near as 34 digits allow
            long zLo = r[0], zHi = r[1];
            while (e < low) {
                long qHi = udiv128Pow10(0, zHi, 1);
                long qLo = udiv128Pow10(zHi - qHi * 10, zLo, 1);
                if (zLo - qLo * 10 != 0) {
                    break;
                }
                zLo = qLo;
                zHi = qHi;
                e++;
            }
            return hypotResult(zLo, zHi, e, RESIDUE_EXACT, rounding, ctxnull);
        }
        long sticky = exact ? 0 : 1;
        for (; drop > 0; drop -= 18) {
            int k = (drop < 18) ? drop : 18;
            long t = p10lo(k), rem = 0;
            for (int i = 2; i >= 0; i--) {
                long qi = udiv128Pow10(rem, r[i], k);
                rem = r[i] - qi * t;
                r[i] = qi;
            }
            sticky |= rem;
            e += (drop < 18) ? drop : 18;
        }
        return hypotResult(r[0], r[1], e, (sticky != 0) ? RESIDUE_LT_HALF : RESIDUE_EXACT, rounding, ctxnull);
    }
}
