// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.primitive;

import static com.decimal128.java.internal.primitive.DivPow10RecipMul320FixedK.recipmul320_k1;
import static com.decimal128.java.internal.primitive.DivPow10RecipMul320FixedK.recipmul320_k47;
import static com.decimal128.java.internal.primitive.DivPow10RecipMul320FixedK.recipmul320_k48;
import static com.decimal128.java.internal.primitive.DivPow10RecipMul320Tables.RMP10_320_BCE;
import static com.decimal128.java.internal.primitive.DivPow10RecipMul320Tables.RMP10_320_M;
import static com.decimal128.java.internal.primitive.DivPow10RecipMul320Tables.RMP10_320_S;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_EXACT;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_GT_HALF;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_HALF;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_LT_HALF;
import static com.decimal128.java.internal.primitive.Tier0.umulHi_64_64x64;
import static com.decimal128.java.internal.primitive.U320.cmp_int_320x320;
import static com.decimal128.java.internal.primitive.U320Pow10.cmp_int_320_pow10;
import static com.decimal128.java.internal.primitive.Unsigned.carryBitOf;
import static com.decimal128.java.internal.primitive.Verify.verify;

// 320-bit-dividend recipmul divPow10 kernel: the 256-bit kernel
// (D47) one tier up. Strip k-1 low bits (the 2^(k-1) factor of 10^k), multiply by the
// 5^k reciprocal M = ceil(2^S / 5^k) (<= 320 bits, five dwords) with the 5x5 comba,
// take P >> S = 2q + roundBit, and classify the residue from the product bits.
// Contract: 1 <= k <= 96, x < 10^96. The tables are in DivPow10RecipMul320Tables
// (generated). Nothing in the library uses this kernel now; TestU320 tests it.
//
// In Java: the strip, the q shift, both low-bit tests and the round bit are
// straight-line limb moves, and the 5x5 comba is written out (scalar accumulator, as in
// DivPow10RecipMul256), so a call allocates only its Quot320Residue (J-6). The fixed-k
// entries call generated bodies with k, S and M folded in (DivPow10RecipMul320FixedK):
// HotSpot does not inline this kernel, so a literal k passed to it is not folded.
public final class DivPow10RecipMul320 {

    private DivPow10RecipMul320() {
    }

    // The 320-bit-dividend recipmul divPow10 kernel: x / 10^k with the residue of
    // the discarded digits. Contract: 1 <= k <= 96, x < 10^96.
    public static Quot320Residue divPow10_q320res_320_recipmul(long x0, long x1, long x2, long x3, long x4, int k) {
        return recipmul320(x0, x1, x2, x3, x4, k);
    }

    // Fixed-k entry points for k = 48, 47 and 1, the common drops of the removed
    // D48 finalize (a 95-96-digit product lost 47 or 48 digits, a 49-digit quotient
    // 1). With k a constant, the
    // table reads, the shift amounts and the limb selection fold at compile time.
    public static Quot320Residue divPow10_q320res_320_recipmul_48(long x0, long x1, long x2, long x3, long x4) {
        return recipmul320_k48(x0, x1, x2, x3, x4);
    }

    public static Quot320Residue divPow10_q320res_320_recipmul_47(long x0, long x1, long x2, long x3, long x4) {
        return recipmul320_k47(x0, x1, x2, x3, x4);
    }

    public static Quot320Residue divPow10_q320res_320_recipmul_1(long x0, long x1, long x2, long x3, long x4) {
        return recipmul320_k1(x0, x1, x2, x3, x4);
    }

    private static Quot320Residue recipmul320(long x0, long x1, long x2, long x3, long x4, int k) {
        verify("", () -> (k >= 1) && (k <= 96));
        verify("x >= 10^96", () -> cmp_int_320_pow10(x0, x1, x2, x3, x4, 96) < 0);
        int kk = k & RMP10_320_BCE;
        int b = kk * 5;
        final long m0 = RMP10_320_M[b];
        final long m1 = RMP10_320_M[b + 1];
        final long m2 = RMP10_320_M[b + 2];
        final long m3 = RMP10_320_M[b + 3];
        final long m4 = RMP10_320_M[b + 4];
        int s = RMP10_320_S[kk];
        verify("", () -> (s >= 322) && (s <= 447));   // gen_recipmul320: S - 320 in 2..127

        // Strip k-1 low bits (the 2^(k-1) factor of 10^k); track them as sticky.
        // k-1 is 0..95, so the shift moves whole limbs by 0 or 1.
        int na = k - 1;
        int sa = na & 63;
        int ta = 63 - sa;
        long maskA = (1L << sa) - 1L;
        long a0;
        long a1;
        long a2;
        long a3;
        long a4;
        boolean stickyAlfa;
        if (na < 64) {
            a0 = (x0 >>> sa) | ((x1 << 1) << ta);
            a1 = (x1 >>> sa) | ((x2 << 1) << ta);
            a2 = (x2 >>> sa) | ((x3 << 1) << ta);
            a3 = (x3 >>> sa) | ((x4 << 1) << ta);
            a4 = x4 >>> sa;
            stickyAlfa = (x0 & maskA) != 0L;
        } else {
            a0 = (x1 >>> sa) | ((x2 << 1) << ta);
            a1 = (x2 >>> sa) | ((x3 << 1) << ta);
            a2 = (x3 >>> sa) | ((x4 << 1) << ta);
            a3 = x4 >>> sa;
            a4 = 0L;
            stickyAlfa = (x0 | (x1 & maskA)) != 0L;
        }

        // P = A * M (640-bit) with the 5x5 comba; pLo = (r0..r4), pHi = (r5..r9).
        long acc0 = 0L;
        long acc1 = 0L;
        long acc2 = 0L;
        long lo;
        long hi;
        long n0;
        long n1;
        long n1b;
        // column 0
        lo = a0 * m0; hi = umulHi_64_64x64(a0, m0);
        n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
        acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
        long r0 = acc0; acc0 = acc1; acc1 = acc2; acc2 = 0L;
        // column 1
        lo = a0 * m1; hi = umulHi_64_64x64(a0, m1);
        n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
        acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
        lo = a1 * m0; hi = umulHi_64_64x64(a1, m0);
        n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
        acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
        long r1 = acc0; acc0 = acc1; acc1 = acc2; acc2 = 0L;
        // column 2
        lo = a0 * m2; hi = umulHi_64_64x64(a0, m2);
        n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
        acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
        lo = a1 * m1; hi = umulHi_64_64x64(a1, m1);
        n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
        acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
        lo = a2 * m0; hi = umulHi_64_64x64(a2, m0);
        n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
        acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
        long r2 = acc0; acc0 = acc1; acc1 = acc2; acc2 = 0L;
        // column 3
        lo = a0 * m3; hi = umulHi_64_64x64(a0, m3);
        n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
        acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
        lo = a1 * m2; hi = umulHi_64_64x64(a1, m2);
        n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
        acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
        lo = a2 * m1; hi = umulHi_64_64x64(a2, m1);
        n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
        acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
        lo = a3 * m0; hi = umulHi_64_64x64(a3, m0);
        n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
        acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
        long r3 = acc0; acc0 = acc1; acc1 = acc2; acc2 = 0L;
        // column 4
        lo = a0 * m4; hi = umulHi_64_64x64(a0, m4);
        n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
        acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
        lo = a1 * m3; hi = umulHi_64_64x64(a1, m3);
        n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
        acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
        lo = a2 * m2; hi = umulHi_64_64x64(a2, m2);
        n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
        acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
        lo = a3 * m1; hi = umulHi_64_64x64(a3, m1);
        n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
        acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
        lo = a4 * m0; hi = umulHi_64_64x64(a4, m0);
        n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
        acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
        long r4 = acc0; acc0 = acc1; acc1 = acc2; acc2 = 0L;
        // column 5
        lo = a1 * m4; hi = umulHi_64_64x64(a1, m4);
        n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
        acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
        lo = a2 * m3; hi = umulHi_64_64x64(a2, m3);
        n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
        acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
        lo = a3 * m2; hi = umulHi_64_64x64(a3, m2);
        n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
        acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
        lo = a4 * m1; hi = umulHi_64_64x64(a4, m1);
        n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
        acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
        long r5 = acc0; acc0 = acc1; acc1 = acc2; acc2 = 0L;
        // column 6
        lo = a2 * m4; hi = umulHi_64_64x64(a2, m4);
        n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
        acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
        lo = a3 * m3; hi = umulHi_64_64x64(a3, m3);
        n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
        acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
        lo = a4 * m2; hi = umulHi_64_64x64(a4, m2);
        n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
        acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
        long r6 = acc0; acc0 = acc1; acc1 = acc2; acc2 = 0L;
        // column 7
        lo = a3 * m4; hi = umulHi_64_64x64(a3, m4);
        n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
        acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
        lo = a4 * m3; hi = umulHi_64_64x64(a4, m3);
        n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
        acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
        long r7 = acc0; acc0 = acc1; acc1 = acc2; acc2 = 0L;
        // column 8
        lo = a4 * m4; hi = umulHi_64_64x64(a4, m4);
        n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
        acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
        long r8 = acc0;
        long r9 = acc1;

        // P >> S = pHi >> (S - 320) = 2q + roundBit: q is pHi shifted one bit
        // further (sh + 1 is 3..128, a whole-limb move of 0, 1 or 2).
        int sh = s - 320;
        int nq = sh + 1;
        long h0 = r5;
        long h1 = r6;
        long h2 = r7;
        long h3 = r8;
        long h4 = r9;
        if (nq >= 128) {
            h0 = r7;
            h1 = r8;
            h2 = r9;
            h3 = 0L;
            h4 = 0L;
        } else if (nq >= 64) {
            h0 = r6;
            h1 = r7;
            h2 = r8;
            h3 = r9;
            h4 = 0L;
        }
        int sq = nq & 63;
        int tq = 63 - sq;
        long q0 = (h0 >>> sq) | ((h1 << 1) << tq);
        long q1 = (h1 >>> sq) | ((h2 << 1) << tq);
        long q2 = (h2 >>> sq) | ((h3 << 1) << tq);
        long q3 = (h3 >>> sq) | ((h4 << 1) << tq);
        long q4 = h4 >>> sq;

        // The round bit (bit sh of pHi) and the fraction bits below it (pHi mod
        // 2^sh), from limb 0 or 1 of pHi.
        long maskB = (1L << (sh & 63)) - 1L;
        long roundLimb;
        boolean lowFraction;
        if (sh < 64) {
            roundLimb = r5;
            lowFraction = (r5 & maskB) != 0L;
        } else {
            roundLimb = r6;
            lowFraction = (r5 | (r6 & maskB)) != 0L;
        }
        boolean roundBit = ((roundLimb >>> (sh & 63)) & 1L) != 0L;

        // stickyBeta = (P mod 2^S) >= M, without a 640-bit compare: high fraction
        // bits (pHi mod 2^(S-320)) nonzero -> >= 2^320 > M; else compare pLo with M.
        boolean stickyBeta = lowFraction || cmp_int_320x320(r0, r1, r2, r3, r4, m0, m1, m2, m3, m4) >= 0;
        boolean sticky = stickyAlfa || stickyBeta;

        int residue;
        if (roundBit && sticky) {
            residue = RESIDUE_GT_HALF;
        } else if (roundBit) {
            residue = RESIDUE_HALF;
        } else if (sticky) {
            residue = RESIDUE_LT_HALF;
        } else {
            residue = RESIDUE_EXACT;
        }
        return new Quot320Residue(q0, q1, q2, q3, q4, residue);
    }

    /// x / 10^k with the residue of the discarded digits, 0 <= k <= 96, x < 10^96.
    public static Quot320Residue divPow10_q320res(long x0, long x1, long x2, long x3, long x4, int k) {
        if (k == 0) {
            return new Quot320Residue(x0, x1, x2, x3, x4, RESIDUE_EXACT);
        }
        return divPow10_q320res_320_recipmul(x0, x1, x2, x3, x4, k);
    }

    /// As divPow10_q320res, but any k >= 0: beyond 96 the quotient is 0 and x
    /// (< 10^96 <= 10^(k-1)) is under half a unit unless it is zero.
    public static Quot320Residue divPow10_checked_q320res(long x0, long x1, long x2, long x3, long x4, int k) {
        // Calls the kernel directly (one call layer fewer on the FMA alignment path) and
        // sends k = 1, the alignment's common gap of one digit, to the fixed-k body
        // (J-6).
        verify("", () -> k >= 0);
        if (k == 0) {
            return new Quot320Residue(x0, x1, x2, x3, x4, RESIDUE_EXACT);
        }
        if (k == 1) {
            return recipmul320_k1(x0, x1, x2, x3, x4);
        }
        if (k <= 96) {
            return recipmul320(x0, x1, x2, x3, x4, k);
        }
        boolean zero = (x0 | x1 | x2 | x3 | x4) == 0L;
        return new Quot320Residue(0L, 0L, 0L, 0L, 0L, zero ? RESIDUE_EXACT : RESIDUE_LT_HALF);
    }
}
