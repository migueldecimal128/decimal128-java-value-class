// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.math;

import static com.decimal128.java.Decimal128.d128_isFinite;
import static com.decimal128.java.Decimal128.d128_isInfinite;
import static com.decimal128.java.Decimal128.d128_isNaN;
import static com.decimal128.java.Decimal128.d128_isZero;
import static com.decimal128.java.Decimal128.d128_qExp;
import static com.decimal128.java.Decimal128.d128_signFlag;
import static com.decimal128.java.Decimal128.d128_u128;
import static com.decimal128.java.Decimal128.d128_zero;
import static com.decimal128.java.internal.core.Context.ctxNanOperand1_ctxnull;
import static com.decimal128.java.internal.core.Context.ctxSignalDivByZero_ctxnull;
import static com.decimal128.java.internal.core.Context.ctxSignalInvalidOperation_ctxnull;
import static com.decimal128.java.internal.core.D128StripTrailingZeros.d128_stripTrailingZeros;
import static com.decimal128.java.internal.core.Finalize.finalize_256_ctxnull;
import static com.decimal128.java.internal.core.InvalidCause.SQUARE_ROOT_OF_NEG_FINITE_NON_ZERO;
import static com.decimal128.java.internal.core.InvalidCause.SQUARE_ROOT_OF_NEG_INFINITY;
import static com.decimal128.java.internal.core.Round.ROUND_05_UP;
import static com.decimal128.java.internal.core.Round.ROUND_TIES_TO_EVEN;
import static com.decimal128.java.internal.core.Round.ROUND_TOWARD_ZERO;
import static com.decimal128.java.internal.core.Round05Up.round05Up_finish_ctxnull;
import static com.decimal128.java.internal.core.U256Sqrt.isqrtFloor;
import static com.decimal128.java.internal.math.FixedPointExpLog.p10lo;
import static com.decimal128.java.internal.math.FixedPointExpLog.pow10U64Array;
import static com.decimal128.java.internal.math.FixedPointExpLog.mul_u64Array;
import static com.decimal128.java.internal.math.FixedPointExpLog.sqr_u64Array;
import static com.decimal128.java.internal.math.MultiPrecisionElementary.U64_STRING_MAX_COUNT;
import static com.decimal128.java.internal.math.MultiPrecisionElementary.divideU64Strings;
import static com.decimal128.java.internal.primitive.CalcBitLenDigitLen.digitLen_int_128;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_EXACT;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_GT_HALF;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_HALF;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_LT_HALF;
import static com.decimal128.java.internal.primitive.Verify.verify;
import static com.decimal128.java.internal.primitive.DivPow10U64Reciprocal.udiv128Pow10;

import com.decimal128.java.Decimal128;
import com.decimal128.java.internal.core.Context;
import com.decimal128.java.internal.primitive.U128;
import com.decimal128.java.internal.primitive.U256;

// rSqrt(x) = 1/sqrt(x), in whole numbers, as squareRoot is (U256Sqrt): for x = c * 10^q with
// q even (an odd q gives 10c and q - 1), 1/sqrt(x) = sqrt(10^m / c) * 10^-((m + q)/2) for an even m
// chosen so that R = floor(10^m / c) has 75 or 76 digits. Its floor square root s has 38 or 39
// digits, and the remainders of the division and of the root give where 1/sqrt(x) lies against s
// and s + 1/2 exactly: correctly rounded in every rounding direction, the exact results included.
// An exact result takes the preferred exponent -floor(Q(x)/2) (IEEE 754-2019 9.2.2), or as near
// to it as 34 digits allow. 1/sqrt(x) is between 10^-3073 and 10^3089, so it neither overflows
// nor underflows. A port of decimal128-c's D128RSqrt.c.
public final class D128RSqrt {

    private D128RSqrt() {
    }

    public static Decimal128 d128_rSqrt_tte(Decimal128 x) {
        return d128_rSqrt_rnd_ctxnull(x, ROUND_TIES_TO_EVEN, null);
    }

    public static Decimal128 d128_rSqrt_rnd(Decimal128 x, int rnd) {
        return d128_rSqrt_rnd_ctxnull(x, rnd, null);
    }

    public static Decimal128 d128_rSqrt_ctx(Decimal128 x, Context ctx) {
        return d128_rSqrt_rnd_ctxnull(x, ctx.round, ctx);
    }

    // IEEE 754-2019 Section 9.2 rSqrt(x) = 1/sqrt(x), correctly rounded. rSqrt(+-0) is +-inf
    // with divideByZero; rSqrt(+inf) is +0.
    public static Decimal128 d128_rSqrt_rnd_ctxnull(Decimal128 x, int rounding, Context ctxnull) {
        if (rounding == ROUND_05_UP) {
            // Cold route: toward zero, then fix the last digit (Round05Up.java).
            Context tz = new Context(ROUND_TOWARD_ZERO);
            Decimal128 t = d128_rSqrt_rnd_ctxnull(x, ROUND_TOWARD_ZERO, tz);
            return round05Up_finish_ctxnull(t, tz.flags, ctxnull);
        }
        if (d128_isFinite(x)) {
            if (d128_isZero(x)) {
                // rSqrt(+-0) = +-inf, a pole: divideByZero (IEEE 754-2019 9.2.1).
                return ctxSignalDivByZero_ctxnull(ctxnull, d128_signFlag(x));
            }
            if (d128_signFlag(x)) {
                return ctxSignalInvalidOperation_ctxnull(ctxnull, SQUARE_ROOT_OF_NEG_FINITE_NON_ZERO);
            }
            return rSqrtFnz(x, rounding, ctxnull);
        }
        if (d128_isNaN(x)) {
            return ctxNanOperand1_ctxnull(ctxnull, x);
        }
        verify("", () -> d128_isInfinite(x));
        if (d128_signFlag(x)) {
            return ctxSignalInvalidOperation_ctxnull(ctxnull, SQUARE_ROOT_OF_NEG_INFINITY);
        }
        return d128_zero(false, 0); // rSqrt(+inf) = +0, no exception
    }

    // The number of words of w[0 ..< n] up to its top nonzero one, at least 1.
    private static int significantU64Indicator(long[] w, int n) {
        while ((n > 1) && (w[n - 1] == 0)) {
            n--;
        }
        return n;
    }

    // Whether w (n words) is a multiple of 10^k, k at most 19.
    private static boolean isMultipleOfPow10(long[] w, int n, int k) {
        long d = p10lo(k), rem = 0;
        for (int i = n - 1; i >= 0; i--) {
            long qi = udiv128Pow10(rem, w[i], k);
            rem = w[i] - qi * d;
        }
        return rem == 0;
    }

    // out[i] = x - y - borrow; returns the borrow out (the C's subBorrow64).
    private static long subtractWithBorrow(long[] out, int i, long x, long y, long borrow) {
        long d = x - y - borrow;
        out[i] = d;
        return ((~x & y) | (~(x ^ y) & d)) >>> 63;
    }

    private static Decimal128 rSqrtFnz(Decimal128 x, int rounding, Context ctxnull) {
        U128 cx = d128_u128(x);
        int q = d128_qExp(x);
        long[] c = {cx.dw0, cx.dw1};
        int qe = q;
        if ((q & 1) != 0) { // 10c * 10^(q - 1), below 10^35 < 2^117
            long hi8 = (c[1] << 3) | (c[0] >>> 61), lo8 = c[0] << 3;
            long hi2 = (c[1] << 1) | (c[0] >>> 63), lo2 = c[0] << 1;
            long lo = lo8 + lo2;
            long carry = (Long.compareUnsigned(lo, lo2) < 0) ? 1 : 0;
            c[0] = lo;
            c[1] = hi8 + hi2 + carry;
            qe = q - 1;
        }
        int d = digitLen_int_128(c[0], c[1]);
        int m = 74 + d + ((74 + d) & 1); // even; 10^m / c is in (10^(m - d), 10^(m - d + 1)]
        // N = 10^m, m at most 110: below 2^366.
        long[] t1 = new long[4], t2 = new long[4], n = new long[8];
        int m1 = (m > 77) ? 77 : m, m2 = m - m1;
        pow10U64Array(m1, t1);
        pow10U64Array(m2, t2);
        mul_u64Array(n, 0, t1, 4, t2, 4);
        int nn = significantU64Indicator(n, 8), nc = significantU64Indicator(c, 2);
        // R = floor(N / c), below 10^76 < 2^253, and whether anything is left over.
        long[] quotient = new long[U64_STRING_MAX_COUNT];
        boolean fraction = divideU64Strings(quotient, n, nn, c, nc);
        long[] r = {quotient[0], quotient[1], quotient[2], quotient[3]};
        U256 sU = isqrtFloor(new U256(r[0], r[1], r[2], r[3])); // s^2 <= R < (s + 1)^2
        long[] s = {sU.dw0, sU.dw1, sU.dw2, sU.dw3};
        // rem = R - s^2, at most 2s
        long[] sq = new long[8], rem = new long[4];
        long b = 0;
        sqr_u64Array(sq, 0, s, 4);
        for (int i = 0; i < 4; i++) {
            b = subtractWithBorrow(rem, i, r[i], sq[i], b);
        }
        // N / c - s^2 = rem + f, with f = (N mod c) / c in [0, 1). Against (s + 1/2)^2 - s^2 = s + 1/4:
        // rem < s is below a half, rem > s above; at rem = s it is f against 1/4.
        int cmp = 0;
        for (int i = 3; i >= 0 && cmp == 0; i--) {
            cmp = Long.compareUnsigned(rem[i], s[i]);
            cmp = (cmp < 0) ? -1 : ((cmp > 0) ? 1 : 0);
        }
        boolean remZero = (rem[0] | rem[1] | rem[2] | rem[3]) == 0;
        int residue;
        if (remZero && !fraction) {
            residue = RESIDUE_EXACT;
        } else if (cmp < 0) {
            residue = RESIDUE_LT_HALF;
        } else if (cmp > 0) {
            residue = RESIDUE_GT_HALF;
        } else {
            // N mod c = N - R c, below c < 2^117; 4 (N mod c) against c.
            long[] rc = new long[6];
            long[] left = new long[2];
            mul_u64Array(rc, 0, r, 4, c, 2);
            b = subtractWithBorrow(left, 0, n[0], rc[0], 0);
            subtractWithBorrow(left, 1, n[1], rc[1], b);
            long fourLo = left[0] << 2;
            long fourHi = (left[1] << 2) | (left[0] >>> 62);
            int against = (fourHi != c[1]) ? Long.compareUnsigned(fourHi, c[1]) : Long.compareUnsigned(fourLo, c[0]);
            residue = (against < 0) ? RESIDUE_LT_HALF : ((against > 0) ? RESIDUE_GT_HALF : RESIDUE_HALF);
        }
        int resultQExp = -((qe + m) / 2); // qe and m even
        Decimal128 result = finalize_256_ctxnull(false, resultQExp, sU, residue, rounding, ctxnull);
        if (residue == RESIDUE_EXACT) {
            // Exact if the digits the rounding dropped were zeros; then the preferred exponent
            // -floor(Q(x)/2), or as near as 34 digits allow.
            int sd = digitLen_int_128(s[0], s[1]); // s <= 10^38 < 2^127
            if (sd > 34 && !isMultipleOfPow10(s, 2, sd - 34)) {
                return result;
            }
            int maxToStrip = -(q >> 1) - d128_qExp(result);
            if (maxToStrip > 0) {
                return d128_stripTrailingZeros(result, maxToStrip);
            }
        }
        return result;
    }
}
