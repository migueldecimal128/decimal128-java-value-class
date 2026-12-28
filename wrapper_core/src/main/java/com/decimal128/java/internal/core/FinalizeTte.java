// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core;

import static com.decimal128.java.internal.primitive.PrimitiveTables.pow10_128_dw0;
import static com.decimal128.java.internal.primitive.PrimitiveTables.pow10_128_dw1;
import static com.decimal128.java.internal.primitive.PrimitiveTables.pow10_256_dw0;
import static com.decimal128.java.internal.primitive.PrimitiveTables.pow10_256_dw1;
import static com.decimal128.java.internal.primitive.PrimitiveTables.pow10_256_dw2;
import static com.decimal128.java.internal.primitive.PrimitiveTables.pow10_256_dw3;
import static com.decimal128.java.internal.primitive.PrimitiveTables.recip10_128_m;
import static com.decimal128.java.internal.primitive.PrimitiveTables.recip10_128_s;

// The reciprocals of 10^j, j in [1, 76] (recip10_128_m / recip10_128_s, in
// PrimitiveTables), for the ties-to-even roundings that divide a wide value by a power of
// ten in one multiply (d128_multiply_tte, d128_add_tte, d128_fma_tte;
// GoUbdKernelGapWorkOrder.md L1, L5, FMA).
//
// The division by d = 10^j (1 <= j <= 76) is by a reciprocal. With l = bitLen(d) - 1,
// s = max(l - 6, 0) and m = floor(2^(128+s) / d), for a dividend p < d * 2^120 and
// a = floor(p / 2^s), the estimate qe = floor(a * m / 2^128) is q = floor(p / d) or
// q - 1:
//   - a < 2^127: for s = l - 6, a < d * 2^(120-s) < 2^(l+1+120-l+6); for s = 0,
//     d <= 100 < 2^7 and a = p < 2^127.
//   - m < 2^125, since m <= 2^(128+s) / 2^l.
//   - qe <= p / d, since a <= p / 2^s and m <= 2^(128+s) / d.
//   - p / d - a * m / 2^128 < (a + m + 1) / 2^128 < 1, so q < qe + 2.
// For j <= 34 the remainder p - qe * d is in [0, 2d), below 2^128 (2 * 10^34 < 2^115),
// so it is exact from the low 128 bits alone, and one comparison with d corrects qe.
// Past j = 34 (divRemPow10_256) the divisor and the remainder take four words; the
// bound on m and the proof are unchanged. The quotients here are below
// 10^34 + 1 < 2^120, inside the bound.
//
// mul64/add64/sub64 are Go's bits.Mul64/Add64/Sub64, so the ties-to-even kernels read
// as the Go reference does.
//
// In Java: a method returns one value, so there is no mul64 / add64 / sub64 / pow10_4.
// The kernels write the product out (Math.unsignedMultiplyHigh for the high word);
// carry / borrow / borrow128 are the carry of a + b (or a + b + 1) and the borrow of
// a - b or of a 128-bit subtraction; pow10w(t, i) is word i of pow10_4(t); and
// divRemPow10_recip128 / divRemPow10_256 fill a caller's TteWords buffer, out.
// shl64 / shr64 give 0 for a shift by 64, as Go's shifts do (Java's mask the count).
public final class FinalizeTte {

    private FinalizeTte() {
    }

    /// The quotient and remainder words of a division by 10^j (a fill-in buffer).
    static final class TteWords {
        long q0, q1, r0, r1, r2, r3;
    }

    /// 1 when a + b (mod 2^64) carried: s is the sum.
    static long carry(long s, long a) {
        return (Long.compareUnsigned(s, a) < 0) ? 1L : 0L;
    }

    /// 1 when a - b borrows.
    static long borrow(long a, long b) {
        return (Long.compareUnsigned(a, b) < 0) ? 1L : 0L;
    }

    /// The borrow of the 128-bit (ah:al) - (bh:bl).
    static long borrow128(long al, long ah, long bl, long bh) {
        long b = borrow(al, bl);
        long h = ah - bh;
        return borrow(ah, bh) | borrow(h, b);
    }

    /// The number of significant bits of w (0 for 0): Go's bits.Len64.
    static int bitLen_u64(long w) {
        return 64 - Long.numberOfLeadingZeros(w);
    }

    static long shl64(long x, int n) {
        return (n >= 64) ? 0L : x << n;
    }

    static long shr64(long x, int n) {
        return (n >= 64) ? 0L : x >>> n;
    }

    static long p10lo(int p) {
        return pow10_128_dw0(p);
    }

    static long p10hi(int p) {
        return pow10_128_dw1(p);
    }

    /// The word i (0..3) of 10^t, t in [0, 77].
    static long pow10w(int t, int i) {
        if (t <= 38) {
            return (i == 0) ? p10lo(t) : (i == 1) ? p10hi(t) : 0L;
        }
        return (i == 0) ? pow10_256_dw0(t - 39) : (i == 1) ? pow10_256_dw1(t - 39)
                : (i == 2) ? pow10_256_dw2(t - 39) : pow10_256_dw3(t - 39);
    }

    /// digitLen_u128 is the number of decimal digits of (hi:lo) (0 for 0): the estimate
    /// from the bit length is the count or one short, and it is short exactly when the
    /// value less 10^t does not borrow. No data-dependent branch.
    static int digitLen_u128(long lo, long hi) {
        int n = (hi != 0) ? 64 + bitLen_u64(hi) : bitLen_u64(lo);
        int t = (n * 1233) >> 12;
        return t + 1 - (int) borrow128(lo, hi, p10lo(t), p10hi(t));
    }

    /// digitLen_u256 is the number of decimal digits of (p3:p2:p1:p0), at most 77 (0 for
    /// 0): the estimate from the bit length is the count or one short, and it is short
    /// exactly when the value less 10^t does not borrow. The bit length is taken by
    /// selects: the values of one band vary in which word is the top one.
    static int digitLen_u256(long p0, long p1, long p2, long p3) {
        int n = bitLen_u64(p0);
        n = (p1 != 0) ? 64 + bitLen_u64(p1) : n;
        n = (p2 != 0) ? 128 + bitLen_u64(p2) : n;
        n = (p3 != 0) ? 192 + bitLen_u64(p3) : n;
        int t = (n * 1233) >> 12;
        long b = borrow(p0, pow10w(t, 0));
        long d = p1 - pow10w(t, 1);
        b = borrow(p1, pow10w(t, 1)) | borrow(d, b);
        d = p2 - pow10w(t, 2);
        b = borrow(p2, pow10w(t, 2)) | borrow(d, b);
        d = p3 - pow10w(t, 3);
        b = borrow(p3, pow10w(t, 3)) | borrow(d, b);
        return t + 1 - (int) b;
    }

    /// divRemPow10_recip128 returns (hi:lo) / 10^j and its remainder, for j in [1, 34] and
    /// a quotient below 2^120, by the reciprocal above and one correction.
    static void divRemPow10_recip128(TteWords out, long lo, long hi, int j) {
        long d0 = p10lo(j), d1 = p10hi(j);
        int s = recip10_128_s(j & 63);
        int sh = s & 63;
        long a0 = (lo >>> sh) | shl64(hi, 64 - sh);
        long a1 = hi >>> sh;
        if (s >= 64) {
            a0 = hi >>> sh;
            a1 = 0;
        }
        long m0 = recip10_128_m((j << 1) & 127);
        long m1 = recip10_128_m(((j << 1) | 1) & 127);
        // q = floor(a * m / 2^128).
        long h00 = Math.unsignedMultiplyHigh(a0, m0);
        long l01 = a0 * m1, h01 = Math.unsignedMultiplyHigh(a0, m1);
        long l10 = a1 * m0, h10 = Math.unsignedMultiplyHigh(a1, m0);
        long l11 = a1 * m1, h11 = Math.unsignedMultiplyHigh(a1, m1);
        long mid = h00 + l01;
        long c1 = carry(mid, h00);
        long c2 = carry(mid + l10, mid);
        long t = h01 + h10;
        long k1 = carry(t, h01);
        long q0 = t + c1;
        k1 |= carry(q0, t);
        t = q0 + l11;
        long k2 = carry(t, q0);
        q0 = t + c2;
        k2 |= carry(q0, t);
        long q1 = h11 + k1 + k2;
        // r = (hi:lo) - q * d, exact in 128 bits; one correction when r >= d.
        long rl = q0 * d0;
        long rh = Math.unsignedMultiplyHigh(q0, d0) + q0 * d1 + q1 * d0;
        long r0 = lo - rl;
        long r1 = hi - rh - borrow(lo, rl);
        long ge = 1L ^ borrow128(r0, r1, d0, d1); // 1 when the remainder reaches d
        t = q0 + ge;
        q1 += carry(t, q0);
        q0 = t;
        long s0 = d0 & -ge, s1 = d1 & -ge;
        out.q0 = q0;
        out.q1 = q1;
        out.r0 = r0 - s0;
        out.r1 = r1 - s1 - borrow(r0, s0);
    }

    /// divRemPow10_256 returns (p3:p2:p1:p0) / 10^j and the remainder, for j in [1, 76] and
    /// a quotient below 2^120: the reciprocal above, with the divisor and the remainder in
    /// four words, and one correction.
    static void divRemPow10_256(TteWords out, long p0, long p1, long p2, long p3, int j) {
        long d0 = pow10w(j, 0), d1 = pow10w(j, 1), d2 = pow10w(j, 2), d3 = pow10w(j, 3);
        // a = p >> s, below 2^127: words w and w + 1 of p shifted by sh (s < 248, so
        // w <= 3; the words past p3 are zero).
        int s = recip10_128_s(j & 127);
        int w = s >>> 6, sh = s & 63;
        long uw0 = (w == 0) ? p0 : (w == 1) ? p1 : (w == 2) ? p2 : p3;
        long uw1 = (w == 0) ? p1 : (w == 1) ? p2 : (w == 2) ? p3 : 0L;
        long uw2 = (w == 0) ? p2 : (w == 1) ? p3 : 0L;
        long a0 = (uw0 >>> sh) | shl64(uw1, 64 - sh);
        long a1 = (uw1 >>> sh) | shl64(uw2, 64 - sh);
        long m0 = recip10_128_m((j << 1) & 255);
        long m1 = recip10_128_m(((j << 1) | 1) & 255);
        long h00 = Math.unsignedMultiplyHigh(a0, m0);
        long l01 = a0 * m1, h01 = Math.unsignedMultiplyHigh(a0, m1);
        long l10 = a1 * m0, h10 = Math.unsignedMultiplyHigh(a1, m0);
        long l11 = a1 * m1, h11 = Math.unsignedMultiplyHigh(a1, m1);
        long mid = h00 + l01;
        long c1 = carry(mid, h00);
        long c2 = carry(mid + l10, mid);
        long t = h01 + h10;
        long k1 = carry(t, h01);
        long q0 = t + c1;
        k1 |= carry(q0, t);
        t = q0 + l11;
        long k2 = carry(t, q0);
        q0 = t + c2;
        k2 |= carry(q0, t);
        long q1 = h11 + k1 + k2;
        // r = p - q * d, modulo 2^256.
        long t0 = q0 * d0, t1 = Math.unsignedMultiplyHigh(q0, d0);
        long f1 = q0 * d1, g1 = Math.unsignedMultiplyHigh(q0, d1);
        long f2 = q0 * d2, g2 = Math.unsignedMultiplyHigh(q0, d2);
        long k1w = q1 * d0, e1 = Math.unsignedMultiplyHigh(q1, d0);
        long k2w = q1 * d1, e2 = Math.unsignedMultiplyHigh(q1, d1);
        long x1 = t1 + f1;
        long c = carry(x1, t1);
        long x2a = g1 + f2;
        long c3 = carry(x2a, g1);
        long x2 = x2a + c;
        c3 |= carry(x2, x2a);
        long x3 = g2 + q0 * d3 + c3;
        long x1b = x1 + k1w;
        c = carry(x1b, x1);
        x1 = x1b;
        long x2b = x2 + e1;
        c3 = carry(x2b, x2);
        long x2c = x2b + c;
        c3 |= carry(x2c, x2b);
        x2 = x2c;
        x3 += c3;
        long x2d = x2 + k2w;
        c = carry(x2d, x2);
        x2 = x2d;
        x3 += e2 + q1 * d2 + c;
        // p - (x3:x2:x1:t0), four words.
        long r0 = p0 - t0;
        long b = borrow(p0, t0);
        long r1 = p1 - x1 - b;
        b = borrow(p1, x1) | borrow(p1 - x1, b);
        long r2 = p2 - x2 - b;
        b = borrow(p2, x2) | borrow(p2 - x2, b);
        long r3 = p3 - x3 - b;
        // r >= d: the borrow of r - d.
        long lt = borrow(r0, d0);
        lt = borrow(r1, d1) | borrow(r1 - d1, lt);
        lt = borrow(r2, d2) | borrow(r2 - d2, lt);
        lt = borrow(r3, d3) | borrow(r3 - d3, lt);
        long ge = lt ^ 1L; // 1 when the remainder reaches d
        t = q0 + ge;
        q1 += carry(t, q0);
        q0 = t;
        long mask = -ge;
        long s0 = d0 & mask, s1 = d1 & mask, s2 = d2 & mask, s3 = d3 & mask;
        b = borrow(r0, s0);
        out.r0 = r0 - s0;
        long n1 = r1 - s1 - b;
        b = borrow(r1, s1) | borrow(r1 - s1, b);
        long n2 = r2 - s2 - b;
        b = borrow(r2, s2) | borrow(r2 - s2, b);
        out.r3 = r3 - s3 - b;
        out.r1 = n1;
        out.r2 = n2;
        out.q0 = q0;
        out.q1 = q1;
    }
}
