// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.math;

import static com.decimal128.java.Decimal128.D128_POS_INFINITY;
import static com.decimal128.java.Decimal128.d128_digitLen;
import static com.decimal128.java.Decimal128.d128_fromInt64;
import static com.decimal128.java.Decimal128.d128_isFIN;
import static com.decimal128.java.Decimal128.d128_isINF;
import static com.decimal128.java.Decimal128.d128_isNAN;
import static com.decimal128.java.Decimal128.d128_isZER;
import static com.decimal128.java.Decimal128.d128_sciExp;
import static com.decimal128.java.Decimal128.d128_signFlag;
import static com.decimal128.java.Decimal128.d128_u128;
import static com.decimal128.java.internal.core.Context.ctxNanOperand1_ctxnull;
import static com.decimal128.java.internal.core.Context.ctxSignalDivByZero_ctxnull;
import static com.decimal128.java.internal.core.Context.ctxSignalInvalidOperation_ctxnull;
import static com.decimal128.java.internal.core.D48.d48_isZero;
import static com.decimal128.java.internal.core.D48Decide.d48_forceInexact;
import static com.decimal128.java.internal.core.D48Decide.finalizeD48_ctxnull;
import static com.decimal128.java.internal.core.InvalidCause.LOG_OF_NEG_NUMBER;
import static com.decimal128.java.internal.core.Round.ROUND_TIES_TO_EVEN;
import static com.decimal128.java.internal.math.D128LogD48.d48_fromD128;
import static com.decimal128.java.internal.math.D128LogD48.d48_logMagnitude;
import static com.decimal128.java.internal.primitive.PrimitiveTables.cmp_int_128x128_pow10;
import static com.decimal128.java.internal.primitive.Verify.verify;

import com.decimal128.java.Decimal128;
import com.decimal128.java.internal.core.Context;
import com.decimal128.java.internal.core.D48;
import com.decimal128.java.internal.primitive.U128;
import static com.decimal128.java.internal.core.Round.ROUND_05_UP;
import static com.decimal128.java.internal.core.Round.ROUND_TOWARD_ZERO;
import static com.decimal128.java.internal.core.Round05Up.round05Up_finish_ctxnull;

// Natural log and base-10 log. The finite non-zero magnitude is computed in the
// 48-digit D48 domain (D128LogD48: argument reduction, square-root reduction, an
// [11/12] Pade approximation), then rounded once into D128 with the caller's rounding.
// Correctly rounded except in the documented 1-ulp gap for arguments very close to 1
// in directed modes (CrossPlatformArchitecture.md Section 12, "Transcendental
// Accuracy").
public final class D128Log {

    private D128Log() {
    }

    public static Decimal128 d128_ln_tte(Decimal128 x) {
        return d128_ln_rnd_ctxnull(x, ROUND_TIES_TO_EVEN, null);
    }

    public static Decimal128 d128_ln_rnd(Decimal128 x, int rnd) {
        return d128_ln_rnd_ctxnull(x, rnd, null);
    }

    public static Decimal128 d128_ln_ctx(Decimal128 x, Context ctx) {
        return d128_ln_rnd_ctxnull(x, ctx.round, ctx);
    }

    // IEEE 754-2019 Section 9.2 log(x), the natural logarithm. The finite nonzero
    // magnitude is computed in the 48-digit D48 domain (argument reduction,
    // square-root reduction, an [11/12] Pade approximant), then rounded once with
    // the caller's rounding. Correctly rounded, except within the documented 1-ulp
    // gap (CrossPlatformArchitecture.md, "Transcendental accuracy").
    public static Decimal128 d128_ln_rnd_ctxnull(Decimal128 x, int rounding, Context ctxnull) {
        if (rounding == ROUND_05_UP) {
            // Cold route: toward zero, then fix the last digit (Round05Up.java).
            Context tz = new Context(ROUND_TOWARD_ZERO);
            Decimal128 t = d128_ln_rnd_ctxnull(x, ROUND_TOWARD_ZERO, tz);
            return round05Up_finish_ctxnull(t, tz.flags, ctxnull);
        }
        return logDispatch(x, false, rounding, ctxnull);
    }

    public static Decimal128 d128_log10_tte(Decimal128 x) {
        return d128_log10_rnd_ctxnull(x, ROUND_TIES_TO_EVEN, null);
    }

    public static Decimal128 d128_log10_rnd(Decimal128 x, int rnd) {
        return d128_log10_rnd_ctxnull(x, rnd, null);
    }

    public static Decimal128 d128_log10_ctx(Decimal128 x, Context ctx) {
        return d128_log10_rnd_ctxnull(x, ctx.round, ctx);
    }

    public static Decimal128 d128_log10_rnd_ctxnull(Decimal128 x, int rounding, Context ctxnull) {
        if (rounding == ROUND_05_UP) {
            // Cold route: toward zero, then fix the last digit (Round05Up.java).
            Context tz = new Context(ROUND_TOWARD_ZERO);
            Decimal128 t = d128_log10_rnd_ctxnull(x, ROUND_TOWARD_ZERO, tz);
            return round05Up_finish_ctxnull(t, tz.flags, ctxnull);
        }
        return logDispatch(x, true, rounding, ctxnull);
    }

    // The IEEE 754-2019 Section 9.2 special cases of log and log10 (zero,
    // negative, NaN, infinity, and log10 of an exact power of ten); any other
    // finite x goes to logImplFNZ.
    private static Decimal128 logDispatch(Decimal128 x, boolean isLog10, int rounding, Context ctxnull) {
        if (d128_isFIN(x)) {
            if (d128_isZER(x)) {
                return ctxSignalDivByZero_ctxnull(ctxnull, true); // log(+/-0) = -inf
            }
            if (d128_signFlag(x)) {
                return ctxSignalInvalidOperation_ctxnull(ctxnull, LOG_OF_NEG_NUMBER);
            }
            if (isLog10 && isExactPowerOf10(x)) {
                return d128_fromInt64(d128_sciExp(x)); // log10(10^n) = n exactly
            }
            return logImplFNZ(x, isLog10, rounding, ctxnull);
        }
        if (d128_isNAN(x)) {
            return ctxNanOperand1_ctxnull(ctxnull, x);
        }
        verify("", () -> d128_isINF(x));
        if (d128_signFlag(x)) {
            return ctxSignalInvalidOperation_ctxnull(ctxnull, LOG_OF_NEG_NUMBER);
        }
        return D128_POS_INFINITY; // log(+inf) = +inf
    }

    // The D48 magnitude (D128LogD48), rounded once into Decimal128.
    private static Decimal128 logImplFNZ(Decimal128 x, boolean isLog10, int rounding, Context ctxnull) {
        D48 r = d48_logMagnitude(d48_fromD128(x, false), isLog10);
        Decimal128 result = finalizeD48_ctxnull(r, rounding, ctxnull);

        // A non-zero ln/log10 of a finite value is irrational -- always INEXACT. The
        // final round usually sets it, but when the 48-digit value lands on an
        // exact-looking value the round sees no residue, so force the flag. (r == 0
        // is the lone exact case, ln(1) = 0; log10 exacts are power-of-10
        // fast-pathed in logDispatch.) ln / log10 have no exact rule beyond those,
        // so they don't run the boundary test: a result near a rounding boundary is
        // rounded as is (the documented 1-ulp gap near 1, CrossPlatformArchitecture.md).
        if (d48_isZero(r)) {
            return result;
        }
        return d48_forceInexact(result, ctxnull);
    }

    // True iff x is exactly an integer power of ten (1*10^n) -- the log10 fast path.
    static boolean isExactPowerOf10(Decimal128 x) {
        int digitLen = d128_digitLen(x);
        U128 c = d128_u128(x);
        return cmp_int_128x128_pow10(c.dw0, c.dw1, digitLen - 1) == 0;
    }
}
