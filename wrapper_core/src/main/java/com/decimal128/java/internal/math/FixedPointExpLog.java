// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.math;

import static com.decimal128.java.internal.math.ElementaryTables.EXP_T1;
import static com.decimal128.java.internal.math.ElementaryTables.EXP_T2;
import static com.decimal128.java.internal.math.ElementaryTables.EXP_T3;
import static com.decimal128.java.internal.math.ElementaryTables.FIXED_FACT;
import static com.decimal128.java.internal.math.ElementaryTables.FIXED_INV;
import static com.decimal128.java.internal.math.ElementaryTables.FIXED_LN10;
import static com.decimal128.java.internal.math.ElementaryTables.FIXED_P10;
import static com.decimal128.java.internal.math.ElementaryTables.FIXED_P10_SHIFT;
import static com.decimal128.java.internal.math.ElementaryTables.LOG_A1;
import static com.decimal128.java.internal.math.ElementaryTables.LOG_A2;
import static com.decimal128.java.internal.math.ElementaryTables.LOG_A3;
import static com.decimal128.java.internal.math.ElementaryTables.LOG_T1;
import static com.decimal128.java.internal.math.ElementaryTables.LOG_T2;
import static com.decimal128.java.internal.math.ElementaryTables.LOG_T3;
import static com.decimal128.java.internal.math.MultiPrecisionElementary.unsignedToDouble;
import static com.decimal128.java.internal.primitive.PrimitiveTables.pow10_128_dw0;
import static com.decimal128.java.internal.primitive.PrimitiveTables.pow10_128_dw1;
import static com.decimal128.java.internal.primitive.PrimitiveTables.pow10_256_dw0;
import static com.decimal128.java.internal.primitive.PrimitiveTables.pow10_256_dw1;
import static com.decimal128.java.internal.primitive.PrimitiveTables.pow10_256_dw2;
import static com.decimal128.java.internal.primitive.PrimitiveTables.pow10_256_dw3;
import static com.decimal128.java.internal.primitive.DivPow10WordReciprocal.udiv128Pow10;

// Fixed-point exp and ln, for pow (D128PowFixedPoint) and the elementary functions
// (FixedPointElementary). Words are least significant first. Products keep the high
// words and drop the rest, so each is low by less than one last bit. A port of
// decimal128-c's FixedPointExpLog.h, copied there from decimal128-c-libbid 7180e91
// (src/bid_fixed.h and src/bid_explog.h); only expFixed differs from libbid: it returns
// the digits, the exponent and whether the fraction is above a half, which the caller
// rounds, instead of a BID value. dividedBy64 and unitOverTen_fixed128 (the C's u128_div64 and
// unitOverTen_fixed128) are decimal128-c's.
//
// In Java: a three-word fraction (the C's Fixed192) is a long[3]; the functions that make one
// write it into an array the caller passes (which may be one of the operands: each reads
// its operands before it writes), and never into a table. A 128-bit value (the C's u128)
// is its two words, high and low; a function that returns one writes it into a long[2]
// {low, high}.
final class FixedPointExpLog {

    private FixedPointExpLog() {
    }

    /// p10lo / p10hi are the words of 10^k, for k from 0 to 38.
    static long p10lo(int k) {
        return pow10_128_dw0(k);
    }

    static long p10hi(int k) {
        return pow10_128_dw1(k);
    }

    /// t[0 ..< 4] = 10^k, for k from 0 to 77 (the C's pow10_4).
    static void pow10Words(int k, long[] t) {
        if (k <= 38) {
            t[0] = p10lo(k);
            t[1] = p10hi(k);
            t[2] = 0;
            t[3] = 0;
            return;
        }
        t[0] = pow10_256_dw0(k - 39);
        t[1] = pow10_256_dw1(k - 39);
        t[2] = pow10_256_dw2(k - 39);
        t[3] = pow10_256_dw3(k - 39);
    }

    /// The carry out of a 64-bit sum s = a + b (no carry in).
    private static long carryOf(long s, long b) {
        return (Long.compareUnsigned(s, b) < 0) ? 1L : 0L;
    }

    /// The carry out of a + b + c (c 0 or 1), whose 64-bit sum is sum (the C's addCarry64).
    private static long carryOfSum(long a, long b, long sum) {
        return ((a & b) | ((a | b) & ~sum)) >>> 63;
    }

    /// The borrow out of a - b - c (c 0 or 1), whose 64-bit difference is difference (the
    /// C's subBorrow64).
    private static long borrowOfDifference(long a, long b, long difference) {
        return ((~a & b) | (~(a ^ b) & difference)) >>> 63;
    }

    /// The high word of the 128-bit x * y + p + q (which cannot overflow 128 bits); its low
    /// word is x * y + p + q.
    private static long multiplyAddHigh(long x, long y, long p, long q) {
        long lo = x * y;
        long hi = Math.unsignedMultiplyHigh(x, y);
        long s = lo + p;
        hi += carryOf(s, p);
        long s2 = s + q;
        hi += carryOf(s2, q);
        return hi;
    }

    // MARK: - Three-word fractions (the C's Fixed192)

    /// r = a + b; returns the carry out (the C's add_fixed192).
    static long add_fixed192(long[] r, long[] a, long[] b) {
        long a0 = a[0], a1 = a[1], a2 = a[2], b0 = b[0], b1 = b[1], b2 = b[2];
        long r0 = a0 + b0;
        long c = carryOfSum(a0, b0, r0);
        long r1 = a1 + b1 + c;
        c = carryOfSum(a1, b1, r1);
        long r2 = a2 + b2 + c;
        c = carryOfSum(a2, b2, r2);
        r[0] = r0;
        r[1] = r1;
        r[2] = r2;
        return c;
    }

    /// r = a - b, modulo 2^192 (the C's sub_fixed192).
    static void sub_fixed192(long[] r, long[] a, long[] b) {
        long a0 = a[0], a1 = a[1], a2 = a[2], b0 = b[0], b1 = b[1], b2 = b[2];
        long r0 = a0 - b0;
        long c = borrowOfDifference(a0, b0, r0);
        long r1 = a1 - b1 - c;
        c = borrowOfDifference(a1, b1, r1);
        long r2 = a2 - b2 - c;
        r[0] = r0;
        r[1] = r1;
        r[2] = r2;
    }

    /// r = the high 192 bits of a * b (the C's mul_fixed192).
    static void mul_fixed192(long[] r, long[] a, long[] b) {
        long a0 = a[0], a1 = a[1], a2 = a[2], b0 = b[0], b1 = b[1], b2 = b[2];
        long h = Math.unsignedMultiplyHigh(a0, b0);
        long r1 = a0 * b1 + h;
        long t = multiplyAddHigh(a0, b1, h, 0);
        long r2 = a0 * b2 + t;
        long r3 = multiplyAddHigh(a0, b2, t, 0);
        long c = multiplyAddHigh(a1, b0, r1, 0);
        long n2 = a1 * b1 + r2 + c;
        c = multiplyAddHigh(a1, b1, r2, c);
        r2 = n2;
        long n3 = a1 * b2 + r3 + c;
        long r4 = multiplyAddHigh(a1, b2, r3, c);
        r3 = n3;
        c = multiplyAddHigh(a2, b0, r2, 0);
        n3 = a2 * b1 + r3 + c;
        c = multiplyAddHigh(a2, b1, r3, c);
        r3 = n3;
        long w1 = a2 * b2 + r4 + c;
        long w2 = multiplyAddHigh(a2, b2, r4, c);
        r[0] = r3;
        r[1] = w1;
        r[2] = w2;
    }

    /// r = the high 192 bits of a * a (the C's sqr_fixed192): the products of two different words,
    /// doubled, and the squares of the words.
    static void sqr_fixed192(long[] r, long[] a) {
        long a0 = a[0], a1 = a[1], a2 = a[2];
        long c1 = a0 * a1, h = Math.unsignedMultiplyHigh(a0, a1);
        long c2 = a0 * a2 + h;
        h = multiplyAddHigh(a0, a2, h, 0);
        long c3 = a1 * a2 + h, c4 = multiplyAddHigh(a1, a2, h, 0);
        long s0Hi = Math.unsignedMultiplyHigh(a0, a0);
        long s1Lo = a1 * a1, s1Hi = Math.unsignedMultiplyHigh(a1, a1);
        long s2Lo = a2 * a2, s2Hi = Math.unsignedMultiplyHigh(a2, a2);
        long x = c1 << 1, low = x + s0Hi;
        long c = carryOfSum(x, s0Hi, low);
        x = (c2 << 1) | (c1 >>> 63);
        low = x + s1Lo + c;
        c = carryOfSum(x, s1Lo, low);
        x = (c3 << 1) | (c2 >>> 63);
        long r0 = x + s1Hi + c;
        c = carryOfSum(x, s1Hi, r0);
        x = (c4 << 1) | (c3 >>> 63);
        long r1 = x + s2Lo + c;
        c = carryOfSum(x, s2Lo, r1);
        r[0] = r0;
        r[1] = r1;
        r[2] = s2Hi + (c4 >>> 63) + c;
    }

    /// The high 128 bits of the 128-bit a * b, into out {low, high} (the C's mul_fixed128).
    private static void mul_fixed128(long[] out, long aLo, long aHi, long bLo, long bHi) {
        long xLo = aLo * bHi, xHi = Math.unsignedMultiplyHigh(aLo, bHi);
        long yLo = aHi * bLo, yHi = Math.unsignedMultiplyHigh(aHi, bLo);
        long mLo = Math.unsignedMultiplyHigh(aLo, bLo);
        long mHi = 0;
        long s = mLo + xLo;
        mHi += carryOf(s, xLo);
        mLo = s;
        s = mLo + yLo;
        mHi += carryOf(s, yLo);
        mLo = s;
        long rLo = aHi * bHi;
        long rHi = Math.unsignedMultiplyHigh(aHi, bHi);
        s = rLo + xHi;
        rHi += carryOf(s, xHi);
        rLo = s;
        s = rLo + yHi;
        rHi += carryOf(s, yHi);
        rLo = s;
        s = rLo + mHi;
        rHi += carryOf(s, mHi);
        rLo = s;
        out[0] = rLo;
        out[1] = rHi;
    }

    // MARK: - Word strings

    /// r[ro ..< ro + na + nb] = a * b (the C's mul_u64Array).
    static void mul_u64Array(long[] r, int ro, long[] a, int na, long[] b, int nb) {
        for (int i = 0; i < na + nb; i++) {
            r[ro + i] = 0;
        }
        for (int i = 0; i < na; i++) {
            long c = 0;
            long ai = a[i];
            for (int j = 0; j < nb; j++) {
                long bj = b[j];
                long rij = r[ro + i + j];
                long hi = multiplyAddHigh(ai, bj, rij, c);
                r[ro + i + j] = ai * bj + rij + c;
                c = hi;
            }
            r[ro + i + nb] = c;
        }
    }

    /// r[ro ..< ro + 2 n] = a * a, as mul_u64Array(r, ro, a, n, a, n) gives it: the products of two
    /// different words once, doubled, then the squares of the words (the C's sqr_u64Array).
    static void sqr_u64Array(long[] r, int ro, long[] a, int n) {
        for (int i = 0; i < 2 * n; i++) {
            r[ro + i] = 0;
        }
        for (int i = 0; i < n; i++) {
            long c = 0;
            long ai = a[i];
            for (int j = i + 1; j < n; j++) {
                long aj = a[j];
                long rij = r[ro + i + j];
                long hi = multiplyAddHigh(ai, aj, rij, c);
                r[ro + i + j] = ai * aj + rij + c;
                c = hi;
            }
            r[ro + i + n] = c;
        }
        long top = 0, c = 0;
        for (int i = 0; i < 2 * n; i++) {
            long w = r[ro + i];
            r[ro + i] = (w << 1) | top;
            top = w >>> 63;
        }
        for (int i = 0; i < n; i++) {
            long ai = a[i], sLo = ai * ai, sHi = Math.unsignedMultiplyHigh(ai, ai);
            long x = r[ro + 2 * i], v = x + sLo + c;
            c = carryOfSum(x, sLo, v);
            r[ro + 2 * i] = v;
            x = r[ro + 2 * i + 1];
            v = x + sHi + c;
            c = carryOfSum(x, sHi, v);
            r[ro + 2 * i + 1] = v;
        }
    }

    /// r[0 ..< n] = a[0 ..< na] >> s (the C's shr_u64Array).
    static void shr_u64Array(long[] r, int n, long[] a, int na, int s) {
        int ws = s >> 6;
        int bs = s & 63;
        for (int i = 0; i < n; i++) {
            long lo = (i + ws < na) ? a[i + ws] : 0;
            long hi = (i + ws + 1 < na) ? a[i + ws + 1] : 0;
            r[i] = (bs == 0) ? lo : ((lo >>> bs) | (hi << (64 - bs)));
        }
    }

    /// a[0 ..< n] = -a, modulo 2^(64 n) (the C's neg_u64Array).
    static void neg_u64Array(long[] a, int n) {
        long b = 0;
        for (int i = 0; i < n; i++) {
            long ai = a[i];
            long v = 0 - ai - b;
            b = borrowOfDifference(0, ai, v);
            a[i] = v;
        }
    }

    /// c * 10^q for c < 10^34 and -80 <= q < 0, as p / 2^(the return value) (the C's
    /// ofDecimal_u64Array); p has seven words.
    static int ofDecimal_u64Array(long[] p, long cLo, long cHi, int q) {
        int j = (15 - q) >> 4;
        long m = p10lo(16 * j + q);
        long[] cw = new long[3];
        long h = Math.unsignedMultiplyHigh(cLo, m);
        cw[0] = cLo * m;
        cw[1] = cHi * m + h;
        cw[2] = multiplyAddHigh(cHi, m, h, 0);
        mul_u64Array(p, 0, cw, 3, FIXED_P10[j], 4);
        return FIXED_P10_SHIFT[j];
    }

    /// |c * 10^q|, below 10^18 and at least 10^-35, as 256 fraction bits and an integer
    /// word, into o[0 ..< 5] (the C's ofDecimal_fixed64_256).
    static void ofDecimal_fixed64_256(long[] o, long cLo, long cHi, int q) {
        if (q >= 0) {
            o[0] = 0;
            o[1] = 0;
            o[2] = 0;
            o[3] = 0;
            o[4] = cLo * p10lo(q);
        } else {
            long[] p = new long[7];
            int sh = ofDecimal_u64Array(p, cLo, cHi, q);
            shr_u64Array(o, 5, p, 7, sh - 256);
        }
    }

    /// floor((aHi:aLo) / 10^k), k from 0 to 19, into out {low, high}: reciprocal multiplies,
    /// no divide (the C's divPow10_q128r64_128). The remainder is aLo - out[0] * 10^k.
    static void divPow10_q128r64_128(long[] out, long aLo, long aHi, int k) {
        long hi = udiv128Pow10(0, aHi, k);
        out[0] = udiv128Pow10(aHi - hi * p10lo(k), aLo, k);
        out[1] = hi;
    }

    /// floor((2^128 - 1) / 10^m), m from 1 to 38: 10^-m in 128 fraction bits, low by less
    /// than a bit, into out {low, high} (the C's unitOverTen_fixed128).
    static void unitOverTen_fixed128(long[] out, int m) {
        out[0] = -1L;
        out[1] = -1L;
        if (m > 19) {
            divPow10_q128r64_128(out, out[0], out[1], 19);
            m -= 19;
        }
        divPow10_q128r64_128(out, out[0], out[1], m);
    }

    // MARK: - exp

    /// The k of expCore when it gives no result.
    static final long NO_EXPONENT = Long.MIN_VALUE;

    /// e^x for |x| = o, at most 14200, as y 10^k: y (three words, into y) has 188 fraction
    /// bits, its error is below 6 of the last, and it is 1 or a last bit less, to 10. It
    /// returns k, or NO_EXPONENT (never in practice) when r is not below ln 10 as computed.
    /// o has 256 fraction bits and an integer word; expCore overwrites it.
    static long expCore(long[] o, boolean neg, long[] y) {
        long whole = o[4];
        if (neg) { // x, rounded down
            whole = -whole - (((o[0] | o[1] | o[2] | o[3]) != 0) ? 1 : 0);
            neg_u64Array(o, 4);
        }
        // k, then r in [0, ln 10). The estimate of k is off by at most 1.
        double t = ((double) whole + unsignedToDouble(o[3]) * 0x1p-64) * 0.43429448190325182765;
        long k = (long) t;
        if ((double) k > t) {
            k--;
        }
        long ak = (k < 0) ? -k : k;
        long[] kl = new long[5];
        long[] r = new long[4];
        long b = 0;
        mul_u64Array(kl, 0, new long[] {ak}, 1, FIXED_LN10, 4);
        long ki = 2 * ak + kl[4];
        if (k >= 0) {
            for (int i = 0; i < 4; i++) {
                long d = o[i] - kl[i] - b;
                b = borrowOfDifference(o[i], kl[i], d);
                r[i] = d;
            }
            whole -= ki + b;
        } else {
            for (int i = 0; i < 4; i++) {
                long s = o[i] + kl[i] + b;
                b = carryOfSum(o[i], kl[i], s);
                r[i] = s;
            }
            whole += ki + b;
        }
        if (whole < 0) {
            k--;
            b = 0;
            for (int i = 0; i < 4; i++) {
                long s = r[i] + FIXED_LN10[i] + b;
                b = carryOfSum(r[i], FIXED_LN10[i], s);
                r[i] = s;
            }
            whole += 2 + b;
        } else if ((whole > 2) || ((whole == 2) && (Long.compareUnsigned(r[3], FIXED_LN10[3]) > 0))) {
            k++;
            b = 0;
            for (int i = 0; i < 4; i++) {
                long d = r[i] - FIXED_LN10[i] - b;
                b = borrowOfDifference(r[i], FIXED_LN10[i], d);
                r[i] = d;
            }
            whole -= 2 + b;
        }
        // r = i1/4 + i2/32 + i3/256 + s, the s < 2^-8 being low by at most 1.1 last bits
        int i1 = (((int) whole) << 2) | (int) (r[3] >>> 62);
        int i2 = (int) (r[3] >>> 59) & 7;
        int i3 = (int) (r[3] >>> 56) & 7;
        if (Integer.compareUnsigned(i1, 9) > 0) {
            return NO_EXPONENT;
        }
        long[] s = {r[1], r[2], r[3] & ((1L << 56) - 1)};
        // e = e^s - 1 = s + s^2 (1/2! + s/3! + ... + s^18/20!). The high terms need 128 bits.
        long s2Lo = s[1];
        long s2Hi = s[2];
        long hLo = FIXED_FACT[20][1];
        long hHi = FIXED_FACT[20][2];
        long[] product = new long[2];
        for (int n = 19; n >= 9; n--) {
            mul_fixed128(product, hLo, hHi, s2Lo, s2Hi);
            long lo = FIXED_FACT[n][1] + product[0];
            hHi = FIXED_FACT[n][2] + product[1] + carryOf(lo, product[0]);
            hLo = lo;
        }
        long[] p = {0, hLo, hHi};
        long[] tmp = new long[3];
        for (int n = 8; n >= 2; n--) {
            mul_fixed192(tmp, p, s);
            add_fixed192(p, FIXED_FACT[n], tmp);
        }
        long[] e = new long[3];
        sqr_fixed192(e, s);
        mul_fixed192(e, e, p);
        add_fixed192(e, s, e);
        // Last bits of error, all told: e below 2.7, m below 4.5 (2^-192); a below 1.9, and y
        // below 6 (2^-188). Times 10^33, that is below 2^-75 of a unit in the last place.
        long[] m = new long[3];
        mul_fixed192(tmp, EXP_T3[i3], e);
        add_fixed192(m, EXP_T3[i3], e);
        add_fixed192(m, m, tmp);
        long[] a = new long[3];
        mul_fixed192(tmp, EXP_T1[i1], EXP_T2[i2]);
        add_fixed192(a, EXP_T1[i1], tmp);
        mul_fixed192(tmp, a, m);
        add_fixed192(y, a, tmp);
        return k;
    }

    /// The result of expFixed: its 34 digits z (zHi:zLo) * 10^e10, and whether the fraction
    /// after z is above a half.
    value record ExpFixedResult(long zLo, long zHi, boolean aboveHalf, int e10) {
    }

    /// The same times 10^n or, when less1, minus 1, as its 34 digits z * 10^e10 and whether
    /// the fraction after z is above a half; the error is below 2^-window of a unit. With
    /// less1 the result must be at least 10^33 (x at least 77). null when that does not
    /// decide the rounding, or near the ends of the range.
    static ExpFixedResult expFixed(long[] o, boolean neg, int n, boolean less1, int window) {
        long[] y = new long[3];
        long kk = expCore(o, neg, y);
        if (kk == NO_EXPONENT) {
            return null;
        }
        int k = (int) kk;
        long[] w = new long[5];
        mul_u64Array(w, 0, y, 3, new long[] {p10lo(33), p10hi(33)}, 2);
        long zHi = (w[3] >>> 60) | (w[4] << 4);
        long zLo = (w[2] >>> 60) | (w[3] << 4);
        long frHi = (w[2] << 4) | (w[1] >>> 60);
        long frLo = (w[1] << 4) | (w[0] >>> 60);
        if (less1) {
            if (k < 33) {
                return null;
            }
            // 1 is 10^(33 - k) of a unit: the whole unit at k = 33, a fraction of 128 bits up
            // to k = 71, and beyond that below the error.
            long oneLo = 0, oneHi = 0;
            if (k == 33) {
                zHi -= (zLo == 0) ? 1 : 0;
                zLo -= 1;
            } else if (k - 33 <= 38) {
                long[] one = new long[2];
                unitOverTen_fixed128(one, k - 33);
                oneLo = one[0];
                oneHi = one[1];
            }
            if (isBelow128(frLo, frHi, oneLo, oneHi)) {
                zHi -= (zLo == 0) ? 1 : 0;
                zLo -= 1;
            }
            frHi = frHi - oneHi - ((Long.compareUnsigned(frLo, oneLo) < 0) ? 1 : 0);
            frLo -= oneLo;
        }
        // gap = 2^(128 - window), half = 2^127; window is from 1 to 127 (42 or 74 here).
        int gapBit = 128 - window;
        long gapLo = (gapBit < 64) ? 1L << gapBit : 0;
        long gapHi = (gapBit < 64) ? 0 : 1L << (gapBit - 64);
        long twoGapLo = gapLo << 1;
        long twoGapHi = (gapHi << 1) | (gapLo >>> 63);
        // fr + gap < 2 gap, and fr - half + gap < 2 gap, modulo 2^128
        long aLo = frLo + gapLo;
        long aHi = frHi + gapHi + carryOf(aLo, gapLo);
        long bHi = frHi - (1L << 63);
        long bLo = frLo + gapLo;
        bHi = bHi + gapHi + carryOf(bLo, gapLo);
        if (isBelow128(aLo, aHi, twoGapLo, twoGapHi) || isBelow128(bLo, bHi, twoGapLo, twoGapHi)) {
            return null;
        }
        // The last exponent in range is left out, for rounding up to the next.
        int e10 = k + n - 33;
        long t33Lo = p10lo(33), t33Hi = p10hi(33), t34Lo = p10lo(34), t34Hi = p10hi(34);
        if (isBelow128(zLo, zHi, t33Lo, t33Hi) || !isBelow128(zLo, zHi, t34Lo, t34Hi) || (e10 < -6176)
            || (e10 > 6110)) {
            return null;
        }
        return new ExpFixedResult(zLo, zHi, frHi < 0, e10);
    }

    /// The unsigned 128-bit (aHi:aLo) < (bHi:bLo).
    static boolean isBelow128(long aLo, long aHi, long bLo, long bHi) {
        return (aHi != bHi) ? Long.compareUnsigned(aHi, bHi) < 0 : Long.compareUnsigned(aLo, bLo) < 0;
    }

    // MARK: - ln

    /// s += f, s four words and f three (the C's addFraction).
    private static void addFraction(long[] s, long[] f) {
        long b = 0;
        for (int i = 0; i < 3; i++) {
            long v = s[i] + f[i] + b;
            b = carryOfSum(s[i], f[i], v);
            s[i] = v;
        }
        s[3] += b;
    }

    /// s += k (whole + f / 2^256), to within a last bit (the C's addMultiple).
    static void addMultiple(long[] s, long[] f, long whole, int k) {
        long a = (k < 0) ? -(long) k : k;
        long[] p = new long[5];
        long b = 0;
        mul_u64Array(p, 0, new long[] {a}, 1, f, 4);
        p[4] += whole * a;
        if (k >= 0) {
            for (int i = 0; i < 4; i++) {
                long v = s[i] + p[i + 1] + b;
                b = carryOfSum(s[i], p[i + 1], v);
                s[i] = v;
            }
        } else {
            for (int i = 0; i < 4; i++) {
                long v = s[i] - p[i + 1] - b;
                b = borrowOfDifference(s[i], p[i + 1], v);
                s[i] = v;
            }
        }
    }

    /// v = (1 + v) a / 2^bits - 1, exactly, with a / 2^bits just above 1 / (1 + v) (the C's
    /// shrink).
    private static void shrink(long[] v, long a, int bits) {
        long[] w = new long[4];
        mul_u64Array(w, 0, new long[] {a}, 1, v, 3);
        w[3] += a;
        for (int i = 0; i < 3; i++) {
            v[i] = (w[i] >>> bits) | (w[i + 1] << (64 - bits));
        }
    }

    /// s += ln(1 + v), to within 3 last bits. It overwrites v (the C's lnCore).
    static void lnCore(long[] v, long[] s) {
        int i = (int) (v[2] >>> 61);
        addFraction(s, LOG_T1[i]);
        shrink(v, LOG_A1[i], 6);
        i = (int) (v[2] >>> 58);
        addFraction(s, LOG_T2[i]);
        shrink(v, LOG_A2[i], 9);
        i = (int) (v[2] >>> 55);
        addFraction(s, LOG_T3[i]);
        shrink(v, LOG_A3[i], 12);
        // ln(1 + z) = z - z^2 (1/2 - z/3 + ... - z^23/25). The high terms need 128 bits.
        long[] z = {v[0], v[1], v[2]};
        long z2Lo = z[1];
        long z2Hi = z[2];
        long hLo = FIXED_INV[25][1];
        long hHi = FIXED_INV[25][2];
        long[] product = new long[2];
        for (int n = 24; n >= 9; n--) {
            mul_fixed128(product, hLo, hHi, z2Lo, z2Hi);
            long lo = FIXED_INV[n][1] - product[0];
            hHi = FIXED_INV[n][2] - product[1] - ((Long.compareUnsigned(FIXED_INV[n][1], product[0]) < 0) ? 1 : 0);
            hLo = lo;
        }
        long[] p = {0, hLo, hHi};
        long[] tmp = new long[3];
        for (int n = 8; n >= 2; n--) {
            mul_fixed192(tmp, p, z);
            sub_fixed192(p, FIXED_INV[n], tmp);
        }
        long[] l = new long[3];
        sqr_fixed192(l, z);
        mul_fixed192(l, l, p);
        sub_fixed192(l, z, l);
        addFraction(s, l);
    }

    /// |ln(1 + d * 10^q)| or, when neg, |ln(1 - d * 10^q)|, as m / 2^(the return value),
    /// for d * 10^q below 2^-16. The error is below 2^-187 of it (the C's lnNear1).
    static int lnNear1(long dLo, long dHi, int q, boolean neg, long[] m) {
        long[] p = new long[7];
        int sh = ofDecimal_u64Array(p, dLo, dHi, q);
        int top = 6;
        while (p[top] == 0) {
            top--;
        }
        int cut = 64 * top + (64 - Long.numberOfLeadingZeros(p[top])) - 192;
        long[] z = new long[3]; // |x - 1| = z / 2^(192 + g), and the same as a fraction
        long[] f = new long[3];
        shr_u64Array(z, 3, p, 7, cut);
        int g = sh - cut - 192;
        shr_u64Array(f, 3, z, 3, g);
        long[] h = {FIXED_INV[13][0], FIXED_INV[13][1], FIXED_INV[13][2]};
        long[] t = new long[3];
        long carry = 0;
        for (int n = 12; n >= 2; n--) {
            mul_fixed192(t, h, f);
            if (neg) {
                carry = add_fixed192(h, FIXED_INV[n], t);
            } else {
                sub_fixed192(h, FIXED_INV[n], t);
            }
        }
        mul_fixed192(t, f, h);
        mul_fixed192(t, z, t);
        carry = 0;
        long[] y = new long[3];
        if (neg) {
            carry = add_fixed192(y, z, t);
        } else {
            sub_fixed192(y, z, t);
        }
        m[0] = y[0];
        m[1] = y[1];
        m[2] = y[2];
        m[3] = carry;
        return 192 + g;
    }
}
