// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.primitive;

import static com.decimal128.java.internal.primitive.DivPow10RecipMul256Tables.RMP10_256_M;
import static com.decimal128.java.internal.primitive.DivPow10RecipMul256Tables.RMP10_256_S256;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_EXACT;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_GT_HALF;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_HALF;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_LT_HALF;
import static com.decimal128.java.internal.primitive.Tier0.umulHi_64_64x64;
import static com.decimal128.java.internal.primitive.U256AddSub.cmp_int_256x256;
import static com.decimal128.java.internal.primitive.Unsigned.carryBitOf;
import static com.decimal128.java.internal.primitive.Verify.impossible;

// 256-bit-dividend recipmul divPow10 kernel (PrimitiveLayer.md D47), pow10 1..77,
// returning the 128-bit quotient and a classified residue: divPow10_q128res_128_recipmul
// (D45) one tier up. Strip k-1 low bits (the 2^(k-1) factor of 10^k), multiply the U256
// dividend by the 5^k reciprocal M (<= 256 bits) into a 512-bit product, shift right by
// S = s256 + 256, classify the residue. M = ceil(2^S / 5^k); stripping one bit short of
// 2^k keeps the half-ulp bit as the product LSB. Backs the Core div_256_pow10_q128res
// dispatch for coefficients wider than 128 bits; the tables are in
// DivPow10RecipMul256Tables.
//
// In Java: the JVM has no native 128-bit type, so M is one interleaved flat long[] with
// its four dwords ascending at RMP10_256_M[(k<<2)+0..3], and the 512-bit product is
// synthesized from longs via a comba (D44/D46). The comba accumulator and the
// strip/shift are carried as scalar longs, so a call allocates only its Quot128Residue
// result (PrimitiveLayer.md Section 6.4, D46).
public final class DivPow10RecipMul256 {

    private DivPow10RecipMul256() {
    }

    // Word w (0..3) of the 256-bit value (d3:d2:d1:d0); 0 beyond range.
    private static long wordAt(long d0, long d1, long d2, long d3, int w) {
        if (w == 0) {
            return d0;
        } else if (w == 1) {
            return d1;
        } else if (w == 2) {
            return d2;
        } else if (w == 3) {
            return d3;
        } else {
            return 0L;
        }
    }

    // The i-th 64-bit limb (i in 0..3) of ((d3:d2:d1:d0) >>> n), n in 0..255 --
    // the scalar replacement for shr_256_256 with no U256 allocation.
    private static long shrLimb256(long d0, long d1, long d2, long d3, int n, int i) {
        int b = n + (i << 6);
        if (b >= 256) {
            return 0L;
        }
        int s = b & 63;
        long loW = wordAt(d0, d1, d2, d3, b >>> 6);
        if (s == 0) {
            return loW;
        }
        long hiW = wordAt(d0, d1, d2, d3, (b >>> 6) + 1);
        return (loW >>> s) | (hiW << (64 - s));
    }

    // Dword accessors over the single interleaved RMP10_256_M table (D50); dw0..dw3
    // are the four 64-bit dwords of M in ascending significance. Mirrors
    // pow10_256_dw*.
    private static long rmp10_256_dw0(int k) {
        // Storage: M = ceil(2^S/5^k), four dwords at RMP10_256_M[(k<<2)+0..3]. The
        // kernel range-guards k (1..77), so no BCE mask.
        return RMP10_256_M[k << 2];
    }

    private static long rmp10_256_dw1(int k) {
        return RMP10_256_M[(k << 2) | 1];
    }

    private static long rmp10_256_dw2(int k) {
        return RMP10_256_M[(k << 2) | 2];
    }

    private static long rmp10_256_dw3(int k) {
        return RMP10_256_M[(k << 2) | 3];
    }

    // True iff any of the low `n` bits (0 <= n < 256) of x are set.
    private static boolean lowBitsNonZero_256(long d0, long d1, long d2, long d3, int n) {
        if (n <= 0) {
            return false;
        }
        if (n < 64) {
            return (d0 & ((1L << n) - 1L)) != 0L;
        }
        if (n == 64) {
            return d0 != 0L;
        }
        if (n < 128) {
            return d0 != 0L || (d1 & ((1L << (n - 64)) - 1L)) != 0L;
        }
        if (n == 128) {
            return (d0 | d1) != 0L;
        }
        if (n < 192) {
            return (d0 | d1) != 0L || (d2 & ((1L << (n - 128)) - 1L)) != 0L;
        }
        if (n == 192) {
            return (d0 | d1 | d2) != 0L;
        }
        return (d0 | d1 | d2) != 0L || (d3 & ((1L << (n - 192)) - 1L)) != 0L;
    }

    // Single reciprocal-multiply kernel for x / 10^pow10 (256-bit dividend,
    // coefficient above 128 bits), pow10 1..77, returning the 128-bit quotient and
    // the classified residue. One 256*256->512 multiply plus a shift, uniform
    // across the whole range (PrimitiveLayer.md D47). Backs Core's
    // div_256_pow10_q128res dispatch when the high half is nonzero.
    public static Quot128Residue divPow10_q128res_256_recipmul(
            long xDw0, long xDw1, long xDw2, long xDw3, int pow10) {
        if (pow10 > 0 && pow10 <= 77) {
            int k = pow10;
            long m0 = rmp10_256_dw0(k);
            long m1 = rmp10_256_dw1(k);
            long m2 = rmp10_256_dw2(k);
            long m3 = rmp10_256_dw3(k);
            int s256 = RMP10_256_S256[k]; // = S - 256, in 0..127
            int sh = k - 1; // 0..76

            // Strip k-1 low bits (the 2^(k-1) factor of 10^k); track as sticky.
            // k-1 <= 76 spans the limb boundary, so this is a full 256-bit shift.
            long a0 = shrLimb256(xDw0, xDw1, xDw2, xDw3, sh, 0);
            long a1 = shrLimb256(xDw0, xDw1, xDw2, xDw3, sh, 1);
            long a2 = shrLimb256(xDw0, xDw1, xDw2, xDw3, sh, 2);
            long a3 = shrLimb256(xDw0, xDw1, xDw2, xDw3, sh, 3);
            boolean stickyAlfa = lowBitsNonZero_256(xDw0, xDw1, xDw2, xDw3, sh);

            // P = A * M  (512-bit comba), A = (a0..a3), M = (m0..m3). The 192-bit
            // running sum is the three scalar longs acc0:acc1:acc2 (low->high); each
            // mac adds one 64x64->128 product, rippling carry into acc2; each emit
            // takes the finished low limb and shifts the accumulator down 64 bits.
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
            lo = a1 * m0; hi = umulHi_64_64x64(a1, m0);
            n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
            acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
            lo = a0 * m1; hi = umulHi_64_64x64(a0, m1);
            n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
            acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
            long r1 = acc0; acc0 = acc1; acc1 = acc2; acc2 = 0L;
            // column 2
            lo = a2 * m0; hi = umulHi_64_64x64(a2, m0);
            n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
            acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
            lo = a1 * m1; hi = umulHi_64_64x64(a1, m1);
            n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
            acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
            lo = a0 * m2; hi = umulHi_64_64x64(a0, m2);
            n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
            acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
            long r2 = acc0; acc0 = acc1; acc1 = acc2; acc2 = 0L;
            // column 3
            lo = a3 * m0; hi = umulHi_64_64x64(a3, m0);
            n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
            acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
            lo = a2 * m1; hi = umulHi_64_64x64(a2, m1);
            n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
            acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
            lo = a1 * m2; hi = umulHi_64_64x64(a1, m2);
            n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
            acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
            lo = a0 * m3; hi = umulHi_64_64x64(a0, m3);
            n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
            acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
            long r3 = acc0; acc0 = acc1; acc1 = acc2; acc2 = 0L;
            // column 4
            lo = a3 * m1; hi = umulHi_64_64x64(a3, m1);
            n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
            acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
            lo = a2 * m2; hi = umulHi_64_64x64(a2, m2);
            n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
            acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
            lo = a1 * m3; hi = umulHi_64_64x64(a1, m3);
            n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
            acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
            long r4 = acc0; acc0 = acc1; acc1 = acc2; acc2 = 0L;
            // column 5
            lo = a3 * m2; hi = umulHi_64_64x64(a3, m2);
            n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
            acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
            lo = a2 * m3; hi = umulHi_64_64x64(a2, m3);
            n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
            acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
            long r5 = acc0; acc0 = acc1; acc1 = acc2; acc2 = 0L;
            // column 6
            lo = a3 * m3; hi = umulHi_64_64x64(a3, m3);
            n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
            acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
            long r6 = acc0; acc0 = acc1; acc1 = acc2; acc2 = 0L;
            // column 7
            long r7 = acc0;
            // pLo = (r0,r1,r2,r3), pHi = (r4,r5,r6,r7).

            // quotPlusRound = P >> S = pHi >> s256  (= 2q + roundBit, < 2^129).
            long qpr0 = shrLimb256(r4, r5, r6, r7, s256, 0);
            long qpr1 = shrLimb256(r4, r5, r6, r7, s256, 1);
            long qpr2 = shrLimb256(r4, r5, r6, r7, s256, 2); // its bit 0 is qpr bit 128
            boolean roundBit = (qpr0 & 1L) != 0L;
            long q0 = (qpr0 >>> 1) | (qpr1 << 63);
            long q1 = (qpr1 >>> 1) | (qpr2 << 63);

            // stickyBeta = (P mod 2^S) >= M, without a 512-bit compare:
            //   low s256 bits of pHi nonzero  ->  fraction >= 2^256 > M
            //   else compare the low 256 bits (pLo) against M (= m3:m2:m1:m0).
            boolean highFrac = lowBitsNonZero_256(r4, r5, r6, r7, s256);
            boolean pLoGeM = cmp_int_256x256(r0, r1, r2, r3, m0, m1, m2, m3) >= 0;
            boolean sticky = stickyAlfa || highFrac || pLoGeM;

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

            return new Quot128Residue(q0, q1, residue);
        }
        throw impossible("divPow10_q128res_256_recipmul: pow10 out of range");
    }
}
