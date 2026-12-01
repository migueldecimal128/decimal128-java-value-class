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
import static com.decimal128.java.Decimal128.d128_isFIN;
import static com.decimal128.java.Decimal128.d128_isFNZ;
import static com.decimal128.java.Decimal128.d128_isINF;
import static com.decimal128.java.Decimal128.d128_isNAN;
import static com.decimal128.java.Decimal128.d128_isQNAN;
import static com.decimal128.java.Decimal128.d128_isZER;
import static com.decimal128.java.Decimal128.d128_qExp;
import static com.decimal128.java.Decimal128.d128_sciExp;
import static com.decimal128.java.Decimal128.d128_signFlag;
import static com.decimal128.java.Decimal128.d128_u128;
import static com.decimal128.java.Decimal128.d128_zero;
import static com.decimal128.java.internal.core.D128ArithCompare.cmpMagFnzFnz;
import static com.decimal128.java.internal.math.D128Pown.d128_oneWithQExp;
import static com.decimal128.java.internal.math.D128Pown.d128_pown_rnd_ctxnull;
import static com.decimal128.java.internal.core.D128ToIntegral.d128_toInt64TowardZero_ctxnull;
import static com.decimal128.java.internal.core.DivPow10.div_128_pow10_q128res;
import static com.decimal128.java.internal.core.InvalidCause.POWER_OF_NEG_BASE_NON_INTEGER_EXPONENT;
import static com.decimal128.java.internal.core.Round.ROUND_TIES_TO_EVEN;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_EXACT;
import static com.decimal128.java.internal.core.D48.d48_fromInt32;
import static com.decimal128.java.internal.core.D48.d48_isZero;
import static com.decimal128.java.internal.core.D48.d48_multiply;
import static com.decimal128.java.internal.core.D48.d48_sciExp;
import static com.decimal128.java.internal.core.D48.d48_signFlag;
import static com.decimal128.java.internal.core.D48Decide.TINY_SCI_EXP;
import static com.decimal128.java.internal.core.D48Decide.d48_exactWithPreferred;
import static com.decimal128.java.internal.core.D48Decide.d48_forceInexact;
import static com.decimal128.java.internal.core.D48Decide.d48_onePlusTiny;
import static com.decimal128.java.internal.core.D48RoundToIntegral.d48_roundToIntegralTowardNegative;
import static com.decimal128.java.internal.core.D48RoundToIntegral.d48_toLongOrMin;
import static com.decimal128.java.internal.math.D128ExpD48.E_EXP_D48;
import static com.decimal128.java.internal.math.D128ExpD48.ambiguousScaled;
import static com.decimal128.java.internal.math.D128ExpD48.exp10Scaled_d48;
import static com.decimal128.java.internal.math.D128ExpD48.exp10Trivial;
import static com.decimal128.java.internal.math.D128ExpD48.finalizeScaled;
import static com.decimal128.java.internal.math.D128LogD48.d48_fromD128;
import static com.decimal128.java.internal.math.D128LogD48.d48_logMagnitude;
import static com.decimal128.java.internal.primitive.PrimitiveTables.isGe_pow10_34_bool_128;
import static com.decimal128.java.internal.primitive.U128Arith.cmp_int_128x128;
import static com.decimal128.java.internal.primitive.U128Arith.mul_128_128x128;
import static com.decimal128.java.internal.primitive.U128Arith.mul_128_64x64;
import static com.decimal128.java.internal.primitive.U128Arith.shl_128_128;
import static com.decimal128.java.internal.primitive.U128Arith.shr_128_128;
import static com.decimal128.java.internal.primitive.U128DivRem.divRem_q128r64_128x64;
import static com.decimal128.java.internal.primitive.U256Mul.mul_256_128x128;
import static com.decimal128.java.internal.primitive.U320.add_320_320x320;
import static com.decimal128.java.internal.primitive.U320Isqrt.isqrt_320;
import static com.decimal128.java.internal.primitive.U320Mul.mulPow10_320;

import com.decimal128.java.internal.primitive.Quot128Residue;
import com.decimal128.java.internal.core.D48;
import com.decimal128.java.internal.math.D128ExpD48.Scaled;
import com.decimal128.java.internal.primitive.Quot128Rem64;
import com.decimal128.java.internal.primitive.U128;
import com.decimal128.java.internal.primitive.U192;
import com.decimal128.java.internal.primitive.U256;
import com.decimal128.java.internal.primitive.U320;
import static com.decimal128.java.internal.core.Round.ROUND_05_UP;
import static com.decimal128.java.internal.core.Round.ROUND_TOWARD_ZERO;
import static com.decimal128.java.internal.core.Round05Up.round05Up_finish_ctxnull;

// IEEE 754-2019 Section 9.2 pow(x, y): x raised to a decimal power. Integer exponents
// in int delegate to d128_pown; a larger integer y keeps x's sign iff y is odd
// (powHugeIntegerY). The finite-nonzero transcendental core computes
// x^y = exp10(y * log10(x)) entirely in the 48-digit D48 intermediate (a single final
// round), with an integer exactness test for results that are exact decimals; an exact
// result takes the GDAS preferred exponent floor(y * Q(x)), an inexact one keeps all 34
// digits (IEEE 754-2019 Section 5.2). Correctly rounded except in the documented 1-ulp
// gap for results very close to 1 in directed modes (CrossPlatformArchitecture.md
// Section 12, "Transcendental Accuracy").
public final class D128Pow {

    private static final Decimal128 D128_POW_ONE = d128_fromInt64(1);

    private D128Pow() {
    }

    private static final int Q_MAX = 6111;
    private static final int Q_TINY = -6176;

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
    // finite-nonzero core computes x^y = 10^(y * log10(x)) in D48 with one final
    // rounding, then applies the GDAS preferred exponent floor(y * Q(x)).
    // Correctly rounded, except within the documented 1-ulp gap
    // (CrossPlatformArchitecture.md, "Transcendental accuracy").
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
        if (d128_isNAN(x) || d128_isNAN(y)) {
            // pow(1, qNaN) = 1 with no exception (IEEE 754-2019 §9.2).
            if (d128_isFNZ(x) && !d128_signFlag(x) && d128_isQNAN(y)
                && cmpMagFnzFnz(x, D128_POW_ONE) == 0) {
                return d128_fromInt64(1);
            }
            return ctxNanOperand2_ctxnull(ctxnull, x, y);
        }

        // x, y finite or infinite; y is non-integer (so y may be inf).
        if (d128_isZER(x)) {
            if (d128_isINF(y)) {
                // pow(+-0, +-inf): y > 0 -> +0, y < 0 -> +inf (no divideByZero).
                return (d128_signFlag(y)) ? D128_POS_INFINITY : D128_ZERO;
            }
            return powZerFnz(y, ctxnull);
        }
        if (d128_isINF(x)) {
            if (d128_isINF(y)) {
                return powFnzInf(x, y);
            }
            return powInfFnz(y);
        }
        if (d128_isINF(y)) {
            return powFnzInf(x, y);
        }
        return powFnzFnz(x, y, rounding, ctxnull);
    }

    /// pow(x, y) for an integer y outside pown's int window (|y| >= 2^31): x's sign
    /// survives iff y is odd (IEEE 754-2019 Section 9.2.1); +/-0 and +/-1 take pown's cohorts.
    /// A finite non-zero |x| != 1 goes through powFromD48 with the result's sign; the
    /// result is never an exact decimal128 (PowHugeIntegerExponentWorkOrder.md HY-3).
    private static Decimal128 powHugeIntegerY(Decimal128 x, Decimal128 y, int rounding, Context ctxnull) {
        if (d128_isNAN(x)) {
            return ctxNanOperand2_ctxnull(ctxnull, x, y);
        }
        boolean neg = d128_signFlag(x) && d128_isOddIntegral(y);
        boolean yNeg = d128_signFlag(y);
        if (d128_isZER(x)) {
            if (yNeg) {
                return ctxSignalDivByZero_ctxnull(ctxnull, neg);    // ±∞, divideByZero
            }
            return d128_zero(neg, d128_qExp(x) * 9999);              // pownZER's cohort (clamped)
        }
        if (d128_isINF(x)) {
            return (yNeg) ? d128_zero(neg, 0) : d128_infinity(neg);
        }
        // |x| == 1: pown's cohort, clamp(y·Q(x), −33, 0); |y| >= 2^31 and Q(x) <= 0.
        if (cmpMagFnzFnz(x, D128_POW_ONE) == 0) {
            int q = (d128_qExp(x) < 0 && !yNeg) ? -33 : 0;
            return d128_oneWithQExp(neg, q);
        }
        return powFromD48(x, y, 0, rounding, ctxnull, neg, true);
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
        if (d128_isFNZ(x) && cmpMagFnzFnz(x, D128_POW_ONE) == 0) {
            return d128_fromInt64(1);
        }
        boolean xLessThanOne = d128_isFNZ(x) && d128_sciExp(x) < 0;
        boolean yNeg = d128_signFlag(y);
        return (xLessThanOne != yNeg) ? D128_ZERO : D128_POS_INFINITY;
    }

    // MARK: finite non-zero core

    private static Decimal128 powFnzFnz(Decimal128 x, Decimal128 y, int rounding, Context ctxnull) {
        // Negative base with non-integer exponent → invalid.
        if (d128_signFlag(x)) {
            return ctxSignalInvalidOperation_ctxnull(ctxnull, POWER_OF_NEG_BASE_NON_INTEGER_EXPONENT);
        }
        // GDAS preferred exponent ⌊y·Q(x)⌋, taken by exact results only.
        int preferred = powPreferredQExp(x, y);
        return powFromD48(x, y, preferred, rounding, ctxnull, false, false);
    }

    // MARK: huge integer y

    private static int powPreferredQExp(Decimal128 x, Decimal128 y) {
        int qX = d128_qExp(x);
        if (qX == 0) {
            return 0;
        }
        if (d128_sciExp(y) >= 5) {
            return (d128_signFlag(y)) ? Q_TINY : Q_MAX;
        }
        // y·Q(x) is exact in D48 (34 + 5 digits).
        D48 prod = d48_multiply(d48_fromD128(y, d128_signFlag(y)), d48_fromInt32(qX));
        D48 floored = d48_roundToIntegralTowardNegative(prod);
        long l = d48_toLongOrMin(floored);
        return (int) Math.max(Math.min(l, (long) Q_MAX), (long) Q_TINY);
    }

    /// pow(x, y) = 10^u, u = y*log10(x), over D48, rounded once. The D48 bound grows
    /// with |u|: log10(x)'s relative error ~E_LOG_D48 units becomes an absolute error
    /// |u|*1e-44 in u, a relative error ~= 2.3*|u|*1e-44 of 10^u: < 1000*|u| units.
    /// An ambiguous result goes to the exact rules (powExact, then the tiny-argument
    /// rule); one they don't decide is rounded as is (the documented 1-ulp gap).
    /// `sign` is the result's sign (true only for a negative base to an odd huge
    /// integer y). `integerY`: y is an integer with |y| >= 2^31, so x^y is never an
    /// exact decimal128 -- no exact rules, and a D48 u that lands on an integer is
    /// still Inexact (PowHugeIntegerExponentWorkOrder.md HY-3).
    private static Decimal128 powFromD48(Decimal128 x, Decimal128 y, int preferred, int rounding, Context ctxnull,
                                         boolean sign, boolean integerY) {
        D48 log10X48 = d48_logMagnitude(d48_fromD128(x, false), true);
        D48 u = d48_multiply(d48_fromD128(y, d128_signFlag(y)), log10X48);
        if (integerY) {
            Decimal128 t = exp10Trivial(sign, u, rounding, ctxnull);
            if (t != null) {
                return d48_forceInexact(t, ctxnull);
            }
            Scaled s = exp10Scaled_d48(u);
            return finalizeScaled(sign, s.z, s.n, rounding, ctxnull);
        }
        // An integer u in range: x^y = 10^u exactly, at the preferred exponent
        // (pow(100, 0.5) = 10, not 1E+1). Non-integers read as Long.MIN_VALUE.
        long l = d48_toLongOrMin(u);
        if ((l >= -6176) && (l <= 6144)) {
            return d48_exactWithPreferred(sign, new U128(1L, 0L), (int) l, preferred, rounding, ctxnull);
        }
        Decimal128 t = exp10Trivial(sign, u, rounding, ctxnull);
        if (t != null) {
            return t;
        }
        Scaled s = exp10Scaled_d48(u);
        U320 uMag = mulPow10_320(1000L, 0L, 0L, 0L, 0L, Math.max(0, d48_sciExp(u) + 1));
        U320 e = add_320_320x320(E_EXP_D48.dw0, E_EXP_D48.dw1, E_EXP_D48.dw2, E_EXP_D48.dw3, E_EXP_D48.dw4,
            uMag.dw0, uMag.dw1, uMag.dw2, uMag.dw3, uMag.dw4);
        if (ambiguousScaled(s, e)) {
            Decimal128 r = powExact(x, y, preferred, rounding, ctxnull);
            if (r != null) {
                return r;
            }
            if (!d48_isZero(u) && (d48_sciExp(u) < TINY_SCI_EXP - 1)) {
                return d48_forceInexact(d48_onePlusTiny(!d48_signFlag(u), rounding, ctxnull), ctxnull);
            }
        }
        return finalizeScaled(sign, s.z, s.n, rounding, ctxnull);
    }

    /// x^y when it is exactly a decimal128 value (D48ZigPrototypeWorkOrder.md Section 6.7),
    /// for x > 0 and y not an integer; nil otherwise. Write y = m/n in lowest terms
    /// (n = 2^a2*5^a5 >= 2) and x = 2^A*5^B*w with w coprime to 10. x^y is a finite
    /// decimal iff n | A, n | B and w = r^n; then x^y = 2^(A*m/n)*5^(B*m/n)*r^m. For
    /// w > 1, r >= 3 and r^m < 10^34 bound n and m by 71, and m must be positive (a
    /// negative power of r doesn't terminate). Integer operations only; the result
    /// takes the exponent closest to `preferred` (pow's preferred exponent).
    private static Decimal128 powExact(Decimal128 x, Decimal128 y, int preferred, int rounding, Context ctxnull) {
        long[] rem = new long[1];
        // y = ±cy·10^−k with cy free of trailing zeros, then reduced to m/n.
        U128 cy = d128_u128(y);
        int qy = d128_qExp(y);
        while (true) {
            U128 q = divSmall(cy, 10L, rem);
            if (rem[0] != 0L) {
                break;
            }
            cy = q;
            qy += 1;
        }
        if (qy >= 0) {
            return null;   // an integer y never reaches this path
        }
        int k = -qy;
        int t2 = 0;
        while ((t2 < k) && ((cy.dw0 & 1L) == 0L)) {
            cy = shr_128_128(cy.dw0, cy.dw1, 1);
            t2 += 1;
        }
        int t5 = 0;
        while (t5 < k) {
            U128 q = divSmall(cy, 5L, rem);
            if (rem[0] != 0L) {
                break;
            }
            cy = q;
            t5 += 1;
        }
        U128 m = cy;
        int a2 = k - t2;
        int a5 = k - t5;
        // |A|, |B| < 2^14: a larger n divides them only when x = 1 (decided elsewhere).
        if ((a2 > 20) || (a5 > 10)) {
            return null;
        }
        long n = 1L << a2;
        int i = 0;
        while (i < a5) {
            n *= 5L;
            i += 1;
        }

        // x = 2^A·5^B·w.
        U128 cx = d128_u128(x);
        int p2 = ctz128(cx);
        cx = shr_128_128(cx.dw0, cx.dw1, p2);
        int p5 = 0;
        while (true) {
            U128 q = divSmall(cx, 5L, rem);
            if (rem[0] != 0L) {
                break;
            }
            cx = q;
            p5 += 1;
        }
        long bigA = (long) p2 + d128_qExp(x);
        long bigB = (long) p5 + d128_qExp(x);
        if (((bigA % n) != 0L) || ((bigB % n) != 0L)) {
            return null;
        }

        // r^m, with w = r^n checked one root at a time (each step must be exact).
        U128 rm = new U128(1L, 0L);
        if ((cx.dw0 != 1L) || (cx.dw1 != 0L)) {
            boolean mSmall = (m.dw1 == 0L) && (Long.compareUnsigned(m.dw0, 71L) <= 0);
            if ((n > 71L) || d128_signFlag(y) || !mSmall) {
                return null;
            }
            U128 r = cx;
            i = 0;
            while (i < a5) {
                r = iroot5(r);
                if (r == null) {
                    return null;
                }
                i += 1;
            }
            i = 0;
            while (i < a2) {
                U128 sq = isqrt_u128(r);
                U128 sq2 = mul_128_128x128(sq.dw0, sq.dw1, sq.dw0, sq.dw1);   // sq < 2^64
                if ((sq2.dw0 != r.dw0) || (sq2.dw1 != r.dw1)) {
                    return null;
                }
                r = sq;
                i += 1;
            }
            long j = 0L;
            while (j < m.dw0) {
                rm = mulBelow10e34(rm, r);
                if (rm == null) {
                    return null;
                }
                j += 1;
            }
        }

        // x^y = 2^ap·5^bp·r^m = coeff·10^min(ap, bp). Swift computes ap = (A/n)·m
        // in Int128; here (as C) m can exceed 2^40 only when x = 2^A·5^B
        // (r^m = 1). Then a nonzero ap or bp is at least 2^40 in size, so 2^dd /
        // 5^−dd is over 34 digits or e is out of range: Swift's checks reject it,
        // as does this.
        long aq = bigA / n;
        long bq = bigB / n;
        long ap;
        long bp;
        boolean mBig = (m.dw1 != 0L) || (Long.compareUnsigned(m.dw0, 1L << 40) > 0);
        if (mBig) {
            if ((aq != 0L) || (bq != 0L)) {
                return null;
            }
            ap = 0L;
            bp = 0L;
        } else {
            long mS = (d128_signFlag(y)) ? -m.dw0 : m.dw0;
            ap = aq * mS;   // |aq| < 2^14, |mS| <= 2^40
            bp = bq * mS;
        }
        long dd = ap - bp;
        if ((dd > 112L) || (dd < -48L)) {
            return null;   // 2^dd or 5^−dd alone is over 34 digits
        }
        long e = Math.min(ap, bp);
        if ((e < -6176L - 40L) || (e > 6144L + 40L)) {
            return null;   // fully out of range: the D48 path decides
        }
        U128 f = new U128(1L, 0L);
        if (dd >= 0L) {
            f = shl_128_128(1L, 0L, (int) dd);
        } else {
            i = 0;
            while (i < (int) -dd) {
                f = mul_128_128x128(f.dw0, f.dw1, 5L, 0L);
                i += 1;
            }
        }
        U128 coeff = mulBelow10e34(rm, f);
        if (coeff == null) {
            return null;
        }
        return d48_exactWithPreferred(false, coeff, (int) e, preferred, rounding, ctxnull);
    }

    // ----- pow exactness (integer arithmetic on U128; C D128Pow.c's spelling) -----

    // c / d for a small d; the remainder in rem[0].
    private static U128 divSmall(U128 c, long d, long[] rem) {
        Quot128Rem64 qr = divRem_q128r64_128x64(c.dw0, c.dw1, d);
        rem[0] = qr.remDw0;
        return new U128(qr.quotDw0, qr.quotDw1);
    }

    // Trailing zero bits of a nonzero c.
    static int ctz128(U128 c) {
        return (c.dw0 != 0L) ? Long.numberOfTrailingZeros(c.dw0) : 64 + Long.numberOfTrailingZeros(c.dw1);
    }

    // a·b when the product is below 10^34; null on a wider product.
    private static U128 mulBelow10e34(U128 a, U128 b) {
        U256 p = mul_256_128x128(a.dw0, a.dw1, b.dw0, b.dw1);
        if ((p.dw2 | p.dw3) != 0L) {
            return null;
        }
        if (isGe_pow10_34_bool_128(p.dw0, p.dw1)) {
            return null;
        }
        return new U128(p.dw0, p.dw1);
    }

    /// The exact integer fifth root of v, or nil: binary search over r < 7*10^6
    /// (r^5 < 10^34), so no floating point and at most 23 steps.
    private static U128 iroot5(U128 v) {
        if (isGe_pow10_34_bool_128(v.dw0, v.dw1)) {
            return null;
        }
        long lo = 0L;
        long hi = 7_000_000L;
        while (lo < hi) {
            long mid = (lo + hi + 1L) >> 1;
            U128 p = pow5(mid);
            if (cmp_int_128x128(p.dw0, p.dw1, v.dw0, v.dw1) <= 0) {
                lo = mid;
            } else {
                hi = mid - 1L;
            }
        }
        U128 p5 = pow5(lo);
        if ((p5.dw0 != v.dw0) || (p5.dw1 != v.dw1)) {
            return null;
        }
        return new U128(lo, 0L);
    }

    // r^5 for r < 7·10^6 (< 2^115).
    private static U128 pow5(long r) {
        U128 sq = mul_128_64x64(r, r);                               // < 2^46
        U128 p = mul_128_128x128(sq.dw0, sq.dw1, sq.dw0, sq.dw1);     // < 2^92
        return mul_128_128x128(p.dw0, p.dw1, r, 0L);                  // < 2^115
    }

    /// floor(sqrt(v)) for a U128, Newton from above.
    private static U128 isqrt_u128(U128 v) {
        U192 s = isqrt_320(v.dw0, v.dw1, 0L, 0L, 0L);
        return new U128(s.dw0, s.dw1);
    }

    // MARK: integrality predicates

    // True iff x is an exact integer (a finite value with no fractional part).
    static boolean d128_isExactIntegral(Decimal128 x) {
        if (!d128_isFIN(x)) {
            return false;
        }
        if (d128_isZER(x)) {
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
