// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java;

import static com.decimal128.java.Decimal128.decimalComparison;
import static com.decimal128.java.internal.core.D128ArithAdd.d128_add_ctx;
import static com.decimal128.java.internal.core.D128ArithSub.d128_subtract_ctx;
import static com.decimal128.java.internal.core.D128ArithCompare.d128_cmp754Signaling_ctx;
import static com.decimal128.java.internal.core.D128ArithCompare.d128_cmp754Quiet_ctx;
import static com.decimal128.java.internal.core.D128ArithCompare.d128_isEqualSignaling_ctx;
import static com.decimal128.java.internal.core.D128ArithCompare.d128_isGreaterEqualSignaling_ctx;
import static com.decimal128.java.internal.core.D128ArithCompare.d128_isGreaterSignaling_ctx;
import static com.decimal128.java.internal.core.D128ArithCompare.d128_isGreaterUnorderedSignaling_ctx;
import static com.decimal128.java.internal.core.D128ArithCompare.d128_isLessEqualSignaling_ctx;
import static com.decimal128.java.internal.core.D128ArithCompare.d128_isLessSignaling_ctx;
import static com.decimal128.java.internal.core.D128ArithCompare.d128_isLessUnorderedSignaling_ctx;
import static com.decimal128.java.internal.core.D128ArithCompare.d128_isNotEqualSignaling_ctx;
import static com.decimal128.java.internal.core.D128ArithCompare.d128_isNotGreaterSignaling_ctx;
import static com.decimal128.java.internal.core.D128ArithCompare.d128_isNotLessSignaling_ctx;
import static com.decimal128.java.internal.core.D128ArithCompare.d128_isOrderedSignaling_ctx;
import static com.decimal128.java.internal.core.D128ArithCompare.d128_isUnorderedSignaling_ctx;
import static com.decimal128.java.internal.core.D128ArithDiv.d128_divideInteger_ctx;
import static com.decimal128.java.internal.core.D128ArithDiv.d128_divide_ctx;
import static com.decimal128.java.internal.core.D128ArithDiv.d128_remainderNear_ctx;
import static com.decimal128.java.internal.core.D128ArithDiv.d128_remainderTrunc_ctx;
import static com.decimal128.java.internal.core.D128ArithFma.d128_fma_ctx;
import static com.decimal128.java.internal.core.D128ArithMul.d128_multiply_ctx;
import static com.decimal128.java.internal.core.D128ArithMul.d128_square_ctx;
import static com.decimal128.java.internal.core.D128CtxMinMax.d128_maximumMagnitude_ctx;
import static com.decimal128.java.internal.core.D128CtxMinMax.d128_maximumMagnitudeNumber_ctx;
import static com.decimal128.java.internal.core.D128CtxMinMax.d128_maximumNumber_ctx;
import static com.decimal128.java.internal.core.D128CtxMinMax.d128_maximum_ctx;
import static com.decimal128.java.internal.core.D128CtxMinMax.d128_minimumMagnitude_ctx;
import static com.decimal128.java.internal.core.D128CtxMinMax.d128_minimumMagnitudeNumber_ctx;
import static com.decimal128.java.internal.core.D128CtxMinMax.d128_minimumNumber_ctx;
import static com.decimal128.java.internal.core.D128CtxMinMax.d128_minimum_ctx;
import static com.decimal128.java.internal.core.D128LogBScaleB.d128_logB_ctxnull;
import static com.decimal128.java.internal.core.D128LogBScaleB.d128_quantize_ctx;
import static com.decimal128.java.internal.core.D128LogBScaleB.d128_quantumInt_ctxnull;
import static com.decimal128.java.internal.core.D128LogBScaleB.d128_fromInt64QExp_ctxnull;
import static com.decimal128.java.internal.core.D128LogBScaleB.d128_scaleB_ctxnull;
import static com.decimal128.java.internal.core.D128Parse.d128_parse_ctx;
import static com.decimal128.java.internal.core.D128Sqrt.d128_sqrt_ctx;
import static com.decimal128.java.internal.core.D128StripTrailingZeros.d128_stripTrailingZeros_ctx;
import static com.decimal128.java.internal.core.D128ToIntegral.d128_roundToIntegralSignalInexact;
import static com.decimal128.java.internal.core.D128ToIntegral.d128_toInt64TiesToAway_ctxnull;
import static com.decimal128.java.internal.core.D128ToIntegral.d128_toInt64TiesToAwaySignalInexact_ctxnull;
import static com.decimal128.java.internal.core.D128ToIntegral.d128_toInt64TiesToEven_ctxnull;
import static com.decimal128.java.internal.core.D128ToIntegral.d128_toInt64TiesToEvenSignalInexact_ctxnull;
import static com.decimal128.java.internal.core.D128ToIntegral.d128_toInt64TowardNegative_ctxnull;
import static com.decimal128.java.internal.core.D128ToIntegral.d128_toInt64TowardNegativeSignalInexact_ctxnull;
import static com.decimal128.java.internal.core.D128ToIntegral.d128_toInt64TowardPositive_ctxnull;
import static com.decimal128.java.internal.core.D128ToIntegral.d128_toInt64TowardPositiveSignalInexact_ctxnull;
import static com.decimal128.java.internal.core.D128ToIntegral.d128_toInt64TowardZero_ctxnull;
import static com.decimal128.java.internal.core.D128ToIntegral.d128_toInt64TowardZeroSignalInexact_ctxnull;
import static com.decimal128.java.internal.math.D128Compound.d128_compound_ctx;
import static com.decimal128.java.internal.math.D128Exp.d128_exp10_ctx;
import static com.decimal128.java.internal.math.D128Exp.d128_exp_ctx;
import static com.decimal128.java.internal.math.D128Log.d128_log_ctx;
import static com.decimal128.java.internal.math.D128Log.d128_log10_ctx;
import static com.decimal128.java.internal.math.D128LogP1ExpM1.d128_logp1_ctx;
import static com.decimal128.java.internal.math.D128LogP1ExpM1.d128_log2p1_ctx;
import static com.decimal128.java.internal.math.D128LogP1ExpM1.d128_log10p1_ctx;
import static com.decimal128.java.internal.math.D128LogP1ExpM1.d128_expm1_ctx;
import static com.decimal128.java.internal.math.D128LogP1ExpM1.d128_exp10m1_ctx;
import static com.decimal128.java.internal.math.D128Pow.d128_pow_ctx;
import static com.decimal128.java.internal.math.D128Exp.d128_exp2_ctx;
import static com.decimal128.java.internal.math.D128Log.d128_log2_ctx;
import static com.decimal128.java.internal.math.D128LogP1ExpM1.d128_exp2m1_ctx;
import static com.decimal128.java.internal.math.D128RSqrt.d128_rSqrt_ctx;
import static com.decimal128.java.internal.math.D128Hypot.d128_hypot_ctx;
import static com.decimal128.java.internal.math.D128Powr.d128_powr_ctx;
import static com.decimal128.java.internal.math.D128Hyperbolic.d128_sinh_ctx;
import static com.decimal128.java.internal.math.D128Hyperbolic.d128_cosh_ctx;
import static com.decimal128.java.internal.math.D128Hyperbolic.d128_tanh_ctx;
import static com.decimal128.java.internal.math.D128Hyperbolic.d128_asinh_ctx;
import static com.decimal128.java.internal.math.D128Hyperbolic.d128_acosh_ctx;
import static com.decimal128.java.internal.math.D128Hyperbolic.d128_atanh_ctx;
import static com.decimal128.java.internal.math.D128Trig.d128_sin_ctx;
import static com.decimal128.java.internal.math.D128Trig.d128_cos_ctx;
import static com.decimal128.java.internal.math.D128Trig.d128_tan_ctx;
import static com.decimal128.java.internal.math.D128TrigPi.d128_sinPi_ctx;
import static com.decimal128.java.internal.math.D128TrigPi.d128_cosPi_ctx;
import static com.decimal128.java.internal.math.D128TrigPi.d128_tanPi_ctx;
import static com.decimal128.java.internal.math.D128InverseTrig.d128_asin_ctx;
import static com.decimal128.java.internal.math.D128InverseTrig.d128_acos_ctx;
import static com.decimal128.java.internal.math.D128InverseTrig.d128_atan_ctx;
import static com.decimal128.java.internal.math.D128InverseTrig.d128_atan2_ctx;
import static com.decimal128.java.internal.math.D128InverseTrig.d128_asinPi_ctx;
import static com.decimal128.java.internal.math.D128InverseTrig.d128_acosPi_ctx;
import static com.decimal128.java.internal.math.D128InverseTrig.d128_atanPi_ctx;
import static com.decimal128.java.internal.math.D128InverseTrig.d128_atan2Pi_ctx;
import static com.decimal128.java.internal.math.D128Pown.d128_pown_ctx;
import static com.decimal128.java.internal.math.D128Rootn.d128_rootn_ctx;
import static com.decimal128.java.internal.core.D128ToIntegral.d128_toInt64_rnd_ctxnull;
import static com.decimal128.java.internal.core.D128ToIntegral.d128_toInt64SignalInexact_rnd_ctxnull;

import com.decimal128.java.internal.core.Context;

/**
 * An IEEE 754 arithmetic context: a rounding direction plus an accumulating sink of raised
 * exception flags.
 *
 * <p>An operation called on a context (a) rounds by the context's {@code rounding} and (b) records
 * any IEEE exceptions into {@code raisedFlags}. Flags accumulate across operations until {@code
 * clearFlags}.
 *
 * <p>A {@code DecimalContext} is a mutable reference type and is not thread-safe: it is for use
 * within a single task, matching the core's contract. {@code Decimal128} values themselves are
 * immutable and safe to share; only the flag-tracking context is not. Use one context per task and
 * read {@code raisedFlags} (a value snapshot) when done.
 */
public final class DecimalContext {

    /**
     * The package-internal core context this drives. Reassigned when {@link
     * #setRounding} rebuilds it (sharing the same flag sink) and when {@link
     * #clearFlags} swaps in a fresh sink.
     */
    Context core;

    private Rounding rounding;

    /** Creates a context rounding ties-to-even with an empty flag sink. */
    public DecimalContext() {
        this(Rounding.TIES_TO_EVEN);
    }

    /**
     * Creates a context with the given rounding (default ties-to-even) and an empty flag sink.
     */
    public DecimalContext(Rounding rounding) {
        this.rounding = rounding;
        this.core = new Context().withRounding(rounding.code);
    }

    /**
     * The rounding direction applied to inexact results.
     *
     * <p>Setting it preserves any flags already accumulated (the underlying sink is shared across
     * the rounding change).
     */
    public Rounding rounding() {
        return rounding;
    }

    /**
     * Sets the rounding direction applied to inexact results, preserving any flags
     * already accumulated (the underlying sink is shared across the change).
     */
    public void setRounding(Rounding rounding) {
        this.rounding = rounding;
        this.core = core.withRounding(rounding.code);
    }

    /** A snapshot of the exception flags raised so far through this context. */
    public DecimalFlags raisedFlags() {
        return new DecimalFlags((int) core.flags.raw());
    }

    /** Resets the accumulated flags to empty, keeping the rounding direction. */
    public void clearFlags() {
        core = core.withRoundingAndNewFlags(rounding.code);
    }

    /**
     * Parses a decimal string the IEEE 754 / GDAS way: an over-precision literal is rounded to 34
     * digits by this context's {@code rounding} (raising {@code INEXACT}), and a malformed string
     * yields a quiet NaN with {@code INVALID_OPERATION} raised -- never a trap or {@code null}.
     * Flags accumulate into this context.
     *
     * <p>Contrast {@code parse}, which is context-free and reports unparseable input as a failure
     * rather than a NaN. Use {@code parseOrNaN} when you want IEEE conversion semantics and flag
     * visibility.
     */
    public Decimal128 parseOrNaN(String text) {
        // d128_parse_ctx already raises invalidOperation on `core` for malformed
        // input; the IEEE result of a failed conversion is a quiet NaN.
        Decimal128 d = d128_parse_ctx(text, core);
        return d != (null) ? d : Decimal128.NAN;
    }

    // ----- Arithmetic on the context (modifier-as-receiver) -----
    //
    // The context is the receiver; the operands are parameters. Each rounds by
    // this context's rounding direction and records raised exceptions into this
    // context's flag sink — the Python decimal.Context / GDAS model. The no-flag
    // (_, rounding) counterparts live on Rounding; the bare ties-to-even forms and
    // the named operators stay on Decimal128. See WrapperLayer.md §11.

    /** {@code a + b}, rounded and flag-tracked through this context. */
    public Decimal128 add(Decimal128 a, Decimal128 b) {
        return d128_add_ctx(a, b, core);
    }

    /** {@code a - b}, rounded and flag-tracked through this context. */
    public Decimal128 subtract(Decimal128 a, Decimal128 b) {
        return d128_subtract_ctx(a, b, core);
    }

    /** {@code a * b}, rounded and flag-tracked through this context. */
    public Decimal128 multiply(Decimal128 a, Decimal128 b) {
        return d128_multiply_ctx(a, b, core);
    }

    /** {@code a / b}, rounded and flag-tracked through this context. */
    public Decimal128 divide(Decimal128 a, Decimal128 b) {
        return d128_divide_ctx(a, b, core);
    }

    /**
     * {@code a * b + c} (fused multiply-add) with a single rounding, flag-tracked through this
     * context. Matches Python {@code decimal.Context.fma} / GDAS {@code fusedMultiplyAdd}.
     */
    public Decimal128 fma(Decimal128 a, Decimal128 b, Decimal128 c) {
        return d128_fma_ctx(a, b, c, core);
    }

    /** The square root of {@code x}, rounded and flag-tracked through this context. */
    public Decimal128 sqrt(Decimal128 x) {
        return d128_sqrt_ctx(x, core);
    }

    /**
     * {@code 1/sqrt(x)} (IEEE 754 {@code rSqrt}), flag-tracked through this context. Correctly rounded in every rounding
     * direction.
     */
    public Decimal128 rSqrt(Decimal128 x) {
        return d128_rSqrt_ctx(x, core);
    }

    /**
     * {@code sqrt(x^2 + y^2)} (IEEE 754 {@code hypot}), flag-tracked through this context. Correctly rounded in every
     * rounding direction.
     */
    public Decimal128 hypot(Decimal128 x, Decimal128 y) {
        return d128_hypot_ctx(x, y, core);
    }

    /** {@code x^2} ({@code x * x}), rounded and flag-tracked through this context. */
    public Decimal128 square(Decimal128 x) {
        return d128_square_ctx(x, core);
    }

    /**
     * {@code e^x}, flag-tracked through this context. Correctly rounded in every rounding
     * direction.
     */
    public Decimal128 exp(Decimal128 x) {
        return d128_exp_ctx(x, core);
    }

    /**
     * {@code 10^x}, flag-tracked through this context. Correctly rounded in every rounding
     * direction.
     */
    public Decimal128 exp10(Decimal128 x) {
        return d128_exp10_ctx(x, core);
    }

    /**
     * {@code 2^x} (IEEE 754 {@code exp2}), flag-tracked through this context. Correctly rounded in every rounding direction.
     */
    public Decimal128 exp2(Decimal128 x) {
        return d128_exp2_ctx(x, core);
    }

    /**
     * {@code ln x}, flag-tracked through this context. Correctly rounded in every rounding
     * direction.
     */
    public Decimal128 log(Decimal128 x) {
        return d128_log_ctx(x, core);
    }

    /**
     * {@code log10 x}, flag-tracked through this context. Correctly rounded in every rounding
     * direction.
     */
    public Decimal128 log10(Decimal128 x) {
        return d128_log10_ctx(x, core);
    }

    /**
     * {@code log2 x} (IEEE 754 {@code log2}), flag-tracked through this context. Correctly rounded in every rounding direction.
     */
    public Decimal128 log2(Decimal128 x) {
        return d128_log2_ctx(x, core);
    }

    /**
     * {@code ln(1 + x)}, flag-tracked through this context. Correctly rounded in every rounding
     * direction.
     */
    public Decimal128 logp1(Decimal128 x) {
        return d128_logp1_ctx(x, core);
    }

    /**
     * {@code log2(1 + x)}, flag-tracked through this context. Correctly rounded in every rounding
     * direction.
     */
    public Decimal128 log2p1(Decimal128 x) {
        return d128_log2p1_ctx(x, core);
    }

    /**
     * {@code log10(1 + x)}, flag-tracked through this context. Correctly rounded in every rounding
     * direction.
     */
    public Decimal128 log10p1(Decimal128 x) {
        return d128_log10p1_ctx(x, core);
    }

    /**
     * {@code e^x - 1}, flag-tracked through this context. Correctly rounded in every rounding
     * direction.
     */
    public Decimal128 expm1(Decimal128 x) {
        return d128_expm1_ctx(x, core);
    }

    /**
     * {@code 10^x - 1}, flag-tracked through this context. Correctly rounded in every rounding
     * direction.
     */
    public Decimal128 exp10m1(Decimal128 x) {
        return d128_exp10m1_ctx(x, core);
    }

    /**
     * {@code 2^x - 1} (IEEE 754 {@code exp2m1}), flag-tracked through this context. Correctly rounded in every rounding
     * direction.
     */
    public Decimal128 exp2m1(Decimal128 x) {
        return d128_exp2m1_ctx(x, core);
    }

    /**
     * {@code sinh x} (IEEE 754 {@code sinh}), flag-tracked through this context. Correctly rounded in every rounding
     * direction.
     */
    public Decimal128 sinh(Decimal128 x) {
        return d128_sinh_ctx(x, core);
    }

    /**
     * {@code cosh x} (IEEE 754 {@code cosh}), flag-tracked through this context. Correctly rounded in every rounding
     * direction.
     */
    public Decimal128 cosh(Decimal128 x) {
        return d128_cosh_ctx(x, core);
    }

    /**
     * {@code tanh x} (IEEE 754 {@code tanh}), flag-tracked through this context. Correctly rounded in every rounding
     * direction.
     */
    public Decimal128 tanh(Decimal128 x) {
        return d128_tanh_ctx(x, core);
    }

    /**
     * {@code asinh x} (IEEE 754 {@code asinh}), flag-tracked through this context. Correctly rounded in every rounding
     * direction.
     */
    public Decimal128 asinh(Decimal128 x) {
        return d128_asinh_ctx(x, core);
    }

    /**
     * {@code acosh x} (IEEE 754 {@code acosh}), flag-tracked through this context. Correctly rounded in every rounding
     * direction.
     */
    public Decimal128 acosh(Decimal128 x) {
        return d128_acosh_ctx(x, core);
    }

    /**
     * {@code atanh x} (IEEE 754 {@code atanh}), flag-tracked through this context. Correctly rounded in every rounding
     * direction.
     */
    public Decimal128 atanh(Decimal128 x) {
        return d128_atanh_ctx(x, core);
    }

    /**
     * {@code sin x} (IEEE 754 {@code sin}), flag-tracked through this context. Correctly rounded in every rounding
     * direction.
     */
    public Decimal128 sin(Decimal128 x) {
        return d128_sin_ctx(x, core);
    }

    /**
     * {@code cos x} (IEEE 754 {@code cos}), flag-tracked through this context. Correctly rounded in every rounding
     * direction.
     */
    public Decimal128 cos(Decimal128 x) {
        return d128_cos_ctx(x, core);
    }

    /**
     * {@code tan x} (IEEE 754 {@code tan}), flag-tracked through this context. Correctly rounded in every rounding
     * direction.
     */
    public Decimal128 tan(Decimal128 x) {
        return d128_tan_ctx(x, core);
    }

    /**
     * {@code sin pi x} (IEEE 754 {@code sinPi}), flag-tracked through this context. Correctly rounded in every rounding
     * direction.
     */
    public Decimal128 sinPi(Decimal128 x) {
        return d128_sinPi_ctx(x, core);
    }

    /**
     * {@code cos pi x} (IEEE 754 {@code cosPi}), flag-tracked through this context. Correctly rounded in every rounding
     * direction.
     */
    public Decimal128 cosPi(Decimal128 x) {
        return d128_cosPi_ctx(x, core);
    }

    /**
     * {@code tan pi x} (IEEE 754 {@code tanPi}), flag-tracked through this context. Correctly rounded in every rounding
     * direction.
     */
    public Decimal128 tanPi(Decimal128 x) {
        return d128_tanPi_ctx(x, core);
    }

    /**
     * {@code asin x} (IEEE 754 {@code asin}), flag-tracked through this context. Correctly rounded in every rounding
     * direction.
     */
    public Decimal128 asin(Decimal128 x) {
        return d128_asin_ctx(x, core);
    }

    /**
     * {@code acos x} (IEEE 754 {@code acos}), flag-tracked through this context. Correctly rounded in every rounding
     * direction.
     */
    public Decimal128 acos(Decimal128 x) {
        return d128_acos_ctx(x, core);
    }

    /**
     * {@code atan x} (IEEE 754 {@code atan}), flag-tracked through this context. Correctly rounded in every rounding
     * direction.
     */
    public Decimal128 atan(Decimal128 x) {
        return d128_atan_ctx(x, core);
    }

    /**
     * {@code atan2(y, x)} (IEEE 754 {@code atan2}), flag-tracked through this context. Correctly rounded in every rounding
     * direction.
     */
    public Decimal128 atan2(Decimal128 y, Decimal128 x) {
        return d128_atan2_ctx(y, x, core);
    }

    /**
     * {@code asin(x) / pi} (IEEE 754 {@code asinPi}), flag-tracked through this context. Correctly rounded in every rounding
     * direction.
     */
    public Decimal128 asinPi(Decimal128 x) {
        return d128_asinPi_ctx(x, core);
    }

    /**
     * {@code acos(x) / pi} (IEEE 754 {@code acosPi}), flag-tracked through this context. Correctly rounded in every rounding
     * direction.
     */
    public Decimal128 acosPi(Decimal128 x) {
        return d128_acosPi_ctx(x, core);
    }

    /**
     * {@code atan(x) / pi} (IEEE 754 {@code atanPi}), flag-tracked through this context. Correctly rounded in every rounding
     * direction.
     */
    public Decimal128 atanPi(Decimal128 x) {
        return d128_atanPi_ctx(x, core);
    }

    /**
     * {@code atan2(y, x) / pi} (IEEE 754 {@code atan2Pi}), flag-tracked through this context. Correctly rounded in every rounding
     * direction.
     */
    public Decimal128 atan2Pi(Decimal128 y, Decimal128 x) {
        return d128_atan2Pi_ctx(y, x, core);
    }

    /**
     * {@code x^n} for an integer power {@code n} (IEEE 754 {@code pown}), flag-tracked. Correctly
     * rounded in every rounding direction.
     */
    public Decimal128 pown(Decimal128 x, int n) {
        return d128_pown_ctx(x, n, core);
    }

    /**
     * {@code x^exponent} for a decimal power {@code exponent} (IEEE 754 {@code pow}), flag-tracked.
     * Correctly rounded in every rounding direction.
     */
    public Decimal128 pow(Decimal128 x, Decimal128 exponent) {
        return d128_pow_ctx(x, exponent, core);
    }

    /**
     * {@code x^exponent} as {@code exp(exponent * ln(x))} (IEEE 754 {@code powr}), flag-tracked through this context. A
     * negative {@code x} is invalid. Correctly rounded in every rounding direction.
     */
    public Decimal128 powr(Decimal128 x, Decimal128 exponent) {
        return d128_powr_ctx(x, exponent, core);
    }

    /**
     * The {@code n}th root of {@code x} (IEEE 754 {@code rootn}), flag-tracked. Correctly rounded
     * in every rounding direction.
     */
    public Decimal128 rootn(Decimal128 x, int n) {
        return d128_rootn_ctx(x, n, core);
    }

    /** {@code (1 + x)^n} (IEEE 754 {@code compound}), flag-tracked. */
    public Decimal128 compound(Decimal128 x, int times) {
        return d128_compound_ctx(x, times, core);
    }

    /**
     * The remainder of {@code a / b} with the quotient truncated toward zero, flag-tracked (e.g.
     * {@code INVALID_OPERATION} for a zero divisor).
     */
    public Decimal128 remainderTrunc(Decimal128 a, Decimal128 dividingBy) {
        return d128_remainderTrunc_ctx(a, dividingBy, core);
    }

    /**
     * The IEEE 754 remainder of {@code a / b} (quotient to nearest, ties to even),
     * flag-tracked.
     */
    public Decimal128 remainderNear(Decimal128 a, Decimal128 dividingBy) {
        return d128_remainderNear_ctx(a, dividingBy, core);
    }

    /**
     * The integer part of {@code a / b}, truncated toward zero (IEEE 754
     * {@code divideInteger}), flag-tracked.
     */
    public Decimal128 divideToIntegralValue(Decimal128 a, Decimal128 by) {
        return d128_divideInteger_ctx(a, by, core);
    }

    /**
     * The adjusted (scientific) exponent of {@code x} as a {@code Decimal128} (IEEE
     * 754 {@code logB}), flag-tracked ({@code divisionByZero} for a zero operand,
     * {@code invalidOperation} for a signaling NaN).
     */
    public Decimal128 logB(Decimal128 x) {
        return d128_logB_ctxnull(x, core);
    }

    /**
     * {@code x} rounded to an integral by this context's direction, recording {@code INEXACT} into
     * the context if rounding discarded a fraction.
     */
    public Decimal128 roundToIntegral(Decimal128 x) {
        return d128_roundToIntegralSignalInexact(x, core);
    }

    /**
     * {@code x} multiplied by {@code 10^n} (IEEE {@code scaleB}), flag-tracked through this
     * context.
     */
    public Decimal128 scaleB(Decimal128 x, int n) {
        return d128_scaleB_ctxnull(x, n, core);
    }

    /**
     * Returns {@code n * 10^qExp}, with {@code n} the signed coefficient and {@code qExp} the
     * quantum exponent, as {@link Decimal128#fromInt64QExp} does. A {@code qExp} outside
     * -6176..6111 is {@code scaleB} of {@code n}: rounded by this context's direction, with {@code
     * OVERFLOW}, {@code UNDERFLOW} and {@code INEXACT} recorded into this context as {@code scaleB}
     * records them. In range nothing is recorded.
     */
    public Decimal128 fromInt64QExp(long n, int qExp) {
        return d128_fromInt64QExp_ctxnull(n, qExp, core);
    }

    /**
     * {@code x} re-expressed to share {@code other}'s quantum (IEEE {@code quantize}), flag-tracked
     * through this context.
     */
    public Decimal128 quantized(Decimal128 x, Decimal128 to) {
        return d128_quantize_ctx(x, to, core);
    }

    /**
     * {@code x}'s quantum exponent {@code q} (its quantum is {@code 1 * 10^q}). NaN/infinite
     * operands raise {@code INVALID_OPERATION} into this context and return an unspecified
     * sentinel.
     */
    public int quantumExponent(Decimal128 x) {
        return d128_quantumInt_ctxnull(x, core);
    }

    /**
     * {@code x} with trailing zeros stripped (IEEE {@code stripTrailingZeros}),
     * flag-tracked through this context.
     */
    public Decimal128 stripTrailingZeros(Decimal128 x) {
        return d128_stripTrailingZeros_ctx(x, 99, core);
    }

    // ----- Context-receiver minimum / maximum (NaN-propagating and -ignoring) -----
    //
    // Both selection families are flag-tracked here: a signaling-NaN operand raises
    // invalidOperation into this context and yields a quieted NaN, identically for
    // the propagating (minimum/maximum) and NaN-ignoring ("Number") forms. The two
    // families differ only in QUIET-NaN handling — the propagating forms return a
    // NaN, the "Number" forms ignore a single quiet NaN and pick the other operand.
    // The corresponding no-flag ties-to-even forms stay as statics on Decimal128.

    /**
     * The lesser of {@code x} and {@code y}; NaN if either is NaN. Flag-tracked (a signaling NaN
     * raises {@code INVALID_OPERATION}).
     */
    public Decimal128 minimum(Decimal128 x, Decimal128 y) {
        return d128_minimum_ctx(x, y, core);
    }

    /** The greater of {@code x} and {@code y}; NaN if either is NaN. Flag-tracked. */
    public Decimal128 maximum(Decimal128 x, Decimal128 y) {
        return d128_maximum_ctx(x, y, core);
    }

    /** The lesser-magnitude operand; NaN if either is NaN. Flag-tracked. */
    public Decimal128 minimumMagnitude(Decimal128 x, Decimal128 y) {
        return d128_minimumMagnitude_ctx(x, y, core);
    }

    /** The greater-magnitude operand; NaN if either is NaN. Flag-tracked. */
    public Decimal128 maximumMagnitude(Decimal128 x, Decimal128 y) {
        return d128_maximumMagnitude_ctx(x, y, core);
    }

    /** The lesser of {@code x} and {@code y}, ignoring a single NaN operand; flag-tracked. */
    public Decimal128 minimumNumber(Decimal128 x, Decimal128 y) {
        return d128_minimumNumber_ctx(x, y, core);
    }

    /** The greater of {@code x} and {@code y}, ignoring a single NaN operand; flag-tracked. */
    public Decimal128 maximumNumber(Decimal128 x, Decimal128 y) {
        return d128_maximumNumber_ctx(x, y, core);
    }

    /** The lesser-magnitude operand, ignoring a single NaN operand; flag-tracked. */
    public Decimal128 minimumMagnitudeNumber(Decimal128 x, Decimal128 y) {
        return d128_minimumMagnitudeNumber_ctx(x, y, core);
    }

    /** The greater-magnitude operand, ignoring a single NaN operand; flag-tracked. */
    public Decimal128 maximumMagnitudeNumber(Decimal128 x, Decimal128 y) {
        return d128_maximumMagnitudeNumber_ctx(x, y, core);
    }

    // ----- Context-receiver comparison (flag-tracking) -----

    /**
     * The quiet IEEE 754 comparison of {@code a} to {@code b}, recording any raised
     * flag ({@code invalidOperation} on a signaling-NaN operand) into this context.
     * NaN operands yield {@link DecimalComparison#UNORDERED}.
     */
    public DecimalComparison comparePartial(Decimal128 a, Decimal128 b) {
        return decimalComparison(d128_cmp754Quiet_ctx(a, b, core));
    }

    /**
     * The signaling IEEE 754 comparison of {@code a} to {@code b}: *any* NaN operand (quiet or
     * signaling) raises {@code INVALID_OPERATION} into this context. Returns {@code UNORDERED} for
     * NaN.
     */
    public DecimalComparison comparePartialSignaling(Decimal128 a, Decimal128 b) {
        return decimalComparison(d128_cmp754Signaling_ctx(a, b, core));
    }

    // ----- Context-receiver signaling comparison predicates -----
    //
    // The signaling IEEE 754 comparison predicates: any NaN operand (quiet or
    // signaling) raises invalidOperation into this context. Boolean forms of
    // comparePartialSignaling.

    /**
     * {@code true} if {@code a == b}; any NaN operand raises {@code INVALID_OPERATION} into this
     * context.
     */
    public boolean isEqualSignaling(Decimal128 a, Decimal128 b) { return d128_isEqualSignaling_ctx(a, b, core); }
    /**
     * {@code true} if {@code a != b}; any NaN operand raises {@code INVALID_OPERATION} into this
     * context.
     */
    public boolean isNotEqualSignaling(Decimal128 a, Decimal128 b) { return d128_isNotEqualSignaling_ctx(a, b, core); }
    /**
     * {@code true} if {@code a < b}; any NaN operand raises {@code INVALID_OPERATION} into this
     * context.
     */
    public boolean isLessSignaling(Decimal128 a, Decimal128 b) { return d128_isLessSignaling_ctx(a, b, core); }
    /**
     * {@code true} if {@code a <= b}; any NaN operand raises {@code INVALID_OPERATION} into this
     * context.
     */
    public boolean isLessThanOrEqualToSignaling(Decimal128 a, Decimal128 b) { return d128_isLessEqualSignaling_ctx(a, b, core); }
    /**
     * {@code true} if {@code a > b}; any NaN operand raises {@code INVALID_OPERATION} into this
     * context.
     */
    public boolean isGreaterSignaling(Decimal128 a, Decimal128 b) { return d128_isGreaterSignaling_ctx(a, b, core); }
    /**
     * {@code true} if {@code a >= b}; any NaN operand raises {@code INVALID_OPERATION} into this
     * context.
     */
    public boolean isGreaterThanOrEqualToSignaling(Decimal128 a, Decimal128 b) { return d128_isGreaterEqualSignaling_ctx(a, b, core); }
    /**
     * {@code true} if either operand is NaN; any NaN operand raises {@code INVALID_OPERATION} into
     * this context.
     */
    public boolean isUnorderedSignaling(Decimal128 a, Decimal128 b) { return d128_isUnorderedSignaling_ctx(a, b, core); }
    /**
     * {@code true} if NOT({@code a > b}); any NaN operand raises {@code INVALID_OPERATION} into
     * this context.
     */
    public boolean isNotGreaterSignaling(Decimal128 a, Decimal128 b) { return d128_isNotGreaterSignaling_ctx(a, b, core); }
    /**
     * {@code true} if NOT({@code a < b}); any NaN operand raises {@code INVALID_OPERATION} into
     * this context.
     */
    public boolean isNotLessSignaling(Decimal128 a, Decimal128 b) { return d128_isNotLessSignaling_ctx(a, b, core); }
    /**
     * {@code true} if neither operand is NaN; any NaN operand raises {@code INVALID_OPERATION} into
     * this context.
     */
    public boolean isOrderedSignaling(Decimal128 a, Decimal128 b) { return d128_isOrderedSignaling_ctx(a, b, core); }
    /**
     * {@code true} if {@code a > b} or unordered; any NaN operand raises {@code INVALID_OPERATION}
     * into this context.
     */
    public boolean isGreaterUnorderedSignaling(Decimal128 a, Decimal128 b) { return d128_isGreaterUnorderedSignaling_ctx(a, b, core); }
    /**
     * {@code true} if {@code a < b} or unordered; any NaN operand raises {@code INVALID_OPERATION}
     * into this context.
     */
    public boolean isLessUnorderedSignaling(Decimal128 a, Decimal128 b) { return d128_isLessUnorderedSignaling_ctx(a, b, core); }

    // ----- Context-receiver integer conversion -----
    //
    // The direction comes from this context's rounding(); flags accumulate into
    // this context. Mirrors the directed convertToInteger family.

    /**
     * Converts {@code x} to {@code long}, discarding any fraction by this context's {@code
     * rounding}. Raises {@code INVALID_OPERATION} into the context for a NaN/infinite/out-of-range
     * operand; does not raise {@code INEXACT} for a discarded fraction -- use {@code
     * toInt64SignalingInexact} for that.
     */
    public long toInt64(Decimal128 x) {
        switch (rounding) {
            case TIES_TO_EVEN:
                return d128_toInt64TiesToEven_ctxnull(x, core);
            case TIES_TO_AWAY:
                return d128_toInt64TiesToAway_ctxnull(x, core);
            case TOWARD_ZERO:
                return d128_toInt64TowardZero_ctxnull(x, core);
            case TOWARD_POSITIVE:
                return d128_toInt64TowardPositive_ctxnull(x, core);
            case TOWARD_NEGATIVE:
                return d128_toInt64TowardNegative_ctxnull(x, core);
            case AWAY_FROM_ZERO:
            case ROUND_05_UP:
                return d128_toInt64_rnd_ctxnull(x, rounding.code, core);
            default:
                throw new IllegalArgumentException("unknown rounding: " + rounding);
        }
    }

    /**
     * Like {@code toInt64}, but additionally raises {@code INEXACT} into the context when a
     * fractional part is discarded (IEEE convertToIntegerExact).
     */
    public long toInt64SignalingInexact(Decimal128 x) {
        switch (rounding) {
            case TIES_TO_EVEN:
                return d128_toInt64TiesToEvenSignalInexact_ctxnull(x, core);
            case TIES_TO_AWAY:
                return d128_toInt64TiesToAwaySignalInexact_ctxnull(x, core);
            case TOWARD_ZERO:
                return d128_toInt64TowardZeroSignalInexact_ctxnull(x, core);
            case TOWARD_POSITIVE:
                return d128_toInt64TowardPositiveSignalInexact_ctxnull(x, core);
            case TOWARD_NEGATIVE:
                return d128_toInt64TowardNegativeSignalInexact_ctxnull(x, core);
            case AWAY_FROM_ZERO:
            case ROUND_05_UP:
                return d128_toInt64SignalInexact_rnd_ctxnull(x, rounding.code, core);
            default:
                throw new IllegalArgumentException("unknown rounding: " + rounding);
        }
    }
}
