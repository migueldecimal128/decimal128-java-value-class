// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.primitive;

import static com.decimal128.java.internal.primitive.DivPow10RecipMul192Tables.RMP10_192_M;
import static com.decimal128.java.internal.primitive.DivPow10RecipMul192Tables.RMP10_192_S192;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_EXACT;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_GT_HALF;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_HALF;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_LT_HALF;
import static com.decimal128.java.internal.primitive.Tier0.umulHi_64_64x64;
import static com.decimal128.java.internal.primitive.U256AddSub.cmp_int_256x256;
import static com.decimal128.java.internal.primitive.Unsigned.carryBitOf;
import static com.decimal128.java.internal.primitive.Verify.impossible;

// 192-bit-dividend (3x3) recipmul divPow10 kernel (DivPow10RecipMul192WorkOrder.md),
// pow10 1..77: divPow10_q128res_256_recipmul (D47) one tier down. When the stripped
// dividend A = x >> (pow10-1) fits 3 limbs (A < 2^191), the reciprocal M also fits 3
// limbs (m3 == 0, by the N=191 gate), so the recip multiply is a 192x192->384 comba --
// 9 64x64 macs instead of the 4x4's 16. Everything else (strip, shift, residue
// classification) is the 256 kernel's tail. Backs the Core div_256_pow10_q128res
// dispatch when bitLen(x) <= 190 + pow10; the tables are in DivPow10RecipMul192Tables.
//
// In Java: M is the flat table RMP10_192_M[k*3 + 0..2]. The comba accumulator and the
// strip/shift are carried as scalar longs (no long[] or U256 temporaries), so a call
// allocates only its Quot128Residue result -- the reused-buffer discipline of
// PrimitiveLayer.md Section 6.4 (D46).
public final class DivPow10RecipMul192 {

    private DivPow10RecipMul192() {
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

    // Dword accessors over the flat RMP10_192_M table: the three dwords of M live at
    // [k*3 + 0/1/2] in ascending significance (m3 is implicitly 0 by the N=191 gate).
    private static long rmp10_192_dw0(int k) {
        // M = ceil(2^S192/5^k). The kernel range-guards k (1..77), so no BCE mask.
        return RMP10_192_M[k * 3];
    }

    private static long rmp10_192_dw1(int k) {
        return RMP10_192_M[k * 3 + 1];
    }

    private static long rmp10_192_dw2(int k) {
        return RMP10_192_M[k * 3 + 2];
    }

    // True iff any of the low `n` bits (0 <= n < 256) of x are set.
    private static boolean lowBitsNonZero_192(long d0, long d1, long d2, long d3, int n) {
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

    // 3x3 recipmul kernel for x / 10^pow10 when the stripped dividend A = x >>
    // (pow10 - 1) fits 3 limbs (A < 2^191), pow10 1..77. A narrowed sibling of the
    // 4x4 divPow10_q128res_256_recipmul: the reciprocal M also fits 3 limbs, so
    // the reciprocal multiply is a 192*192->384 comba, 9 64*64 macs against the
    // 4x4's 16 (PrimitiveLayer.md D52). Same 128-bit quotient and classified
    // residue. Backs Core's div_256_pow10_q128res dispatch when bitLen(x) <= 190 +
    // pow10.
    public static Quot128Residue divPow10_q128res_192_recipmul(
            long xDw0, long xDw1, long xDw2, long xDw3, int pow10) {
        if (pow10 > 0 && pow10 <= 77) {
            int k = pow10;
            long m0 = rmp10_192_dw0(k);
            long m1 = rmp10_192_dw1(k);
            long m2 = rmp10_192_dw2(k);
            int s192 = RMP10_192_S192[k]; // = S192 - 192, in 1..173
            int sh = k - 1; // 0..76

            // Strip k-1 low bits (the 2^(k-1) factor of 10^k); track as sticky.
            long a0 = shrLimb256(xDw0, xDw1, xDw2, xDw3, sh, 0);
            long a1 = shrLimb256(xDw0, xDw1, xDw2, xDw3, sh, 1);
            long a2 = shrLimb256(xDw0, xDw1, xDw2, xDw3, sh, 2);
            boolean stickyAlfa = lowBitsNonZero_192(xDw0, xDw1, xDw2, xDw3, sh);

            // P = A * M  (384-bit comba), A = (a0,a1,a2), M = (m0,m1,m2). The
            // 192-bit running sum is acc0:acc1:acc2 (low->high); each mac adds one
            // 64x64->128 product, rippling carry into acc2; each emit takes the
            // finished low limb and shifts the accumulator down 64 bits. 9 macs.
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
            lo = a2 * m1; hi = umulHi_64_64x64(a2, m1);
            n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
            acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
            lo = a1 * m2; hi = umulHi_64_64x64(a1, m2);
            n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
            acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
            long r3 = acc0; acc0 = acc1; acc1 = acc2; acc2 = 0L;
            // column 4
            lo = a2 * m2; hi = umulHi_64_64x64(a2, m2);
            n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
            acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
            long r4 = acc0; acc0 = acc1; acc1 = acc2; acc2 = 0L;
            // column 5
            long r5 = acc0;
            // pLo = (r0,r1,r2,0), pHi = (r3,r4,r5,0).

            // quotPlusRound = P >> S192 = pHi >> s192  (= 2q + roundBit).
            long qpr0 = shrLimb256(r3, r4, r5, 0L, s192, 0);
            long qpr1 = shrLimb256(r3, r4, r5, 0L, s192, 1);
            long qpr2 = shrLimb256(r3, r4, r5, 0L, s192, 2); // its bit 0 is qpr bit 128
            boolean roundBit = (qpr0 & 1L) != 0L;
            long q0 = (qpr0 >>> 1) | (qpr1 << 63);
            long q1 = (qpr1 >>> 1) | (qpr2 << 63);

            // stickyBeta = (P mod 2^S192) >= M: low s192 bits of pHi nonzero
            // (fraction >= 2^192 > M), else compare the low 192 bits (pLo) vs M.
            boolean highFrac = lowBitsNonZero_192(r3, r4, r5, 0L, s192);
            boolean pLoGeM = cmp_int_256x256(r0, r1, r2, 0L, m0, m1, m2, 0L) >= 0;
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
        throw impossible("divPow10_q128res_192_recipmul: pow10 out of range");
    }
}
