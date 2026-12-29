// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java;

import static com.decimal128.java.internal.primitive.CalcBitLenDigitLen.bitLen_int_128;
import static com.decimal128.java.internal.primitive.CalcBitLenDigitLen.digitLen_int_128;
import static com.decimal128.java.internal.primitive.CalcBitLenDigitLen.digitLen_int_128_withBitLen;
import static com.decimal128.java.internal.primitive.Tier0.ushr_64_64;
import static com.decimal128.java.internal.primitive.U128Arith.fromLoHi_128_64x64;
import static com.decimal128.java.internal.primitive.U128Arith.isZero_bool_128;
import static com.decimal128.java.internal.primitive.PrimitiveTables.cmp_int_128x128_pow10;
import static com.decimal128.java.internal.primitive.PrimitiveTables.isLt_pow10_34_bool_128;
import static com.decimal128.java.internal.primitive.Verify.verify;

import com.decimal128.java.internal.primitive.U128;
import java.util.Objects;
import static com.decimal128.java.internal.core.Comparison754.CMP754_EQ;
import static com.decimal128.java.internal.core.Comparison754.CMP754_GT;
import static com.decimal128.java.internal.core.Comparison754.CMP754_LT;
import static com.decimal128.java.internal.core.D128ArithAdd.d128_add_tte;
import static com.decimal128.java.internal.core.D128ArithSub.d128_subtract_tte;
import static com.decimal128.java.internal.core.D128ArithCompare.d128_cmp754Quiet;
import static com.decimal128.java.internal.core.D128ArithCompare.d128_isEqual;
import static com.decimal128.java.internal.core.D128HashKey.d128_hash64;
import static com.decimal128.java.internal.core.D128ArithCompare.d128_isGreater;
import static com.decimal128.java.internal.core.D128ArithCompare.d128_isGreaterEqual;
import static com.decimal128.java.internal.core.D128ArithCompare.d128_isGreaterUnordered;
import static com.decimal128.java.internal.core.D128ArithCompare.d128_isLess;
import static com.decimal128.java.internal.core.D128ArithCompare.d128_isLessEqual;
import static com.decimal128.java.internal.core.D128ArithCompare.d128_isLessUnordered;
import static com.decimal128.java.internal.core.D128ArithCompare.d128_isNotEqual;
import static com.decimal128.java.internal.core.D128ArithCompare.d128_isNotGreater;
import static com.decimal128.java.internal.core.D128ArithCompare.d128_isNotLess;
import static com.decimal128.java.internal.core.D128ArithCompare.d128_isOrdered;
import static com.decimal128.java.internal.core.D128ArithCompare.d128_isUnordered;
import static com.decimal128.java.internal.core.D128ArithDiv.d128_divideInteger;
import static com.decimal128.java.internal.core.D128ArithDiv.d128_divide_tte;
import static com.decimal128.java.internal.core.D128ArithDiv.d128_remainderNear;
import static com.decimal128.java.internal.core.D128ArithDiv.d128_remainderTrunc;
import static com.decimal128.java.internal.core.D128ArithFma.d128_fma_tte;
import static com.decimal128.java.internal.core.D128ArithMul.d128_multiply_tte;
import static com.decimal128.java.internal.core.D128ArithMul.d128_square_tte;
import static com.decimal128.java.internal.math.D128Exp.d128_exp10_tte;
import static com.decimal128.java.internal.math.D128Exp.d128_exp_tte;
import static com.decimal128.java.internal.math.D128Log.d128_log_tte;
import static com.decimal128.java.internal.math.D128Log.d128_log10_tte;
import static com.decimal128.java.internal.math.D128LogP1ExpM1.d128_logp1_tte;
import static com.decimal128.java.internal.math.D128LogP1ExpM1.d128_log2p1_tte;
import static com.decimal128.java.internal.math.D128LogP1ExpM1.d128_log10p1_tte;
import static com.decimal128.java.internal.math.D128LogP1ExpM1.d128_expm1_tte;
import static com.decimal128.java.internal.math.D128LogP1ExpM1.d128_exp10m1_tte;
import static com.decimal128.java.internal.core.D128LogBScaleB.d128_isSameQuantum;
import static com.decimal128.java.internal.core.D128LogBScaleB.d128_logB_ctxnull;
import static com.decimal128.java.internal.core.D128LogBScaleB.d128_quantize_tte;
import static com.decimal128.java.internal.core.D128LogBScaleB.d128_quantumInt_ctxnull;
import static com.decimal128.java.internal.core.D128LogBScaleB.d128_fromInt64QExp_ctxnull;
import static com.decimal128.java.internal.core.D128LogBScaleB.d128_scaleB_ctxnull;
import static com.decimal128.java.internal.core.D128MinMax.d128_maximum;
import static com.decimal128.java.internal.core.D128MinMax.d128_maximumMagnitude;
import static com.decimal128.java.internal.core.D128MinMax.d128_maximumMagnitudeNumber;
import static com.decimal128.java.internal.core.D128MinMax.d128_maximumNumber;
import static com.decimal128.java.internal.core.D128MinMax.d128_minimum;
import static com.decimal128.java.internal.core.D128MinMax.d128_minimumMagnitude;
import static com.decimal128.java.internal.core.D128MinMax.d128_minimumMagnitudeNumber;
import static com.decimal128.java.internal.core.D128MinMax.d128_minimumNumber;
import static com.decimal128.java.internal.core.D128NextUpDown.d128_nextDown_ctxnull;
import static com.decimal128.java.internal.core.D128NextUpDown.d128_nextUp_ctxnull;
import static com.decimal128.java.internal.core.D128NonComputational.d128_abs;
import static com.decimal128.java.internal.core.D128NonComputational.d128_copySign;
import static com.decimal128.java.internal.core.D128NonComputational.d128_negate;
import static com.decimal128.java.internal.core.D128Parse.d128_parse;
import static com.decimal128.java.internal.core.D128Parse.d128_parseOrNaN;
import static com.decimal128.java.internal.math.D128Compound.d128_compound_tte;
import static com.decimal128.java.internal.math.D128Pow.d128_pow_tte;
import static com.decimal128.java.internal.math.D128Exp.d128_exp2_tte;
import static com.decimal128.java.internal.math.D128Log.d128_log2_tte;
import static com.decimal128.java.internal.math.D128LogP1ExpM1.d128_exp2m1_tte;
import static com.decimal128.java.internal.math.D128RSqrt.d128_rSqrt_tte;
import static com.decimal128.java.internal.math.D128Hypot.d128_hypot_tte;
import static com.decimal128.java.internal.math.D128Powr.d128_powr_tte;
import static com.decimal128.java.internal.math.D128Hyperbolic.d128_sinh_tte;
import static com.decimal128.java.internal.math.D128Hyperbolic.d128_cosh_tte;
import static com.decimal128.java.internal.math.D128Hyperbolic.d128_tanh_tte;
import static com.decimal128.java.internal.math.D128Hyperbolic.d128_asinh_tte;
import static com.decimal128.java.internal.math.D128Hyperbolic.d128_acosh_tte;
import static com.decimal128.java.internal.math.D128Hyperbolic.d128_atanh_tte;
import static com.decimal128.java.internal.math.D128Trig.d128_sin_tte;
import static com.decimal128.java.internal.math.D128Trig.d128_cos_tte;
import static com.decimal128.java.internal.math.D128Trig.d128_tan_tte;
import static com.decimal128.java.internal.math.D128TrigPi.d128_sinPi_tte;
import static com.decimal128.java.internal.math.D128TrigPi.d128_cosPi_tte;
import static com.decimal128.java.internal.math.D128TrigPi.d128_tanPi_tte;
import static com.decimal128.java.internal.math.D128InverseTrig.d128_asin_tte;
import static com.decimal128.java.internal.math.D128InverseTrig.d128_acos_tte;
import static com.decimal128.java.internal.math.D128InverseTrig.d128_atan_tte;
import static com.decimal128.java.internal.math.D128InverseTrig.d128_atan2_tte;
import static com.decimal128.java.internal.math.D128InverseTrig.d128_asinPi_tte;
import static com.decimal128.java.internal.math.D128InverseTrig.d128_acosPi_tte;
import static com.decimal128.java.internal.math.D128InverseTrig.d128_atanPi_tte;
import static com.decimal128.java.internal.math.D128InverseTrig.d128_atan2Pi_tte;
import static com.decimal128.java.internal.math.D128Rootn.d128_rootn_tte;
import static com.decimal128.java.internal.math.D128Pown.d128_pown_tte;
import static com.decimal128.java.internal.print.D128Print.FORMAT_AUTO;
import static com.decimal128.java.internal.print.D128Print.FORMAT_INTO_ROOM;
import static com.decimal128.java.internal.print.D128Print.d128_format;
import static com.decimal128.java.internal.print.D128Print.d128_formatInto;
import static com.decimal128.java.internal.interchange.D128CodecBid.d128_from_bid128;
import static com.decimal128.java.internal.interchange.D128CodecBid.d128_from_bid64;
import static com.decimal128.java.internal.interchange.D128CodecBid.d128_to_bid128;
import static com.decimal128.java.internal.interchange.D128CodecDpd.d128_from_dpd128;
import static com.decimal128.java.internal.interchange.D128CodecDpd.d128_from_dpd64;
import static com.decimal128.java.internal.interchange.D128CodecDpd.d128_to_dpd128;
import static com.decimal128.java.internal.core.D128Sqrt.d128_sqrt_tte;
import static com.decimal128.java.internal.core.D128StripTrailingZeros.d128_stripTrailingZeros;
import static com.decimal128.java.internal.core.D128ToIntegral.d128_roundToIntegral_rnd;
import static com.decimal128.java.internal.core.D128ToIntegral.d128_roundToIntegralTowardZero;
import static com.decimal128.java.internal.core.D128ToIntegral.d128_fitsInt64;
import static com.decimal128.java.internal.core.D128ToIntegral.d128_toInt64TowardZero_ctxnull;
import static com.decimal128.java.internal.core.D128TotalOrder.d128_isTotallyOrdered;
import static com.decimal128.java.internal.core.D128TotalOrder.d128_isTotallyOrderedMag;

/*
This file holds the D128 value type, its field accessors, the classification
predicates, and the finite and non-finite factories.

Layout (UBD.md Section 3.2), two 64-bit limbs:
  ubdHi64 bits 63..50: qExp (14-bit two's complement, unbiased)
  ubdHi64 bit  49:     sign
  ubdHi64 bits 48..0:  coeffHi49 (coefficient bits 112..64)
  ubdLo64 bits 63..0:  coefficient bits 63..0
Finite values have qExp in -6176..6111 and coefficient < 10^34.

Non-finite values are coded in qExp values above the finite range:
  INF:  qExp == 7168         ushr_64_64(ubdHi64, 59) == 14
  QNAN: qExp in 7680..7683   ushr_64_64(ubdHi64, 58) == 30
  SNAN: qExp in 7936..7939   ushr_64_64(ubdHi64, 58) == 31
  any non-finite:            ushr_64_64(ubdHi64, 60) == 7
ubdHi64 bit 58 is the signaling bit. The sign of INF and NAN is the
ordinary sign bit (bit 49).

Every non-finite value has NON_FINITE_BIAS (0x1_F000_0000_0000, i.e.
0x1F << 44) added to coeffHi49, so its coefficient is >= 0x1F << 108
(about 1.006e34), which is > 10^34 (coeffHi49 of 10^34 is
0x1_ED09_BEAD_87C0). Two consequences:
  - If a fast-path sum of two coefficients fits in 112 bits, both
    operands are finite.
  - No non-finite value has a zero coefficient, so coeff == 0 implies
    zero.

INF has no payload; its coefficient is exactly 0x1F << 108
(ubdHi64 = 0x7001_F000_0000_0000 for +INF, 0x7003_F000_0000_0000 for -INF).

NAN payloads of up to 33 digits (< 10^33, so 110 bits; see d128_nan_64x64)
are split three ways:
  payload bits 63..0:    ubdLo64
  payload bits 107..64:  added to NON_FINITE_BIAS in coeffHi49
  payload bits 109..108: qExp bits 1..0 (ubdHi64 bits 51..50), the payloadQBits
so a NAN's qExp is 7680 (QNAN) or 7936 (SNAN) plus its payloadQBits.
*/

/**
 * An IEEE 754-2019 decimal128 floating-point value.
 *
 * <p>{@code Decimal128} is the public face of the library: it wraps the internal engine value and
 * adapts it to the language's conventions.
 *
 * <p>The bare arithmetic operations ({@code + - * /}) round ties-to-even with no flag tracking. For
 * an explicit rounding direction use the {@code Rounding} methods; to also record IEEE 754
 * exception flags use the {@code DecimalContext} methods.
 *
 * <p>{@code Decimal128} is a value class (JEP 401, preview) and has no identity. Three
 * equalities apply: {@link #isEqual} is IEEE 754 equality; {@link #equals} is key equality
 * (IEEE equality, except every NaN equals every NaN); {@code ==} is representation equality
 * (the same 128 bits), so {@code 1.0 == 1.00}, {@code +0 == -0} and two NaNs with different
 * payloads are all {@code false} under {@code ==}.
 */
public value class Decimal128 {

    // Java: Decimal128 is the value itself -- it holds the 128-bit datum directly as
    // two longs (ubdLo64/ubdHi64) and its methods dispatch to the package-internal
    // d128_* engine in com.decimal128.java.internal.*. Java has no operator
    // overloading, so the bare arithmetic is named methods (add, subtract, multiply,
    // divide). IEEE comparison is exposed through named methods (isEqual, isLess,
    // comparePartial) rather than equals/compareTo, which cannot honor IEEE NaN
    // semantics lawfully. equals is key equality -- IEEE equality, except that
    // every NaN equals every NaN -- and hashCode hashes the same canonical key, so
    // both obey the Object contract (WrapperLayer.md §4.2). Comparable is not
    // implemented.

    // UBD representation (UBD.md §3.2), stored as dword limbs. The field list —
    // names, types, declaration order (lo first, per D23/D24) — is the uniform
    // cross-platform surface: a JVM Decimal128 is two longs with these names. Swift's
    // value-type struct is a Valhalla value class here (JEP 401, preview): no
    // identity, immutable and value-returned. The JIT returns it in registers across
    // calls, with no allocation; it is NOT flattened into arrays or fields (a
    // nullable 128-bit value class does not fit an atomic flat slot), so a stored
    // Decimal128 is a heap-buffered box of 40 bytes.
    //
    // `==` on a value class is substitutability: same 128 bits. It distinguishes
    // cohort members (1.0 vs 1.00), +0 vs -0, and NaN sign/signaling/payload, and
    // cannot be overridden. Use isEqual for IEEE equality and equals for key equality.

    // The 128-bit UBD datum (UBD.md §3.2), two dword limbs, lo first. The raw
    // layout is PRIVATE: the internal.* engine reaches it only through the
    // public-static bit-accessors below (d128_ubdLo64/d128_ubdHi64/d128_hi49/…) and
    // the raw (lo, hi) constructor. Those accessor FUNCTIONS are technically visible
    // on the classpath (Java has no cross-package `package` access), but the field
    // layout itself is sealed — and module-info hides the engine that calls them.
    private final long ubdLo64;
    private final long ubdHi64;

    public Decimal128(long ubdLo64, long ubdHi64) {
        this.ubdLo64 = ubdLo64;
        this.ubdHi64 = ubdHi64;
    }

    public Decimal128(long qExpAndSignBit, U128 coeff) {
        verify("", () -> ushr_64_64(qExpAndSignBit, 15) == 0);
        verify("", () -> isLt_pow10_34_bool_128(coeff.dw0, coeff.dw1));
        // coeff < 10^34 < 2^113, so coeff.dw1 < 2^49 and the qExp/sign bits land
        // clear of it.
        this.ubdLo64 = coeff.dw0;
        this.ubdHi64 = (qExpAndSignBit << 49) | coeff.dw1;
    }

    public Decimal128(boolean sign, int qExp, U128 coeff) {
        if (qExp < -6176 || qExp > 6111) {
            System.out.println("out of range qExp:" + qExp);
            System.out.println("kilroy was here!");
        }
        verify("", () -> qExp >= -6176 && qExp <= 6111);
        verify("", () -> isLt_pow10_34_bool_128(coeff.dw0, coeff.dw1));
        long qExpAndSignBit = ((long) qExp << 50) | ((long) ((sign) ? 1 : 0) << 49);
        this.ubdLo64 = coeff.dw0;
        this.ubdHi64 = qExpAndSignBit | coeff.dw1;
    }

    /** Creates a value exactly equal to the given integer. */
    public Decimal128(long value) {
        // Mirrors Swift init(_ value: Int); the single long arg is distinct from the
        // two-arg raw (ubdLo64, ubdHi64) constructor. The branchless form (vs.
        // -value) is well-defined at Long.MIN_VALUE.
        long mask = value >> 63;
        this.ubdLo64 = (value ^ mask) - mask;   // |value|, MIN_VALUE-safe
        this.ubdHi64 = mask & (1L << 49);        // sign bit when negative
    }

    /** Creates a value exactly equal to the given 32-bit integer. */
    public Decimal128(int value) {
        this((long) value);
    }

    /**
     * Returns {@code n * 10^qExp}, with {@code n} the signed coefficient and {@code qExp} the
     * quantum exponent: {@code fromInt64QExp(1234, -2)} is 12.34 with quantum 0.01. A {@code
     * DECIMAL(p, s)} column gives {@code qExp = -s}. For a {@code qExp} in -6176..6111 the result is
     * exact and keeps {@code qExp} as its quantum; outside that range it is {@link #scaleB} of
     * {@code n}, ties to even, with no flag tracking. A zero {@code n} gives +0. For flag tracking
     * and other rounding directions use {@link DecimalContext#fromInt64QExp}.
     */
    public static Decimal128 fromInt64QExp(long n, int qExp) {
        return d128_fromInt64QExp_ctxnull(n, qExp, null);
    }

    // ----- Field accessors -----

    /** The low 64 bits of the raw UBD datum (the {@code ubdLo64} limb). */
    public static long d128_ubdLo64(Decimal128 x) {
        return x.ubdLo64;
    }

    /** The high 64 bits of the raw UBD datum (qExp/sign packed over coeffHi49). */
    public static long d128_ubdHi64(Decimal128 x) {
        return x.ubdHi64;
    }

    public static long d128_hi49(Decimal128 x) {
        return x.ubdHi64 & ((1L << 49) - 1);
    }

    public static int d128_signBit(Decimal128 x) {
        return ((int) ushr_64_64(x.ubdHi64, 49)) & 1;
    }

    public static boolean d128_signFlag(Decimal128 x) {
        return d128_signBit(x) != 0;
    }

    public static int d128_signMask(Decimal128 x) {
        return (int) ((x.ubdHi64 << 14) >> 63);
    }

    // The encoded exponent (quantum) of a finite x.
    public static int d128_qExp(Decimal128 x) {
        return (int) (x.ubdHi64 >> 50);
    }

    public static long d128_qExpAndSignBit(Decimal128 x) {
        return ushr_64_64(x.ubdHi64, 49);
    }

    // The coefficient as a U128.
    public static U128 d128_u128(Decimal128 x) {
        // The coefficient: ubdLo64 plus the masked coeffHi49 (UBD.md §3.5).
        return fromLoHi_128_64x64(x.ubdLo64, d128_hi49(x));
    }

    // ----- Lengths and scientific exponent -----

    public static int d128_bitLen(Decimal128 x) {
        return bitLen_int_128(x.ubdLo64, d128_hi49(x));
    }

    public static int d128_digitLen(Decimal128 x) {
        return digitLen_int_128(x.ubdLo64, d128_hi49(x));
    }

    public static int d128_sciExp(Decimal128 x) {
        int digitLen = d128_digitLen(x);
        return d128_qExp(x) + digitLen + (-digitLen >> 63);
    }

    // ----- Predicates -----

    public static boolean d128_isSignMinus(Decimal128 x) {
        return d128_signFlag(x);
    }

    // Whether `x` is infinite or NaN.
    public static boolean d128_isNotFinite(Decimal128 x) {
        return ushr_64_64(x.ubdHi64, 60) == 7;
    }

    public static boolean d128_isFinite(Decimal128 x) {
        long hi64 = x.ubdHi64;
        long top4 = ushr_64_64(hi64, 60);
        return top4 != 7;
    }

    // Whether `x` is zero: a finite value whose coefficient is zero.
    public static boolean d128_isZero(Decimal128 x) {
        return ((x.ubdHi64 << 15) | x.ubdLo64) == 0;
    }

    public static boolean d128_isNotZero(Decimal128 x) {
        return ((x.ubdHi64 << 15) | x.ubdLo64) != 0;
    }

    public static boolean d128_isFiniteNonzero(Decimal128 x) {
        return d128_isFinite(x) && !d128_isZero(x);
    }

    public static boolean d128_isInfinite(Decimal128 x) {
        return ushr_64_64(x.ubdHi64, 59) == 14;
    }

    public static boolean d128_isNaN(Decimal128 x) {
        return ushr_64_64(x.ubdHi64, 59) == 15;
    }

    public static boolean d128_isNotNaN(Decimal128 x) {
        return ushr_64_64(x.ubdHi64, 59) != 15;
    }

    public static boolean d128_isQuietNaN(Decimal128 x) {
        return ushr_64_64(x.ubdHi64, 58) == 30;
    }

    public static boolean d128_isSignaling(Decimal128 x) {
        return ushr_64_64(x.ubdHi64, 58) == 31;
    }

    public static boolean d128_isNotSignaling(Decimal128 x) {
        return ushr_64_64(x.ubdHi64, 58) != 31;
    }

    public static boolean d128_isSubnormal(Decimal128 x) {
        return d128_isFiniteNonzero(x) && d128_sciExp(x) < -6143;
    }

    public static boolean d128_isNormal(Decimal128 x) {
        return d128_isFiniteNonzero(x) && d128_sciExp(x) >= -6143;
    }

    // Whether x is a canonical encoding (IEEE 754-2019 Section 3.5.2).
    public static boolean d128_isCanonical(Decimal128 x) {
        return true;
    }

    public static boolean d128_bothFinite(Decimal128 x, Decimal128 y) {
        return d128_isFinite(x) && d128_isFinite(y);
    }

    // IEEE 754-2019 §5.7.2 class codes returned by d128_ieeeClass. These are the
    // canonical package-boundary values (matching Intel bid128_class 0-9).
    public static final int CLASS_SIGNALING_NAN = 0;
    public static final int CLASS_QUIET_NAN = 1;
    public static final int CLASS_NEGATIVE_INFINITY = 2;
    public static final int CLASS_NEGATIVE_NORMAL = 3;
    public static final int CLASS_NEGATIVE_SUBNORMAL = 4;
    public static final int CLASS_NEGATIVE_ZERO = 5;
    public static final int CLASS_POSITIVE_ZERO = 6;
    public static final int CLASS_POSITIVE_SUBNORMAL = 7;
    public static final int CLASS_POSITIVE_NORMAL = 8;
    public static final int CLASS_POSITIVE_INFINITY = 9;

    public static int d128_ieeeClass(Decimal128 x) {
        if (d128_isSignaling(x)) {
            return CLASS_SIGNALING_NAN;
        }
        if (d128_isQuietNaN(x)) {
            return CLASS_QUIET_NAN;
        }
        if (d128_isInfinite(x)) {
            return (d128_isSignMinus(x)) ? CLASS_NEGATIVE_INFINITY : CLASS_POSITIVE_INFINITY;
        }
        if (d128_isZero(x)) {
            return (d128_isSignMinus(x)) ? CLASS_NEGATIVE_ZERO : CLASS_POSITIVE_ZERO;
        }
        if (d128_isSubnormal(x)) {
            return (d128_isSignMinus(x)) ? CLASS_NEGATIVE_SUBNORMAL : CLASS_POSITIVE_SUBNORMAL;
        }
        return (d128_isSignMinus(x)) ? CLASS_NEGATIVE_NORMAL : CLASS_POSITIVE_NORMAL;
    }

    // ----- Non-finite factories -----

    private static final long D128_NON_FINITE_BIAS = 0x1_F000_0000_0000L;
    private static final long D128_INF_HI64 = 14L << 59;
    private static final long D128_NAN_HI64 = 15L << 59;

    public static Decimal128 d128_infinity(boolean sign) {
        long signBit = ((sign) ? 1L : 0L) << 49;
        return new Decimal128(0, D128_INF_HI64 | signBit | D128_NON_FINITE_BIAS);
    }

    public static Decimal128 d128_nan_64x64(boolean sign, boolean signaling, long payloadDw0, long payloadDw1) {
        long payload110Lo;
        long payload110Hi;
        if (cmp_int_128x128_pow10(payloadDw0, payloadDw1, 33) >= 0) {
            payload110Lo = 0;
            payload110Hi = 0;
        } else {
            payload110Lo = payloadDw0;
            payload110Hi = payloadDw1;
        }
        long payloadLo64 = payload110Lo;
        long payloadHi46 = payload110Hi;
        long payloadHi2 = ushr_64_64(payloadHi46, 44);
        long payloadMid44 = payloadHi46 & ((1L << 44) - 1);
        long payloadMid44Biased = D128_NON_FINITE_BIAS + payloadMid44;
        verify("", () -> payloadMid44Biased < (1L << 49));
        long signBit = ((sign) ? 1L : 0L) << 49;
        long payloadQBits = payloadHi2 << 50;
        long snanBit = ((signaling) ? 1L : 0L) << 58;
        long ubdHi = D128_NAN_HI64 | snanBit | payloadQBits | signBit | payloadMid44Biased;
        return new Decimal128(payloadLo64, ubdHi);
    }

    public static final Decimal128 D128_QNAN0 = d128_nan_64x64(false, false, 0, 0);
    public static final Decimal128 D128_SNAN0 = d128_nan_64x64(false, true, 0, 0);
    public static final Decimal128 D128_POS_INFINITY = d128_infinity(false);
    public static final Decimal128 D128_NEG_INFINITY = d128_infinity(true);
    // Flyweight pools for the highest-frequency values. A JVM Decimal128 is a heap
    // object (unlike the value-type native ports), so the hot factory paths intern
    // their common results here instead of allocating. Entries are built with the
    // raw constructors — NOT via d128_zero/d128_fromInt64 — so pool construction
    // does not recurse back through the cache-checking factories.

    // Positive zeros at qExp 0, -1, … -15 (0, 0.0, 0.00, …). Size is a power of two
    // so the qExp→index map is a mask, which the JIT uses to elide the bounds check.
    private static final int ZEROS_CACHE_SIZE = 16;
    private static final int ZEROS_CACHE_MASK = ZEROS_CACHE_SIZE - 1;

    private static Decimal128[] buildZerosCache() {
        Decimal128[] cache = new Decimal128[ZEROS_CACHE_SIZE];
        for (int i = 0; i < ZEROS_CACHE_SIZE; i++) {
            cache[i] = new Decimal128(false, -i, new U128(0, 0));
        }
        return cache;
    }

    private static final Decimal128[] ZEROS_CACHE = buildZerosCache();

    // Small non-negative integers 0..12 at qExp 0 (12 picks up the months in a year;
    // size is unmeasured — revisit with real-world instrumentation). Index 0 aliases
    // the canonical zero.
    private static final int SMALL_POS_INT_CACHE_SIZE = 13;

    private static Decimal128[] buildSmallPosIntCache() {
        Decimal128[] cache = new Decimal128[SMALL_POS_INT_CACHE_SIZE];
        cache[0] = ZEROS_CACHE[0];
        for (int i = 1; i < SMALL_POS_INT_CACHE_SIZE; i++) {
            cache[i] = new Decimal128((long) i, 0L);
        }
        return cache;
    }

    private static final Decimal128[] SMALL_POS_INT_CACHE = buildSmallPosIntCache();

    // Canonical positive zero at qExp 0 — the engine's shared instance, aliased
    // publicly as ZERO. Prefer this over inline d128_zero(false, 0).
    public static final Decimal128 D128_ZERO = ZEROS_CACHE[0];

    public static U128 d128_nanPayload(Decimal128 x) {
        if (!d128_isNaN(x)) {
            return new U128(0, 0);
        }
        long ubdHi = x.ubdHi64;
        long payloadMid44Biased = ubdHi & ((1L << 49) - 1);
        verify("", () -> payloadMid44Biased >= D128_NON_FINITE_BIAS);
        long payloadMid44 = payloadMid44Biased - D128_NON_FINITE_BIAS;
        long payloadHi2 = ushr_64_64(ubdHi, 50) & 0x03;
        long payloadHi46 = (payloadHi2 << 44) | payloadMid44;
        return fromLoHi_128_64x64(x.ubdLo64, payloadHi46);
    }

    public static Decimal128 d128_quieted(Decimal128 x) {
        verify("", () -> d128_isNaN(x));
        return new Decimal128(x.ubdLo64, x.ubdHi64 & ~(1L << 58));
    }

    // ----- Finite factories -----

    public static Decimal128 d128_zero(boolean sign, int qExp) {
        // Common case: positive zero with qExp in -15..0 -> shared instance, no alloc.
        if (!sign && qExp <= 0 && qExp > -ZEROS_CACHE_SIZE) {
            return ZEROS_CACHE[(-qExp) & ZEROS_CACHE_MASK];
        }
        int qClamped = Math.min(Math.max(qExp, -6176), 6111);
        return new Decimal128(sign, qClamped, new U128(0, 0));
    }

    public static Decimal128 decimalFNZ_128(boolean sign, int qExp, U128 coeff) {
        verify("", () -> qExp >= -6176 && qExp <= 6111);
        verify("", () -> !isZero_bool_128(coeff.dw0, coeff.dw1));
        return new Decimal128(sign, qExp, coeff);
    }

    // Limb-native FNZ: pack the Decimal128 straight from the coefficient dwords, without
    // building a U128.
    public static Decimal128 decimalFNZ_64x64(boolean sign, int qExp, long dw0, long dw1) {
        // Lets callers avoid constructing a U128 on the heap.
        verify("", () -> qExp >= -6176 && qExp <= 6111);
        verify("", () -> !isZero_bool_128(dw0, dw1));
        verify("", () -> isLt_pow10_34_bool_128(dw0, dw1));
        long qExpAndSignBit = ((long) qExp << 50) | ((long) ((sign) ? 1 : 0) << 49);
        return new Decimal128(dw0, qExpAndSignBit | dw1);
    }

    public static boolean d128_bitwiseEQ(Decimal128 x, Decimal128 y) {
        return (x.ubdLo64 == y.ubdLo64) && (x.ubdHi64 == y.ubdHi64);
    }

    public static Decimal128 d128_fromInt64(long n) {
        if (n >= 0L && n < SMALL_POS_INT_CACHE.length) {
            return SMALL_POS_INT_CACHE[(int) n];
        }
        long mask = n >> 63;
        long abs = (n ^ mask) - mask;
        long signBit = mask & (1L << 49);
        return new Decimal128(abs, signBit);
    }

    public static Decimal128 d128_fromUInt64(long u) {
        if (u >= 0L && u < SMALL_POS_INT_CACHE.length) {
            return SMALL_POS_INT_CACHE[(int) u];
        }
        return new Decimal128(u, 0);
    }
    // ----- Well-known values -----

    /** Positive zero with a quantum exponent of 0. */
    public static final Decimal128 ZERO = D128_ZERO;

    /** The value one ({@code 1E+0}). */
    public static final Decimal128 ONE = d128_fromInt64(1);

    /** The value ten ({@code 10E+0}). */
    public static final Decimal128 TEN = d128_fromInt64(10);

    /** A quiet NaN with no payload. */
    public static final Decimal128 NAN = D128_QNAN0;

    /** A signaling NaN with no payload. */
    public static final Decimal128 SIGNALING_NAN = D128_SNAN0;

    /** Positive infinity. */
    public static final Decimal128 POSITIVE_INFINITY = D128_POS_INFINITY;

    /** Negative infinity. */
    public static final Decimal128 NEGATIVE_INFINITY = D128_NEG_INFINITY;

    /**
     * Parses a decimal string (e.g. {@code "3.14"}, {@code "-1E+10"}, {@code "Infinity"}, {@code
     * "NaN"}). Returns {@code null} if the text is not a valid decimal128 string.
     */
    public static Decimal128 parse(String text) {
        return d128_parse(text);
    }

    /**
     * Parses a decimal string, returning a quiet NaN instead of {@code null} when the text is not a
     * valid decimal128 string. Rounds ties-to-even and raises no flags -- the only difference from
     * {@code parse} is that failure is reported in-band as a NaN rather than as {@code null}. For
     * IEEE/GDAS parse semantics (rounding + flags) use {@code DecimalContext.parseOrNaN}.
     */
    public static Decimal128 parseOrNaN(String text) {
        return d128_parseOrNaN(text);
    }

    // ----- Classification -----

    /** {@code true} if this value is a quiet or signaling NaN. */
    public boolean isNaN() {
        return d128_isNaN(this);
    }

    /** {@code true} if this value is a signaling NaN. */
    public boolean isSignalingNaN() {
        return d128_isSignaling(this);
    }

    /** {@code true} if this value is finite (neither infinite nor NaN). */
    public boolean isFinite() {
        return d128_isFinite(this);
    }

    /** {@code true} if this value is positive or negative infinity. */
    public boolean isInfinite() {
        return d128_isInfinite(this);
    }

    /** {@code true} if this value is positive or negative zero. */
    public boolean isZero() {
        return d128_isZero(this);
    }

    /** {@code true} if the sign of this value is negative. NaN and zero carry a sign like any other value. */
    public boolean isNegative() {
        return d128_isSignMinus(this);
    }

    /** {@code true} if this value is finite, nonzero, and not subnormal. */
    public boolean isNormal() {
        return d128_isNormal(this);
    }

    /**
     * {@code true} if this value is finite, nonzero, and below the normal range (reduced
     * precision).
     */
    public boolean isSubnormal() {
        return d128_isSubnormal(this);
    }

    /**
     * {@code true} if this value is in canonical encoding (always {@code true} for
     * the library's internal representation).
     */
    public boolean isCanonical() {
        return d128_isCanonical(this);
    }

    /** The IEEE 754 class of this value. */
    public DecimalClass decimalClass() {
        return DecimalClass.fromCode(d128_ieeeClass(this));
    }

    // ----- Magnitude / sign (bit-level, like double; NOT GDAS abs/minus) -----

    /** The magnitude (absolute value). */
    public Decimal128 abs() {
        return d128_abs(this);
    }

    /**
     * Bit-level negation: the operand with its sign flipped. Never rounds and raises no flags.
     */
    public Decimal128 negate() {
        return d128_negate(this);
    }

    /** A value with the magnitude of {@code this} and the sign of {@code sign} (IEEE {@code copySign}). */
    public Decimal128 copySign(Decimal128 sign) {
        return d128_copySign(this, sign);
    }

    // ----- Basic arithmetic: bare (ties-to-even, quiet) -----
    //
    // The rounding and context forms live on the modifier as the receiver —
    // {@code Rounding.add(a, b)} / {@code context.add(a, b)} — never as a
    // parameter here (WrapperLayer.md §11, modifier-as-receiver).

    /** The sum of the operands, rounded ties-to-even, with no flag tracking. */
    public Decimal128 add(Decimal128 other) {
        return d128_add_tte(this, other);
    }

    /** The difference of the operands, rounded ties-to-even, with no flag tracking. */
    public Decimal128 subtract(Decimal128 other) {
        return d128_subtract_tte(this, other);
    }

    /** The product of the operands, rounded ties-to-even, with no flag tracking. */
    public Decimal128 multiply(Decimal128 other) {
        return d128_multiply_tte(this, other);
    }

    /** The quotient of the operands, rounded ties-to-even, with no flag tracking. */
    public Decimal128 divide(Decimal128 other) {
        return d128_divide_tte(this, other);
    }

    // ----- Square root -----

    /** The square root, rounded ties-to-even. */
    public Decimal128 sqrt() {
        return d128_sqrt_tte(this);
    }

    /**
     * The reciprocal square root ({@code 1/sqrt(x)}), rounded ties-to-even (IEEE 754 {@code rSqrt}).
     * Correctly rounded in every rounding direction.
     */
    public Decimal128 rSqrt() {
        return d128_rSqrt_tte(this);
    }

    /**
     * {@code sqrt(x^2 + y^2)} without undue overflow or underflow, rounded ties-to-even (IEEE 754
     * {@code hypot}). Correctly rounded in every rounding direction.
     */
    public static Decimal128 hypot(Decimal128 x, Decimal128 y) {
        // Static -- matching Math.hypot(x, y).
        return d128_hypot_tte(x, y);
    }

    // ----- Square -----

    /** This value squared ({@code this * this}), rounded ties-to-even. */
    public Decimal128 square() {
        return d128_square_tte(this);
    }

    // ----- Fused multiply-add -----

    /** {@code a * b + c} computed with a single rounding (ties-to-even). */
    public static Decimal128 fma(Decimal128 a, Decimal128 b, Decimal128 c) {
        // Static -- matching Math.fma(a, b, c).
        return d128_fma_tte(a, b, c);
    }

    // ----- Transcendentals -----

    /**
     * e raised to this value ({@code e^x}), rounded ties-to-even. Correctly rounded in every
     * rounding direction.
     */
    public Decimal128 exp() {
        return d128_exp_tte(this);
    }

    /**
     * 10 raised to this value ({@code 10^x}), rounded ties-to-even. Correctly rounded in every
     * rounding direction.
     */
    public Decimal128 exp10() {
        return d128_exp10_tte(this);
    }

    /**
     * 2 raised to this value ({@code 2^x}), rounded ties-to-even (IEEE 754 {@code exp2}). Correctly
     * rounded in every rounding direction.
     */
    public Decimal128 exp2() {
        return d128_exp2_tte(this);
    }

    /**
     * The natural logarithm ({@code ln x}), rounded ties-to-even. Correctly rounded in every
     * rounding direction.
     */
    public Decimal128 log() {
        return d128_log_tte(this);
    }

    /**
     * The base-10 logarithm ({@code log10 x}), rounded ties-to-even. Correctly rounded in every
     * rounding direction.
     */
    public Decimal128 log10() {
        return d128_log10_tte(this);
    }

    /**
     * The base-2 logarithm ({@code log2 x}), rounded ties-to-even (IEEE 754 {@code log2}).
     * Correctly rounded in every rounding direction.
     */
    public Decimal128 log2() {
        return d128_log2_tte(this);
    }

    /**
     * The natural logarithm of one plus this value ({@code ln(1 + x)}), accurate for x near 0 where
     * computing {@code ln} of {@code 1 + x} would lose digits, rounded ties-to-even (IEEE 754
     * {@code logp1}). Correctly rounded in every rounding direction.
     */
    public Decimal128 logp1() {
        return d128_logp1_tte(this);
    }

    /**
     * The base-2 logarithm of one plus this value ({@code log2(1 + x)}), rounded ties-to-even (IEEE
     * 754 {@code log2p1}). Correctly rounded in every rounding direction.
     */
    public Decimal128 log2p1() {
        return d128_log2p1_tte(this);
    }

    /**
     * The base-10 logarithm of one plus this value ({@code log10(1 + x)}), rounded ties-to-even
     * (IEEE 754 {@code log10p1}). Correctly rounded in every rounding direction.
     */
    public Decimal128 log10p1() {
        return d128_log10p1_tte(this);
    }

    /**
     * {@code e} raised to this value, minus one ({@code e^x - 1}), accurate for x near 0 where
     * computing {@code exp(x) - 1} would cancel, rounded ties-to-even (IEEE 754 {@code expm1}).
     * Correctly rounded in every rounding direction.
     */
    public Decimal128 expm1() {
        return d128_expm1_tte(this);
    }

    /**
     * 10 raised to this value, minus one ({@code 10^x - 1}), rounded ties-to-even (IEEE 754 {@code
     * exp10m1}). Correctly rounded in every rounding direction.
     */
    public Decimal128 exp10m1() {
        return d128_exp10m1_tte(this);
    }

    /**
     * 2 raised to this value, minus one ({@code 2^x - 1}), rounded ties-to-even (IEEE 754 {@code
     * exp2m1}). Correctly rounded in every rounding direction.
     */
    public Decimal128 exp2m1() {
        return d128_exp2m1_tte(this);
    }

    // ----- Hyperbolic -----

    /**
     * The hyperbolic sine ({@code sinh x}), rounded ties-to-even (IEEE 754 {@code sinh}). Correctly rounded in every rounding
     * direction.
     */
    public Decimal128 sinh() {
        return d128_sinh_tte(this);
    }

    /**
     * The hyperbolic cosine ({@code cosh x}), rounded ties-to-even (IEEE 754 {@code cosh}). Correctly rounded in every rounding
     * direction.
     */
    public Decimal128 cosh() {
        return d128_cosh_tte(this);
    }

    /**
     * The hyperbolic tangent ({@code tanh x}), rounded ties-to-even (IEEE 754 {@code tanh}). Correctly rounded in every rounding
     * direction.
     */
    public Decimal128 tanh() {
        return d128_tanh_tte(this);
    }

    /**
     * The inverse hyperbolic sine ({@code asinh x}), rounded ties-to-even (IEEE 754 {@code asinh}). Correctly rounded in every rounding
     * direction.
     */
    public Decimal128 asinh() {
        return d128_asinh_tte(this);
    }

    /**
     * The inverse hyperbolic cosine ({@code acosh x}); x below 1 yields NaN ({@code INVALID_OPERATION}), rounded ties-to-even (IEEE 754 {@code acosh}). Correctly rounded in every rounding
     * direction.
     */
    public Decimal128 acosh() {
        return d128_acosh_tte(this);
    }

    /**
     * The inverse hyperbolic tangent ({@code atanh x}); |x| above 1 yields NaN ({@code INVALID_OPERATION}) and +-1 an infinity ({@code DIVISION_BY_ZERO}), rounded ties-to-even (IEEE 754 {@code atanh}). Correctly rounded in every rounding
     * direction.
     */
    public Decimal128 atanh() {
        return d128_atanh_tte(this);
    }

    // ----- Trigonometric -----

    /**
     * The sine ({@code sin x}, x in radians); an infinity yields NaN ({@code INVALID_OPERATION}), rounded ties-to-even (IEEE 754 {@code sin}). Correctly rounded in every rounding
     * direction.
     */
    public Decimal128 sin() {
        return d128_sin_tte(this);
    }

    /**
     * The cosine ({@code cos x}, x in radians); an infinity yields NaN ({@code INVALID_OPERATION}), rounded ties-to-even (IEEE 754 {@code cos}). Correctly rounded in every rounding
     * direction.
     */
    public Decimal128 cos() {
        return d128_cos_tte(this);
    }

    /**
     * The tangent ({@code tan x}, x in radians); an infinity yields NaN ({@code INVALID_OPERATION}), rounded ties-to-even (IEEE 754 {@code tan}). Correctly rounded in every rounding
     * direction.
     */
    public Decimal128 tan() {
        return d128_tan_tte(this);
    }

    /**
     * The sine of pi times x ({@code sin pi x}, x in half-revolutions); an infinity yields NaN ({@code INVALID_OPERATION}), rounded ties-to-even (IEEE 754 {@code sinPi}). Correctly rounded in every rounding
     * direction.
     */
    public Decimal128 sinPi() {
        return d128_sinPi_tte(this);
    }

    /**
     * The cosine of pi times x ({@code cos pi x}, x in half-revolutions); an infinity yields NaN ({@code INVALID_OPERATION}), rounded ties-to-even (IEEE 754 {@code cosPi}). Correctly rounded in every rounding
     * direction.
     */
    public Decimal128 cosPi() {
        return d128_cosPi_tte(this);
    }

    /**
     * The tangent of pi times x ({@code tan pi x}, x in half-revolutions); an infinity yields NaN ({@code INVALID_OPERATION}) and an odd multiple of 1/2 an infinity ({@code DIVISION_BY_ZERO}), rounded ties-to-even (IEEE 754 {@code tanPi}). Correctly rounded in every rounding
     * direction.
     */
    public Decimal128 tanPi() {
        return d128_tanPi_tte(this);
    }

    /**
     * The arcsine in radians ({@code asin x}); |x| above 1 yields NaN ({@code INVALID_OPERATION}), rounded ties-to-even (IEEE 754 {@code asin}). Correctly rounded in every rounding
     * direction.
     */
    public Decimal128 asin() {
        return d128_asin_tte(this);
    }

    /**
     * The arccosine in radians ({@code acos x}); |x| above 1 yields NaN ({@code INVALID_OPERATION}), rounded ties-to-even (IEEE 754 {@code acos}). Correctly rounded in every rounding
     * direction.
     */
    public Decimal128 acos() {
        return d128_acos_tte(this);
    }

    /**
     * The arctangent in radians ({@code atan x}), rounded ties-to-even (IEEE 754 {@code atan}). Correctly rounded in every rounding
     * direction.
     */
    public Decimal128 atan() {
        return d128_atan_tte(this);
    }

    /**
     * The angle in radians of the point (x, y) ({@code atan2(y, x)}, y first), rounded ties-to-even (IEEE 754 {@code atan2}). Correctly rounded in every rounding
     * direction.
     */
    public static Decimal128 atan2(Decimal128 y, Decimal128 x) {
        // Static -- matching Math.atan2(y, x).
        return d128_atan2_tte(y, x);
    }

    /**
     * The arcsine in half-revolutions ({@code asin(x) / pi}); |x| above 1 yields NaN ({@code INVALID_OPERATION}), rounded ties-to-even (IEEE 754 {@code asinPi}). Correctly rounded in every rounding
     * direction.
     */
    public Decimal128 asinPi() {
        return d128_asinPi_tte(this);
    }

    /**
     * The arccosine in half-revolutions ({@code acos(x) / pi}); |x| above 1 yields NaN ({@code INVALID_OPERATION}), rounded ties-to-even (IEEE 754 {@code acosPi}). Correctly rounded in every rounding
     * direction.
     */
    public Decimal128 acosPi() {
        return d128_acosPi_tte(this);
    }

    /**
     * The arctangent in half-revolutions ({@code atan(x) / pi}), rounded ties-to-even (IEEE 754 {@code atanPi}). Correctly rounded in every rounding
     * direction.
     */
    public Decimal128 atanPi() {
        return d128_atanPi_tte(this);
    }

    /**
     * The angle in half-revolutions of the point (x, y) ({@code atan2(y, x) / pi}, y first), rounded ties-to-even (IEEE 754 {@code atan2Pi}). Correctly rounded in every rounding
     * direction.
     */
    public static Decimal128 atan2Pi(Decimal128 y, Decimal128 x) {
        // Static -- matching Math.atan2(y, x).
        return d128_atan2Pi_tte(y, x);
    }

    // ----- Power (integer exponent) -----

    /**
     * This value raised to the integer power {@code n} ({@code this^n}), rounded ties-to-even (IEEE
     * 754 {@code pown}). Correctly rounded in every rounding direction.
     */
    public Decimal128 pown(int n) {
        return d128_pown_tte(this, n);
    }

    /**
     * This value raised to the decimal power {@code exponent} ({@code this^exponent}), rounded
     * ties-to-even (IEEE 754 {@code pow}). A negative base with a non-integer exponent yields NaN
     * ({@code INVALID_OPERATION}). Correctly rounded in every rounding direction.
     */
    public Decimal128 pow(Decimal128 exponent) {
        return d128_pow_tte(this, exponent);
    }

    /**
     * This value raised to the decimal power {@code exponent}, as {@code exp(exponent * ln(this))}
     * (IEEE 754 {@code powr}), rounded ties-to-even. A negative base yields NaN ({@code
     * INVALID_OPERATION}), as do {@code powr(0, 0)}, {@code powr(inf, 0)} and {@code powr(1, inf)}.
     * Correctly rounded in every rounding direction.
     */
    public Decimal128 powr(Decimal128 exponent) {
        return d128_powr_tte(this, exponent);
    }

    // ----- Root (integer degree) -----

    /**
     * The {@code n}th root of this value ({@code this^(1/n)}), rounded ties-to-even (IEEE 754
     * {@code rootn}). An even-degree root of a negative value yields NaN ({@code
     * INVALID_OPERATION}); {@code n} must be non-zero. Correctly rounded in every rounding
     * direction.
     */
    public Decimal128 rootn(int n) {
        return d128_rootn_tte(this, n);
    }

    // ----- Compound -----

    /**
     * {@code (1 + this)} raised to the integer power {@code n} (IEEE 754 {@code compound}), rounded
     * ties-to-even -- the compound growth of a rate {@code this} over {@code n} periods. {@code
     * this} must be &gt;= -1 (else NaN, {@code INVALID_OPERATION}).
     */
    public Decimal128 compound(int times) {
        return d128_compound_tte(this, times);
    }

    // ----- Remainder -----

    /**
     * The truncating remainder of {@code this / other} -- quotient truncated toward zero (fmod / C
     * {@code %} semantics).
     */
    public Decimal128 remainderTrunc(Decimal128 dividingBy) {
        return d128_remainderTrunc(this, dividingBy);
    }

    /**
     * The IEEE 754 near remainder of {@code this / other} -- quotient rounded to nearest, ties to
     * even.
     */
    public Decimal128 remainderNear(Decimal128 dividingBy) {
        return d128_remainderNear(this, dividingBy);
    }

    // ----- Integer division -----

    /**
     * The integer part of {@code this / other}, truncated toward zero (IEEE 754 {@code
     * divideInteger} / GDAS divide-integer), rounded ties-to-even.
     */
    public Decimal128 divideToIntegralValue(Decimal128 dividingBy) {
        // Same value as BigDecimal.divideToIntegralValue.
        return d128_divideInteger(this, dividingBy);
    }

    // ----- logB -----

    /**
     * The adjusted (scientific) exponent of this value as a {@code Decimal128} (IEEE 754 {@code
     * logB}): {@code floor(log10|this|)} for finite nonzero values, {@code -inf} for zero, {@code
     * +inf} for infinity, NaN for NaN.
     */
    public Decimal128 logB() {
        return d128_logB_ctxnull(this, null);
    }

    // ----- Round to integral -----

    /**
     * This value rounded to an integral (no fractional digits), ties-to-even, quiet -- raises no
     * flags. For a different direction use a {@code Rounding} value's {@code roundToIntegral}; for
     * flag tracking use {@code DecimalContext.roundToIntegral}.
     */
    public Decimal128 rint() {
        return d128_roundToIntegral_rnd(this, Rounding.TIES_TO_EVEN.code);
    }

    // ----- Adjacent values -----

    /** The least representable value greater than this one (IEEE {@code nextUp}). */
    public Decimal128 nextUp() {
        return d128_nextUp_ctxnull(this, null);
    }

    /** The greatest representable value less than this one (IEEE {@code nextDown}). */
    public Decimal128 nextDown() {
        return d128_nextDown_ctxnull(this, null);
    }

    // ----- Scale by a power of ten -----

    /**
     * This value multiplied by {@code 10^n} by adjusting the exponent (IEEE {@code scaleB}),
     * without changing the coefficient when it stays in range.
     */
    public Decimal128 scaleB(int n) {
        return d128_scaleB_ctxnull(this, n, null);
    }

    // ----- Quantum -----

    /**
     * This value re-expressed to have the same quantum (exponent) as {@code other}, rounding the
     * coefficient as needed (IEEE {@code quantize}).
     */
    public Decimal128 quantized(Decimal128 to) {
        return d128_quantize_tte(this, to);
    }

    /**
     * {@code true} if this value and {@code other} already share the same quantum (exponent).
     */
    public boolean hasSameQuantum(Decimal128 other) {
        return d128_isSameQuantum(this, other);
    }

    /**
     * This value's quantum exponent {@code q} (its quantum is {@code 1 * 10^q}), with no flag
     * tracking. NaN/infinite operands return an unspecified sentinel; use {@code
     * DecimalContext.quantumExponent} to capture {@code INVALID_OPERATION}.
     */
    public int quantumExponent() {
        return d128_quantumInt_ctxnull(this, null);
    }

    // ----- Strip trailing zeros -----

    /**
     * This value with all trailing decimal zeros removed from the coefficient
     * (exponent raised to match), preserving the numeric value (IEEE 754
     * {@code stripTrailingZeros}). Zeros collapse to canonical {@code 0E+0}.
     */
    public Decimal128 stripTrailingZeros() {
        return d128_stripTrailingZeros(this, 99);
    }

    // ----- Three-way numeric comparison (IEEE 754 compare) -----

    /**
     * The quiet IEEE 754 partial comparison of {@code this} to {@code other}. NaN operands yield
     * {@code UNORDERED}; a signaling-NaN operand additionally raises {@code INVALID_OPERATION} --
     * use {@code DecimalContext.comparePartial} to capture that flag.
     */
    public DecimalComparison comparePartial(Decimal128 other) {
        return decimalComparison(d128_cmp754Quiet(this, other));
    }

    // ----- Total-order comparison (never unordered) -----

    /**
     * The IEEE 754 total-ordering comparison: a reflexive ordering over *all* values -- NaNs,
     * signed zeros, and distinct cohorts included -- so it never returns {@code UNORDERED}.
     */
    public DecimalComparison totalOrdering(Decimal128 other) {
        return totalThreeWay(
                this.isTotallyOrderedBelowOrEqualTo(other),
                other.isTotallyOrderedBelowOrEqualTo(this));
    }

    /** Total ordering of magnitudes (signs ignored). Never {@link DecimalComparison#UNORDERED}. */
    public DecimalComparison totalMagnitudeOrdering(Decimal128 other) {
        return totalThreeWay(
                this.isTotallyOrderedByMagnitudeBelowOrEqualTo(other),
                other.isTotallyOrderedByMagnitudeBelowOrEqualTo(this));
    }

    /**
     * The IEEE 754 total-ordering predicate: a single, reflexive ordering over *all* values
     * including NaNs, signed zeros, and cohort members. Unlike {@code <}, this never returns
     * "unordered".
     */
    public boolean isTotallyOrderedBelowOrEqualTo(Decimal128 other) {
        return d128_isTotallyOrdered(this, other);
    }

    /** The magnitude form of {@link #isTotallyOrderedBelowOrEqualTo} (signs ignored). */
    public boolean isTotallyOrderedByMagnitudeBelowOrEqualTo(Decimal128 other) {
        return d128_isTotallyOrderedMag(this, other);
    }

    // ----- IEEE 754 quiet predicates -----
    //
    // Quiet: a quiet-NaN operand does not signal (these answer `false` rather than
    // raising). They provide the named IEEE forms and `isUnordered`; the remaining
    // unordered-composite forms (isNotLess, isOrdered, …) reduce to `comparePartial(_)`.

    /**
     * {@code true} if {@code this == other} under IEEE rules ({@code +0 == -0}, NaN compares
     * unequal).
     */
    public boolean isEqual(Decimal128 other) {
        return d128_isEqual(this, other);
    }

    // ----- Object equality and hashing (WrapperLayer.md §4.2) -----

    /**
     * Key equality: {@code true} if {@code other} is a {@code Decimal128} equal to this value under
     * IEEE rules, or if both are NaN. Every member of a cohort ({@code 1.0}, {@code 1.00},
     * {@code 100E-2}) and both zeros are equal; every NaN, whatever its sign, payload or signaling
     * bit, equals every NaN. Unlike {@link #isEqual}, this is reflexive, as the {@code Object}
     * contract requires; it differs from {@link #isEqual} on NaN alone.
     */
    @Override
    public boolean equals(Object other) {
        return (other instanceof Decimal128 o) && (d128_isEqual(this, o) || (d128_isNaN(this) && d128_isNaN(o)));
    }

    /**
     * A hash consistent with key equality: every member of a cohort ({@code 1.0}, {@code 1.00},
     * {@code 100E-2}) and both zeros hash alike, and every NaN, whatever its sign, payload or
     * signaling bit, hashes alike. The hash is over the canonical key (WrapperLayer.md Section 4.2),
     * never over the stored words, and is a fixed function of the value, the same in every process.
     */
    @Override
    public int hashCode() {
        long h = d128_hash64(this);
        return (int) (h ^ (h >>> 32));
    }

    /**
     * {@code true} if {@code this != other} under IEEE rules ({@code true} if either operand is
     * NaN).
     */
    public boolean isNotEqual(Decimal128 other) {
        return d128_isNotEqual(this, other);
    }

    /** {@code true} if {@code this < other} under IEEE rules (false if either is NaN). */
    public boolean isLess(Decimal128 other) {
        return d128_isLess(this, other);
    }

    /** {@code true} if {@code this <= other} under IEEE rules (false if either is NaN). */
    public boolean isLessThanOrEqualTo(Decimal128 other) {
        return d128_isLessEqual(this, other);
    }

    /** {@code true} if {@code this > other} under IEEE rules (false if either is NaN). */
    public boolean isGreater(Decimal128 other) {
        return d128_isGreater(this, other);
    }

    /** {@code true} if {@code this >= other} under IEEE rules (false if either is NaN). */
    public boolean isGreaterThanOrEqualTo(Decimal128 other) {
        return d128_isGreaterEqual(this, other);
    }

    /** {@code true} if either operand is NaN (so the two are not ordered). */
    public boolean isUnordered(Decimal128 other) {
        return d128_isUnordered(this, other);
    }

    /**
     * {@code true} if {@code NOT(this > other)}: {@code this <= other} or the two are unordered.
     */
    public boolean isNotGreater(Decimal128 other) {
        return d128_isNotGreater(this, other);
    }

    /**
     * {@code true} if {@code NOT(this < other)}: {@code this >= other} or the two are unordered.
     */
    public boolean isNotLess(Decimal128 other) {
        return d128_isNotLess(this, other);
    }

    /** {@code true} if neither operand is NaN (the two are ordered). */
    public boolean isOrdered(Decimal128 other) {
        return d128_isOrdered(this, other);
    }

    /** {@code true} if {@code this > other} or the two are unordered. */
    public boolean isGreaterUnordered(Decimal128 other) {
        return d128_isGreaterUnordered(this, other);
    }

    /** {@code true} if {@code this < other} or the two are unordered. */
    public boolean isLessUnordered(Decimal128 other) {
        return d128_isLessUnordered(this, other);
    }

    // ----- IEEE minimum / maximum (NaN-propagating) -----
    //
    // The IEEE 754-2019 `minimum`/`maximum` operations: if either operand is NaN
    // the result is NaN.

    /** The lesser of {@code x} and {@code y}; NaN if either is NaN. */
    public static Decimal128 minimum(Decimal128 x, Decimal128 y) {
        return d128_minimum(x, y);
    }

    /** The greater of {@code x} and {@code y}; NaN if either is NaN. */
    public static Decimal128 maximum(Decimal128 x, Decimal128 y) {
        return d128_maximum(x, y);
    }

    /** The operand with the lesser magnitude (NaN if either is NaN). */
    public static Decimal128 minimumMagnitude(Decimal128 x, Decimal128 y) {
        return d128_minimumMagnitude(x, y);
    }

    /** The operand with the greater magnitude (NaN if either is NaN). */
    public static Decimal128 maximumMagnitude(Decimal128 x, Decimal128 y) {
        return d128_maximumMagnitude(x, y);
    }

    // ----- IEEE minimumNumber / maximumNumber (NaN-ignoring) -----
    //
    // The GDAS / IEEE 754-2019 "Number" forms: if exactly one operand is NaN the
    // *other* (the number) is returned; a signaling NaN still raises
    // `invalidOperation` — pass a DecimalContext to capture it.

    /** The lesser of {@code x} and {@code y}, ignoring a single NaN operand. */
    public static Decimal128 minimumNumber(Decimal128 x, Decimal128 y) {
        return d128_minimumNumber(x, y);
    }

    /** The greater of {@code x} and {@code y}, ignoring a single NaN operand. */
    public static Decimal128 maximumNumber(Decimal128 x, Decimal128 y) {
        return d128_maximumNumber(x, y);
    }

    /** The lesser-magnitude operand, ignoring a single NaN operand. */
    public static Decimal128 minimumMagnitudeNumber(Decimal128 x, Decimal128 y) {
        return d128_minimumMagnitudeNumber(x, y);
    }

    /** The greater-magnitude operand, ignoring a single NaN operand. */
    public static Decimal128 maximumMagnitudeNumber(Decimal128 x, Decimal128 y) {
        return d128_maximumMagnitudeNumber(x, y);
    }

    // ----- Integer conversion (IEEE 754 convertToInteger family) -----
    //
    // Three separable concerns, kept distinct -- and, unlike the old model, with
    // no *silent* conversion (WrapperLayer.md §4.8). The old bare
    // {@code toInt64()} returned an unspecified {@code Long.MIN_VALUE} sentinel on
    // overflow with no observable signal (and that sentinel is indistinguishable
    // from a legitimate {@code Long.MIN_VALUE} input) -- it is removed.
    //
    //   (a) Range guard -- {@link #fitsInLong()}: {@code true} iff the value is
    //       finite and within the closed {@code long} range under *any* rounding
    //       direction (rounding-independent, so a later conversion cannot
    //       overflow). Java has no unsigned integer type, so only the signed guard
    //       is exposed.
    //   (b) Fallible-exact value conversion -- {@link #longValueExact()}: yields
    //       the integer only when the value is an exact integer in range,
    //       otherwise throws {@link ArithmeticException}. There is no saturating or
    //       clamping form; a fraction or an out-of-range magnitude is a hard
    //       failure, not a clamp.
    //   (c) Directed / flag-tracking conversion -- the {@link Rounding} and
    //       {@link DecimalContext} receiver forms. A {@code Rounding} discards the
    //       fraction in its direction with no flags; a {@code DecimalContext}
    //       rounds by its {@code rounding} and raises {@code invalidOperation}
    //       (and optionally {@code inexact}) into the context. The no-flag
    //       {@code Rounding} form has no sink, so guard it with
    //       {@code fitsInLong()} first. See WrapperLayer.md §11.

    /**
     * {@code true} if this value is finite and lies in {@code Long.MIN_VALUE...Long.MAX_VALUE} --
     * the rounding-independent guarantee that an {@code long} conversion under any direction cannot
     * overflow. This is a *range* test only; it does not check integrality ({@code 3.7} fits). NaN
     * and infinity are {@code false}.
     */
    public boolean fitsInLong() {
        return d128_fitsInt64(this);
    }

    /**
     * Converts the value to {@code long} only when it is an *exact integer* in range, throwing an
     * {@code ArithmeticException} otherwise. A fractional part, NaN, infinity, or out-of-range
     * magnitude all throw an {@code ArithmeticException} -- there is no truncation or clamping. To
     * round a fraction, use a directed {@code Rounding}/{@code DecimalContext} form; to test range
     * only, use {@code fitsInLong}.
     */
    public long longValueExact() {
        // Matches BigDecimal.longValueExact().
        // Integrality: x equals its own truncation. False for any fraction and for
        // NaN; infinity passes here but is rejected by the range guard.
        if (!d128_isEqual(this, d128_roundToIntegralTowardZero(this))) {
            throw new ArithmeticException("Decimal128 value is not an exact integer");
        }
        if (!d128_fitsInt64(this)) {
            throw new ArithmeticException("Decimal128 value out of long range");
        }
        // Integral and in range -> toward-zero extraction is exact.
        return d128_toInt64TowardZero_ctxnull(this, null);
    }

    // ----- Interchange (BID / DPD) -----
    //
    // The two IEEE 754-2019 interchange encodings. Java has no native 128-bit
    // unsigned integer, so each 128-bit pattern is passed as a high/low `long`
    // pair (the raw bits, sign bit included) — the wrapper's chosen representation
    // (WrapperLayer.md §4.7, §5.1). The core `U128` is constructed/read only inside
    // these bodies; it never appears in a public signature. The core stores `U128`
    // as two `long` dwords, dw0 least significant, so `lo64 → dw0`, `hi64 → dw1`.
    // The encode side fills a caller-supplied `long[2]` (out[0] = high, out[1] =
    // low) so the encoding — notably the DPD declet packing — runs once per call,
    // not once per word, with no per-call allocation.

    /** Decodes a value from its BID128 interchange encoding (128-bit IEEE 754). */
    public static Decimal128 fromBid128(long hi64, long lo64) {
        return d128_from_bid128(new U128(lo64, hi64));
    }

    /**
     * Decodes a value from its BID64 interchange encoding (64-bit IEEE 754 decimal64). Every
     * decimal64 value is a subset of decimal128, so this widening decode is exact -- never rounding
     * or signaling.
     */
    public static Decimal128 fromBid64(long bid64) {
        return d128_from_bid64(bid64);
    }

    /** This value's BID128 interchange encoding (128-bit IEEE 754). */
    public void toBid128(long[] out) {
        U128 u = d128_to_bid128(this);
        out[0] = u.dw1;
        out[1] = u.dw0;
    }

    /** Decodes a value from its DPD128 interchange encoding (128-bit IEEE 754). */
    public static Decimal128 fromDpd128(long hi64, long lo64) {
        return d128_from_dpd128(new U128(lo64, hi64));
    }

    /**
     * Decodes a value from its DPD64 interchange encoding (64-bit IEEE 754 decimal64). Every
     * decimal64 value is a subset of decimal128, so this widening decode is exact -- never rounding
     * or signaling.
     */
    public static Decimal128 fromDpd64(long dpd64) {
        return d128_from_dpd64(dpd64);
    }

    /** This value's DPD128 interchange encoding (128-bit IEEE 754). */
    public void toDpd128(long[] out) {
        U128 u = d128_to_dpd128(this);
        out[0] = u.dw1;
        out[1] = u.dw0;
    }

    // ----- Formatting -----

    /** Renders this value in {@link DecimalStyle#AUTOMATIC} (the {@link #toString} form). */
    public String string() {
        return string(DecimalStyle.AUTOMATIC);
    }

    /** Renders this value in the given style. */
    public String string(DecimalStyle style) {
        return d128_format(this, style.code);
    }

    /**
     * Writes this value's text in the given style -- the same characters {@link
     * #string(DecimalStyle)} returns -- as ASCII bytes into {@code dst} starting at {@code
     * off}, and returns the end index ({@code off} plus the length). Writes no terminator and
     * allocates nothing when at least 64 bytes of room follow {@code off}; in that case bytes
     * after the end index, up to {@code off + 64}, may be overwritten with scratch. With less
     * room the text is rendered into a 64-byte scratch array and copied out, so only the text's
     * own bytes change.
     *
     * @throws IndexOutOfBoundsException if {@code off} is outside {@code dst}, or the text does
     *     not fit between {@code off} and the end of {@code dst}; {@code dst} is then unchanged
     */
    public int formatInto(DecimalStyle style, byte[] dst, int off) {
        if (off >= 0 && dst.length - off >= FORMAT_INTO_ROOM) {
            return d128_formatInto(dst, off, this, style.code);
        }
        byte[] scratch = new byte[FORMAT_INTO_ROOM];
        int len = d128_formatInto(scratch, 0, this, style.code);
        Objects.checkFromIndexSize(off, len, dst.length);
        System.arraycopy(scratch, 0, dst, off, len);
        return off + len;
    }

    /**
     * The GDAS "to-scientific-string" rendering (plain when the adjusted exponent allows,
     * scientific otherwise) -- the form {@code BigDecimal.toString} and Python's {@code
     * decimal.Decimal} produce.
     */
    @Override
    public String toString() {
        return d128_format(this, FORMAT_AUTO);
    }

    // ----- Private helpers -----

    /** Map a {@code CMP754_*} Int code to the public enum. */
    static DecimalComparison decimalComparison(int code) {
        if (code == CMP754_LT) {
            return DecimalComparison.ASCENDING;
        }
        if (code == CMP754_EQ) {
            return DecimalComparison.EQUAL;
        }
        if (code == CMP754_GT) {
            return DecimalComparison.DESCENDING;
        }
        return DecimalComparison.UNORDERED;
    }

    /** Collapse the two directions of a total-order {@code <=} test to a three-way result. */
    private static DecimalComparison totalThreeWay(boolean leftBelowEqual, boolean rightBelowEqual) {
        if (leftBelowEqual && rightBelowEqual) {
            return DecimalComparison.EQUAL;
        }
        return (leftBelowEqual) ? DecimalComparison.ASCENDING : DecimalComparison.DESCENDING;
    }
}
