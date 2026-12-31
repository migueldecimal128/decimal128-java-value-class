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
import static com.decimal128.java.internal.core.Context.ctxNanOperand2_ctxnull;
import static com.decimal128.java.internal.core.Context.ctxSignalInvalidOperation_ctxnull;
import static com.decimal128.java.internal.core.D128LogBScaleB.d128_fromInt64QExp_ctxnull;
import static com.decimal128.java.internal.core.Finalize.finalize_128_ctxnull;
import static com.decimal128.java.internal.core.InvalidCause.OUTSIDE_DOMAIN;
import static com.decimal128.java.internal.core.Round.ROUND_05_UP;
import static com.decimal128.java.internal.core.Round.ROUND_TIES_TO_EVEN;
import static com.decimal128.java.internal.core.Round.ROUND_TOWARD_ZERO;
import static com.decimal128.java.internal.core.Round05Up.round05Up_finish_ctxnull;
import static com.decimal128.java.internal.math.FixedPointElementary.fixedNudge;
import static com.decimal128.java.internal.math.FixedPointExpLog.isBelow128;
import static com.decimal128.java.internal.math.FixedPointExpLog.p10hi;
import static com.decimal128.java.internal.math.FixedPointExpLog.p10lo;
import static com.decimal128.java.internal.math.FixedPointTrig.fixedPointAngle;
import static com.decimal128.java.internal.math.FixedPointTrig.fixedPointArcNearZero;
import static com.decimal128.java.internal.math.FixedPointTrig.fixedPointArcSinCos;
import static com.decimal128.java.internal.math.FixedPointTrigTables.TRIG_DEC_3PI_OVER_4_ABOVE_HALF;
import static com.decimal128.java.internal.math.FixedPointTrigTables.TRIG_DEC_3PI_OVER_4_HI;
import static com.decimal128.java.internal.math.FixedPointTrigTables.TRIG_DEC_3PI_OVER_4_LO;
import static com.decimal128.java.internal.math.FixedPointTrigTables.TRIG_DEC_PI_ABOVE_HALF;
import static com.decimal128.java.internal.math.FixedPointTrigTables.TRIG_DEC_PI_HI;
import static com.decimal128.java.internal.math.FixedPointTrigTables.TRIG_DEC_PI_LO;
import static com.decimal128.java.internal.math.FixedPointTrigTables.TRIG_DEC_PI_OVER_2_ABOVE_HALF;
import static com.decimal128.java.internal.math.FixedPointTrigTables.TRIG_DEC_PI_OVER_2_HI;
import static com.decimal128.java.internal.math.FixedPointTrigTables.TRIG_DEC_PI_OVER_2_LO;
import static com.decimal128.java.internal.math.FixedPointTrigTables.TRIG_DEC_PI_OVER_4_ABOVE_HALF;
import static com.decimal128.java.internal.math.FixedPointTrigTables.TRIG_DEC_PI_OVER_4_HI;
import static com.decimal128.java.internal.math.FixedPointTrigTables.TRIG_DEC_PI_OVER_4_LO;
import static com.decimal128.java.internal.math.Base2FloatKernel.ARC_FUNCTION_ACOS;
import static com.decimal128.java.internal.math.Base2FloatKernel.ARC_FUNCTION_ASIN;
import static com.decimal128.java.internal.math.Base2FloatKernel.ARC_FUNCTION_ATAN2;
import static com.decimal128.java.internal.math.Base2FloatKernel.base2FloatAngle;
import static com.decimal128.java.internal.primitive.CalcBitLenDigitLen.digitLen_int_128;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_GT_HALF;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_LT_HALF;
import static com.decimal128.java.internal.primitive.U128Arith.fromLoHi_128_64x64;
import static com.decimal128.java.internal.primitive.DivPow10U64Reciprocal.udiv128Pow10;

import com.decimal128.java.Decimal128;
import com.decimal128.java.internal.core.Context;
import com.decimal128.java.internal.primitive.U128;

// IEEE 754-2019 Section 9.2 asin, acos, atan and atan2 in radians, and asinPi, acosPi, atanPi and
// atan2Pi in half-revolutions, correctly rounded in every rounding direction. Table 9.1's domains
// (asin, acos, asinPi, acosPi of |x| > 1 are invalid) and 9.2.1's special values; the exact
// results take the preferred exponent 0 (9.2.2). Only zeros and the half-revolution forms at
// their rational points are exact: asinPi(+-1) = +-1/2, acosPi(0) = 1/2, acosPi(-1) = 1,
// acosPi(1) = acos(1) = +0, atanPi(+-1) = +-1/4, atanPi(+-inf) = +-1/2, atan2Pi(y, x) at |y| = |x|
// (+-1/4, +-3/4), and 9.2.1's constants of atan2Pi. atan2(y, x) and atan2Pi(y, x) take y first.
//
// A port of decimal128-c's D128InverseTrig.c, after decimal128-c-libbid 648b420
// (src/bid128_trig.c, arc, atan, atan2) for the special values and the tiny arguments, with the
// half-revolution forms added: the angle of a point, in fixed point (FixedPointTrig) or, when its
// error bound does not decide the rounding, in the base-2 float kernel (Base2FloatKernel).
// Tiny arguments: asin x = x + x^3/6 + ... is x nudged away from zero, atan x = x - x^3/3 + ...
// toward it; a tiny y/x makes atan2 a nudge of y/x, of pi or of pi/2.
public final class D128InverseTrig {

    private D128InverseTrig() {
    }

    /// v times 10^q, an exact result: 1/4, 1/2, 3/4 or 1 (25, -2; 5, -1; 75, -2; 1, 0).
    private static Decimal128 arcExact(boolean neg, long v, int q, Context ctxnull) {
        return d128_fromInt64QExp_ctxnull(neg ? -v : v, q, ctxnull);
    }

    /// A constant c 10^q given by its first 34 digits and whether the rest is above a half: nudged
    /// (by less than a tenth of a unit) by a term too small to cross a half, rounded.
    private static Decimal128 arcConstant(boolean neg, long cLo, long cHi, int q, boolean aboveHalf, int rounding,
                                       Context ctxnull) {
        if (aboveHalf) {
            long lo = cLo + 1;
            return fixedNudge(neg, lo, cHi + ((lo == 0) ? 1 : 0), q, false, rounding, ctxnull);
        }
        return fixedNudge(neg, cLo, cHi, q, true, rounding, ctxnull);
    }

    private static Decimal128 arcHalfPi(boolean neg, int rounding, Context ctxnull) {
        return arcConstant(neg, TRIG_DEC_PI_OVER_2_LO, TRIG_DEC_PI_OVER_2_HI, -33, TRIG_DEC_PI_OVER_2_ABOVE_HALF,
                        rounding, ctxnull);
    }

    private static Decimal128 arcFullPi(boolean neg, int rounding, Context ctxnull) {
        return arcConstant(neg, TRIG_DEC_PI_LO, TRIG_DEC_PI_HI, -33, TRIG_DEC_PI_ABOVE_HALF, rounding, ctxnull);
    }

    /// A quotient z 10^e (z's words) and whether it is exact.
    private record Quotient(long zLo, long zHi, int e, boolean exact) {
    }

    /// y/x = yc 10^yq / (xc 10^xq) as z 10^e, z of 36 digits (35 if it is 10^35 less 1) and the
    /// remainder: exact when the quotient is exact. Long division, digit by digit.
    private static Quotient arcQuotient(long ycLo, long ycHi, int yq, long xcLo, long xcHi, int xq) {
        int[] digits = new int[34];
        int ny = 0;
        for (long tLo = ycLo, tHi = ycHi; (tLo | tHi) != 0; ny++) { // the C's divPow10_q128r64_128(t, 1)
            long qHi = udiv128Pow10(0, tHi, 1);
            long qLo = udiv128Pow10(tHi - qHi * 10, tLo, 1);
            digits[ny] = (int) (tLo - qLo * 10);
            tLo = qLo;
            tHi = qHi;
        }
        long zLo = 0, zHi = 0, rLo = 0, rHi = 0, limitLo = p10lo(35), limitHi = p10hi(35);
        int e = yq - xq;
        for (int i = ny - 1;; i--) {
            int d = 0;
            if (i >= 0) {
                d = digits[i];
            } else if (!isBelow128(zLo, zHi, limitLo, limitHi)) {
                break;
            } else {
                e--;
            }
            // r = 10 r + d, below 10 xc, under 2^117
            long hi = Math.unsignedMultiplyHigh(rLo, 10) + rHi * 10, lo = rLo * 10;
            rLo = lo + d;
            rHi = hi + ((Long.compareUnsigned(rLo, lo) < 0) ? 1 : 0);
            int qd = 0;
            while (!isBelow128(rLo, rHi, xcLo, xcHi)) {
                long nLo = rLo - xcLo;
                rHi = rHi - xcHi - ((Long.compareUnsigned(rLo, xcLo) < 0) ? 1 : 0);
                rLo = nLo;
                qd++;
            }
            hi = Math.unsignedMultiplyHigh(zLo, 10) + zHi * 10;
            lo = zLo * 10;
            zLo = lo + qd;
            zHi = hi + ((Long.compareUnsigned(zLo, lo) < 0) ? 1 : 0);
        }
        return new Quotient(zLo, zHi, e, (rLo | rHi) == 0);
    }

    /// z 10^e, a little more (when !exact: z is y/x cut short) or a little less (exact: z less 1 and
    /// above a half), rounded.
    private static Decimal128 arcQuotientRounded(boolean neg, long zLo, long zHi, int e, boolean exactQ, int rounding,
                                              Context ctxnull) {
        if (exactQ) {
            zHi -= (zLo == 0) ? 1 : 0;
            zLo -= 1;
        }
        U128 coeff = fromLoHi_128_64x64(zLo, zHi);
        return finalize_128_ctxnull(neg, e, coeff, exactQ ? RESIDUE_GT_HALF : RESIDUE_LT_HALF, rounding, ctxnull);
    }

    /// The angle of the point ((-1)^left xc 10^xq, yc 10^yq), both nonzero and finite, with the sign
    /// neg, in radians or, if pi, in half-revolutions; not an exact result.
    private static Decimal128 inverseTrigImpl(boolean pi, boolean neg, boolean left, long ycLo, long ycHi, int yq, long xcLo,
                                    long xcHi, int xq, int rounding, Context ctxnull) {
        int ny = digitLen_int_128(ycLo, ycHi), nx = digitLen_int_128(xcLo, xcHi);
        int delta = (yq + ny) - (xq + nx); // y/x in (10^(delta - 1), 10^(delta + 1))
        Decimal128 r;
        if (delta >= 40) { // pi/2 less (or, left, more) x/y, below 10^-39
            if (pi) {
                return fixedNudge(neg, 5, 0, -1, left, rounding, ctxnull);
            }
            return arcHalfPi(neg, rounding, ctxnull);
        }
        if (delta <= -40) { // y/x below 10^-39
            if (left) { // pi less it
                if (pi) {
                    return fixedNudge(neg, 1, 0, 0, false, rounding, ctxnull);
                }
                return arcFullPi(neg, rounding, ctxnull);
            }
            if (!pi) { // y/x less a relative 10^-78 at most: 36 digits leave it on the same side of each half
                Quotient z = arcQuotient(ycLo, ycHi, yq, xcLo, xcHi, xq);
                return arcQuotientRounded(neg, z.zLo(), z.zHi(), z.e(), z.exact(), rounding, ctxnull);
            }
            // (y/x)/pi, its series' second term below 10^-78 of the first: y/x moved to 10^-40, and the
            // power of ten after
            int q = -40 - ny + nx, e10 = (yq - xq) - q;
            if ((r = fixedPointAngle(true, neg, false, ycLo, ycHi, xcLo, xcHi, q, e10, rounding, ctxnull)) != null) {
                return r;
            }
            return base2FloatAngle(ARC_FUNCTION_ATAN2, true, neg, false, ycLo, ycHi, yq, xcLo, xcHi, xq, rounding,
                                      ctxnull);
        }
        if ((r = fixedPointAngle(pi, neg, left, ycLo, ycHi, xcLo, xcHi, yq - xq, 0, rounding, ctxnull)) != null) {
            return r;
        }
        if (!pi && !left && (delta <= -3)
            && ((r = fixedPointArcNearZero(false, neg, ycLo, ycHi, xcLo, xcHi, yq - xq, rounding, ctxnull)) != null)) {
            return r;
        }
        if (!pi && !left && (delta <= -19)) {
            // A y/x below 10^-18 that is exact in 36 digits leaves atan(y/x) = y/x (1 - (y/x)^2/3 + ...)
            // too near it for the fixed-point bound; it is y/x nudged down.
            Quotient z = arcQuotient(ycLo, ycHi, yq, xcLo, xcHi, xq);
            if (z.exact()) {
                return arcQuotientRounded(neg, z.zLo(), z.zHi(), z.e(), true, rounding, ctxnull);
            }
        }
        return base2FloatAngle(ARC_FUNCTION_ATAN2, pi, neg, left, ycLo, ycHi, yq, xcLo, xcHi, xq, rounding, ctxnull);
    }

    /// atan or atanPi
    private static Decimal128 arcTangent(boolean pi, Decimal128 x, int rounding, Context ctxnull) {
        if (rounding == ROUND_05_UP) {
            // Cold route: toward zero, then fix the last digit (Round05Up.java).
            Context tz = new Context(ROUND_TOWARD_ZERO);
            Decimal128 t = arcTangent(pi, x, ROUND_TOWARD_ZERO, tz);
            return round05Up_finish_ctxnull(t, tz.flags, ctxnull);
        }
        if (d128_isNaN(x)) {
            return ctxNanOperand1_ctxnull(ctxnull, x);
        }
        boolean neg = d128_signFlag(x);
        if (d128_isInfinite(x)) { // 9.2.1
            return pi ? arcExact(neg, 5, -1, ctxnull) : arcHalfPi(neg, rounding, ctxnull);
        }
        if (d128_isZero(x)) {
            return d128_zero(neg, 0);
        }
        U128 cx = d128_u128(x);
        long cLo = cx.dw0, cHi = cx.dw1;
        int q = d128_qExp(x), n = digitLen_int_128(cLo, cHi);
        if (pi && (q + n == 1) && (q <= 0) && (cLo == p10lo(n - 1)) && (cHi == p10hi(n - 1))) {
            return arcExact(neg, 25, -2, ctxnull); // atanPi(+-1)
        }
        if (!pi && (q + n <= -20)) { // x - x^3/3
            return fixedNudge(neg, cLo, cHi, q, false, rounding, ctxnull);
        }
        return inverseTrigImpl(pi, neg, false, cLo, cHi, q, 1, 0, 0, rounding, ctxnull);
    }

    /// asin, acos or their half-revolution forms
    private static Decimal128 arcSineCosine(boolean acos, boolean pi, Decimal128 x, int rounding, Context ctxnull) {
        if (rounding == ROUND_05_UP) {
            Context tz = new Context(ROUND_TOWARD_ZERO);
            Decimal128 t = arcSineCosine(acos, pi, x, ROUND_TOWARD_ZERO, tz);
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
            if (!acos) {
                return d128_zero(neg, 0);
            }
            return pi ? arcExact(false, 5, -1, ctxnull) : arcHalfPi(false, rounding, ctxnull);
        }
        U128 cx = d128_u128(x);
        long cLo = cx.dw0, cHi = cx.dw1;
        int q = d128_qExp(x), n = digitLen_int_128(cLo, cHi), sci = q + n;
        if (sci >= 1) { // |x| at least 1
            if ((sci > 1) || (q > 0) || isBelow128(p10lo(n - 1), p10hi(n - 1), cLo, cHi)) {
                return ctxSignalInvalidOperation_ctxnull(ctxnull, OUTSIDE_DOMAIN, D128_QNAN0);
            }
            if (!acos) { // +-1
                return pi ? arcExact(neg, 5, -1, ctxnull) : arcHalfPi(neg, rounding, ctxnull);
            }
            if (!neg) { // 9.2.1
                return d128_zero(false, 0);
            }
            return pi ? arcExact(false, 1, 0, ctxnull) : arcFullPi(false, rounding, ctxnull);
        }
        Decimal128 r;
        if (acos) {
            if (sci <= -36) { // pi/2 less x, x below a thousandth of a unit of pi/2's last digit
                if (pi) {
                    return fixedNudge(false, 5, 0, -1, neg, rounding, ctxnull);
                }
                return arcHalfPi(false, rounding, ctxnull);
            }
        } else if (!pi && (sci <= -20)) {
            return fixedNudge(neg, cLo, cHi, q, true, rounding, ctxnull); // x + x^3/6
        } else if (pi && (sci <= -40)) { // x / pi: as atanPi, the terms in x^3 below 10^-78 of it
            int qs = -40 - n, e10 = q - qs;
            if ((r = fixedPointAngle(true, neg, false, cLo, cHi, 1, 0, qs, e10, rounding, ctxnull)) != null) {
                return r;
            }
            return base2FloatAngle(ARC_FUNCTION_ASIN, true, neg, false, cLo, cHi, q, 0, 0, 0, rounding, ctxnull);
        }
        if ((r = fixedPointArcSinCos(acos, pi, neg, cLo, cHi, q, rounding, ctxnull)) != null) {
            return r;
        }
        if (!acos && !pi && (sci <= -3)
            && ((r = fixedPointArcNearZero(true, neg, cLo, cHi, 1, 0, q, rounding, ctxnull)) != null)) {
            return r;
        }
        if (acos) {
            return base2FloatAngle(ARC_FUNCTION_ACOS, pi, false, neg, 0, 0, 0, cLo, cHi, q, rounding, ctxnull);
        }
        return base2FloatAngle(ARC_FUNCTION_ASIN, pi, neg, false, cLo, cHi, q, 0, 0, 0, rounding, ctxnull);
    }

    /// c 10^k, below 10^34, into out {low, high}
    private static void scaleTen(long[] out, long cLo, long cHi, int k) {
        for (; k > 0; k -= 19) {
            long t = p10lo((k < 19) ? k : 19);
            long hi = Math.unsignedMultiplyHigh(cLo, t) + cHi * t;
            cLo *= t;
            cHi = hi;
        }
        out[0] = cLo;
        out[1] = cHi;
    }

    /// atan2 or atan2Pi of (y, x)
    private static Decimal128 arcTangent2(boolean pi, Decimal128 y, Decimal128 x, int rounding, Context ctxnull) {
        if (rounding == ROUND_05_UP) {
            Context tz = new Context(ROUND_TOWARD_ZERO);
            Decimal128 t = arcTangent2(pi, y, x, ROUND_TOWARD_ZERO, tz);
            return round05Up_finish_ctxnull(t, tz.flags, ctxnull);
        }
        if (d128_isNaN(y) || d128_isNaN(x)) {
            return ctxNanOperand2_ctxnull(ctxnull, y, x);
        }
        boolean neg = d128_signFlag(y), left = d128_signFlag(x);
        boolean yinf = d128_isInfinite(y), xinf = d128_isInfinite(x), yzero = !yinf && d128_isZero(y),
                xzero = !xinf && d128_isZero(x);
        // 9.2.1's special cases: constants, inexact unless 0 in radians, exact in half-revolutions
        if (yzero) {
            if (!left) {
                return d128_zero(neg, 0);
            }
            return pi ? arcExact(neg, 1, 0, ctxnull) : arcFullPi(neg, rounding, ctxnull);
        }
        if (yinf) {
            if (xinf) {
                if (pi) {
                    return arcExact(neg, left ? 75 : 25, -2, ctxnull);
                }
                if (left) {
                    return arcConstant(neg, TRIG_DEC_3PI_OVER_4_LO, TRIG_DEC_3PI_OVER_4_HI, -33,
                                    TRIG_DEC_3PI_OVER_4_ABOVE_HALF, rounding, ctxnull);
                }
                return arcConstant(neg, TRIG_DEC_PI_OVER_4_LO, TRIG_DEC_PI_OVER_4_HI, -34, TRIG_DEC_PI_OVER_4_ABOVE_HALF,
                                rounding, ctxnull);
            }
            return pi ? arcExact(neg, 5, -1, ctxnull) : arcHalfPi(neg, rounding, ctxnull);
        }
        if (xinf) {
            if (!left) {
                return d128_zero(neg, 0);
            }
            return pi ? arcExact(neg, 1, 0, ctxnull) : arcFullPi(neg, rounding, ctxnull);
        }
        if (xzero) {
            return pi ? arcExact(neg, 5, -1, ctxnull) : arcHalfPi(neg, rounding, ctxnull);
        }
        U128 cy = d128_u128(y), cx = d128_u128(x);
        long ycLo = cy.dw0, ycHi = cy.dw1, xcLo = cx.dw0, xcHi = cx.dw1;
        int yq = d128_qExp(y), xq = d128_qExp(x);
        if (pi) { // |y| = |x|: +-1/4 or +-3/4
            int ny = digitLen_int_128(ycLo, ycHi), nx = digitLen_int_128(xcLo, xcHi);
            if (yq + ny == xq + nx) {
                // aligned: the one with the larger exponent times 10^(the difference), below 10^34
                int k = yq - xq;
                long[] a = {ycLo, ycHi}, b = {xcLo, xcHi};
                if (k > 0) {
                    scaleTen(a, ycLo, ycHi, k);
                }
                if (k < 0) {
                    scaleTen(b, xcLo, xcHi, -k);
                }
                if ((a[0] == b[0]) && (a[1] == b[1])) {
                    return arcExact(neg, left ? 75 : 25, -2, ctxnull);
                }
            }
        }
        return inverseTrigImpl(pi, neg, left, ycLo, ycHi, yq, xcLo, xcHi, xq, rounding, ctxnull);
    }

    public static Decimal128 d128_asin_rnd_ctxnull(Decimal128 x, int rounding, Context ctxnull) {
        return arcSineCosine(false, false, x, rounding, ctxnull);
    }

    public static Decimal128 d128_asin_tte(Decimal128 x) {
        return arcSineCosine(false, false, x, ROUND_TIES_TO_EVEN, null);
    }

    public static Decimal128 d128_asin_rnd(Decimal128 x, int rnd) {
        return arcSineCosine(false, false, x, rnd, null);
    }

    public static Decimal128 d128_asin_ctx(Decimal128 x, Context ctx) {
        return arcSineCosine(false, false, x, ctx.round, ctx);
    }

    public static Decimal128 d128_acos_rnd_ctxnull(Decimal128 x, int rounding, Context ctxnull) {
        return arcSineCosine(true, false, x, rounding, ctxnull);
    }

    public static Decimal128 d128_acos_tte(Decimal128 x) {
        return arcSineCosine(true, false, x, ROUND_TIES_TO_EVEN, null);
    }

    public static Decimal128 d128_acos_rnd(Decimal128 x, int rnd) {
        return arcSineCosine(true, false, x, rnd, null);
    }

    public static Decimal128 d128_acos_ctx(Decimal128 x, Context ctx) {
        return arcSineCosine(true, false, x, ctx.round, ctx);
    }

    public static Decimal128 d128_atan_rnd_ctxnull(Decimal128 x, int rounding, Context ctxnull) {
        return arcTangent(false, x, rounding, ctxnull);
    }

    public static Decimal128 d128_atan_tte(Decimal128 x) {
        return arcTangent(false, x, ROUND_TIES_TO_EVEN, null);
    }

    public static Decimal128 d128_atan_rnd(Decimal128 x, int rnd) {
        return arcTangent(false, x, rnd, null);
    }

    public static Decimal128 d128_atan_ctx(Decimal128 x, Context ctx) {
        return arcTangent(false, x, ctx.round, ctx);
    }

    public static Decimal128 d128_asinPi_rnd_ctxnull(Decimal128 x, int rounding, Context ctxnull) {
        return arcSineCosine(false, true, x, rounding, ctxnull);
    }

    public static Decimal128 d128_asinPi_tte(Decimal128 x) {
        return arcSineCosine(false, true, x, ROUND_TIES_TO_EVEN, null);
    }

    public static Decimal128 d128_asinPi_rnd(Decimal128 x, int rnd) {
        return arcSineCosine(false, true, x, rnd, null);
    }

    public static Decimal128 d128_asinPi_ctx(Decimal128 x, Context ctx) {
        return arcSineCosine(false, true, x, ctx.round, ctx);
    }

    public static Decimal128 d128_acosPi_rnd_ctxnull(Decimal128 x, int rounding, Context ctxnull) {
        return arcSineCosine(true, true, x, rounding, ctxnull);
    }

    public static Decimal128 d128_acosPi_tte(Decimal128 x) {
        return arcSineCosine(true, true, x, ROUND_TIES_TO_EVEN, null);
    }

    public static Decimal128 d128_acosPi_rnd(Decimal128 x, int rnd) {
        return arcSineCosine(true, true, x, rnd, null);
    }

    public static Decimal128 d128_acosPi_ctx(Decimal128 x, Context ctx) {
        return arcSineCosine(true, true, x, ctx.round, ctx);
    }

    public static Decimal128 d128_atanPi_rnd_ctxnull(Decimal128 x, int rounding, Context ctxnull) {
        return arcTangent(true, x, rounding, ctxnull);
    }

    public static Decimal128 d128_atanPi_tte(Decimal128 x) {
        return arcTangent(true, x, ROUND_TIES_TO_EVEN, null);
    }

    public static Decimal128 d128_atanPi_rnd(Decimal128 x, int rnd) {
        return arcTangent(true, x, rnd, null);
    }

    public static Decimal128 d128_atanPi_ctx(Decimal128 x, Context ctx) {
        return arcTangent(true, x, ctx.round, ctx);
    }

    public static Decimal128 d128_atan2_rnd_ctxnull(Decimal128 y, Decimal128 x, int rounding, Context ctxnull) {
        return arcTangent2(false, y, x, rounding, ctxnull);
    }

    public static Decimal128 d128_atan2_tte(Decimal128 y, Decimal128 x) {
        return arcTangent2(false, y, x, ROUND_TIES_TO_EVEN, null);
    }

    public static Decimal128 d128_atan2_rnd(Decimal128 y, Decimal128 x, int rnd) {
        return arcTangent2(false, y, x, rnd, null);
    }

    public static Decimal128 d128_atan2_ctx(Decimal128 y, Decimal128 x, Context ctx) {
        return arcTangent2(false, y, x, ctx.round, ctx);
    }

    public static Decimal128 d128_atan2Pi_rnd_ctxnull(Decimal128 y, Decimal128 x, int rounding, Context ctxnull) {
        return arcTangent2(true, y, x, rounding, ctxnull);
    }

    public static Decimal128 d128_atan2Pi_tte(Decimal128 y, Decimal128 x) {
        return arcTangent2(true, y, x, ROUND_TIES_TO_EVEN, null);
    }

    public static Decimal128 d128_atan2Pi_rnd(Decimal128 y, Decimal128 x, int rnd) {
        return arcTangent2(true, y, x, rnd, null);
    }

    public static Decimal128 d128_atan2Pi_ctx(Decimal128 y, Decimal128 x, Context ctx) {
        return arcTangent2(true, y, x, ctx.round, ctx);
    }
}
