// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java;

import static com.decimal128.java.internal.core.D128ArithAdd.d128_add_rnd;
import static com.decimal128.java.internal.core.D128ArithSub.d128_subtract_rnd;
import static com.decimal128.java.internal.core.D128ArithDiv.d128_divide_rnd;
import static com.decimal128.java.internal.core.D128ArithFma.d128_fma_rnd;
import static com.decimal128.java.internal.core.D128ArithMul.d128_multiply_rnd;
import static com.decimal128.java.internal.core.D128ArithMul.d128_square_rnd;
import static com.decimal128.java.internal.core.D128LogBScaleB.d128_quantize_rnd;
import static com.decimal128.java.internal.core.D128Sqrt.d128_sqrt_rnd;
import static com.decimal128.java.internal.core.D128ToIntegral.d128_roundToIntegral_rnd;
import static com.decimal128.java.internal.math.D128Compound.d128_compound_rnd;
import static com.decimal128.java.internal.math.D128Exp.d128_exp10_rnd;
import static com.decimal128.java.internal.math.D128Exp.d128_exp_rnd;
import static com.decimal128.java.internal.math.D128Log.d128_log_rnd;
import static com.decimal128.java.internal.math.D128Log.d128_log10_rnd;
import static com.decimal128.java.internal.math.D128LogP1ExpM1.d128_logp1_rnd;
import static com.decimal128.java.internal.math.D128LogP1ExpM1.d128_log2p1_rnd;
import static com.decimal128.java.internal.math.D128LogP1ExpM1.d128_log10p1_rnd;
import static com.decimal128.java.internal.math.D128LogP1ExpM1.d128_expm1_rnd;
import static com.decimal128.java.internal.math.D128LogP1ExpM1.d128_exp10m1_rnd;
import static com.decimal128.java.internal.math.D128Pow.d128_pow_rnd;
import static com.decimal128.java.internal.math.D128Exp.d128_exp2_rnd;
import static com.decimal128.java.internal.math.D128Log.d128_log2_rnd;
import static com.decimal128.java.internal.math.D128LogP1ExpM1.d128_exp2m1_rnd;
import static com.decimal128.java.internal.math.D128RSqrt.d128_rSqrt_rnd;
import static com.decimal128.java.internal.math.D128Hypot.d128_hypot_rnd;
import static com.decimal128.java.internal.math.D128Powr.d128_powr_rnd;
import static com.decimal128.java.internal.math.D128Hyperbolic.d128_sinh_rnd;
import static com.decimal128.java.internal.math.D128Hyperbolic.d128_cosh_rnd;
import static com.decimal128.java.internal.math.D128Hyperbolic.d128_tanh_rnd;
import static com.decimal128.java.internal.math.D128Hyperbolic.d128_asinh_rnd;
import static com.decimal128.java.internal.math.D128Hyperbolic.d128_acosh_rnd;
import static com.decimal128.java.internal.math.D128Hyperbolic.d128_atanh_rnd;
import static com.decimal128.java.internal.math.D128Trig.d128_sin_rnd;
import static com.decimal128.java.internal.math.D128Trig.d128_cos_rnd;
import static com.decimal128.java.internal.math.D128Trig.d128_tan_rnd;
import static com.decimal128.java.internal.math.D128TrigPi.d128_sinPi_rnd;
import static com.decimal128.java.internal.math.D128TrigPi.d128_cosPi_rnd;
import static com.decimal128.java.internal.math.D128TrigPi.d128_tanPi_rnd;
import static com.decimal128.java.internal.math.D128InverseTrig.d128_asin_rnd;
import static com.decimal128.java.internal.math.D128InverseTrig.d128_acos_rnd;
import static com.decimal128.java.internal.math.D128InverseTrig.d128_atan_rnd;
import static com.decimal128.java.internal.math.D128InverseTrig.d128_atan2_rnd;
import static com.decimal128.java.internal.math.D128InverseTrig.d128_asinPi_rnd;
import static com.decimal128.java.internal.math.D128InverseTrig.d128_acosPi_rnd;
import static com.decimal128.java.internal.math.D128InverseTrig.d128_atanPi_rnd;
import static com.decimal128.java.internal.math.D128InverseTrig.d128_atan2Pi_rnd;
import static com.decimal128.java.internal.math.D128Pown.d128_pown_rnd;
import static com.decimal128.java.internal.math.D128Rootn.d128_rootn_rnd;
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
import static com.decimal128.java.internal.core.Round.ROUND_TIES_TO_AWAY;
import static com.decimal128.java.internal.core.Round.ROUND_TIES_TO_EVEN;
import static com.decimal128.java.internal.core.Round.ROUND_TOWARD_NEGATIVE;
import static com.decimal128.java.internal.core.Round.ROUND_TOWARD_POSITIVE;
import static com.decimal128.java.internal.core.Round.ROUND_TOWARD_ZERO;
import static com.decimal128.java.internal.core.D128ToIntegral.d128_toInt64_rnd_ctxnull;
import static com.decimal128.java.internal.core.D128ToIntegral.d128_toInt64SignalInexact_rnd_ctxnull;
import com.decimal128.java.internal.core.Round;

/**
 * A rounding direction for inexact results: the five IEEE 754-2019 directions plus two from
 * the General Decimal Arithmetic Specification (GDAS), round-up ({@code AWAY_FROM_ZERO}) and
 * round-05up ({@code ROUND_05_UP}).
 *
 * <p>The wrapper face of the core's {@code Round} codes (CrossPlatformArchitecture.md Section 6.4);
 * the raw values mirror the core ordering exactly.
 */
public enum Rounding {
    /** Round to nearest, ties to even. */
    TIES_TO_EVEN(ROUND_TIES_TO_EVEN),
    /** Round to nearest, ties away from zero. */
    TIES_TO_AWAY(ROUND_TIES_TO_AWAY),
    /** Round toward zero (truncate). */
    TOWARD_ZERO(ROUND_TOWARD_ZERO),
    /** Round toward positive infinity (ceiling). */
    TOWARD_POSITIVE(ROUND_TOWARD_POSITIVE),
    /** Round toward negative infinity (floor). */
    TOWARD_NEGATIVE(ROUND_TOWARD_NEGATIVE),
    /** Round away from zero whenever any discarded digit is nonzero (GDAS round-up). */
    AWAY_FROM_ZERO(Round.ROUND_AWAY_FROM_ZERO),
    /**
     * Round away from zero only when the kept last digit is 0 or 5, otherwise truncate (GDAS
     * round-05up). Rounding at a longer precision this way and then rounding again to a shorter
     * one gives the same result as rounding once, without double rounding.
     */
    ROUND_05_UP(Round.ROUND_05_UP);

    /** The core rounding code this direction maps to (0-6). */
    public final int code;

    Rounding(int code) {
        this.code = code;
    }

    // ----- Arithmetic on the rounding direction (modifier-as-receiver) -----
    //
    // The rounding direction is the receiver; the operands are parameters. Each
    // rounds in this direction and raises no flags (the no-flag counterpart of the
    // DecimalContext arithmetic). See WrapperLayer.md §11. The cores expose a
    // rounding-direction (non-flag) _rnd wrapper form for the whole rounding-bearing
    // family — add/subtract/multiply/divide, quantize, roundToIntegral,
    // convertToInteger, and the §9 math family (sqrt/rSqrt/hypot/fma/square/exp/exp2/
    // exp10/log/log2/log10/pow/powr/pown/rootn/compound/sinh/cosh/tanh/asinh/acosh/atanh/sin/cos/tan/
    // sinPi/cosPi/tanPi/asin/acos/atan/atan2/asinPi/acosPi/atanPi/atan2Pi) — so all of those appear here. The flag-tracking forms
    // live on DecimalContext; the bare ties-to-even forms and operators stay on
    // Decimal128. The ops that do not round (remainder, integerDivide, logB, scaleB,
    // stripTrailingZeros, min/max, comparePartial) are bare + context only.

    /** {@code a + b}, rounded in this direction. */
    public Decimal128 add(Decimal128 a, Decimal128 b) {
        return d128_add_rnd(a, b, code);
    }

    /** {@code a - b}, rounded in this direction. */
    public Decimal128 subtract(Decimal128 a, Decimal128 b) {
        return d128_subtract_rnd(a, b, code);
    }

    /** {@code a * b}, rounded in this direction. */
    public Decimal128 multiply(Decimal128 a, Decimal128 b) {
        return d128_multiply_rnd(a, b, code);
    }

    /** {@code a / b}, rounded in this direction. */
    public Decimal128 divide(Decimal128 a, Decimal128 b) {
        return d128_divide_rnd(a, b, code);
    }

    /**
     * {@code x} re-expressed to share {@code other}'s quantum (IEEE {@code quantize}), rounding the
     * coefficient in this direction. Quiet -- raises no flags.
     */
    public Decimal128 quantized(Decimal128 x, Decimal128 to) {
        return d128_quantize_rnd(x, to, code);
    }

    /**
     * {@code x} rounded to an integral (no fractional digits) in this direction. Quiet -- raises no
     * flags.
     */
    public Decimal128 roundToIntegral(Decimal128 x) {
        return d128_roundToIntegral_rnd(x, code);
    }

    // ----- Math family on the rounding direction (flag-free) -----

    /** The square root of {@code x}, rounded in this direction. */
    public Decimal128 sqrt(Decimal128 x) {
        return d128_sqrt_rnd(x, code);
    }

    /**
     * {@code 1/sqrt(x)} (IEEE 754 {@code rSqrt}), rounded in this direction. Correctly rounded in every rounding
     * direction.
     */
    public Decimal128 rSqrt(Decimal128 x) {
        return d128_rSqrt_rnd(x, code);
    }

    /**
     * {@code sqrt(x^2 + y^2)} (IEEE 754 {@code hypot}), rounded in this direction. Correctly rounded in every
     * rounding direction.
     */
    public Decimal128 hypot(Decimal128 x, Decimal128 y) {
        return d128_hypot_rnd(x, y, code);
    }

    /** {@code a * b + c} (fused multiply-add) with a single rounding in this direction. */
    public Decimal128 fma(Decimal128 a, Decimal128 b, Decimal128 c) {
        return d128_fma_rnd(a, b, c, code);
    }

    /** {@code x^2} ({@code x * x}), rounded in this direction. */
    public Decimal128 square(Decimal128 x) {
        return d128_square_rnd(x, code);
    }

    /**
     * {@code e^x}, rounded in this direction. Correctly rounded in every rounding direction.
     */
    public Decimal128 exp(Decimal128 x) {
        return d128_exp_rnd(x, code);
    }

    /**
     * {@code 10^x}, rounded in this direction. Correctly rounded in every rounding direction.
     */
    public Decimal128 exp10(Decimal128 x) {
        return d128_exp10_rnd(x, code);
    }

    /**
     * {@code 2^x} (IEEE 754 {@code exp2}), rounded in this direction. Correctly rounded in every rounding direction.
     */
    public Decimal128 exp2(Decimal128 x) {
        return d128_exp2_rnd(x, code);
    }

    /**
     * {@code ln x}, rounded in this direction. Correctly rounded in every rounding direction.
     */
    public Decimal128 log(Decimal128 x) {
        return d128_log_rnd(x, code);
    }

    /**
     * {@code log10 x}, rounded in this direction. Correctly rounded in every rounding direction.
     */
    public Decimal128 log10(Decimal128 x) {
        return d128_log10_rnd(x, code);
    }

    /**
     * {@code log2 x} (IEEE 754 {@code log2}), rounded in this direction. Correctly rounded in every rounding direction.
     */
    public Decimal128 log2(Decimal128 x) {
        return d128_log2_rnd(x, code);
    }

    /**
     * {@code ln(1 + x)}, rounded in this direction. Correctly rounded in every rounding direction.
     */
    public Decimal128 logp1(Decimal128 x) {
        return d128_logp1_rnd(x, code);
    }

    /**
     * {@code log2(1 + x)}, rounded in this direction. Correctly rounded in every rounding
     * direction.
     */
    public Decimal128 log2p1(Decimal128 x) {
        return d128_log2p1_rnd(x, code);
    }

    /**
     * {@code log10(1 + x)}, rounded in this direction. Correctly rounded in every rounding
     * direction.
     */
    public Decimal128 log10p1(Decimal128 x) {
        return d128_log10p1_rnd(x, code);
    }

    /**
     * {@code e^x - 1}, rounded in this direction. Correctly rounded in every rounding direction.
     */
    public Decimal128 expm1(Decimal128 x) {
        return d128_expm1_rnd(x, code);
    }

    /**
     * {@code 10^x - 1}, rounded in this direction. Correctly rounded in every rounding direction.
     */
    public Decimal128 exp10m1(Decimal128 x) {
        return d128_exp10m1_rnd(x, code);
    }

    /**
     * {@code 2^x - 1} (IEEE 754 {@code exp2m1}), rounded in this direction. Correctly rounded in every rounding
     * direction.
     */
    public Decimal128 exp2m1(Decimal128 x) {
        return d128_exp2m1_rnd(x, code);
    }

    /**
     * {@code sinh x} (IEEE 754 {@code sinh}), rounded in this direction. Correctly rounded in every rounding direction.
     */
    public Decimal128 sinh(Decimal128 x) {
        return d128_sinh_rnd(x, code);
    }

    /**
     * {@code cosh x} (IEEE 754 {@code cosh}), rounded in this direction. Correctly rounded in every rounding direction.
     */
    public Decimal128 cosh(Decimal128 x) {
        return d128_cosh_rnd(x, code);
    }

    /**
     * {@code tanh x} (IEEE 754 {@code tanh}), rounded in this direction. Correctly rounded in every rounding direction.
     */
    public Decimal128 tanh(Decimal128 x) {
        return d128_tanh_rnd(x, code);
    }

    /**
     * {@code asinh x} (IEEE 754 {@code asinh}), rounded in this direction. Correctly rounded in every rounding direction.
     */
    public Decimal128 asinh(Decimal128 x) {
        return d128_asinh_rnd(x, code);
    }

    /**
     * {@code acosh x} (IEEE 754 {@code acosh}), rounded in this direction. Correctly rounded in every rounding direction.
     */
    public Decimal128 acosh(Decimal128 x) {
        return d128_acosh_rnd(x, code);
    }

    /**
     * {@code atanh x} (IEEE 754 {@code atanh}), rounded in this direction. Correctly rounded in every rounding direction.
     */
    public Decimal128 atanh(Decimal128 x) {
        return d128_atanh_rnd(x, code);
    }

    /**
     * {@code sin x} (IEEE 754 {@code sin}), rounded in this direction. Correctly rounded in every rounding direction.
     */
    public Decimal128 sin(Decimal128 x) {
        return d128_sin_rnd(x, code);
    }

    /**
     * {@code cos x} (IEEE 754 {@code cos}), rounded in this direction. Correctly rounded in every rounding direction.
     */
    public Decimal128 cos(Decimal128 x) {
        return d128_cos_rnd(x, code);
    }

    /**
     * {@code tan x} (IEEE 754 {@code tan}), rounded in this direction. Correctly rounded in every rounding direction.
     */
    public Decimal128 tan(Decimal128 x) {
        return d128_tan_rnd(x, code);
    }

    /**
     * {@code sin pi x} (IEEE 754 {@code sinPi}), rounded in this direction. Correctly rounded in every rounding direction.
     */
    public Decimal128 sinPi(Decimal128 x) {
        return d128_sinPi_rnd(x, code);
    }

    /**
     * {@code cos pi x} (IEEE 754 {@code cosPi}), rounded in this direction. Correctly rounded in every rounding direction.
     */
    public Decimal128 cosPi(Decimal128 x) {
        return d128_cosPi_rnd(x, code);
    }

    /**
     * {@code tan pi x} (IEEE 754 {@code tanPi}), rounded in this direction. Correctly rounded in every rounding direction.
     */
    public Decimal128 tanPi(Decimal128 x) {
        return d128_tanPi_rnd(x, code);
    }

    /**
     * {@code asin x} (IEEE 754 {@code asin}), rounded in this direction. Correctly rounded in every rounding direction.
     */
    public Decimal128 asin(Decimal128 x) {
        return d128_asin_rnd(x, code);
    }

    /**
     * {@code acos x} (IEEE 754 {@code acos}), rounded in this direction. Correctly rounded in every rounding direction.
     */
    public Decimal128 acos(Decimal128 x) {
        return d128_acos_rnd(x, code);
    }

    /**
     * {@code atan x} (IEEE 754 {@code atan}), rounded in this direction. Correctly rounded in every rounding direction.
     */
    public Decimal128 atan(Decimal128 x) {
        return d128_atan_rnd(x, code);
    }

    /**
     * {@code atan2(y, x)} (IEEE 754 {@code atan2}), rounded in this direction. Correctly rounded in every rounding direction.
     */
    public Decimal128 atan2(Decimal128 y, Decimal128 x) {
        return d128_atan2_rnd(y, x, code);
    }

    /**
     * {@code asin(x) / pi} (IEEE 754 {@code asinPi}), rounded in this direction. Correctly rounded in every rounding direction.
     */
    public Decimal128 asinPi(Decimal128 x) {
        return d128_asinPi_rnd(x, code);
    }

    /**
     * {@code acos(x) / pi} (IEEE 754 {@code acosPi}), rounded in this direction. Correctly rounded in every rounding direction.
     */
    public Decimal128 acosPi(Decimal128 x) {
        return d128_acosPi_rnd(x, code);
    }

    /**
     * {@code atan(x) / pi} (IEEE 754 {@code atanPi}), rounded in this direction. Correctly rounded in every rounding direction.
     */
    public Decimal128 atanPi(Decimal128 x) {
        return d128_atanPi_rnd(x, code);
    }

    /**
     * {@code atan2(y, x) / pi} (IEEE 754 {@code atan2Pi}), rounded in this direction. Correctly rounded in every rounding direction.
     */
    public Decimal128 atan2Pi(Decimal128 y, Decimal128 x) {
        return d128_atan2Pi_rnd(y, x, code);
    }

    /**
     * {@code x^n} for an integer power {@code n} (IEEE 754 {@code pown}), rounded in this
     * direction. Correctly rounded in every rounding direction.
     */
    public Decimal128 pown(Decimal128 x, int n) {
        return d128_pown_rnd(x, n, code);
    }

    /**
     * {@code x^exponent} for a decimal power {@code exponent} (IEEE 754 {@code pow}), rounded in
     * this direction. Correctly rounded in every rounding direction.
     */
    public Decimal128 pow(Decimal128 x, Decimal128 exponent) {
        return d128_pow_rnd(x, exponent, code);
    }

    /**
     * {@code x^exponent} as {@code exp(exponent * ln(x))} (IEEE 754 {@code powr}), rounded in this direction. A
     * negative {@code x} is invalid. Correctly rounded in every rounding direction.
     */
    public Decimal128 powr(Decimal128 x, Decimal128 exponent) {
        return d128_powr_rnd(x, exponent, code);
    }

    /**
     * The {@code n}th root of {@code x} (IEEE 754 {@code rootn}), rounded in this direction.
     * Correctly rounded in every rounding direction.
     */
    public Decimal128 rootn(Decimal128 x, int n) {
        return d128_rootn_rnd(x, n, code);
    }

    /** {@code (1 + x)^n} (IEEE 754 {@code compound}), rounded in this direction. */
    public Decimal128 compound(Decimal128 x, int times) {
        return d128_compound_rnd(x, times, code);
    }

    /**
     * Converts {@code x} to {@code long}, discarding any fraction in this
     * direction, with no flag tracking. A NaN/infinite/out-of-range operand
     * returns an unspecified sentinel.
     */
    public long toInt64(Decimal128 x) {
        switch (this) {
            case TIES_TO_EVEN:
                return d128_toInt64TiesToEven_ctxnull(x, null);
            case TIES_TO_AWAY:
                return d128_toInt64TiesToAway_ctxnull(x, null);
            case TOWARD_ZERO:
                return d128_toInt64TowardZero_ctxnull(x, null);
            case TOWARD_POSITIVE:
                return d128_toInt64TowardPositive_ctxnull(x, null);
            case TOWARD_NEGATIVE:
                return d128_toInt64TowardNegative_ctxnull(x, null);
            case AWAY_FROM_ZERO:
            case ROUND_05_UP:
                return d128_toInt64_rnd_ctxnull(x, code, null);
            default:
                throw new IllegalArgumentException("unknown rounding: " + this);
        }
    }

    /**
     * Like {@code toInt64}, but the signaling form (IEEE convertToIntegerExact). Without a context
     * there is no sink, so the {@code INEXACT} signal is dropped; use {@code
     * DecimalContext.toInt64SignalingInexact} to capture it.
     */
    public long toInt64SignalingInexact(Decimal128 x) {
        switch (this) {
            case TIES_TO_EVEN:
                return d128_toInt64TiesToEvenSignalInexact_ctxnull(x, null);
            case TIES_TO_AWAY:
                return d128_toInt64TiesToAwaySignalInexact_ctxnull(x, null);
            case TOWARD_ZERO:
                return d128_toInt64TowardZeroSignalInexact_ctxnull(x, null);
            case TOWARD_POSITIVE:
                return d128_toInt64TowardPositiveSignalInexact_ctxnull(x, null);
            case TOWARD_NEGATIVE:
                return d128_toInt64TowardNegativeSignalInexact_ctxnull(x, null);
            case AWAY_FROM_ZERO:
            case ROUND_05_UP:
                return d128_toInt64SignalInexact_rnd_ctxnull(x, code, null);
            default:
                throw new IllegalArgumentException("unknown rounding: " + this);
        }
    }
}
