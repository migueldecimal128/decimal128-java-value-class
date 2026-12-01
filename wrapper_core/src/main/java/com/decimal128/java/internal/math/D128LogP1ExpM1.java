package com.decimal128.java.internal.math;

import static com.decimal128.java.Decimal128.D128_POS_INFINITY;
import static com.decimal128.java.Decimal128.d128_fromInt64;
import static com.decimal128.java.Decimal128.d128_isFIN;
import static com.decimal128.java.Decimal128.d128_isINF;
import static com.decimal128.java.Decimal128.d128_isNAN;
import static com.decimal128.java.Decimal128.d128_isZER;
import static com.decimal128.java.Decimal128.d128_qExp;
import static com.decimal128.java.Decimal128.d128_sciExp;
import static com.decimal128.java.Decimal128.d128_signFlag;
import static com.decimal128.java.Decimal128.d128_u128;
import static com.decimal128.java.internal.core.Context.ctxNanOperand1_ctxnull;
import static com.decimal128.java.internal.core.Context.ctxSignalDivByZero_ctxnull;
import static com.decimal128.java.internal.core.Context.ctxSignalInvalidOperation_ctxnull;
import static com.decimal128.java.internal.core.D128ArithCompare.cmpMagFnzFnz;
import static com.decimal128.java.internal.core.D48.d48_fromInt32;
import static com.decimal128.java.internal.core.D48.d48_fromSignQExp_64x64x64;
import static com.decimal128.java.internal.core.D48.d48_isZero;
import static com.decimal128.java.internal.core.D48.d48_multiply;
import static com.decimal128.java.internal.core.D48.d48_qExp;
import static com.decimal128.java.internal.core.D48.d48_sciExp;
import static com.decimal128.java.internal.core.D48.d48_signFlag;
import static com.decimal128.java.internal.core.D48.d48_u320;
import static com.decimal128.java.internal.core.D48AddSub.d48_add;
import static com.decimal128.java.internal.core.D48AddSub.d48_subtract;
import static com.decimal128.java.internal.core.D48Compare.d48_cmpMag;
import static com.decimal128.java.internal.core.D48Decide.TINY_SCI_EXP;
import static com.decimal128.java.internal.core.D48Decide.d48_ambiguous48;
import static com.decimal128.java.internal.core.D48Decide.d48_forceInexact;
import static com.decimal128.java.internal.core.D48Decide.d48_nudge_320;
import static com.decimal128.java.internal.core.D48Decide.finalizeD48_ctxnull;
import static com.decimal128.java.internal.core.D48Div.d48_divide;
import static com.decimal128.java.internal.core.D48Fma.d48_fma;
import static com.decimal128.java.internal.core.D48RoundToIntegral.d48_roundToIntegralTiesToAway;
import static com.decimal128.java.internal.core.D48RoundToIntegral.d48_toLongOrMin;
import static com.decimal128.java.internal.core.Finalize.finalizeOverflow_ctxnull;
import static com.decimal128.java.internal.core.InvalidCause.LOG_OF_NEG_NUMBER;
import static com.decimal128.java.internal.core.Round.ROUND_TIES_TO_EVEN;
import static com.decimal128.java.internal.math.D128ExpD48.E_EXP_D48;
import static com.decimal128.java.internal.math.D128Pow.ctz128;
import static com.decimal128.java.internal.math.D128ExpD48.exp10Scaled_d48;
import static com.decimal128.java.internal.math.D128ExpD48.expScaled_d48;
import static com.decimal128.java.internal.math.D128Log.isExactPowerOf10;
import static com.decimal128.java.internal.math.D128LogD48.d48_fromD128;
import static com.decimal128.java.internal.math.D128LogD48.d48_logMagnitude;
import static com.decimal128.java.internal.math.D128Pow.d128_isExactIntegral;
import static com.decimal128.java.internal.math.D48ExpConstants.D48_EXPM1_WEIGHTS;
import static com.decimal128.java.internal.math.D48LogConstants.D48_LN10;
import static com.decimal128.java.internal.math.D48LogConstants.D48_LN_TABLE;
import static com.decimal128.java.internal.math.D48LogConstants.D48_LOG1P_WEIGHTS;
import static com.decimal128.java.internal.math.D48LogConstants.D48_ONE;
import static com.decimal128.java.internal.primitive.DivPow10RecipMul320.divPow10_q320res_320_recipmul_1;
import static com.decimal128.java.internal.primitive.PrimitiveTables.pow10_128_dw0;
import static com.decimal128.java.internal.primitive.PrimitiveTables.pow10_128_dw1;
import static com.decimal128.java.internal.primitive.U128Arith.mul_128_128x128;
import static com.decimal128.java.internal.primitive.U128Arith.sub_128_128x128;
import static com.decimal128.java.internal.primitive.U128DivRem.divRem_q128r64_128x64;
import static com.decimal128.java.internal.primitive.U320.add_320_320x320;
import static com.decimal128.java.internal.primitive.U320.sub_320_320x320;
import static com.decimal128.java.internal.primitive.U320Mul.mulPow10_320;
import static com.decimal128.java.internal.primitive.Verify.verify;

import com.decimal128.java.Decimal128;
import com.decimal128.java.internal.core.Context;
import com.decimal128.java.internal.core.D48;
import com.decimal128.java.internal.math.D128ExpD48.Scaled;
import com.decimal128.java.internal.primitive.Quot128Rem64;
import com.decimal128.java.internal.primitive.Quot320Residue;
import com.decimal128.java.internal.primitive.U128;
import com.decimal128.java.internal.primitive.U320;
import static com.decimal128.java.internal.math.D128Pown.d48_log1pSeries;
import static com.decimal128.java.internal.core.Round.ROUND_05_UP;
import static com.decimal128.java.internal.core.Round.ROUND_TOWARD_ZERO;
import static com.decimal128.java.internal.core.Round05Up.round05Up_finish_ctxnull;

/**
 * IEEE 754-2019 Section 9.2 lnp1, log2p1, log10p1, expm1, exp10m1
 * (LogP1ExpM1WorkOrder.md), each in D48 with one final rounding. Correctly rounded
 * except in the documented 1-ulp gap (CrossPlatformArchitecture.md Section 12,
 * "Transcendental Accuracy").
 *
 * Log family, L = ln(1 + x): |x| &lt; 10^-5 runs the log1p series on x (exact in D48,
 * accurate relative to x however small); otherwise t = 1 + x is formed in D48 -- exact
 * for 10^-5 &lt;= |x| &lt; 10^48 -- and d48_logMagnitude(t) sees t - 1 = x exactly. log10p1
 * / log2p1 divide L by ln 10 / ln 2.
 *
 * Exp family: |x| &lt; 10^-5 runs the expm1 series (on x * ln10 for exp10m1); otherwise
 * the exp / exp10 kernel gives S = e^x / 10^x and r = S - 1 in D48, with the ambiguity
 * bound scaled by the digits the subtraction cancels.
 *
 * A result near a rounding boundary goes, in order, to the exact rules, the tiny
 * rules, then R2 / RN / RP (LogP1ExpM1WorkOrder.md Section 3); one none of them
 * decides is rounded as is.
 */
public final class D128LogP1ExpM1 {

    private static final D48 D48_EXP10M1_MINUS_ONE = d48_fromInt32(50);

    private static final D48 D48_EXP10M1_OVERFLOW = d48_fromInt32(6200);

    private static final Decimal128 D128_LOGP1_ONE = d128_fromInt64(1);

    private D128LogP1ExpM1() {
    }

    // Ambiguity bounds, in units of the D48 result's 48th digit (§2; Phase 0 maxima:
    // series 6, log kernel 570, exp kernel 45 units of S). The +1 is the divide by
    // ln 10 / ln 2 (log family).
    private static final U320 E_SERIES_D48 = new U320(100L);
    private static final U320 E_LOG_D48 = new U320(10_000L);

    /** The series / kernel switch: |x| &lt; 10^-5, i.e. sciExp(x) &lt; -5. */
    private static final int SERIES_SCI_EXP = -5;
    /** R2 holds for sciExp(x) &lt; R2_SCI_EXP (Phase 0: valid through −18, fails at −17). */
    private static final int R2_SCI_EXP = -17;
    /** RN holds for sciExp(δ) + k &lt; RN_SCI_EXP (valid through −36, fails at −35). */
    private static final int RN_SCI_EXP = -35;

    private static final int LOGP1_BASE_E = 0;
    private static final int LOGP1_BASE_2 = 2;
    private static final int LOGP1_BASE_10 = 10;

    // MARK: - lnp1 / log2p1 / log10p1 ladders

    public static Decimal128 d128_lnp1_tte(Decimal128 x) {
        return d128_lnp1_rnd_ctxnull(x, ROUND_TIES_TO_EVEN, null);
    }

    public static Decimal128 d128_lnp1_rnd(Decimal128 x, int rnd) {
        return d128_lnp1_rnd_ctxnull(x, rnd, null);
    }

    public static Decimal128 d128_lnp1_ctx(Decimal128 x, Context ctx) {
        return d128_lnp1_rnd_ctxnull(x, ctx.round, ctx);
    }

    // IEEE 754-2019 Section 9.2 lnp1(x) = ln(1 + x), computed in D48 with one
    // final rounding: accurate for x near 0, where ln(1 + x) composed in
    // decimal128 loses digits. Correctly rounded, except within the documented
    // 1-ulp gap (CrossPlatformArchitecture.md, "Transcendental accuracy").
    public static Decimal128 d128_lnp1_rnd_ctxnull(Decimal128 x, int rounding, Context ctxnull) {
        if (rounding == ROUND_05_UP) {
            // Cold route: toward zero, then fix the last digit (Round05Up.java).
            Context tz = new Context(ROUND_TOWARD_ZERO);
            Decimal128 t = d128_lnp1_rnd_ctxnull(x, ROUND_TOWARD_ZERO, tz);
            return round05Up_finish_ctxnull(t, tz.flags, ctxnull);
        }
        return logP1Dispatch(x, LOGP1_BASE_E, rounding, ctxnull);
    }

    public static Decimal128 d128_log2p1_tte(Decimal128 x) {
        return d128_log2p1_rnd_ctxnull(x, ROUND_TIES_TO_EVEN, null);
    }

    public static Decimal128 d128_log2p1_rnd(Decimal128 x, int rnd) {
        return d128_log2p1_rnd_ctxnull(x, rnd, null);
    }

    public static Decimal128 d128_log2p1_ctx(Decimal128 x, Context ctx) {
        return d128_log2p1_rnd_ctxnull(x, ctx.round, ctx);
    }

    public static Decimal128 d128_log2p1_rnd_ctxnull(Decimal128 x, int rounding, Context ctxnull) {
        if (rounding == ROUND_05_UP) {
            // Cold route: toward zero, then fix the last digit (Round05Up.java).
            Context tz = new Context(ROUND_TOWARD_ZERO);
            Decimal128 t = d128_log2p1_rnd_ctxnull(x, ROUND_TOWARD_ZERO, tz);
            return round05Up_finish_ctxnull(t, tz.flags, ctxnull);
        }
        return logP1Dispatch(x, LOGP1_BASE_2, rounding, ctxnull);
    }

    public static Decimal128 d128_log10p1_tte(Decimal128 x) {
        return d128_log10p1_rnd_ctxnull(x, ROUND_TIES_TO_EVEN, null);
    }

    public static Decimal128 d128_log10p1_rnd(Decimal128 x, int rnd) {
        return d128_log10p1_rnd_ctxnull(x, rnd, null);
    }

    public static Decimal128 d128_log10p1_ctx(Decimal128 x, Context ctx) {
        return d128_log10p1_rnd_ctxnull(x, ctx.round, ctx);
    }

    public static Decimal128 d128_log10p1_rnd_ctxnull(Decimal128 x, int rounding, Context ctxnull) {
        if (rounding == ROUND_05_UP) {
            // Cold route: toward zero, then fix the last digit (Round05Up.java).
            Context tz = new Context(ROUND_TOWARD_ZERO);
            Decimal128 t = d128_log10p1_rnd_ctxnull(x, ROUND_TOWARD_ZERO, tz);
            return round05Up_finish_ctxnull(t, tz.flags, ctxnull);
        }
        return logP1Dispatch(x, LOGP1_BASE_10, rounding, ctxnull);
    }

    // MARK: - expm1 / exp10m1 ladders

    public static Decimal128 d128_expm1_tte(Decimal128 x) {
        return d128_expm1_rnd_ctxnull(x, ROUND_TIES_TO_EVEN, null);
    }

    public static Decimal128 d128_expm1_rnd(Decimal128 x, int rnd) {
        return d128_expm1_rnd_ctxnull(x, rnd, null);
    }

    public static Decimal128 d128_expm1_ctx(Decimal128 x, Context ctx) {
        return d128_expm1_rnd_ctxnull(x, ctx.round, ctx);
    }

    public static Decimal128 d128_expm1_rnd_ctxnull(Decimal128 x, int rounding, Context ctxnull) {
        if (rounding == ROUND_05_UP) {
            // Cold route: toward zero, then fix the last digit (Round05Up.java).
            Context tz = new Context(ROUND_TOWARD_ZERO);
            Decimal128 t = d128_expm1_rnd_ctxnull(x, ROUND_TOWARD_ZERO, tz);
            return round05Up_finish_ctxnull(t, tz.flags, ctxnull);
        }
        if (d128_isFIN(x)) {
            if (d128_isZER(x)) {
                return x;                                    // expm1(±0) = ±0
            }
            return expM1FNZ(x, rounding, ctxnull);
        }
        return expM1NonFinite(x, ctxnull);
    }

    public static Decimal128 d128_exp10m1_tte(Decimal128 x) {
        return d128_exp10m1_rnd_ctxnull(x, ROUND_TIES_TO_EVEN, null);
    }

    public static Decimal128 d128_exp10m1_rnd(Decimal128 x, int rnd) {
        return d128_exp10m1_rnd_ctxnull(x, rnd, null);
    }

    public static Decimal128 d128_exp10m1_ctx(Decimal128 x, Context ctx) {
        return d128_exp10m1_rnd_ctxnull(x, ctx.round, ctx);
    }

    public static Decimal128 d128_exp10m1_rnd_ctxnull(Decimal128 x, int rounding, Context ctxnull) {
        if (rounding == ROUND_05_UP) {
            // Cold route: toward zero, then fix the last digit (Round05Up.java).
            Context tz = new Context(ROUND_TOWARD_ZERO);
            Decimal128 t = d128_exp10m1_rnd_ctxnull(x, ROUND_TOWARD_ZERO, tz);
            return round05Up_finish_ctxnull(t, tz.flags, ctxnull);
        }
        if (d128_isFIN(x)) {
            if (d128_isZER(x)) {
                return x;                                    // exp10m1(±0) = ±0
            }
            return exp10M1FNZ(x, rounding, ctxnull);
        }
        return expM1NonFinite(x, ctxnull);
    }

    // MARK: - Special values (IEEE 754-2019 §9.2, LP-6)

    /**
     * Log family: -1 -> -inf with divideByZero; below -1 (and -inf) -> invalid; +inf -> +inf.
     */
    private static Decimal128 logP1Dispatch(Decimal128 x, int base, int rounding, Context ctxnull) {
        if (d128_isFIN(x)) {
            if (d128_isZER(x)) {
                return x;                                    // ±0, sign and exponent kept
            }
            if (d128_signFlag(x)) {
                int cmp = cmpMagFnzFnz(x, D128_LOGP1_ONE);
                if (cmp == 0) {
                    return ctxSignalDivByZero_ctxnull(ctxnull, true);
                }
                if (cmp > 0) {
                    return ctxSignalInvalidOperation_ctxnull(ctxnull, LOG_OF_NEG_NUMBER);
                }
            }
            return logP1FNZ(x, base, rounding, ctxnull);
        }
        if (d128_isNAN(x)) {
            return ctxNanOperand1_ctxnull(ctxnull, x);
        }
        verify("", () -> d128_isINF(x));
        if (d128_signFlag(x)) {
            return ctxSignalInvalidOperation_ctxnull(ctxnull, LOG_OF_NEG_NUMBER);
        }
        return D128_POS_INFINITY;
    }

    /**
     * Exp family: +inf -> +inf, -inf -> -1 exactly, NaN propagates.
     */
    private static Decimal128 expM1NonFinite(Decimal128 x, Context ctxnull) {
        if (d128_isNAN(x)) {
            return ctxNanOperand1_ctxnull(ctxnull, x);
        }
        verify("", () -> d128_isINF(x));
        return (d128_signFlag(x)) ? d128_fromInt64(-1) : D128_POS_INFINITY;
    }

    // MARK: - Log family

    /**
     * ln(1 + x) / ln(base) for a finite non-zero x > -1.
     */
    private static Decimal128 logP1FNZ(Decimal128 x, int base, int rounding, Context ctxnull) {
        D48 xd = d48_fromD128(x, d128_signFlag(x));
        boolean series = d128_sciExp(x) < SERIES_SCI_EXP;
        D48 t = (series) ? null : d48_add(D48_ONE, xd);      // 1 + x, kernel path only
        D48 l = (series) ? d48_log1pSeries(xd) : d48_logMagnitude(t, false);
        if (base == LOGP1_BASE_E) {
            // The kernel path has no rule after it, so (as ln) it skips the test.
            if (series && d48_ambiguous48(l, E_SERIES_D48)) {
                if (d128_sciExp(x) < TINY_SCI_EXP) {
                    return nudgeD128(x, false, rounding, ctxnull);   // x − x²/2: x nudged down
                }
                Decimal128 r2 = secondOrder(x, false, rounding, ctxnull);
                if (r2 != null) {
                    return r2;
                }
            }
            return d48_forceInexact(finalizeD48_ctxnull(l, rounding, ctxnull), ctxnull);
        }
        D48 r = d48_divide(l, (base == LOGP1_BASE_10) ? D48_LN10 : D48_LN_TABLE[2]);
        // The series path has no rule (x/ln2, x/ln10 are irrational): only the kernel
        // path runs the test.
        if (!series && d48_ambiguous48(r, add_320_320x320(E_LOG_D48.dw0, E_LOG_D48.dw1, E_LOG_D48.dw2, E_LOG_D48.dw3, E_LOG_D48.dw4, 1L, 0L, 0L, 0L, 0L))) {
            if (d128_sciExp(x) < 34) {
                // 1 + x is exact (t); every exact case is below 10^34.
                int k = logP1ExactPower(t, base);
                if (k != 0) {
                    return d128_fromInt64(k);
                }
            } else if ((base == LOGP1_BASE_10) && isExactPowerOf10(x)) {
                // RP: log10(10^k + 1) = k + 1/(10^k·ln10) − …: k nudged up.
                return d48_nudge_320(false, 0, new U320(d128_sciExp(x)), true, rounding, ctxnull);
            }
        }
        return d48_forceInexact(finalizeD48_ctxnull(r, rounding, ctxnull), ctxnull);
    }

    /**
     * k if the exact t = 1 + x is base^k (base 2 or 10, k != 0), else nil.
     */
    private static int logP1ExactPower(D48 t, int base) {
        U320 c = d48_u320(t);
        int q = d48_qExp(t);
        while (true) {
            Quot320Residue qr = divPow10_q320res_320_recipmul_1(c.dw0, c.dw1, c.dw2, c.dw3, c.dw4);
            if (qr.residue != 0) {
                break;
            }
            c = qr.quot();
            q += 1;
        }
        if ((c.dw2 | c.dw3 | c.dw4) != 0) {
            return 0;                     // c' >= 2^128: neither 1, 2^k (k <= 112) nor 5^k (k <= 34)
        }
        U128 u = new U128(c.dw0, c.dw1);
        if (base == LOGP1_BASE_10) {
            return ((u.dw0 == 1) && (u.dw1 == 0) && (q != 0)) ? q : 0;
        }
        if (q == 0) {
            // t = c': a power of two other than 1
            U128 uMinus1 = sub_128_128x128(u.dw0, u.dw1, 1L, 0L);
            return (!((u.dw0 == 1) && (u.dw1 == 0)) && (((u.dw0 & uMinus1.dw0) | (u.dw1 & uMinus1.dw1)) == 0)) ? ctz128(u) : 0;
        }
        if ((q > 0) || (q < -34)) {
            return 0;                     // c'·10^q has a factor 5; 2^k needs k >= −34
        }
        U128 p = new U128(1L, 0L);        // t = 2^q = 5^−q · 10^q; 5^34 < 2^80
        int i = 0;
        while (i < -q) {
            p = mul_128_128x128(p.dw0, p.dw1, 5L, 0L);
            i += 1;
        }
        return ((u.dw0 == p.dw0) && (u.dw1 == p.dw1)) ? q : 0;
    }

    // MARK: - Exp family

    /**
     * expm1(x) = x*sum x^(k-1)/k!, Horner in D48 (D48_EXPM1_WEIGHTS, 9 terms): 48 digits
     * relative to x for |x| < 10^-5.
     */
    static D48 d48_expm1Series(D48 x) {
        D48 acc = D48_EXPM1_WEIGHTS[D48_EXPM1_WEIGHTS.length - 1];
        int k = D48_EXPM1_WEIGHTS.length - 2;
        while (k >= 0) {
            acc = d48_fma(acc, x, D48_EXPM1_WEIGHTS[k]);
            k -= 1;
        }
        return d48_multiply(acc, x);
    }

    /**
     * e^x - 1 for a finite non-zero x.
     */
    private static Decimal128 expM1FNZ(Decimal128 x, int rounding, Context ctxnull) {
        boolean neg = d128_signFlag(x);
        int sci = d128_sciExp(x);
        if (!neg && (sci >= 6)) {
            return finalizeOverflow_ctxnull(false, rounding, ctxnull);
        }
        if (neg && (sci >= 2)) {
            return minusOnePlusTiny(rounding, ctxnull);              // x <= −100: e^x < 10^-43
        }
        if (sci < SERIES_SCI_EXP) {
            D48 r = d48_expm1Series(d48_fromD128(x, neg));
            if (d48_ambiguous48(r, E_SERIES_D48)) {
                if (sci < TINY_SCI_EXP) {
                    return nudgeD128(x, true, rounding, ctxnull);    // x + x²/2: x nudged up
                }
                Decimal128 v = secondOrder(x, true, rounding, ctxnull);
                if (v != null) {
                    return v;
                }
            }
            return d48_forceInexact(finalizeD48_ctxnull(r, rounding, ctxnull), ctxnull);
        }
        return expM1Kernel(expScaled_d48(x), null, rounding, ctxnull);
    }

    /**
     * 10^x - 1 for a finite non-zero x.
     */
    private static Decimal128 exp10M1FNZ(Decimal128 x, int rounding, Context ctxnull) {
        if (d128_isExactIntegral(x)) {
            return exp10M1Integer(x, rounding, ctxnull);
        }
        boolean neg = d128_signFlag(x);
        D48 xd = d48_fromD128(x, neg);
        if (!neg && (d48_cmpMag(xd, D48_EXP10M1_OVERFLOW) > 0)) {
            return finalizeOverflow_ctxnull(false, rounding, ctxnull);   // x > 6200
        }
        if (neg && (d48_cmpMag(xd, D48_EXP10M1_MINUS_ONE) > 0)) {
            return minusOnePlusTiny(rounding, ctxnull);                   // x < −50
        }
        if (d128_sciExp(x) < SERIES_SCI_EXP) {
            // u = x·ln10 is irrational: no rule applies, so no ambiguity test.
            D48 r = d48_expm1Series(d48_multiply(xd, D48_LN10));
            return d48_forceInexact(finalizeD48_ctxnull(r, rounding, ctxnull), ctxnull);
        }
        return expM1Kernel(exp10Scaled_d48(xd), xd, rounding, ctxnull);
    }

    /**
     * r = S - 1 for the kernel's S = z*10^n, rounded once. The bound scales with
     * the digits the subtraction cancels: E_EXP_D48*10^max(0, sciExp(S) - sciExp(r))
     * + 1 units of r's 48th digit. `xd` is exp10m1's argument (for RN), nil for expm1.
     */
    private static Decimal128 expM1Kernel(Scaled s, D48 xd, int rounding, Context ctxnull) {
        D48 bigS = d48_fromSignQExp_64x64x64(false, d48_qExp(s.z) + s.n, s.z.coeffDw0, s.z.coeffDw1, s.z.coeffDw2);
        D48 r = d48_subtract(bigS, D48_ONE);
        int shift = Math.max(0, d48_sciExp(bigS) - d48_sciExp(r));
        U320 scaled = mulPow10_320(E_EXP_D48.dw0, E_EXP_D48.dw1, E_EXP_D48.dw2, E_EXP_D48.dw3, E_EXP_D48.dw4, shift);
        U320 e = add_320_320x320(scaled.dw0, scaled.dw1, scaled.dw2, scaled.dw3, scaled.dw4, 1L, 0L, 0L, 0L, 0L);
        if (d48_ambiguous48(r, e)) {
            if (d48_sciExp(bigS) < TINY_SCI_EXP) {
                return minusOnePlusTiny(rounding, ctxnull);
            }
            if (xd != null) {
                Decimal128 v = nearNegativeInteger(xd, rounding, ctxnull);
                if (v != null) {
                    return v;
                }
            }
        }
        return d48_forceInexact(finalizeD48_ctxnull(r, rounding, ctxnull), ctxnull);
    }

    /**
     * exp10m1's integer exit (LP-4): 10^k - 1 exact for |k| <= 34 (99...9 at exponent
     * 0, -0.99...9 at exponent k); 10^k nudged down for k >= 35; -1 nudged up for
     * k <= -35. Never through D48: for |k| >= 48 the D48 10^k - 1 is rounded.
     */
    private static Decimal128 exp10M1Integer(Decimal128 x, int rounding, Context ctxnull) {
        boolean neg = d128_signFlag(x);
        long k = (d128_sciExp(x) >= 10) ? ((neg) ? -1_000_000_000L : 1_000_000_000L)
                                        : d48_toLongOrMin(d48_fromD128(x, neg));
        if (k > 6145) {
            return finalizeOverflow_ctxnull(false, rounding, ctxnull);
        }
        if (k > 34) {
            return d48_nudge_320(false, (int) k, new U320(1L), false, rounding, ctxnull);
        }
        if (k < -34) {
            return minusOnePlusTiny(rounding, ctxnull);
        }
        U128 p = new U128(pow10_128_dw0((int) Math.abs(k)), pow10_128_dw1((int) Math.abs(k)));
        U128 nines = sub_128_128x128(p.dw0, p.dw1, 1L, 0L);
        return (k > 0) ? new Decimal128(false, 0, nines) : new Decimal128(true, (int) k, nines);
    }

    /**
     * RN (Section 3): exp10m1 at x = k + delta, k = round(x) in [-34, -1], sciExp(delta) + k <
     * RN_SCI_EXP: 10^x - 1 = (10^k - 1) + 10^k*(10^delta - 1), whose second term is below
     * D48's resolution; the result is 10^k - 1 nudged by delta's sign. nil otherwise.
     */
    private static Decimal128 nearNegativeInteger(D48 xd, int rounding, Context ctxnull) {
        if (!d48_signFlag(xd)) {
            return null;
        }
        D48 kd = d48_roundToIntegralTiesToAway(xd);
        long k = d48_toLongOrMin(kd);
        if ((k < -34) || (k > -1)) {
            return null;
        }
        D48 delta = d48_subtract(xd, kd);                   // exact: x has at most 34 digits
        if (d48_isZero(delta) || (d48_sciExp(delta) + k >= RN_SCI_EXP)) {
            return null;
        }
        U320 p = mulPow10_320(1L, 0L, 0L, 0L, 0L, (int) -k);
        U320 nines = sub_320_320x320(p.dw0, p.dw1, p.dw2, p.dw3, p.dw4, 1L, 0L, 0L, 0L, 0L);
        return d48_nudge_320(true, (int) k, nines, !d48_signFlag(delta), rounding, ctxnull);
    }

    // MARK: - Shared rules

    /**
     * -1 + tiny (Inexact): e^x or 10^x below every rounding step of -1.
     */
    private static Decimal128 minusOnePlusTiny(int rounding, Context ctxnull) {
        return d48_nudge_320(true, 0, new U320(1L), true, rounding, ctxnull);
    }

    /**
     * The decimal128 x nudged toward +inf (`up`) or -inf: the tiny rules.
     */
    private static Decimal128 nudgeD128(Decimal128 x, boolean up, int rounding, Context ctxnull) {
        U128 c = d128_u128(x);
        return d48_nudge_320(d128_signFlag(x), d128_qExp(x), new U320(c.dw0, c.dw1, 0L, 0L, 0L), up,
            rounding, ctxnull);
    }

    /**
     * R2 (Section 3), lnp1 / expm1 series path, TINY_SCI_EXP <= sciExp(x) < R2_SCI_EXP, x of
     * at most 8 significant digits: v2 = x -/+ x^2/2 (lnp1 -, expm1 +), exact, nudged
     * toward x's sign (the x^3 term has x's sign in both). Only such x can put v2 on
     * a decimal128 point or midpoint. nil when the gate fails.
     */
    private static Decimal128 secondOrder(Decimal128 x, boolean isExpm1, int rounding, Context ctxnull) {
        if (d128_sciExp(x) >= R2_SCI_EXP) {
            return null;
        }
        U128 cw = d128_u128(x);
        long c0 = cw.dw0;
        long c1 = cw.dw1;
        int q = d128_qExp(x);
        while (true) {
            Quot128Rem64 qr = divRem_q128r64_128x64(c0, c1, 10L);
            if (qr.remDw0 != 0) {
                break;
            }
            c0 = qr.quotDw0;
            c1 = qr.quotDw1;
            q += 1;
        }
        if ((c1 != 0) || (c0 < 0) || (c0 >= 100_000_000L)) {
            return null;
        }
        // x = c·10^q, x²/2 = 5c²·10^(2q−1): v2 = ±(c·10^(1−q) ± 5c²)·10^(2q−1), with
        // 1 − q = digitLen(c) − sciExp(x) <= 8 + 35, so the lead stays below 10^51.
        U320 lead = mulPow10_320(c0, 0L, 0L, 0L, 0L, 1 - q);
        long half = 5 * c0 * c0;                              // 5c² < 5·10^16
        boolean neg = d128_signFlag(x);
        U320 mag = (isExpm1 != neg)
            ? add_320_320x320(lead.dw0, lead.dw1, lead.dw2, lead.dw3, lead.dw4, half, 0L, 0L, 0L, 0L)
            : sub_320_320x320(lead.dw0, lead.dw1, lead.dw2, lead.dw3, lead.dw4, half, 0L, 0L, 0L, 0L);
        return d48_nudge_320(neg, 2 * q - 1, mag, !neg, rounding, ctxnull);
    }
}
