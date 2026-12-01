// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.math;

import com.decimal128.java.internal.core.Context;
import com.decimal128.java.internal.core.D48;
import com.decimal128.java.internal.primitive.Quot128Rem64;
import com.decimal128.java.internal.primitive.U128;
import com.decimal128.java.internal.primitive.U256;
import com.decimal128.java.Decimal128;

import static com.decimal128.java.internal.math.D128Pow.ctz128;
import static com.decimal128.java.internal.core.Context.ctxNanOperand1_ctxnull;
import static com.decimal128.java.internal.core.Context.ctxSignalDivByZero_ctxnull;
import static com.decimal128.java.Decimal128.d128_fromInt64;
import static com.decimal128.java.Decimal128.d128_infinity;
import static com.decimal128.java.Decimal128.d128_isFIN;
import static com.decimal128.java.Decimal128.d128_isINF;
import static com.decimal128.java.Decimal128.d128_isNAN;
import static com.decimal128.java.Decimal128.d128_isQNAN;
import static com.decimal128.java.Decimal128.d128_isZER;
import static com.decimal128.java.Decimal128.d128_qExp;
import static com.decimal128.java.Decimal128.d128_sciExp;
import static com.decimal128.java.Decimal128.d128_signFlag;
import static com.decimal128.java.Decimal128.d128_zero;
import static com.decimal128.java.internal.core.D128ArithCompare.cmpMagFnzFnz;
import static com.decimal128.java.internal.core.D128ArithDiv.d128_divide_rnd_ctxnull;
import static com.decimal128.java.internal.core.D128ArithMul.d128_square_rnd_ctxnull;
import static com.decimal128.java.internal.core.Finalize.finalizeOverflow_ctxnull;
import static com.decimal128.java.internal.core.Finalize.finalizeUnderflowFullySwamped;
import static com.decimal128.java.internal.core.Finalize.finalize_128_ctxnull;
import static com.decimal128.java.internal.core.Round.ROUND_TIES_TO_EVEN;
import static com.decimal128.java.internal.primitive.PrimitiveTables.pow10_128_dw0;
import static com.decimal128.java.internal.primitive.PrimitiveTables.pow10_128_dw1;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_EXACT;
import static com.decimal128.java.internal.primitive.U128Arith.fromLoHi_128_64x64;
import static com.decimal128.java.internal.core.D48.d48_fromInt32;
import static com.decimal128.java.internal.core.D48.d48_multiply;
import static com.decimal128.java.internal.core.D48.d48_qExp;
import static com.decimal128.java.internal.core.D48.d48_signFlag;
import static com.decimal128.java.internal.core.D48.d48_square;
import static com.decimal128.java.internal.core.D48Decide.d48_exactWithPreferred;
import static com.decimal128.java.internal.core.D48Decide.d48_forceInexact;
import static com.decimal128.java.internal.core.D48Decide.finalizeD48_ctxnull;
import static com.decimal128.java.internal.core.D48Div.d48_divide;
import static com.decimal128.java.internal.math.D128LogD48.d48_fromD128;
import static com.decimal128.java.internal.primitive.PrimitiveTables.isGe_pow10_34_bool_128;
import static com.decimal128.java.internal.primitive.U128Arith.mul_128_128x128;
import static com.decimal128.java.internal.primitive.U128Arith.shl_128_128;
import static com.decimal128.java.internal.primitive.U128Arith.shr_128_128;
import static com.decimal128.java.internal.primitive.U128DivRem.divRem_q128r64_128x64;
import static com.decimal128.java.internal.primitive.U256Mul.mul_256_128x128;
import static com.decimal128.java.Decimal128.d128_u128;
import static com.decimal128.java.internal.primitive.Verify.verify;
import static com.decimal128.java.Decimal128.D128_POS_INFINITY;
import static com.decimal128.java.Decimal128.decimalFNZ_128;
import static com.decimal128.java.internal.core.Context.ctxSignalInvalidOperation_ctxnull;
import static com.decimal128.java.internal.core.D48.d48_fromSignQExp_64x64x64;
import static com.decimal128.java.internal.core.D48.d48_isZero;
import static com.decimal128.java.internal.core.D48.d48_sciExp;
import static com.decimal128.java.internal.core.D48.d48_u320;
import static com.decimal128.java.internal.core.D48AddSub.d48_add;
import static com.decimal128.java.internal.core.D48AddSub.d48_subtract;
import static com.decimal128.java.internal.core.D48Compare.d48_cmpMag;
import static com.decimal128.java.internal.core.D48Decide.TINY_SCI_EXP;
import static com.decimal128.java.internal.core.D48Decide.d48_ambiguous48;
import static com.decimal128.java.internal.core.D48Decide.d48_nudge_320;
import static com.decimal128.java.internal.core.D48Fma.d48_fma;
import static com.decimal128.java.internal.core.D48RoundToIntegral.d48_roundToIntegralTiesToAway;
import static com.decimal128.java.internal.core.D48RoundToIntegral.d48_toLongOrMin;
import static com.decimal128.java.internal.core.InvalidCause.LOG_OF_NEG_NUMBER;
import static com.decimal128.java.internal.math.D128ExpD48.E_EXP_D48;
import static com.decimal128.java.internal.math.D128ExpD48.exp10Scaled_d48;
import static com.decimal128.java.internal.math.D128ExpD48.expScaled_d48;
import static com.decimal128.java.internal.math.D128Log.isExactPowerOf10;
import static com.decimal128.java.internal.math.D128LogD48.d48_logMagnitude;
import static com.decimal128.java.internal.math.D128Pow.d128_isExactIntegral;
import static com.decimal128.java.internal.math.D48ExpConstants.D48_EXPM1_WEIGHTS;
import static com.decimal128.java.internal.math.D48LogConstants.D48_LN10;
import static com.decimal128.java.internal.math.D48LogConstants.D48_LN_TABLE;
import static com.decimal128.java.internal.math.D48LogConstants.D48_LOG1P_WEIGHTS;
import static com.decimal128.java.internal.math.D48LogConstants.D48_ONE;
import static com.decimal128.java.internal.primitive.DivPow10RecipMul320.divPow10_q320res_320_recipmul_1;
import static com.decimal128.java.internal.primitive.PrimitiveTables.pow10U128;
import static com.decimal128.java.internal.primitive.U128Arith.sub_128_128x128;
import static com.decimal128.java.internal.primitive.U320.add_320_320x320;
import static com.decimal128.java.internal.primitive.U320.sub_320_320x320;
import static com.decimal128.java.internal.primitive.U320Mul.mulPow10_320;
import com.decimal128.java.internal.math.D128ExpD48.Scaled;
import com.decimal128.java.internal.primitive.Quot320Residue;
import com.decimal128.java.internal.primitive.U320;
import static com.decimal128.java.internal.core.Round.ROUND_05_UP;
import static com.decimal128.java.internal.core.Round.ROUND_TOWARD_ZERO;
import static com.decimal128.java.internal.core.Round05Up.round05Up_finish_ctxnull;

// IEEE 754-2019 Section 9.2 pown(x, n): x raised to a signed integer power.
// Left-to-right binary exponentiation in the 48-digit D48 domain with a single final
// round (n >= 3 and n <= -2; n <= -2 first tries the exact 2^a / 5^b rule), exact fast
// paths for n in {0, +-1, 2} and |x| in {1, 10}, plus the special classes (zero /
// infinity / NaN). For |n| > 2^31 the result comes from pown_largeN's log route, whose
// error does not grow with n (PownLargeNWorkOrder.md). Correctly rounded except in the
// documented 1-ulp gap for bases very close to 1 in directed modes
// (CrossPlatformArchitecture.md Section 12, "Transcendental Accuracy").
public final class D128Pown {

    private static final Decimal128 D128_TEN = d128_fromInt64(10);

    private static final Decimal128 D128_ONE = d128_fromInt64(1);

    private D128Pown() {
    }

    public static Decimal128 d128_pown_tte(Decimal128 x, int n) {
        return d128_pown_rnd_ctxnull(x, n, ROUND_TIES_TO_EVEN, null);
    }

    public static Decimal128 d128_pown_rnd(Decimal128 x, int n, int rnd) {
        return d128_pown_rnd_ctxnull(x, n, rnd, null);
    }

    public static Decimal128 d128_pown_ctx(Decimal128 x, int n, Context ctx) {
        return d128_pown_rnd_ctxnull(x, n, ctx.round, ctx);
    }

    // IEEE 754-2019 Section 9.2 pown(x, n): x raised to a signed integer power.
    // Correctly rounded, except within the documented 1-ulp gap
    // (CrossPlatformArchitecture.md, "Transcendental accuracy").
    public static Decimal128 d128_pown_rnd_ctxnull(Decimal128 x, int n, int rounding, Context ctxnull) {
        if (rounding == ROUND_05_UP) {
            // Cold route: toward zero, then fix the last digit (Round05Up.java).
            Context tz = new Context(ROUND_TOWARD_ZERO);
            Decimal128 t = d128_pown_rnd_ctxnull(x, n, ROUND_TOWARD_ZERO, tz);
            return round05Up_finish_ctxnull(t, tz.flags, ctxnull);
        }
        if (d128_isFIN(x)) {
            if (d128_isZER(x)) {
                return pownZER(x, n, ctxnull);
            }
            return pownFNZ(x, n, rounding, ctxnull);
        }
        if (d128_isNAN(x)) {
            // pown(x, 0) is 1 unless x is a signaling NaN (IEEE 754-2019 §9.2).
            if (n == 0 && d128_isQNAN(x)) {
                return d128_fromInt64(1);
            }
            return ctxNanOperand1_ctxnull(ctxnull, x);
        }
        verify("", () -> d128_isINF(x));
        return pownINF(x, n);
    }

    // MARK: special classes

    private static Decimal128 pownINF(Decimal128 x, int n) {
        boolean resultSign = d128_signFlag(x) && (n & 1) != 0;
        if (n > 0) {
            return d128_infinity(resultSign);
        }
        if (n < 0) {
            return d128_zero(resultSign, 0);
        }
        return d128_fromInt64(1);
    }

    private static Decimal128 pownZER(Decimal128 x, int n, Context ctxnull) {
        boolean resultSign = d128_signFlag(x) && (n & 1) != 0;
        if (n > 0) {
            // +-0, exponent scaled by n; clamp the multiplier so the product
            // stays well inside int (d128_zero clamps the exponent into range).
            int pClamp = Math.min(n, 9999);
            return d128_zero(resultSign, d128_qExp(x) * pClamp);
        }
        if (n < 0) {
            return ctxSignalDivByZero_ctxnull(ctxnull, resultSign);
        }
        return d128_fromInt64(1);
    }

    // MARK: finite non-zero magnitude
    //
    // n stays int (D48JavaWorkOrder.md J-9); |n| is a long (-(long) n), never -n on
    // an int, and every product with n or |n| is long.

    private static Decimal128 pownFNZ(Decimal128 x, int n, int rounding, Context ctxnull) {
        if (n == 0) {
            return d128_fromInt64(1);
        }
        if (n == 1) {
            return x;
        }
        if (n == 2) {
            return d128_square_rnd_ctxnull(x, rounding, ctxnull);
        }

        boolean negative = d128_signFlag(x) && (n & 1) != 0;

        // |x| == 1: result is ±1 carrying the preferred exponent n·Q(x), clamped to [-33, 0].
        if (cmpMagFnzFnz(x, D128_ONE) == 0) {
            int resultQExp = (int) Math.max(Math.min((long) n * (long) d128_qExp(x), 0L), -33L);
            return d128_oneWithQExp(negative, resultQExp);
        }

        // |x| == 10: an exact power of ten, carrying the preferred cohort exponent.
        if (cmpMagFnzFnz(x, D128_TEN) == 0) {
            if (n > 6144) {
                return finalizeOverflow_ctxnull(negative, rounding, ctxnull);
            }
            if (n < -6176) {
                return finalizeUnderflowFullySwamped(negative, rounding, ctxnull);
            }
            long preferredQExpLong = (long) n * (long) d128_qExp(x);
            long minPreferredQExp = Math.min(Math.max((long) n - 33L, -32L), 0L);
            int preferredQExp = (int) Math.max(preferredQExpLong, minPreferredQExp);
            return tenPowN(negative, n, preferredQExp, rounding, ctxnull);
        }

        // n <= −2: |x|^|n| and the reciprocal in D48, rounded once
        // (pownFNZ_negative_d48). n = −1 is a single correctly rounded divide, so
        // it keeps the Decimal128 path below.
        if (n < -1) {
            return pownFNZ_negative_d48(x, n, rounding, ctxnull);
        }
        // n = −1: raise to |n| then reciprocate. Choosing raise-first vs
        // reciprocate-first by the estimated result exponent avoids a spurious
        // subnormal underflow on the intermediate.
        if (n < 0) {
            int absPow = -n;   // n == -1 here
            long estimatedResultExp = (long) d128_sciExp(x) * (long) absPow;
            if (estimatedResultExp < 6100L) {
                Decimal128 raised = pownFNZ(x, absPow, rounding, ctxnull);
                return d128_divide_rnd_ctxnull(D128_ONE, raised, rounding, ctxnull);
            }
            Decimal128 reciprocal = d128_divide_rnd_ctxnull(D128_ONE, x, rounding, ctxnull);
            return pownFNZ(reciprocal, absPow, rounding, ctxnull);
        }

        return pownFNZ_powGE3(x, n, rounding, ctxnull);
    }

    // Quantum-exponent guard band on the running D48 ladder value. D48 is a bare
    // finite carrier -- it has no infinity -- so the ladder guards qExp instead of
    // relying on saturation. A D48 coefficient is at most 48 digits, so a value
    // with qExp > OVER has magnitude ≥ 10^6200 and one with qExp < UNDER has
    // magnitude < 10^-6203 -- both unrepresentable in every decimal128 cohort --
    // hence clamping here never drops a representable result. The ladder magnitude
    // is monotonic, so the first band crossing is terminal → the correctly-signed
    // overflow / underflow.
    private static final int POWN_QEXP_OVER = 6200;
    private static final int POWN_QEXP_UNDER = -6250;

    private static Decimal128 pownFNZ_powGE3(Decimal128 x, int n, int rounding, Context ctxnull) {
        verify("", () -> n >= 3);
        return pown_d48Positive(d48_fromD128(x, d128_signFlag(x)), n, pownPositiveExact(x, n), rounding, ctxnull);
    }

    // MARK: D48-base bodies (shared with compound, CompoundD48OnePlusXWorkOrder.md CX-2)

    /// Left-to-right binary exponentiation m^n (n >= 1) in the 48-digit D48 domain.
    /// Stops at the first guard-band crossing and returns that value: the caller
    /// tests d48_qExp against POWN_QEXP_OVER / POWN_QEXP_UNDER.
    static D48 pown_d48Ladder(D48 m, long n) {
        if (n == 1L) {
            return m;   // the top-bit shift needs n >= 2
        }
        D48 z = m;
        long bit = 1L << (62 - Long.numberOfLeadingZeros(n));
        while (bit != 0L) {
            z = d48_square(z);
            if ((n & bit) != 0L) {
                z = d48_multiply(z, m);
            }
            if ((d48_qExp(z) > POWN_QEXP_OVER) || (d48_qExp(z) < POWN_QEXP_UNDER)) {
                return z;
            }
            bit = bit >> 1;
        }
        return z;
    }

    /// m^n for n >= 2 over D48, rounded once into decimal128. `exact` says the true
    /// power is exact in decimal128 (pownPositiveExact): no exact rule gates the
    /// ladder (an exact power never leaves 48 digits, so the ladder never rounded
    /// it), so z is rounded as is -- the documented 1-ulp gap near 1. Its tail can
    /// still fall below 48 digits and land z on a decimal128 point: Inexact comes
    /// from the operands, not z.
    static Decimal128 pown_d48Positive(D48 m, long n, boolean exact, int rounding, Context ctxnull) {
        verify("", () -> n >= 2L);
        boolean resultSign = d48_signFlag(m) && (n & 1L) != 0L;
        D48 z = pown_d48Ladder(m, n);
        if (d48_qExp(z) > POWN_QEXP_OVER) {
            return finalizeOverflow_ctxnull(resultSign, rounding, ctxnull);
        }
        if (d48_qExp(z) < POWN_QEXP_UNDER) {
            return finalizeUnderflowFullySwamped(resultSign, rounding, ctxnull);
        }
        Decimal128 r = finalizeD48_ctxnull(z, rounding, ctxnull);
        return (exact) ? r : d48_forceInexact(r, ctxnull);
    }

    /// 1/m^absPow (absPow >= 1) over D48: ladder on absPow, one D48 divide 1/z, one
    /// final rounding. The caller has already run the exact rule, so the result is
    /// inexact. The guard bands are inverted: a huge z means 1/z fully underflows,
    /// a tiny z means 1/z overflows.
    static Decimal128 pown_d48Negative(D48 m, long absPow, int rounding, Context ctxnull) {
        verify("", () -> absPow >= 1L);
        boolean resultSign = d48_signFlag(m) && (absPow & 1L) != 0L;
        D48 z = pown_d48Ladder(m, absPow);
        if (d48_qExp(z) > POWN_QEXP_OVER) {
            return finalizeUnderflowFullySwamped(resultSign, rounding, ctxnull);
        }
        if (d48_qExp(z) < POWN_QEXP_UNDER) {
            return finalizeOverflow_ctxnull(resultSign, rounding, ctxnull);
        }
        Decimal128 r = finalizeD48_ctxnull(d48_divide(d48_fromInt32(1), z), rounding, ctxnull);
        return d48_forceInexact(r, ctxnull);
    }

    /**
     * log1p(eps) for |eps| < 10^-5: eps*sum (-1)^(k+1)*eps^(k-1)/k, Horner in D48. Ten terms
     * reach 48 digits relative to eps however small eps is; the general
     * d48_logMagnitude is only absolutely accurate near 1.
     */
    static D48 d48_log1pSeries(D48 eps) {
        D48 acc = D48_LOG1P_WEIGHTS[D48_LOG1P_WEIGHTS.length - 1];
        int k = D48_LOG1P_WEIGHTS.length - 2;
        while (k >= 0) {
            acc = d48_fma(acc, eps, D48_LOG1P_WEIGHTS[k]);
            k -= 1;
        }
        return d48_multiply(acc, eps);
    }

    /// True if x^n (n >= 2) has at most 34 significant digits, i.e. is exact in
    /// decimal128 before range limits: c'^n < 10^34 with c' the coefficient of x
    /// stripped of trailing zeros (c' not a multiple of 10, so neither is c'^n).
    private static boolean pownPositiveExact(Decimal128 x, int n) {
        return pown_positiveExactCoeff(d128_u128(x), n);
    }

    /// pownPositiveExact on a coefficient: c^n has at most 34 significant digits.
    static boolean pown_positiveExactCoeff(U128 cIn, long n) {
        U128 c = cIn;
        while (true) {
            Quot128Rem64 qr = divRem_q128r64_128x64(c.dw0, c.dw1, 10L);
            if (qr.remDw0 != 0L) {
                break;
            }
            c = new U128(qr.quotDw0, qr.quotDw1);
        }
        if ((c.dw0 == 1L) && (c.dw1 == 0L)) {
            return true;
        }
        U128 p = new U128(1L, 0L);
        long i = 0L;
        while (i < n) {   // c >= 2: at most 113 rounds before p >= 10^34
            U256 t = mul_256_128x128(p.dw0, p.dw1, c.dw0, c.dw1);
            if (((t.dw2 | t.dw3) != 0L) || isGe_pow10_34_bool_128(t.dw0, t.dw1)) {
                return false;
            }
            p = new U128(t.dw0, t.dw1);
            i += 1;
        }
        return true;
    }

    // Clamps an exponent to +/-10^9; finalize turns it into the overflow or
    // underflow it stands for.
    private static int saturate(long v) {
        return (int) Math.max(-1_000_000_000L, Math.min(1_000_000_000L, v));
    }

    /// Exact 1/x^m (m >= 1) when it exists in decimal128, else nil. Strip x's
    /// trailing zeros: x = c'*10^e. 1/x^m is a terminating decimal iff c' = 2^a or
    /// 5^b (or 1), and fits 34 digits iff a*m <= 48 (5^48 < 10^34) or b*m <= 112
    /// (2^112 < 10^34). The result takes the exponent closest to the preferred n*Q(x).
    private static Decimal128 pownNegativeExact(Decimal128 x, long m, int rounding, Context ctxnull) {
        return pown_negativeExactCoeff(d128_signFlag(x), d128_u128(x), d128_qExp(x), d128_qExp(x), m, rounding, ctxnull);
    }

    /// pownNegativeExact on a value c*10^qExp with sign `xSign` (m >= 1); an exact
    /// result takes the exponent nearest -m*`preferredBaseQExp` (the base's quantum
    /// exponent before any trailing zeros were stripped).
    static Decimal128 pown_negativeExactCoeff(boolean xSign, U128 c, int qExp, int preferredBaseQExp, long m,
            int rounding, Context ctxnull) {
        int p2 = ctz128(c);
        U128 odd = shr_128_128(c.dw0, c.dw1, p2);
        int q5 = 0;
        while (true) {
            Quot128Rem64 qr = divRem_q128r64_128x64(odd.dw0, odd.dw1, 5L);
            if (qr.remDw0 != 0L) {
                break;
            }
            odd = new U128(qr.quotDw0, qr.quotDw1);
            q5 += 1;
        }
        if ((odd.dw0 != 1L) || (odd.dw1 != 0L)) {
            return null;                         // c' has a prime factor other than 2 and 5
        }
        int t = Math.min(p2, q5);
        long a = p2 - t;                         // power of two left after stripping tens
        long b = q5 - t;                         // power of five left (a and b are not both > 0)
        long e = (long) qExp + t;
        U128 coeff = new U128(1L, 0L);
        long k = 0L;                             // 1/x^m = coeff · 10^(−k − e·m)
        if (a > 0L) {
            if (a * m > 48L) {
                return null;
            }
            long i = 0L;
            while (i < a * m) {
                coeff = mul_128_128x128(coeff.dw0, coeff.dw1, 5L, 0L);
                i += 1;
            }
            k = a * m;
        } else if (b > 0L) {
            if (b * m > 112L) {
                return null;
            }
            coeff = shl_128_128(1L, 0L, (int) (b * m));
            k = b * m;
        }
        boolean sign = xSign && ((m & 1L) != 0L);
        return d48_exactWithPreferred(sign, coeff, saturate(-k - e * m), saturate(-m * (long) preferredBaseQExp),
            rounding, ctxnull);
    }

    /// pown for n <= -2: the exact rule, else pown_d48Negative.
    private static Decimal128 pownFNZ_negative_d48(Decimal128 x, int n, int rounding, Context ctxnull) {
        verify("", () -> n <= -2);
        long absPow = -(long) n;   // Integer.MIN_VALUE safe (J-9)
        Decimal128 exact = pownNegativeExact(x, absPow, rounding, ctxnull);
        if (exact != null) {
            return exact;
        }
        return pown_d48Negative(d48_fromD128(x, d128_signFlag(x)), absPow, rounding, ctxnull);
    }

    // MARK: exact builders

    // +/-1 carrying quantum exponent `qExp` (in [-33, 0]); coefficient is 10^(-qExp).
    static Decimal128 d128_oneWithQExp(boolean sign, int qExp) {
        int p = -qExp;
        return new Decimal128(sign, qExp, fromLoHi_128_64x64(pow10_128_dw0(p), pow10_128_dw1(p)));
    }

    // +/-10^n with the preferred cohort exponent `preferredQExp`; `finalize` clamps
    // the exponent into range / overflows in the large-n branch.
    private static Decimal128 tenPowN(boolean sign, int n, int preferredQExp, int rounding, Context ctxnull) {
        int coeffExp = n - preferredQExp;
        if (coeffExp <= 0 || coeffExp > 33) {
            return finalize_128_ctxnull(sign, n, fromLoHi_128_64x64(1L, 0L), RESIDUE_EXACT, rounding, ctxnull);
        }
        return finalize_128_ctxnull(
            sign, preferredQExp,
            fromLoHi_128_64x64(pow10_128_dw0(coeffExp), pow10_128_dw1(coeffExp)),
            RESIDUE_EXACT, rounding, ctxnull);
    }
}
