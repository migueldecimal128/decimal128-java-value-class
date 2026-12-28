// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.math;

import static com.decimal128.java.Decimal128.d128_qExp;
import static com.decimal128.java.Decimal128.d128_signFlag;
import static com.decimal128.java.Decimal128.d128_u128;
import static com.decimal128.java.internal.core.Finalize.finalize_128_ctxnull;
import static com.decimal128.java.internal.math.ElementaryTables.FIXED_LN10;
import static com.decimal128.java.internal.math.ElementaryTables.FIXED_LN2;
import static com.decimal128.java.internal.math.ElementaryTables.FIXED_P10;
import static com.decimal128.java.internal.math.ElementaryTables.FIXED_P10_SHIFT;
import static com.decimal128.java.internal.math.FixedPointExpLog.addMultiple;
import static com.decimal128.java.internal.math.FixedPointExpLog.expFixed;
import static com.decimal128.java.internal.math.FixedPointExpLog.lnCore;
import static com.decimal128.java.internal.math.FixedPointExpLog.lnNear1;
import static com.decimal128.java.internal.math.FixedPointExpLog.p10hi;
import static com.decimal128.java.internal.math.FixedPointExpLog.p10lo;
import static com.decimal128.java.internal.math.FixedPointExpLog.wordsMultiply;
import static com.decimal128.java.internal.math.FixedPointExpLog.wordsNegate;
import static com.decimal128.java.internal.math.FixedPointExpLog.wordsShiftRight;
import static com.decimal128.java.internal.math.MultiPrecisionElementary.unsignedToDouble;
import static com.decimal128.java.internal.primitive.CalcBitLenDigitLen.digitLen_int_128;
import static com.decimal128.java.internal.primitive.PrimitiveTables.pow10_256_dw0;
import static com.decimal128.java.internal.primitive.PrimitiveTables.pow10_256_dw1;
import static com.decimal128.java.internal.primitive.PrimitiveTables.pow10_256_dw2;
import static com.decimal128.java.internal.primitive.PrimitiveTables.pow10_256_dw3;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_GT_HALF;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_LT_HALF;
import static com.decimal128.java.internal.primitive.U128Arith.fromLoHi_128_64x64;

import com.decimal128.java.Decimal128;
import com.decimal128.java.internal.core.Context;
import com.decimal128.java.internal.math.FixedPointExpLog.ExpFixedResult;
import com.decimal128.java.internal.primitive.U128;

// pow(x, y) = e^(y ln x) in fixed point, decimal128-c-libbid's method: ln x in 256-bit
// fixed point, times y, then e^u to 34 digits with an error below 2^-42 of a unit in the
// last place. That error decides the rounding of nearly every result. A port of
// decimal128-c's D128PowFixedPoint.c, itself ported from decimal128-c-libbid 7180e91
// (src/bid128_transcendental.c, d128bid_pow, from "|u| = |y ln x|" to expFixed).
final class D128PowFixedPoint {

    private D128PowFixedPoint() {
    }

    /// TEN_POWERS_DOUBLE[k + TEN_POWERS_BIAS] is 10^k as the nearest double, for k from
    /// -TEN_POWERS_BIAS to 100: the C's pow(10, k), which the platform's libm gives
    /// correctly rounded for these k.
    private static final int TEN_POWERS_BIAS = 100;
    private static final double[] TEN_POWERS_DOUBLE = new double[2 * TEN_POWERS_BIAS + 1];

    static {
        for (int k = -TEN_POWERS_BIAS; k <= TEN_POWERS_BIAS; k++) {
            TEN_POWERS_DOUBLE[k + TEN_POWERS_BIAS] = Double.parseDouble("1e" + k);
        }
    }

    /// The C's (double) of an unsigned 128-bit (hi:lo), correctly rounded: the top 64 bits
    /// with a sticky bit for the rest round as the whole does, as they keep more than 53 + 2
    /// bits.
    private static double unsigned128ToDouble(long lo, long hi) {
        if (hi == 0) {
            return unsignedToDouble(lo);
        }
        int s = 64 - Long.numberOfLeadingZeros(hi); // 1 to 64: the bits below the top 64
        long top = (s == 64) ? hi : ((hi << (64 - s)) | (lo >>> s));
        long rest = (s == 64) ? lo : (lo << (64 - s));
        return Math.scalb(unsignedToDouble(top | ((rest != 0) ? 1 : 0)), s);
    }

    /// x^y for a finite x > 0 other than 1 and a finite nonzero y that is not an integer.
    /// The correctly rounded result when the fixed-point value decides the rounding; null,
    /// with no flags, when it does not: an exact result (which takes the preferred
    /// exponent), one within the error of half way between two decimal128 values, a result
    /// near or beyond the ends of the range, or |y ln x| below 10^-36. The caller computes
    /// those another way. The callers have already taken every special value, a negative x
    /// and an integer y.
    static Decimal128 d128_powFixedPoint(Decimal128 x, Decimal128 y, int rounding, Context ctxnull) {
        U128 cx = d128_u128(x);
        U128 cy = d128_u128(y);
        long cLo = cx.dw0, cHi = cx.dw1, ycLo = cy.dw0, ycHi = cy.dw1;
        int q = d128_qExp(x);
        int yq = d128_qExp(y);
        boolean yneg = d128_signFlag(y);

        // |u| = |y ln x|. ln x is from 10^-34 to 14300 in size.
        int ysci = yq + digitLen_int_128(ycLo, ycHi) - 1;
        long[] m = new long[4];
        int shift = 192;
        boolean lneg;
        long unitLo = 0, unitHi = 0;
        if ((q <= 0) && (q >= -34)) {
            unitLo = p10lo(-q);
            unitHi = p10hi(-q);
        }
        boolean cAboveUnit = (cHi != unitHi) ? Long.compareUnsigned(cHi, unitHi) > 0 : Long.compareUnsigned(cLo, unitLo) > 0;
        long dLo, dHi;
        if (cAboveUnit) {
            dLo = cLo - unitLo;
            dHi = cHi - unitHi - ((Long.compareUnsigned(cLo, unitLo) < 0) ? 1 : 0);
        } else {
            dLo = unitLo - cLo;
            dHi = unitHi - cHi - ((Long.compareUnsigned(unitLo, cLo) < 0) ? 1 : 0);
        }
        if ((dLo | dHi) == 0) {
            return null; // x = 1
        }
        long u16Lo = (unitLo >>> 16) | (unitHi << 48);
        long u16Hi = unitHi >>> 16;
        boolean dBelow = (dHi != u16Hi) ? Long.compareUnsigned(dHi, u16Hi) < 0 : Long.compareUnsigned(dLo, u16Lo) < 0;
        if (dBelow) {
            lneg = !cAboveUnit; // c < unit (c == unit is d == 0, taken above)
            shift = lnNear1(dLo, dHi, q, lneg, m);
        } else {
            int e = ((cHi != 0) ? 64 + (64 - Long.numberOfLeadingZeros(cHi)) : (64 - Long.numberOfLeadingZeros(cLo))) - 1;
            // cf = c << (128 - e), 0 when e is 0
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
            addMultiple(m, FIXED_LN10, 2, q);
            addMultiple(m, FIXED_LN2, 0, e);
            lnCore(v, m);
            lneg = m[3] < 0;
            if (lneg) {
                wordsNegate(m, 4);
            }
        }
        boolean neg = lneg != yneg;
        double size = 0;
        if ((ysci > -50) && (ysci < 50)) {
            double l = Math.scalb(unsignedToDouble(m[3]) * 0x1p64 + unsignedToDouble(m[2]), 128 - shift);
            size = l * unsigned128ToDouble(ycLo, ycHi) * TEN_POWERS_DOUBLE[yq + TEN_POWERS_BIAS];
        } else if (ysci >= 50) {
            size = 1e9;
        }
        // Beyond the range, or so close to 1 that the result is 1 nudged: the caller's.
        if ((size > 14300) || (size < 1e-36)) {
            return null;
        }

        // u with 256 fraction bits. The error of ln x is below 2^-189, or 2^-172 of it as ln x is at
        // least 2^-17, and u is below 2^14, so e^u is off by less than 2^-45 of a unit in the last place.
        long[] p = new long[7];
        long[] w = new long[11];
        long[] o = new long[5];
        p[0] = 0; // 64 more fraction bits
        wordsMultiply(p, 1, m, 4, new long[] {ycLo, ycHi}, 2);
        shift += 64;
        if (yq >= 0) {
            long[] t = new long[4];
            if (yq <= 38) {
                t[0] = p10lo(yq);
                t[1] = p10hi(yq);
            } else {
                t[0] = pow10_256_dw0(yq - 39);
                t[1] = pow10_256_dw1(yq - 39);
                t[2] = pow10_256_dw2(yq - 39);
                t[3] = pow10_256_dw3(yq - 39);
            }
            wordsMultiply(w, 0, p, 7, t, 4);
        } else {
            int j = (15 - yq) >> 4;
            long[] tens = {p10lo(16 * j + yq)};
            long[] s = new long[7];
            wordsMultiply(w, 0, p, 7, tens, 1);
            // The lowest word is 0, and the highest too: m yc < 2^240 2^113, and 10^15 more fits.
            for (int i = 0; i < 7; i++) {
                s[i] = w[i + 1];
            }
            shift -= 64;
            wordsMultiply(w, 0, s, 7, FIXED_P10[j], 4);
            shift += FIXED_P10_SHIFT[j];
        }
        wordsShiftRight(o, 5, w, 11, shift - 256);

        ExpFixedResult r = expFixed(o, neg, 0, false, 42);
        if (r == null) {
            return null;
        }
        // The fraction after z is neither 0 nor a half (expFixed), so the residue is one of the two.
        U128 coeff = fromLoHi_128_64x64(r.zLo(), r.zHi());
        return finalize_128_ctxnull(false, r.e10(), coeff, r.aboveHalf() ? RESIDUE_GT_HALF : RESIDUE_LT_HALF,
                                    rounding, ctxnull);
    }
}
