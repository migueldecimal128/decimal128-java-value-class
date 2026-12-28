// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.math;

import com.decimal128.java.internal.core.Context;
import com.decimal128.java.Decimal128;

import static com.decimal128.java.internal.core.Context.ctxNanOperand2_ctxnull;
import static com.decimal128.java.internal.core.Context.ctxSignalDivByZero_ctxnull;
import static com.decimal128.java.internal.core.Context.ctxSignalInvalidOperation_ctxnull;
import static com.decimal128.java.Decimal128.D128_POS_INFINITY;
import static com.decimal128.java.Decimal128.D128_ZERO;
import static com.decimal128.java.Decimal128.d128_digitLen;
import static com.decimal128.java.Decimal128.d128_fromInt64;
import static com.decimal128.java.Decimal128.d128_infinity;
import static com.decimal128.java.Decimal128.d128_isFinite;
import static com.decimal128.java.Decimal128.d128_isFiniteNonzero;
import static com.decimal128.java.Decimal128.d128_isInfinite;
import static com.decimal128.java.Decimal128.d128_isNaN;
import static com.decimal128.java.Decimal128.d128_isQuietNaN;
import static com.decimal128.java.Decimal128.d128_isZero;
import static com.decimal128.java.Decimal128.d128_qExp;
import static com.decimal128.java.Decimal128.d128_sciExp;
import static com.decimal128.java.Decimal128.d128_signFlag;
import static com.decimal128.java.Decimal128.d128_u128;
import static com.decimal128.java.Decimal128.d128_zero;
import static com.decimal128.java.internal.core.D128ArithCompare.cmpMagFnzFnz;
import static com.decimal128.java.internal.math.D128Pown.d128_oneWithQExp;
import static com.decimal128.java.internal.math.D128Pown.d128_pown_rnd_ctxnull;
import static com.decimal128.java.internal.math.D128PowFixedPoint.d128_powFixedPoint;
import static com.decimal128.java.internal.math.MultiPrecisionElementary.multiPrecisionPow128;
import static com.decimal128.java.internal.math.MultiPrecisionElementary.roundUnroundedResult_ctxnull;
import static com.decimal128.java.internal.math.MultiPrecisionElementary.unpackedFromD128;
import static com.decimal128.java.internal.core.D128ToIntegral.d128_toInt64TowardZero_ctxnull;
import static com.decimal128.java.internal.core.DivPow10.div_128_pow10_q128res;
import static com.decimal128.java.internal.core.InvalidCause.POWER_OF_NEG_BASE_NON_INTEGER_EXPONENT;
import static com.decimal128.java.internal.core.Round.ROUND_TIES_TO_EVEN;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_EXACT;

import com.decimal128.java.internal.primitive.Quot128Residue;
import com.decimal128.java.internal.primitive.U128;
import static com.decimal128.java.internal.core.Round.ROUND_05_UP;
import static com.decimal128.java.internal.core.Round.ROUND_TOWARD_ZERO;
import static com.decimal128.java.internal.core.Round05Up.round05Up_finish_ctxnull;

// IEEE 754-2019 Section 9.2 pow(x, y): x raised to a decimal power. Integer exponents
// in int delegate to d128_pown; a larger integer y keeps x's sign iff y is odd
// (powHugeIntegerY). A finite non-zero x^y takes the fixed-point path first
// (D128PowFixedPoint), which decides nearly every inexact result; the rest, and the
// exact results, are computed in multiple precision to as many digits as the rounding
// needs (MultiPrecisionElementary, Go's math/decimal method) and rounded once: correctly
// rounded in every rounding direction. An exact result takes the GDAS preferred exponent
// floor(y*Q(x)), an inexact one keeps all 34 digits (IEEE 754-2019 Section 5.2).
public final class D128Pow {

    private static final Decimal128 D128_POW_ONE = d128_fromInt64(1);

    private D128Pow() {
    }

    public static Decimal128 d128_pow_tte(Decimal128 x, Decimal128 y) {
        return d128_pow_rnd_ctxnull(x, y, ROUND_TIES_TO_EVEN, null);
    }

    public static Decimal128 d128_pow_rnd(Decimal128 x, Decimal128 y, int rnd) {
        return d128_pow_rnd_ctxnull(x, y, rnd, null);
    }

    public static Decimal128 d128_pow_ctx(Decimal128 x, Decimal128 y, Context ctx) {
        return d128_pow_rnd_ctxnull(x, y, ctx.round, ctx);
    }

    // IEEE 754-2019 Section 9.2 pow(x, y): x raised to a decimal power. An integer
    // y delegates to pown (or, beyond 32 bits, to powHugeIntegerY); the
    // finite-nonzero core is correctly rounded, and an exact result takes the GDAS
    // preferred exponent floor(y * Q(x)).
    public static Decimal128 d128_pow_rnd_ctxnull(Decimal128 x, Decimal128 y, int rounding, Context ctxnull) {
        if (rounding == ROUND_05_UP) {
            // Cold route: toward zero, then fix the last digit (Round05Up.java).
            Context tz = new Context(ROUND_TOWARD_ZERO);
            Decimal128 t = d128_pow_rnd_ctxnull(x, y, ROUND_TOWARD_ZERO, tz);
            return round05Up_finish_ctxnull(t, tz.flags, ctxnull);
        }
        // Integer exponent -> pown. Covers y = 0 (-> 1 for any x), every integer
        // power, and zero/inf/nan bases with integer y (pown owns those classes).
        if (d128_isExactIntegral(y)) {
            long n = d128_toInt64TowardZero_ctxnull(y, null);
            if (n > (long) Integer.MIN_VALUE && n <= (long) Integer.MAX_VALUE) {
                return d128_pown_rnd_ctxnull(x, (int) n, rounding, ctxnull);
            }
            return powHugeIntegerY(x, y, rounding, ctxnull);
        }

        // NaN operands (y is not an exact integer here).
        if (d128_isNaN(x) || d128_isNaN(y)) {
            // pow(1, qNaN) = 1 with no exception (IEEE 754-2019 §9.2).
            if (d128_isFiniteNonzero(x) && !d128_signFlag(x) && d128_isQuietNaN(y)
                && cmpMagFnzFnz(x, D128_POW_ONE) == 0) {
                return d128_fromInt64(1);
            }
            return ctxNanOperand2_ctxnull(ctxnull, x, y);
        }

        // x, y finite or infinite; y is non-integer (so y may be inf).
        if (d128_isZero(x)) {
            if (d128_isInfinite(y)) {
                // pow(+-0, +-inf): y > 0 -> +0, y < 0 -> +inf (no divideByZero).
                return (d128_signFlag(y)) ? D128_POS_INFINITY : D128_ZERO;
            }
            return powZerFnz(y, ctxnull);
        }
        if (d128_isInfinite(x)) {
            if (d128_isInfinite(y)) {
                return powFnzInf(x, y);
            }
            return powInfFnz(y);
        }
        if (d128_isInfinite(y)) {
            return powFnzInf(x, y);
        }
        return powFnzFnz(x, y, rounding, ctxnull);
    }

    /// pow(x, y) for an integer y outside pown's int window (|y| >= 2^31): x's sign
    /// survives iff y is odd (IEEE 754-2019 Section 9.2.1); +/-0 and +/-1 take pown's cohorts.
    /// A finite non-zero |x| != 1 is computed in multiple precision, as Go's math/decimal
    /// does: by pown for |y| < 2^62, else as e^(y ln |x|).
    private static Decimal128 powHugeIntegerY(Decimal128 x, Decimal128 y, int rounding, Context ctxnull) {
        if (d128_isNaN(x)) {
            return ctxNanOperand2_ctxnull(ctxnull, x, y);
        }
        boolean neg = d128_signFlag(x) && d128_isOddIntegral(y);
        boolean yNeg = d128_signFlag(y);
        if (d128_isZero(x)) {
            if (yNeg) {
                return ctxSignalDivByZero_ctxnull(ctxnull, neg);    // ±∞, divideByZero
            }
            return d128_zero(neg, d128_qExp(x) * 9999);              // pownZER's cohort (clamped)
        }
        if (d128_isInfinite(x)) {
            return (yNeg) ? d128_zero(neg, 0) : d128_infinity(neg);
        }
        // |x| == 1: pown's cohort, clamp(y·Q(x), −33, 0); |y| >= 2^31 and Q(x) <= 0.
        if (cmpMagFnzFnz(x, D128_POW_ONE) == 0) {
            int q = (d128_qExp(x) < 0 && !yNeg) ? -33 : 0;
            return d128_oneWithQExp(neg, q);
        }
        // multiPrecisionPow128 gives x's sign to an odd y
        return roundUnroundedResult_ctxnull(multiPrecisionPow128(unpackedFromD128(x), unpackedFromD128(y)), rounding,
                                            ctxnull);
    }

    // MARK: special classes (non-integer y)

    // pow(+/-0, y), y finite non-integer. Sign is always positive (y can't be odd).
    private static Decimal128 powZerFnz(Decimal128 y, Context ctxnull) {
        if (d128_signFlag(y)) {
            return ctxSignalDivByZero_ctxnull(ctxnull, false); // y < 0 -> +inf
        }
        return D128_ZERO;                     // y > 0 -> +0
    }

    // pow(+/-inf, y), y finite non-integer.
    private static Decimal128 powInfFnz(Decimal128 y) {
        if (d128_signFlag(y)) {
            return D128_ZERO;                 // y < 0 -> +0
        }
        return D128_POS_INFINITY;                        // y > 0 -> +inf
    }

    // pow(x, +/-inf), x finite non-zero or +/-inf.
    private static Decimal128 powFnzInf(Decimal128 x, Decimal128 y) {
        if (d128_isFiniteNonzero(x) && cmpMagFnzFnz(x, D128_POW_ONE) == 0) {
            return d128_fromInt64(1);
        }
        boolean xLessThanOne = d128_isFiniteNonzero(x) && d128_sciExp(x) < 0;
        boolean yNeg = d128_signFlag(y);
        return (xLessThanOne != yNeg) ? D128_ZERO : D128_POS_INFINITY;
    }

    // MARK: finite non-zero core

    private static Decimal128 powFnzFnz(Decimal128 x, Decimal128 y, int rounding, Context ctxnull) {
        // Negative base with non-integer exponent -> invalid.
        if (d128_signFlag(x)) {
            return ctxSignalInvalidOperation_ctxnull(ctxnull, POWER_OF_NEG_BASE_NON_INTEGER_EXPONENT);
        }
        // Fixed point first (decimal128-c-libbid's method): it decides nearly every result.
        // What it leaves (exact results, which take the preferred exponent; results within
        // its error of a rounding boundary; the ends of the range) takes the multiple-
        // precision path.
        Decimal128 r = d128_powFixedPoint(x, y, rounding, ctxnull);
        if (r != null) {
            return r;
        }
        return roundUnroundedResult_ctxnull(multiPrecisionPow128(unpackedFromD128(x), unpackedFromD128(y)), rounding,
                                            ctxnull);
    }

    // MARK: integrality predicates

    // True iff x is an exact integer (a finite value with no fractional part).
    static boolean d128_isExactIntegral(Decimal128 x) {
        if (!d128_isFinite(x)) {
            return false;
        }
        if (d128_isZero(x)) {
            return true;
        }
        int q = d128_qExp(x);
        if (q >= 0) {
            return true;
        }
        int drop = -q;
        int digitLen = d128_digitLen(x);
        if (drop >= digitLen) {
            return false; // |x| < 1, nonzero
        }
        Quot128Residue qr = div_128_pow10_q128res(d128_u128(x), drop);
        return qr.residue == RESIDUE_EXACT;
    }

    // True iff x is an odd integer. The caller guarantees x is an exact integer.
    static boolean d128_isOddIntegral(Decimal128 x) {
        int q = d128_qExp(x);
        if (q > 0) {
            return false; // a multiple of 10
        }
        U128 c = d128_u128(x);
        if (q == 0) {
            return (c.dw0 & 1) != 0;
        }
        Quot128Residue qr = div_128_pow10_q128res(c, -q);
        return (qr.quotDw0 & 1) != 0;
    }
}
