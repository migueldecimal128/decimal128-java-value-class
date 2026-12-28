// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.math;

import static com.decimal128.java.Decimal128.d128_qExp;
import static com.decimal128.java.Decimal128.d128_signFlag;
import static com.decimal128.java.Decimal128.d128_u128;
import static com.decimal128.java.Decimal128.decimalFNZ_64x64;
import static com.decimal128.java.internal.core.Finalize.finalize_128_ctxnull;
import static com.decimal128.java.internal.math.ElementaryTables.FIXED_FACT;
import static com.decimal128.java.internal.math.ElementaryTables.FIXED_INVLN10_512;
import static com.decimal128.java.internal.math.ElementaryTables.FIXED_INVLN2_511;
import static com.decimal128.java.internal.math.ElementaryTables.FIXED_LN10;
import static com.decimal128.java.internal.math.ElementaryTables.FIXED_LN2;
import static com.decimal128.java.internal.math.ElementaryTables.FIXED_P10;
import static com.decimal128.java.internal.math.ElementaryTables.FIXED_P10_SHIFT;
import static com.decimal128.java.internal.math.FixedPointExpLog.NO_EXPONENT;
import static com.decimal128.java.internal.math.FixedPointExpLog.addMultiple;
import static com.decimal128.java.internal.math.FixedPointExpLog.expCore;
import static com.decimal128.java.internal.math.FixedPointExpLog.expFixed;
import static com.decimal128.java.internal.math.FixedPointExpLog.add_fixed192;
import static com.decimal128.java.internal.math.FixedPointExpLog.mul_fixed192;
import static com.decimal128.java.internal.math.FixedPointExpLog.sub_fixed192;
import static com.decimal128.java.internal.math.FixedPointExpLog.isBelow128;
import static com.decimal128.java.internal.math.FixedPointExpLog.lnCore;
import static com.decimal128.java.internal.math.FixedPointExpLog.lnNear1;
import static com.decimal128.java.internal.math.FixedPointExpLog.p10hi;
import static com.decimal128.java.internal.math.FixedPointExpLog.p10lo;
import static com.decimal128.java.internal.math.FixedPointExpLog.pow10U64Array;
import static com.decimal128.java.internal.math.FixedPointExpLog.ofDecimal_fixed64_256;
import static com.decimal128.java.internal.math.FixedPointExpLog.ofDecimal_u64Array;
import static com.decimal128.java.internal.math.FixedPointExpLog.mul_u64Array;
import static com.decimal128.java.internal.math.FixedPointExpLog.neg_u64Array;
import static com.decimal128.java.internal.math.FixedPointExpLog.shr_u64Array;
import static com.decimal128.java.internal.primitive.CalcBitLenDigitLen.digitLen_int_128;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_GT_HALF;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_LT_HALF;
import static com.decimal128.java.internal.primitive.U128Arith.fromLoHi_128_64x64;
import static com.decimal128.java.internal.primitive.DivPow10U64Reciprocal.udiv128Pow10;

import com.decimal128.java.Decimal128;
import com.decimal128.java.internal.core.Context;
import com.decimal128.java.internal.math.FixedPointExpLog.ExpFixedResult;
import com.decimal128.java.internal.primitive.U128;

// exp, exp2, exp10, e^x - 1, 2^x - 1, 10^x - 1, ln, log2, log10 and ln(1 + x) in its three bases in fixed
// point, decimal128-c-libbid's method (src/bid128_exp.c and src/bid128_log.c): e^x as
// 10^k e^r with e^r from tables and a short series in 192 bits, ln x as k ln 10 + e ln 2 +
// ln(1 + v) from tables and a short series in 256 bits. The error is far below a unit in
// the last place, so it decides the rounding of nearly every result.
//
// A port of decimal128-c's FixedPointElementary.c, itself ported from decimal128-c-libbid
// 4003c4c: d128bid_exp, d128bid_exp10, d128bid_expm1 and expm1Near0 (src/bid128_exp.c);
// logAny, logNear1, firstDigit, d128bid_log1p, divideByLn2 and divideByLn10
// (src/bid128_log.c); d128bid_fixed_decimal and d128bid_fixed_round (src/bid_fixed.c).
// Where c-libbid goes on to its 512-bit series or its wide path, or nudges a short number,
// these return null and the caller's multiple-precision path decides, except that the log of
// 1 + x nudges a tiny x as d128bid_log1p does (d128bid_nudge, src/bid_wide.c). 2^x is d128bid_exp2
// (src/bid128_exp.c, 7180e91) without its whole numbers, which the caller takes. 2^x - 1,
// 10^x - 1 and the logs of 1 + x in bases 2 and 10, which c-libbid does not have, are its
// e^x - 1 on x ln 2 and x ln 10 and its ln(1 + x) divided as its log2 and log10 divide ln x.
//
// Each returns the correctly rounded result, with its flags (inexact) in ctxnull, when the
// fixed-point value decides the rounding. It returns null, with no flags, when it does not:
// an exact result (which takes the preferred exponent), one within the error of half way
// between two decimal128 values, or an input outside the range it covers (near the ends of
// the exponent range, or so near 0 or 1 that the result is a short number nudged). The
// caller then computes the result in multiple precision (MultiPrecisionElementary), as
// before.
final class FixedPointElementary {

    private FixedPointElementary() {
    }

    /// The bases of the logarithms. They are the values D128LogP1ExpM1's LOGP1_BASE_* use.
    static final int FIXED_POINT_BASE_E = 0;
    static final int FIXED_POINT_BASE_2 = 2;
    static final int FIXED_POINT_BASE_10 = 10;

    /// 1 / ln 2 with 255 fraction bits and 1 / ln 10 with 256: the top four words of the C's
    /// FIXED_INVLN2_511 and FIXED_INVLN10_512 (which it reads as FIXED_INVLN2_511 + 4).
    private static final long[] INVERSE_LN2_TOP_WORDS = java.util.Arrays.copyOfRange(FIXED_INVLN2_511, 4, 8);
    private static final long[] INVERSE_LN10_TOP_WORDS = java.util.Arrays.copyOfRange(FIXED_INVLN10_512, 4, 8);

    // MARK: - Rounding

    /// m / 2^sh (m has n words, at most 9, sh at least 192) as its 34 digits z *
    /// 10^(d - 33), d being the power of ten of the first digit, guessed as guess and
    /// corrected up to three times, and whether the fraction after z is above a half. null
    /// when the fraction is within 2^-window (window at most 256) of 0 or of a half, so that
    /// an error below that might change the rounding (the C's fixedDecimal, whose *guess is
    /// the returned e10 + 33).
    static ExpFixedResult fixedDecimal(long[] m, int n, int sh, int guess, int window) {
        int d = guess;
        long[] p = new long[14];
        long[] o = new long[7]; // 256 fraction bits, then 192 integer bits
        long[] t = new long[4];
        long zLo, zHi;
        long t34Lo = p10lo(34), t34Hi = p10hi(34), t33Lo = p10lo(33), t33Hi = p10hi(33);
        for (int tries = 0;; tries++) {
            if ((tries == 4) || (d > 33) || (d < -42)) {
                return null;
            }
            pow10U64Array(33 - d, t);
            mul_u64Array(p, 1, m, n, t, 4); // and 64 more fraction bits, so that sh + 64 >= 256
            shr_u64Array(o, 7, p, n + 5, sh - 192);
            zLo = o[4];
            zHi = o[5];
            if ((o[6] != 0) || !isBelow128(zLo, zHi, t34Lo, t34Hi)) {
                d++;
            } else if (isBelow128(zLo, zHi, t33Lo, t33Hi)) {
                d--;
            } else {
                break;
            }
        }
        // The fraction is within the window of 0, a half or 1 when its bits after the first,
        // up to the window, are all equal.
        long[] f = {o[0] << 1, (o[1] << 1) | (o[0] >>> 63), (o[2] << 1) | (o[1] >>> 63), (o[3] << 1) | (o[2] >>> 63)};
        long ones = -1L, all0 = 0, all1 = ones;
        for (int left = window - 1, i = 3; left > 0; left -= 64, i--) {
            long mask = (left >= 64) ? ones : ~(ones >>> left);
            all0 |= f[i] & mask;
            all1 &= f[i] | ~mask;
        }
        if ((all0 == 0) || (all1 == ones)) {
            return null;
        }
        return new ExpFixedResult(zLo, zHi, o[3] < 0, d - 33);
    }

    /// z * 10^e10 and a fraction after it that is neither 0 nor a half, rounded.
    static Decimal128 roundFixed(boolean neg, long zLo, long zHi, boolean aboveHalf, int e10, int rounding,
                                         Context ctxnull) {
        U128 coeff = fromLoHi_128_64x64(zLo, zHi);
        return finalize_128_ctxnull(neg, e10, coeff, aboveHalf ? RESIDUE_GT_HALF : RESIDUE_LT_HALF, rounding,
                                    ctxnull);
    }

    /// A result very slightly above (or, when !above, below) c * 10^q in magnitude, c nonzero,
    /// by less than a tenth of a unit in the 34th digit, rounded (inexact): for an f(x) that
    /// differs from x, or from 1, by far less than that. d128bid_nudge (decimal128-c-libbid
    /// src/bid_wide.c).
    static Decimal128 fixedNudge(boolean neg, long cLo, long cHi, int q, boolean above, int rounding,
                                         Context ctxnull) {
        int pad = 34 - digitLen_int_128(cLo, cHi);
        for (int k = pad; k > 0; k -= 19) { // c * 10^pad < 10^34, so no step overflows
            long t = p10lo((k < 19) ? k : 19);
            long hi = Math.unsignedMultiplyHigh(cLo, t) + cHi * t;
            cLo *= t;
            cHi = hi;
        }
        q -= pad;
        if (above) {
            return roundFixed(neg, cLo, cHi, false, q, rounding, ctxnull);
        }
        // 10^33 less a little is 10^34 - 1 tenths and a little
        if ((cHi == p10hi(33)) && (cLo == p10lo(33))) {
            cLo = p10lo(34);
            cHi = p10hi(34);
            q--;
        }
        return roundFixed(neg, cLo - 1, cHi - ((cLo == 0) ? 1 : 0), true, q, rounding, ctxnull);
    }

    /// fixedDecimal, then rounded.
    private static Decimal128 fixedRound(long[] m, int n, int sh, int guess, boolean neg, int window, int rounding,
                                         Context ctxnull) {
        ExpFixedResult r = fixedDecimal(m, n, sh, guess, window);
        if (r == null) {
            return null;
        }
        return roundFixed(neg, r.zLo(), r.zHi(), r.aboveHalf(), r.e10(), rounding, ctxnull);
    }

    /// The sign, the coefficient (cHi:cLo), the exponent and the power of ten of the first
    /// digit of a finite x.
    private value record FixedOperand(boolean neg, long cLo, long cHi, int q, int sci) {
    }

    private static FixedOperand fixedOperand(Decimal128 x) {
        U128 cx = d128_u128(x);
        int q = d128_qExp(x);
        return new FixedOperand(d128_signFlag(x), cx.dw0, cx.dw1, q, q + digitLen_int_128(cx.dw0, cx.dw1) - 1);
    }

    // MARK: - exp and exp10

    /// Whether (cHi:cLo) * 10^q, at least 1 and below 10^4, is a whole number: the number
    /// when it is, and -1 when it is not.
    private static long wholeNumber(long cLo, long cHi, int q) {
        if (q >= 0) {
            return cLo * p10lo(q);
        }
        if ((cLo & ((1L << ((-q < 31) ? -q : 31)) - 1)) != 0) { // 2^-q divides c
            return -1;
        }
        for (int k = -q; k > 0;) { // c / 10^-q, 19 digits at a time, while nothing is left over
            int step = (k < 19) ? k : 19;
            long d = p10lo(step);
            long hi = udiv128Pow10(0, cHi, step);
            long lo = udiv128Pow10(cHi - hi * d, cLo, step);
            if (cLo - lo * d != 0) { // the remainder, below d
                return -1;
            }
            cLo = lo;
            cHi = hi;
            k -= step;
        }
        return cLo;
    }

    /// e^x for a finite nonzero x.
    static Decimal128 fixedPointExp(Decimal128 x, int rounding, Context ctxnull) {
        FixedOperand a = fixedOperand(x);
        if ((a.sci() > 4) || (a.sci() < -35)) {
            return null;
        }
        long[] o = new long[5];
        ofDecimal_fixed64_256(o, a.cLo(), a.cHi(), a.q());
        if (o[4] > 14200) {
            return null;
        }
        ExpFixedResult r = expFixed(o, a.neg(), 0, false, 74);
        if (r == null) {
            return null;
        }
        return roundFixed(false, r.zLo(), r.zHi(), r.aboveHalf(), r.e10(), rounding, ctxnull);
    }

    /// 10^x for a finite nonzero x. A whole x gives its exact power of ten, with the
    /// preferred exponent 0 (IEEE 754-2019 9.2.2) or as near to it as 34 digits allow.
    static Decimal128 fixedPointExp10(Decimal128 x, int rounding, Context ctxnull) {
        FixedOperand a = fixedOperand(x);
        if ((a.sci() > 3) || (a.sci() < -35)) {
            return null;
        }
        // A whole x is the only exact one, and there is no half way.
        if (a.sci() >= 0) {
            long w = wholeNumber(a.cLo(), a.cHi(), a.q());
            if (w >= 0) {
                int n = a.neg() ? -(int) w : (int) w;
                if ((n < -6176) || (n > 6144)) {
                    return null;
                }
                // The preferred exponent is 0 (IEEE 754-2019 9.2.2); this is as near as 34 digits allow.
                int zeros = (n <= 0) ? 0 : ((n < 33) ? n : 33);
                return decimalFNZ_64x64(false, n - zeros, p10lo(zeros), p10hi(zeros));
            }
        }
        long[] o = new long[5];
        ofDecimal_fixed64_256(o, a.cLo(), a.cHi(), a.q());
        // x = n + the fraction, which is then at least 0
        int n = (int) o[4];
        if (a.neg()) {
            n = -n - (((o[0] | o[1] | o[2] | o[3]) != 0) ? 1 : 0);
            neg_u64Array(o, 4);
        }
        if ((n > 6144) || (n < -6144)) {
            return null;
        }
        // Times ln 10. The error is below 2^-240.
        long[] p = new long[8];
        mul_u64Array(p, 0, o, 4, FIXED_LN10, 4);
        long[] u = new long[5]; // the C's p + 4
        long carry = 0;
        for (int i = 0; i < 4; i++) { // FIXED_LN10 is ln 10 - 2
            carry = addTwiceWord(u, i, o[i], p[i + 4], carry);
        }
        u[4] = carry;
        ExpFixedResult r = expFixed(u, false, n, false, 74);
        if (r == null) {
            return null;
        }
        return roundFixed(false, r.zLo(), r.zHi(), r.aboveHalf(), r.e10(), rounding, ctxnull);
    }

    /// r[i] = the low word of 2 word + addend + carry (the C's u128_add64(u128_add64(
    /// pack_128_64x64(word >> 63, word << 1), addend), carry)); returns the high word, the carry
    /// into the next.
    private static long addTwiceWord(long[] r, int i, long word, long addend, long carry) {
        long s = (word << 1) + addend;
        long c = (Long.compareUnsigned(s, addend) < 0) ? 1 : 0;
        long s2 = s + carry;
        c += (Long.compareUnsigned(s2, carry) < 0) ? 1 : 0;
        r[i] = s2;
        return (word >>> 63) + c;
    }

    /// o = o ln 2, o having 256 fraction bits and an integer word. It is low by less than
    /// 2^-240.
    private static void timesLn2(long[] o) {
        long[] p = new long[9];
        mul_u64Array(p, 0, o, 5, FIXED_LN2, 4);
        for (int i = 0; i < 5; i++) {
            o[i] = p[i + 4];
        }
    }

    /// 2^x for a finite nonzero x that is not a whole number (the caller takes those: 2^n is
    /// pown).
    static Decimal128 fixedPointExp2(Decimal128 x, int rounding, Context ctxnull) {
        FixedOperand a = fixedOperand(x);
        if ((a.sci() > 4) || (a.sci() < -35)) {
            return null;
        }
        // |x| ln 2. It is low by less than 2^-240.
        long[] o = new long[5];
        ofDecimal_fixed64_256(o, a.cLo(), a.cHi(), a.q());
        timesLn2(o);
        if (o[4] > 14200) {
            return null;
        }
        ExpFixedResult r = expFixed(o, a.neg(), 0, false, 74);
        if (r == null) {
            return null;
        }
        return roundFixed(false, r.zLo(), r.zHi(), r.aboveHalf(), r.e10(), rounding, ctxnull);
    }

    // MARK: - e^x - 1, 2^x - 1 and 10^x - 1

    /// o = o ln 10, o having 256 fraction bits and an integer word. It is low by less than
    /// 2^-240.
    private static void timesLn10(long[] o) {
        long[] p = new long[9];
        mul_u64Array(p, 0, o, 5, FIXED_LN10, 4);
        long carry = 0;
        for (int i = 0; i < 5; i++) { // FIXED_LN10 is ln 10 - 2; the integer word stays below 2^15
            carry = addTwiceWord(o, i, o[i], p[i + 4], carry);
        }
    }

    /// e^u - 1 for |u| = p / 2^sh below 2^-16 (p has n words, at most 12): the series, with
    /// 192 bits kept after the leading zeros. The error is below 2^-187 of the result.
    private static Decimal128 expMinusOneNear0(boolean neg, long[] p, int n, int sh, int guess, int rounding,
                                               Context ctxnull) {
        int top = n - 1;
        while (p[top] == 0) {
            top--;
        }
        int cut = 64 * top + (64 - Long.numberOfLeadingZeros(p[top])) - 192;
        long[] z = new long[3]; // |u| = z / 2^(192 + g), and the same as a fraction
        long[] f = new long[3];
        shr_u64Array(z, 3, p, n, cut);
        int g = sh - cut - 192;
        shr_u64Array(f, 3, z, 3, g);
        long[] h = {FIXED_FACT[13][0], FIXED_FACT[13][1], FIXED_FACT[13][2]};
        long[] t = new long[3];
        for (int k = 12; k >= 2; k--) {
            mul_fixed192(t, h, f);
            if (neg) {
                sub_fixed192(h, FIXED_FACT[k], t);
            } else {
                add_fixed192(h, FIXED_FACT[k], t);
            }
        }
        mul_fixed192(t, f, h);
        mul_fixed192(t, z, t);
        long carry = 0;
        long[] m = new long[4];
        if (neg) {
            sub_fixed192(m, z, t);
        } else {
            carry = add_fixed192(m, z, t);
        }
        m[3] = carry;
        return fixedRound(m, 4, 192 + g, guess, neg, 70, rounding, ctxnull);
    }

    /// base^x - 1, for base FIXED_POINT_BASE_E, _2 or _10, for a finite nonzero x.
    static Decimal128 fixedPointExpMinusOne(Decimal128 x, int base, int rounding, Context ctxnull) {
        FixedOperand a = fixedOperand(x);
        if ((a.sci() > ((base == FIXED_POINT_BASE_10) ? 3 : 4)) || (a.sci() < -35)) {
            return null;
        }
        long[] o = new long[5];
        ofDecimal_fixed64_256(o, a.cLo(), a.cHi(), a.q());
        if (base == FIXED_POINT_BASE_10) {
            timesLn10(o);
        }
        if (base == FIXED_POINT_BASE_2) {
            timesLn2(o);
        }
        if ((o[4] == 0) && ((o[3] >>> 48) == 0)) {
            // |u| below 2^-16, which makes x below 1, so q < 0: |x| = p / 2^sh exactly, and for
            // 2^x - 1 and 10^x - 1, |u| = |x| ln base = p (ln base) / 2^(sh + 256), FIXED_LN2 being
            // ln 2 and FIXED_LN10 ln 10 - 2.
            long[] p = new long[7];
            int sh = ofDecimal_u64Array(p, a.cLo(), a.cHi(), a.q());
            if (base == FIXED_POINT_BASE_E) {
                return expMinusOneNear0(a.neg(), p, 7, sh, a.sci(), rounding, ctxnull);
            }
            long[] ln = {FIXED_LN2[0], FIXED_LN2[1], FIXED_LN2[2], FIXED_LN2[3], 0};
            if (base == FIXED_POINT_BASE_10) {
                for (int i = 0; i < 4; i++) {
                    ln[i] = FIXED_LN10[i];
                }
                ln[4] = 2;
            }
            long[] w = new long[12];
            mul_u64Array(w, 0, p, 7, ln, 5);
            return expMinusOneNear0(a.neg(), w, 12, sh + 256, a.sci(), rounding, ctxnull);
        }
        if (a.neg() ? (o[4] >= 85) : (o[4] >= 77)) {
            if (a.neg()) { // e^-85 < 10^-36: -1 and less than a half unit above it
                long t34Lo = p10lo(34), t34Hi = p10hi(34);
                return roundFixed(true, t34Lo - 1, t34Hi - ((t34Lo == 0) ? 1 : 0), true, -34, rounding, ctxnull);
            }
            if (o[4] > 14200) {
                return null;
            }
            ExpFixedResult r = expFixed(o, false, 0, true, 74);
            if (r == null) {
                return null;
            }
            return roundFixed(false, r.zLo(), r.zHi(), r.aboveHalf(), r.e10(), rounding, ctxnull);
        }
        long[] y = new long[3];
        long kk = expCore(o, a.neg(), y);
        if (kk == NO_EXPONENT) {
            return null;
        }
        int k = (int) kk;
        // |e^u - 1|, 192 fraction bits. The error is below 2^-185 (e^u), and |u| is at least
        // 2^-16, so that is below 2^-55 of a unit in the last place.
        long[] m = new long[6];
        int guess;
        if (k >= 0) {
            long[] w = new long[5];
            mul_u64Array(w, 0, y, 3, new long[] {p10lo(k), p10hi(k)}, 2);
            for (int i = 0; i < 6; i++) {
                m[i] = ((i < 5) ? (w[i] << 4) : 0) | ((i > 0) ? (w[i - 1] >>> 60) : 0);
            }
            // the whole part, m[4]:m[3], less 1
            m[4] -= (m[3] == 0) ? 1 : 0;
            m[3] -= 1;
            guess = (k > 0) ? k : ((a.sci() < 0) ? a.sci() : 0);
        } else {
            int j = (15 - k) >> 4;
            long[] unit = {p10lo(16 * j + k)};
            long[] scaled = new long[4];
            long[] w = new long[8];
            mul_u64Array(scaled, 0, y, 3, unit, 1);
            mul_u64Array(w, 0, scaled, 4, FIXED_P10[j], 4);
            shr_u64Array(m, 3, w, 8, 188 + FIXED_P10_SHIFT[j] - 192);
            neg_u64Array(m, 3); // 1 - e^u
            guess = (a.sci() < 0) ? a.sci() : -1;
        }
        return fixedRound(m, 6, 192, guess, a.neg(), 55, rounding, ctxnull);
    }

    // MARK: - Logarithms

    /// s = s / ln 2, half as large: 1 / ln 2 < 2, taken with 255 fraction bits
    private static void divideByLn2(long[] s) {
        long[] p = new long[8];
        mul_u64Array(p, 0, s, 4, INVERSE_LN2_TOP_WORDS, 4);
        for (int i = 0; i < 4; i++) {
            s[i] = p[i + 4];
        }
    }

    /// s = s / ln 10
    private static void divideByLn10(long[] s) {
        long[] p = new long[8];
        mul_u64Array(p, 0, s, 4, INVERSE_LN10_TOP_WORDS, 4);
        for (int i = 0; i < 4; i++) {
            s[i] = p[i + 4];
        }
    }

    /// s = s / ln base, for s with 192 fraction bits
    private static void divideByLnBase(long[] s, int base) {
        if (base == FIXED_POINT_BASE_10) {
            divideByLn10(s);
        } else if (base == FIXED_POINT_BASE_2) {
            divideByLn2(s);
            s[3] = (s[3] << 1) | (s[2] >>> 63); // and not half as large
            s[2] = (s[2] << 1) | (s[1] >>> 63);
            s[1] = (s[1] << 1) | (s[0] >>> 63);
            s[0] <<= 1;
        }
    }

    /// The power of ten of the first digit of s, which has 192 fraction bits; not below -6
    private static int firstDigit(long[] s) {
        long s3 = s[3];
        int d = (Long.compareUnsigned(s3, 1000) >= 0) ? 3
                : ((Long.compareUnsigned(s3, 100) >= 0) ? 2 : ((Long.compareUnsigned(s3, 10) >= 0) ? 1 : 0));
        for (long t = s[2]; (s3 == 0) && (d > -6);) { // after the point
            long hi = Math.unsignedMultiplyHigh(t, 10);
            d--;
            if (hi != 0) {
                break;
            }
            t *= 10;
        }
        return d;
    }

    /// The log of 1 + d * 10^q or, when neg, of 1 - d * 10^q, both below 2^-16: the
    /// series, with 192 bits kept after the leading zeros. The error is below 2^-187 of the
    /// result.
    private static Decimal128 logNear1(int base, long dLo, long dHi, int q, boolean neg, int rounding,
                                       Context ctxnull) {
        long[] m = new long[4];
        int shift = lnNear1(dLo, dHi, q, neg, m);
        int guess = q + digitLen_int_128(dLo, dHi) - 1;
        if (base == FIXED_POINT_BASE_2) {
            divideByLn2(m);
            shift--;
        } else if (base == FIXED_POINT_BASE_10) {
            divideByLn10(m);
        }
        return fixedRound(m, 4, shift, guess, neg, 70, rounding, ctxnull);
    }

    /// s, the log of x, rounded. Below 6 last bits of error, and 10 in base 2. |ln x| >=
    /// 2^-17 here, so that is below 2^-62 of a unit in the last place. In base 10 both are
    /// smaller by ln 10, but for the last bit lost by the division.
    private static Decimal128 roundLog(long[] s, int base, int rounding, Context ctxnull) {
        boolean neg = s[3] < 0;
        if (neg) {
            neg_u64Array(s, 4);
        }
        divideByLnBase(s, base);
        return fixedRound(s, 4, 192, firstDigit(s), neg, 58, rounding, ctxnull);
    }

    /// The log of x in base FIXED_POINT_BASE_*, for a finite x above zero.
    static Decimal128 fixedPointLog(Decimal128 x, int base, int rounding, Context ctxnull) {
        FixedOperand a = fixedOperand(x);
        long cLo = a.cLo(), cHi = a.cHi();
        int q = a.q();
        if ((q <= 0) && (q >= -34)) {
            long oneLo = p10lo(-q), oneHi = p10hi(-q);
            boolean below = isBelow128(cLo, cHi, oneLo, oneHi);
            long dLo, dHi;
            if (below) {
                dLo = oneLo - cLo;
                dHi = oneHi - cHi - ((Long.compareUnsigned(oneLo, cLo) < 0) ? 1 : 0);
            } else {
                dLo = cLo - oneLo;
                dHi = cHi - oneHi - ((Long.compareUnsigned(cLo, oneLo) < 0) ? 1 : 0);
            }
            if ((dLo | dHi) == 0) {
                return null; // x = 1
            }
            if (isBelow128(dLo, dHi, (oneLo >>> 16) | (oneHi << 48), oneHi >>> 16)) {
                return logNear1(base, dLo, dHi, q, below, rounding, ctxnull);
            }
        }
        // x = 10^q 2^e (1 + v)
        int e = ((cHi != 0) ? 64 + (64 - Long.numberOfLeadingZeros(cHi)) : (64 - Long.numberOfLeadingZeros(cLo))) - 1;
        // cf = c << (128 - e), 0 when e is 0
        long cfLo = 0, cfHi = 0;
        if (e != 0) {
            int sh = 128 - e; // 1 to 127
            if (sh >= 64) {
                cfHi = cLo << (sh - 64);
            } else {
                cfHi = (cHi << sh) | (cLo >>> (64 - sh));
                cfLo = cLo << sh;
            }
        }
        long[] v = {0, cfLo, cfHi};
        long[] s = new long[4];
        addMultiple(s, FIXED_LN10, 2, q);
        addMultiple(s, FIXED_LN2, 0, e);
        lnCore(v, s);
        return roundLog(s, base, rounding, ctxnull);
    }

    /// The log of 1 + x in base FIXED_POINT_BASE_*, for a finite nonzero x above -1.
    static Decimal128 fixedPointLogOnePlus(Decimal128 x, int base, int rounding, Context ctxnull) {
        FixedOperand a = fixedOperand(x);
        if (a.sci() < -35) { // ln(1 + x) is x - x^2 / 2: x nudged; in base 2 or 10 it is not
            if (base != FIXED_POINT_BASE_E) {
                return null;
            }
            return fixedNudge(a.neg(), a.cLo(), a.cHi(), a.q(), a.neg(), rounding, ctxnull);
        }
        long cLo = a.cLo(), cHi = a.cHi();
        boolean neg = a.neg();
        int q = a.q();
        long[] w = {cLo, cHi, 0, 0, 0, 0, 0}; // 1 + x = w * 10^q, exactly
        if (q < -38) { // so |x| is below 10^-5
            return logNear1(base, cLo, cHi, q, neg, rounding, ctxnull);
        }
        if (q < 0) {
            long oneLo = p10lo(-q), oneHi = p10hi(-q);
            if (isBelow128(cLo, cHi, (oneLo >>> 16) | (oneHi << 48), oneHi >>> 16)) {
                return logNear1(base, cLo, cHi, q, neg, rounding, ctxnull);
            }
            if (neg && !isBelow128(cLo, cHi, oneLo, oneHi)) {
                return null; // x <= -1: the caller's
            }
            if (neg) {
                w[0] = oneLo - cLo;
                w[1] = oneHi - cHi - ((Long.compareUnsigned(oneLo, cLo) < 0) ? 1 : 0);
            } else {
                w[0] = oneLo + cLo;
                w[1] = oneHi + cHi + ((Long.compareUnsigned(w[0], cLo) < 0) ? 1 : 0);
            }
        } else if (neg) {
            return null; // x <= -1: the caller's
        } else if (a.sci() < 57) { // and beyond that, 1 is too small to matter
            long[] t = new long[4];
            pow10U64Array(q, t);
            mul_u64Array(w, 0, new long[] {cLo, cHi}, 2, t, 4);
            long b = 1;
            for (int i = 0; i < 3; i++) {
                w[i] += b;
                b = ((b != 0) && (w[i] == 0)) ? 1 : 0;
            }
            q = 0;
        }
        // w = 2^e (1 + v), w below 2^192
        int top = 2;
        while (w[top] == 0) {
            top--;
        }
        int e = 64 * top + (64 - Long.numberOfLeadingZeros(w[top])) - 1;
        long[] v = new long[3];
        long[] wide = {0, 0, 0, w[0], w[1], w[2]};
        shr_u64Array(v, 3, wide, 6, e);
        long[] s = new long[4];
        addMultiple(s, FIXED_LN10, 2, q);
        addMultiple(s, FIXED_LN2, 0, e);
        lnCore(v, s);
        return roundLog(s, base, rounding, ctxnull); // the error is as for the log of x
    }
}
