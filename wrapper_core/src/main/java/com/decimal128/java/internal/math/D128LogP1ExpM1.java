// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.math;

import static com.decimal128.java.Decimal128.D128_POS_INFINITY;
import static com.decimal128.java.Decimal128.d128_fromInt64;
import static com.decimal128.java.Decimal128.d128_isFinite;
import static com.decimal128.java.Decimal128.d128_isInfinite;
import static com.decimal128.java.Decimal128.d128_isNaN;
import static com.decimal128.java.Decimal128.d128_isZero;
import static com.decimal128.java.Decimal128.d128_sciExp;
import static com.decimal128.java.Decimal128.d128_signFlag;
import static com.decimal128.java.internal.core.Context.ctxNanOperand1_ctxnull;
import static com.decimal128.java.internal.core.Context.ctxSignalDivByZero_ctxnull;
import static com.decimal128.java.internal.core.Context.ctxSignalInvalidOperation_ctxnull;
import static com.decimal128.java.internal.core.D128ArithCompare.cmpMagFnzFnz;
import static com.decimal128.java.internal.core.Finalize.finalizeOverflow_ctxnull;
import static com.decimal128.java.internal.core.InvalidCause.LOG_OF_NEG_NUMBER;
import static com.decimal128.java.internal.core.Round.ROUND_TIES_TO_EVEN;
import static com.decimal128.java.internal.math.FixedPointElementary.FIXED_POINT_BASE_10;
import static com.decimal128.java.internal.math.FixedPointElementary.FIXED_POINT_BASE_2;
import static com.decimal128.java.internal.math.FixedPointElementary.FIXED_POINT_BASE_E;
import static com.decimal128.java.internal.math.FixedPointElementary.fixedPointExpMinusOne;
import static com.decimal128.java.internal.math.FixedPointElementary.fixedPointLogOnePlus;
import static com.decimal128.java.internal.math.MultiPrecisionElementary.multiPrecisionExpMinusOne128;
import static com.decimal128.java.internal.math.MultiPrecisionElementary.multiPrecisionLogOnePlus128;
import static com.decimal128.java.internal.math.MultiPrecisionElementary.roundUnroundedResult_ctxnull;
import static com.decimal128.java.internal.math.MultiPrecisionElementary.unpackedFromD128;
import static com.decimal128.java.internal.primitive.Verify.verify;

import com.decimal128.java.Decimal128;
import com.decimal128.java.internal.core.Context;
import static com.decimal128.java.internal.core.Round.ROUND_05_UP;
import static com.decimal128.java.internal.core.Round.ROUND_TOWARD_ZERO;
import static com.decimal128.java.internal.core.Round05Up.round05Up_finish_ctxnull;

/**
 * IEEE 754-2019 Section 9.2 logp1, log2p1, log10p1, expm1, exp2m1, exp10m1: ln(1 + x),
 * log2(1 + x), log10(1 + x), e^x - 1, 2^x - 1 and 10^x - 1. A finite non-zero x is computed in
 * fixed point first (FixedPointElementary, decimal128-c-libbid's method), which decides
 * nearly every result; the rest are computed in multiple precision to as many digits as
 * the rounding needs (MultiPrecisionElementary, Go's math/decimal method). Either way the
 * result is rounded once: correctly rounded in every rounding direction. The exact
 * results are log2(1 + x) = k for 1 + x = 2^k, log10(1 + x) = k for 1 + x = 10^k, and
 * 2^k - 1 and 10^k - 1 for an integer k when 34 digits hold them.
 */
public final class D128LogP1ExpM1 {

    private static final Decimal128 D128_LOGP1_ONE = d128_fromInt64(1);

    private static final Decimal128 D128_EXP10M1_OVERFLOW = d128_fromInt64(6200);

    private static final Decimal128 D128_EXP2M1_OVERFLOW = d128_fromInt64(21000);

    private D128LogP1ExpM1() {
    }

    private static final int LOGP1_BASE_E = 0;
    private static final int LOGP1_BASE_2 = 2;
    private static final int LOGP1_BASE_10 = 10;

    // MARK: - lnp1 / log2p1 / log10p1 ladders

    public static Decimal128 d128_logp1_tte(Decimal128 x) {
        return d128_logp1_rnd_ctxnull(x, ROUND_TIES_TO_EVEN, null);
    }

    public static Decimal128 d128_logp1_rnd(Decimal128 x, int rnd) {
        return d128_logp1_rnd_ctxnull(x, rnd, null);
    }

    public static Decimal128 d128_logp1_ctx(Decimal128 x, Context ctx) {
        return d128_logp1_rnd_ctxnull(x, ctx.round, ctx);
    }

    // IEEE 754-2019 Section 9.2 logp1(x) = ln(1 + x), correctly rounded: accurate for x
    // near 0, where ln(1 + x) composed in decimal128 loses digits.
    public static Decimal128 d128_logp1_rnd_ctxnull(Decimal128 x, int rounding, Context ctxnull) {
        if (rounding == ROUND_05_UP) {
            // Cold route: toward zero, then fix the last digit (Round05Up.java).
            Context tz = new Context(ROUND_TOWARD_ZERO);
            Decimal128 t = d128_logp1_rnd_ctxnull(x, ROUND_TOWARD_ZERO, tz);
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

    // MARK: - expm1 / exp2m1 / exp10m1 ladders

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
        if (d128_isFinite(x)) {
            if (d128_isZero(x)) {
                return x;                                    // expm1(±0) = ±0
            }
            return expM1FNZ(x, rounding, ctxnull);
        }
        return expM1NonFinite(x, ctxnull);
    }

    public static Decimal128 d128_exp2m1_tte(Decimal128 x) {
        return d128_exp2m1_rnd_ctxnull(x, ROUND_TIES_TO_EVEN, null);
    }

    public static Decimal128 d128_exp2m1_rnd(Decimal128 x, int rnd) {
        return d128_exp2m1_rnd_ctxnull(x, rnd, null);
    }

    public static Decimal128 d128_exp2m1_ctx(Decimal128 x, Context ctx) {
        return d128_exp2m1_rnd_ctxnull(x, ctx.round, ctx);
    }

    public static Decimal128 d128_exp2m1_rnd_ctxnull(Decimal128 x, int rounding, Context ctxnull) {
        if (rounding == ROUND_05_UP) {
            // Cold route: toward zero, then fix the last digit (Round05Up.java).
            Context tz = new Context(ROUND_TOWARD_ZERO);
            Decimal128 t = d128_exp2m1_rnd_ctxnull(x, ROUND_TOWARD_ZERO, tz);
            return round05Up_finish_ctxnull(t, tz.flags, ctxnull);
        }
        if (d128_isFinite(x)) {
            if (d128_isZero(x)) {
                return x;                                    // exp2m1(±0) = ±0
            }
            return exp2M1FNZ(x, rounding, ctxnull);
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
        if (d128_isFinite(x)) {
            if (d128_isZero(x)) {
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
        if (d128_isFinite(x)) {
            if (d128_isZero(x)) {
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
        if (d128_isNaN(x)) {
            return ctxNanOperand1_ctxnull(ctxnull, x);
        }
        verify("", () -> d128_isInfinite(x));
        if (d128_signFlag(x)) {
            return ctxSignalInvalidOperation_ctxnull(ctxnull, LOG_OF_NEG_NUMBER);
        }
        return D128_POS_INFINITY;
    }

    /**
     * Exp family: +inf -> +inf, -inf -> -1 exactly, NaN propagates.
     */
    private static Decimal128 expM1NonFinite(Decimal128 x, Context ctxnull) {
        if (d128_isNaN(x)) {
            return ctxNanOperand1_ctxnull(ctxnull, x);
        }
        verify("", () -> d128_isInfinite(x));
        return (d128_signFlag(x)) ? d128_fromInt64(-1) : D128_POS_INFINITY;
    }

    // MARK: - Log family

    /**
     * ln(1 + x) / ln(base) for a finite non-zero x > -1.
     */
    private static Decimal128 logP1FNZ(Decimal128 x, int base, int rounding, Context ctxnull) {
        Decimal128 r = fixedPointLogOnePlus(x, base, rounding, ctxnull);
        if (r != null) {
            return r;
        }
        return roundUnroundedResult_ctxnull(multiPrecisionLogOnePlus128(unpackedFromD128(x), base), rounding, ctxnull);
    }

    // MARK: - Exp family

    /**
     * e^x - 1 for a finite non-zero x.
     */
    private static Decimal128 expM1FNZ(Decimal128 x, int rounding, Context ctxnull) {
        if (!d128_signFlag(x) && (d128_sciExp(x) >= 6)) {
            return finalizeOverflow_ctxnull(false, rounding, ctxnull);
        }
        Decimal128 r = fixedPointExpMinusOne(x, FIXED_POINT_BASE_E, rounding, ctxnull);
        if (r != null) {
            return r;
        }
        // x <= -10^6 is -1 and a little: the multiple-precision path says so without the exponential.
        Decimal128 t = (d128_sciExp(x) >= 6) ? d128_fromInt64(-1000000) : x;
        return roundUnroundedResult_ctxnull(multiPrecisionExpMinusOne128(unpackedFromD128(t), LOGP1_BASE_E), rounding,
                                            ctxnull);
    }

    /**
     * 10^x - 1 for a finite non-zero x.
     */
    private static Decimal128 exp10M1FNZ(Decimal128 x, int rounding, Context ctxnull) {
        if (!d128_signFlag(x) && (cmpMagFnzFnz(x, D128_EXP10M1_OVERFLOW) > 0)) {
            return finalizeOverflow_ctxnull(false, rounding, ctxnull); // x > 6200
        }
        Decimal128 r = fixedPointExpMinusOne(x, FIXED_POINT_BASE_10, rounding, ctxnull);
        if (r != null) {
            return r;
        }
        // x <= -10^6 is -1 and a little, as for x = -10^6.
        Decimal128 t = (d128_sciExp(x) >= 6) ? d128_fromInt64(-1000000) : x;
        return roundUnroundedResult_ctxnull(multiPrecisionExpMinusOne128(unpackedFromD128(t), LOGP1_BASE_10), rounding,
                                            ctxnull);
    }

    /**
     * 2^x - 1 for a finite non-zero x.
     */
    private static Decimal128 exp2M1FNZ(Decimal128 x, int rounding, Context ctxnull) {
        if (!d128_signFlag(x) && (cmpMagFnzFnz(x, D128_EXP2M1_OVERFLOW) > 0)) {
            return finalizeOverflow_ctxnull(false, rounding, ctxnull); // x > 21000: 2^x > 10^6321
        }
        Decimal128 r = fixedPointExpMinusOne(x, FIXED_POINT_BASE_2, rounding, ctxnull);
        if (r != null) {
            return r;
        }
        // x <= -10^6 is -1 and a little, as for x = -10^6.
        Decimal128 t = (d128_sciExp(x) >= 6) ? d128_fromInt64(-1000000) : x;
        return roundUnroundedResult_ctxnull(multiPrecisionExpMinusOne128(unpackedFromD128(t), LOGP1_BASE_2), rounding,
                                            ctxnull);
    }
}
