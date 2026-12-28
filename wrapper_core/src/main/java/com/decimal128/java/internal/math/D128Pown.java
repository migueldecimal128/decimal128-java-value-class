// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.math;

import com.decimal128.java.internal.core.Context;
import com.decimal128.java.internal.math.MultiPrecisionElementary.UnpackedDecimal;
import com.decimal128.java.internal.math.MultiPrecisionElementary.UnroundedResult;
import com.decimal128.java.internal.primitive.U128;
import com.decimal128.java.Decimal128;

import static com.decimal128.java.internal.core.Context.ctxNanOperand1_ctxnull;
import static com.decimal128.java.internal.core.Context.ctxSignalDivByZero_ctxnull;
import static com.decimal128.java.Decimal128.d128_fromInt64;
import static com.decimal128.java.Decimal128.d128_infinity;
import static com.decimal128.java.Decimal128.d128_isFinite;
import static com.decimal128.java.Decimal128.d128_isInfinite;
import static com.decimal128.java.Decimal128.d128_isNaN;
import static com.decimal128.java.Decimal128.d128_isQuietNaN;
import static com.decimal128.java.Decimal128.d128_isZero;
import static com.decimal128.java.Decimal128.d128_qExp;
import static com.decimal128.java.Decimal128.d128_signFlag;
import static com.decimal128.java.Decimal128.d128_u128;
import static com.decimal128.java.internal.core.D128ArithDiv.d128_divide_rnd_ctxnull;
import static com.decimal128.java.internal.core.D128ArithMul.d128_square_rnd_ctxnull;
import static com.decimal128.java.internal.core.Finalize.finalize_128_ctxnull;
import static com.decimal128.java.internal.core.Round.ROUND_TIES_TO_EVEN;
import static com.decimal128.java.internal.math.MultiPrecisionElementary.UNPACKED_INFINITY;
import static com.decimal128.java.internal.math.MultiPrecisionElementary.U64_STRING_MAX_COUNT;
import static com.decimal128.java.internal.math.MultiPrecisionElementary.divideU64Strings;
import static com.decimal128.java.internal.math.MultiPrecisionElementary.multiPrecisionPown128;
import static com.decimal128.java.internal.math.MultiPrecisionElementary.roundUnroundedResult_ctxnull;
import static com.decimal128.java.internal.math.MultiPrecisionElementary.unpackedFromD128;
import static com.decimal128.java.internal.primitive.PrimitiveTables.pow10_128_dw0;
import static com.decimal128.java.internal.primitive.PrimitiveTables.pow10_128_dw1;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_LT_HALF;
import static com.decimal128.java.internal.primitive.U128Arith.fromLoHi_128_64x64;
import static com.decimal128.java.internal.core.Round.ROUND_05_UP;
import static com.decimal128.java.internal.core.Round.ROUND_TOWARD_ZERO;
import static com.decimal128.java.internal.core.Round05Up.round05Up_finish_ctxnull;
import static com.decimal128.java.internal.primitive.DivPow10U64Reciprocal.udiv128Pow10;

// IEEE 754-2019 Section 9.2 pown(x, n) = x^n, Go's math/decimal Pown: the special
// cases and the exact powers decided from the coefficients, and the rest computed in
// multiple precision (MultiPrecisionElementary) and rounded once, so that the results
// are Go's bit for bit under ties to even. Go rounds only to nearest with ties to even;
// the other rounding directions round the same 37 digits and sticky bit, which serve
// any direction. The flags are decimal128-c's: zero to a negative power is a division
// by zero, and the rounding signals inexact, overflow and underflow.
public final class D128Pown {

    private D128Pown() {
    }

    // MARK: small n: the exact power, rounded once

    /// The exact path keeps c^|n| whole when it fits in this many bits (16 words).
    private static final int EXACT_POWER_MAX_BITS = 1024;
    private static final int EXACT_POWER_MAX_U64_COUNT = EXACT_POWER_MAX_BITS / 64;

    /// The digits the exact path hands to the rounding: the format's 34 and 3 more, as
    /// the multiple-precision path does, so a nonzero remainder below them only needs to
    /// be marked (RESIDUE_LT_HALF), never compared with a half.
    private static final int EXACT_POWER_KEPT_DIGITS = 37;

    private static int trimmedU64Count(long[] words, int count) {
        while (count > 0 && words[count - 1] == 0) {
            count--;
        }
        return count;
    }

    private static int u64StringBitLength(long[] words, int count) {
        return (count == 0) ? 0 : 64 * (count - 1) + (64 - Long.numberOfLeadingZeros(words[count - 1]));
    }

    /// multiplyU64Strings sets product (room for aCount + bCount words) to a * b, for
    /// aCount >= 1, and returns its word count without leading zero words. The first row
    /// is stored, not added, so product needs no clearing (Rust 6f86e9c).
    private static int multiplyU64Strings(long[] product, long[] a, int aCount, long[] b, int bCount) {
        long a0 = a[0];
        long firstCarry = 0;
        for (int j = 0; j < bCount; j++) {
            long bj = b[j];
            long high = Math.unsignedMultiplyHigh(a0, bj);
            long low = a0 * bj;
            long s = low + firstCarry;
            long carryLo = (Long.compareUnsigned(s, firstCarry) < 0) ? 1 : 0;
            product[j] = s;
            firstCarry = high + carryLo;
        }
        product[bCount] = firstCarry;
        for (int i = 1; i < aCount; i++) {
            long carry = 0;
            long ai = a[i];
            for (int j = 0; j < bCount; j++) {
                long bj = b[j];
                long high = Math.unsignedMultiplyHigh(ai, bj);
                long low = ai * bj;
                long pij = product[i + j];
                long s = low + pij;
                long carryLo = (Long.compareUnsigned(s, pij) < 0) ? 1 : 0;
                long s2 = s + carry;
                long carrySum = (Long.compareUnsigned(s2, carry) < 0) ? 1 : 0;
                product[i + j] = s2;
                carry = high + carryLo + carrySum;
            }
            product[i + bCount] = carry;
        }
        return trimmedU64Count(product, aCount + bCount);
    }

    /// multiplyU64StringBySmall multiplies words (count words, room for one more) by
    /// factor in place and returns the new count.
    private static int multiplyU64StringBySmall(long[] words, int count, long factor) {
        long carry = 0;
        for (int i = 0; i < count; i++) {
            long wi = words[i];
            long high = Math.unsignedMultiplyHigh(wi, factor);
            long low = wi * factor;
            long s = low + carry;
            long carryLo = (Long.compareUnsigned(s, carry) < 0) ? 1 : 0;
            words[i] = s;
            carry = high + carryLo;
        }
        words[count] = carry;
        return trimmedU64Count(words, count + 1);
    }

    /// powerOfTenU64String sets words (room for U64_STRING_MAX_COUNT) to 10^digits and returns
    /// its word count.
    private static int powerOfTenU64String(long[] words, int digits) {
        words[0] = 1;
        int count = 1;
        for (; digits >= 19; digits -= 19) {
            count = multiplyU64StringBySmall(words, count, pow10_128_dw0(19));
        }
        if (digits > 0) {
            count = multiplyU64StringBySmall(words, count, pow10_128_dw0(digits));
        }
        return count;
    }

    /// exactCoefficientPower sets power (room for 2 * EXACT_POWER_MAX_U64_COUNT words) to
    /// coefficient^count, by squaring and multiplying, and returns its word count. The
    /// caller has checked that the power fits in EXACT_POWER_MAX_BITS.
    private static int exactCoefficientPower(long[] power, long[] coefficient, int coefficientU64Count, long count) {
        long[] current = new long[2 * EXACT_POWER_MAX_U64_COUNT];
        long[] next = new long[2 * EXACT_POWER_MAX_U64_COUNT];
        System.arraycopy(coefficient, 0, current, 0, coefficientU64Count);
        int currentU64Count = coefficientU64Count;
        for (int bit = (64 - Long.numberOfLeadingZeros(count)) - 2; bit >= 0; bit--) {
            currentU64Count = multiplyU64Strings(next, current, currentU64Count, current, currentU64Count);
            long[] swap = current;
            current = next;
            next = swap;
            if (((count >>> bit) & 1) != 0) {
                currentU64Count = multiplyU64Strings(next, current, currentU64Count, coefficient, coefficientU64Count);
                swap = current;
                current = next;
                next = swap;
            }
        }
        System.arraycopy(current, 0, power, 0, currentU64Count);
        return currentU64Count;
    }

    /// decimalDigitsAtMost returns a lower bound on the number of decimal digits of a
    /// positive integer of bitLength bits: the true count or one less.
    private static int decimalDigitsAtMost(int bitLength) {
        return (int) (((long) (bitLength - 1) * 1233) >> 12) + 1;
    }

    /// pownByExactPower computes x^n, for a finite nonzero x and |n| >= 2, from the exact
    /// integer power of x's coefficient, rounded once: correctly rounded, so the result is
    /// the one Go gives. It returns null, and leaves the work to the multiple-precision
    /// path, when the power would not fit in EXACT_POWER_MAX_BITS or when the result is
    /// exact (whose exponent then follows the preferred one).
    private static Decimal128 pownByExactPower(Decimal128 x, int n, int rounding, Context ctxnull) {
        U128 c128 = d128_u128(x);
        long[] coefficient = {c128.dw0, c128.dw1};
        int exponent = d128_qExp(x);
        // Without trailing zeros, the power has none either, so a power longer than the
        // kept digits is never exact.
        for (;;) {
            long high = udiv128Pow10(0, coefficient[1], 1);
            long low = udiv128Pow10(coefficient[1] - high * 10, coefficient[0], 1);
            if (coefficient[0] - low * 10 != 0) {
                break;
            }
            coefficient[0] = low;
            coefficient[1] = high;
            exponent++;
        }
        int coefficientU64Count = (coefficient[1] != 0) ? 2 : 1;
        long count = (n < 0) ? -(long) n : (long) n;
        int coefficientBits = u64StringBitLength(coefficient, coefficientU64Count);
        if ((long) coefficientBits * count > EXACT_POWER_MAX_BITS) {
            return null;
        }
        if (n > 0 && (long) coefficientBits * count <= 126) {
            return null; // the power has at most 126 bits: the check on powerBits below, before any array is allocated
        }
        boolean negative = d128_signFlag(x) && (n & 1) != 0;
        long[] power = new long[2 * EXACT_POWER_MAX_U64_COUNT + 1];
        int powerU64Count = exactCoefficientPower(power, coefficient, coefficientU64Count, count);
        int powerBits = u64StringBitLength(power, powerU64Count);
        long powerExponent = (long) exponent * count;
        boolean remainderNonzero;
        long[] kept = new long[U64_STRING_MAX_COUNT];
        long keptExponent;
        if (n > 0) {
            if (powerBits <= 126) {
                return null; // at most 38 digits: exact, or the multiple-precision path is as quick
            }
            // Drop all but the first 37 or 38 digits: power / 10^dropped.
            int dropped = decimalDigitsAtMost(powerBits) - EXACT_POWER_KEPT_DIGITS;
            long[] tenToDropped = new long[U64_STRING_MAX_COUNT];
            int tenU64Count = powerOfTenU64String(tenToDropped, dropped);
            remainderNonzero = divideU64Strings(kept, power, powerU64Count, tenToDropped, tenU64Count);
            keptExponent = powerExponent + dropped;
        } else {
            // 1 / (power * 10^powerExponent) = (10^scale / power) * 10^(-scale - powerExponent),
            // with scale such that the quotient has 36 or 37 digits.
            int scale = decimalDigitsAtMost(powerBits) + EXACT_POWER_KEPT_DIGITS - 1;
            long[] tenToScale = new long[U64_STRING_MAX_COUNT];
            int tenU64Count = powerOfTenU64String(tenToScale, scale);
            remainderNonzero = divideU64Strings(kept, tenToScale, tenU64Count, power, powerU64Count);
            keptExponent = -(long) scale - powerExponent;
        }
        if (!remainderNonzero) {
            return null; // exact: the multiple-precision path gives the preferred exponent
        }
        // keptExponent is within a few million of zero: |exponent| <= 6177 + 33 and
        // count <= EXACT_POWER_MAX_BITS; finalize overflows or underflows it as needed.
        U128 keptCoefficient = fromLoHi_128_64x64(kept[0], kept[1]);
        return finalize_128_ctxnull(negative, (int) keptExponent, keptCoefficient, RESIDUE_LT_HALF, rounding,
                                    ctxnull);
    }

    // MARK: entries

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
    // Correctly rounded: Go's math/decimal Pown (MultiPrecisionElementary).
    public static Decimal128 d128_pown_rnd_ctxnull(Decimal128 x, int n, int rounding, Context ctxnull) {
        if (rounding == ROUND_05_UP) {
            // Cold route: toward zero, then fix the last digit (Round05Up.java).
            Context tz = new Context(ROUND_TOWARD_ZERO);
            Decimal128 t = d128_pown_rnd_ctxnull(x, n, ROUND_TOWARD_ZERO, tz);
            return round05Up_finish_ctxnull(t, tz.flags, ctxnull);
        }
        if (d128_isNaN(x)) {
            // pown(x, 0) is 1 unless x is a signaling NaN (IEEE 754-2019 §9.2).
            if (n == 0 && d128_isQuietNaN(x)) {
                return d128_fromInt64(1);
            }
            return ctxNanOperand1_ctxnull(ctxnull, x);
        }
        if (d128_isFinite(x) && !d128_isZero(x)) {
            // One correctly rounded operation, whose preferred exponent is pown's
            // n * Q(x): the same result as the evaluation below, without it.
            switch (n) {
                case 1:
                    return x;
                case 2:
                    return d128_square_rnd_ctxnull(x, rounding, ctxnull);
                case -1:
                    return d128_divide_rnd_ctxnull(d128_fromInt64(1), x, rounding, ctxnull);
                case 0:
                    return d128_fromInt64(1);
                default: {
                    Decimal128 result = pownByExactPower(x, n, rounding, ctxnull);
                    if (result != null) {
                        return result;
                    }
                    break;
                }
            }
        }
        UnpackedDecimal dx = unpackedFromD128(x);
        UnroundedResult r = multiPrecisionPown128(dx, n);
        if (r.value.kind == UNPACKED_INFINITY) {
            if (!d128_isInfinite(x)) {
                return ctxSignalDivByZero_ctxnull(ctxnull, r.value.negative); // 0^(n<0)
            }
            return d128_infinity(r.value.negative); // inf^(n>0)
        }
        // r has 37 digits when sticky is set, so the rounding drops at least three and the
        // fraction below its last digit only breaks a tie among them.
        return roundUnroundedResult_ctxnull(r, rounding, ctxnull);
    }

    // MARK: exact builders

    // +/-1 carrying quantum exponent `qExp` (in [-33, 0]); coefficient is 10^(-qExp).
    static Decimal128 d128_oneWithQExp(boolean sign, int qExp) {
        int p = -qExp;
        return new Decimal128(sign, qExp, fromLoHi_128_64x64(pow10_128_dw0(p), pow10_128_dw1(p)));
    }
}
