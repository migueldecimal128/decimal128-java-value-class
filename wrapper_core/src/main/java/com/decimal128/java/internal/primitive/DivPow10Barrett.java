// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.primitive;

import static com.decimal128.java.internal.primitive.BarrettStep.divRem_q64r64_64x64x64_mu_barrettStep;
import static com.decimal128.java.internal.primitive.CalcBitLenDigitLen.bitLen_int_256;
import static com.decimal128.java.internal.primitive.PrimitiveTables.BARRETT_POW10_MAX;
import static com.decimal128.java.internal.primitive.PrimitiveTables.BARRETT_POW5_MU;
import static com.decimal128.java.internal.primitive.PrimitiveTables.MASK54L;
import static com.decimal128.java.internal.primitive.PrimitiveTables.pow5_64;
import static com.decimal128.java.internal.primitive.Residue.residueFromRemainderPow10_64;
import static com.decimal128.java.internal.primitive.Tier0.hi32_64;
import static com.decimal128.java.internal.primitive.Tier0.lo32_64;
import static com.decimal128.java.internal.primitive.Tier0.ushr_64_64;
import static com.decimal128.java.internal.primitive.U128Arith.shr_128_128;
import static com.decimal128.java.internal.primitive.U256.shr_256_256;
import static com.decimal128.java.internal.primitive.Verify.verify;

// The 128- and 256-bit exact-remainder Barrett pow10 unit (D20). Divides a U128 or U256
// by 10^k (k in 1..BARRETT_POW10_MAX), returning the full quotient and the exact 64-bit
// remainder. 10^k = 2^k * 5^k: the 2^k part is a shift, the 5^k part is Barrett
// reduction over the tabulated reciprocals. The residue-classifying entries (D42) wrap
// these for the Core divPow10 dispatch.
public final class DivPow10Barrett {

    private DivPow10Barrett() {
    }

    /// Computes `x / 10^pow10` and returns the exact remainder.
    ///
    /// Strategy: `10 = 2 * 5`, so dividing by `10^k` = dividing by `2^k` then by `5^k`.
    /// The `2^k` part is a shift; the `5^k` part uses Barrett reduction.
    public static Quot128Rem64 divPow10_q128r64_128_barrett(long xDw0, long xDw1, int pow10) {
        verify("", () -> pow10 >= 1);
        verify("", () -> pow10 <= BARRETT_POW10_MAX);
        long loBits = xDw0 & ((1L << pow10) - 1L);
        U128 xShifted = shr_128_128(xDw0, xDw1, pow10);
        Quot128Rem64 qr = barrett_128_pow5_q128r64(xShifted.dw0, xShifted.dw1, pow10);
        // Output is the inner result with the remainder rescaled: quotient limbs
        // pass through unchanged, so mutate remDw0 in place (read before write)
        // and return the same aggregate instead of allocating a second one.
        qr.remDw0 = (qr.remDw0 << pow10) + loBits;
        return qr;
    }

    // Computes x / 5^pow5 using Barrett reduction. Specialized by pow5 and
    // dividend bit length.
    private static Quot128Rem64 barrett_128_pow5_q128r64(long xDw0, long xDw1, int pow5) {
        verify("", () -> (pow5 >= 1) && (pow5 <= BARRETT_POW10_MAX));
        long denom = pow5_64(pow5);
        long mu = BARRETT_POW5_MU[pow5];
        return barrett_128_32_mu_q128r64(xDw0, xDw1, denom, mu);
    }

    // 32-bit chunk kernel: divides a 128-bit dividend by denom (a tabulated 5^k,
    // with its reciprocal mu), three Barrett steps folding the high dword and the
    // two 32-bit halves of the low dword, high to low. Shared with the 256-bit
    // chunk ladder.
    private static Quot128Rem64 barrett_128_32_mu_q128r64(long xDw0, long xDw1, long denom, long mu) {
        long dwA = lo32_64(xDw0);
        long dwB = hi32_64(xDw0);
        long dwG = xDw1;

        Quot128Rem64 q = new Quot128Rem64();
        divRem_q64r64_64x64x64_mu_barrettStep(q, dwG, denom, mu);
        long qG = q.quotDw0;
        long rG = q.remDw0;
        divRem_q64r64_64x64x64_mu_barrettStep(q, (rG << 32) | dwB, denom, mu);
        long qB = q.quotDw0;
        long rB = q.remDw0;
        divRem_q64r64_64x64x64_mu_barrettStep(q, (rB << 32) | dwA, denom, mu);
        long qA = q.quotDw0;
        long rA = q.remDw0;

        // Assemble the 128-bit quotient into the same buffer: it was the scratch
        // for the 3 steps (quotDw1 held 0 throughout, as each step demands) and
        // now becomes the result -- no second allocation.
        q.quotDw0 = (qB << 32) | qA;
        q.quotDw1 = qG;
        q.remDw0 = rA;
        return q;
    }

    // Residue-classifying entries (D42): divide and classify the discarded
    // remainder in one call, returning Quot*Residue directly (the D17 shape).
    // The q256res entry backs the Core div_256_pow10_q256res chunk loop; the
    // Rem-returning entries above remain for the chunk loop and any
    // exact-remainder need.

    /// `x / 10^pow10` (128-bit dividend): quotient + classified residue.
    public static void divPow10_q128res_128_barrett(Quot256ResidueBuf out, long xDw0, long xDw1, int pow10) {
        // Fill-in form (Section 6.4): fills out with the quotient and classified residue
        // (out.quotDw2/3 cleared to 0), so the div_256_pow10_q256res chunk loop reuses
        // one buffer across chunks instead of allocating a Quot128Residue per chunk.
        Quot128Rem64 qr = divPow10_q128r64_128_barrett(xDw0, xDw1, pow10);
        out.quotDw0 = qr.quotDw0;
        out.quotDw1 = qr.quotDw1;
        out.quotDw2 = 0;
        out.quotDw3 = 0;
        out.residue = residueFromRemainderPow10_64(qr.remDw0, pow10);
    }

    /// `x / 10^pow10` (256-bit dividend): 256-bit quotient + classified residue.
    public static void divPow10_q256res_256_barrett(
            Quot256ResidueBuf out, long xDw0, long xDw1, long xDw2, long xDw3, int pow10) {
        // Fill-in form (Section 6.4): fills out with the 256-bit quotient and classified
        // residue, so the div_256_pow10_q256res chunk loop reuses one buffer across
        // chunks instead of allocating a Quot256Residue per chunk.
        Quot256Rem64 qr = divPow10_q256r64_256_barrett(xDw0, xDw1, xDw2, xDw3, pow10);
        out.quotDw0 = qr.quotDw0;
        out.quotDw1 = qr.quotDw1;
        out.quotDw2 = qr.quotDw2;
        out.quotDw3 = qr.quotDw3;
        out.residue = residueFromRemainderPow10_64(qr.remDw0, pow10);
    }

    /// Computes `x / 10^pow10` (256-bit dividend) and returns the exact remainder.
    ///
    /// Strategy: `10 = 2 * 5`, so dividing by `10^k` = dividing by `2^k` then by `5^k`.
    /// The `2^k` part is a shift; the `5^k` part uses Barrett reduction.
    public static Quot256Rem64 divPow10_q256r64_256_barrett(
            long xDw0, long xDw1, long xDw2, long xDw3, int pow10) {
        verify("", () -> (pow10 >= 1) && (pow10 <= BARRETT_POW10_MAX));
        long loBits = xDw0 & ((1L << pow10) - 1);
        U256 xShifted = shr_256_256(xDw0, xDw1, xDw2, xDw3, pow10);
        Quot256Rem64 qr = barrett_256_pow5_q256r64(xShifted, pow10);
        // Output is the inner result with the remainder rescaled: quotient limbs
        // pass through unchanged, so mutate remDw0 in place (read before write)
        // and return the same aggregate instead of allocating a second one.
        qr.remDw0 = (qr.remDw0 << pow10) + loBits;
        return qr;
    }

    // Computes x / 5^pow5 using Barrett reduction. Specialized by pow5 and
    // dividend bit length.
    private static Quot256Rem64 barrett_256_pow5_q256r64(U256 x, int pow5) {
        verify("", () -> (pow5 >= 1) && (pow5 <= BARRETT_POW10_MAX));

        long denom = pow5_64(pow5);
        long mu = BARRETT_POW5_MU[pow5];
        int xBitLen = bitLen_int_256(x.dw0, x.dw1, x.dw2, x.dw3);

        if (xBitLen <= 64) {
            return barrett_64_64_mu_q256r64(x.dw0, denom, mu);
        }
        if (pow5 <= 4) {
            // Small powers of 5: 54-bit chunks fit (5^4 = 625 leaves headroom
            // in 64 bits for the (rem << 54) | next_chunk dividend).
            if (xBitLen <= 118) {
                return barrett_118_54_mu_q256r64(x, denom, mu);
            }
            if (xBitLen <= 172) {
                return barrett_172_54_mu_q256r64(x, denom, mu);
            }
            if (xBitLen <= 226) {
                return barrett_226_54_mu_q256r64(x, denom, mu);
            }
            return barrett_256_54_mu_q256r64(x, denom, mu);
        }
        // Larger pow5 (>= 5): denom needs more bits, so shrink to 32-bit chunks.
        if (xBitLen <= 128) {
            return barrett_128_32_mu_q256r64(new U128(x.dw0, x.dw1), denom, mu);
        }
        if (xBitLen <= 192) {
            return barrett_192_32_mu_q256r64(x, denom, mu);
        }
        return barrett_256_32_mu_q256r64(x, denom, mu);
    }

    // Kernel: 64-bit dividend.

    private static Quot256Rem64 barrett_64_64_mu_q256r64(long dw0, long denom, long mu) {
        Quot128Rem64 step = new Quot128Rem64();
        divRem_q64r64_64x64x64_mu_barrettStep(step, dw0, denom, mu);
        long q0 = step.quotDw0;
        long rA = step.remDw0;
        return new Quot256Rem64(q0, 0, 0, 0, rA);
    }

    // 32-bit chunk kernels.

    private static Quot256Rem64 barrett_128_32_mu_q256r64(U128 x, long denom, long mu) {
        Quot128Rem64 qr = barrett_128_32_mu_q128r64(x.dw0, x.dw1, denom, mu);
        long r64 = qr.remDw0;
        return new Quot256Rem64(qr.quotDw0, qr.quotDw1, 0, 0, r64);
    }

    private static Quot256Rem64 barrett_192_32_mu_q256r64(U256 x, long denom, long mu) {
        long dwA = lo32_64(x.dw0);
        long dwB = hi32_64(x.dw0);
        long dwC = lo32_64(x.dw1);
        long dwD = hi32_64(x.dw1);
        long dwG = x.dw2;

        Quot128Rem64 step = new Quot128Rem64();
        divRem_q64r64_64x64x64_mu_barrettStep(step, dwG, denom, mu);
        long qG = step.quotDw0;
        long rG = step.remDw0;
        divRem_q64r64_64x64x64_mu_barrettStep(step, (rG << 32) | dwD, denom, mu);
        long qD = step.quotDw0;
        long rD = step.remDw0;
        divRem_q64r64_64x64x64_mu_barrettStep(step, (rD << 32) | dwC, denom, mu);
        long qC = step.quotDw0;
        long rC = step.remDw0;
        divRem_q64r64_64x64x64_mu_barrettStep(step, (rC << 32) | dwB, denom, mu);
        long qB = step.quotDw0;
        long rB = step.remDw0;
        divRem_q64r64_64x64x64_mu_barrettStep(step, (rB << 32) | dwA, denom, mu);
        long qA = step.quotDw0;
        long rA = step.remDw0;

        long q2 = qG;
        long q1 = (qD << 32) | qC;
        long q0 = (qB << 32) | qA;
        return new Quot256Rem64(q0, q1, q2, 0, rA);
    }

    private static Quot256Rem64 barrett_256_32_mu_q256r64(U256 x, long denom, long mu) {
        long dwA = lo32_64(x.dw0);
        long dwB = hi32_64(x.dw0);
        long dwC = lo32_64(x.dw1);
        long dwD = hi32_64(x.dw1);
        long dwE = lo32_64(x.dw2);
        long dwF = hi32_64(x.dw2);
        long dwG = x.dw3;

        Quot128Rem64 step = new Quot128Rem64();
        divRem_q64r64_64x64x64_mu_barrettStep(step, dwG, denom, mu);
        long qG = step.quotDw0;
        long rG = step.remDw0;
        divRem_q64r64_64x64x64_mu_barrettStep(step, (rG << 32) | dwF, denom, mu);
        long qF = step.quotDw0;
        long rF = step.remDw0;
        divRem_q64r64_64x64x64_mu_barrettStep(step, (rF << 32) | dwE, denom, mu);
        long qE = step.quotDw0;
        long rE = step.remDw0;
        divRem_q64r64_64x64x64_mu_barrettStep(step, (rE << 32) | dwD, denom, mu);
        long qD = step.quotDw0;
        long rD = step.remDw0;
        divRem_q64r64_64x64x64_mu_barrettStep(step, (rD << 32) | dwC, denom, mu);
        long qC = step.quotDw0;
        long rC = step.remDw0;
        divRem_q64r64_64x64x64_mu_barrettStep(step, (rC << 32) | dwB, denom, mu);
        long qB = step.quotDw0;
        long rB = step.remDw0;
        divRem_q64r64_64x64x64_mu_barrettStep(step, (rB << 32) | dwA, denom, mu);
        long qA = step.quotDw0;
        long rA = step.remDw0;

        long q3 = qG;
        long q2 = (qF << 32) | qE;
        long q1 = (qD << 32) | qC;
        long q0 = (qB << 32) | qA;
        return new Quot256Rem64(q0, q1, q2, q3, rA);
    }

    // 54-bit chunk kernels (small pow5).

    private static Quot256Rem64 barrett_118_54_mu_q256r64(U256 x, long denom, long mu) {
        long dwA = x.dw0 & MASK54L;
        long dwG = (x.dw1 << 10) | ushr_64_64(x.dw0, 54);

        Quot128Rem64 step = new Quot128Rem64();
        divRem_q64r64_64x64x64_mu_barrettStep(step, dwG, denom, mu);
        long qG = step.quotDw0;
        long rG = step.remDw0;
        divRem_q64r64_64x64x64_mu_barrettStep(step, (rG << 54) | dwA, denom, mu);
        long qA = step.quotDw0;
        long rA = step.remDw0;

        long q1 = ushr_64_64(qG, 10);
        long q0 = (qG << 54) | qA;
        return new Quot256Rem64(q0, q1, 0, 0, rA);
    }

    private static Quot256Rem64 barrett_172_54_mu_q256r64(U256 x, long denom, long mu) {
        long dwA = x.dw0 & MASK54L;
        long dwB = ((x.dw1 << 10) | ushr_64_64(x.dw0, 54)) & MASK54L;
        long dwG = (x.dw2 << 20) | ushr_64_64(x.dw1, 44);

        Quot128Rem64 step = new Quot128Rem64();
        divRem_q64r64_64x64x64_mu_barrettStep(step, dwG, denom, mu);
        long qG = step.quotDw0;
        long rG = step.remDw0;
        divRem_q64r64_64x64x64_mu_barrettStep(step, (rG << 54) | dwB, denom, mu);
        long qB = step.quotDw0;
        long rB = step.remDw0;
        divRem_q64r64_64x64x64_mu_barrettStep(step, (rB << 54) | dwA, denom, mu);
        long qA = step.quotDw0;
        long rA = step.remDw0;

        long q2 = ushr_64_64(qG, 20);
        long q1 = (qG << 44) | ushr_64_64(qB, 10);
        long q0 = (qB << 54) | qA;
        return new Quot256Rem64(q0, q1, q2, 0, rA);
    }

    private static Quot256Rem64 barrett_226_54_mu_q256r64(U256 x, long denom, long mu) {
        long dwA = x.dw0 & MASK54L;
        long dwB = ((x.dw1 << 10) | ushr_64_64(x.dw0, 54)) & MASK54L;
        long dwC = ((x.dw2 << 20) | ushr_64_64(x.dw1, 44)) & MASK54L;
        long dwG = (x.dw3 << 30) | ushr_64_64(x.dw2, 34);

        Quot128Rem64 step = new Quot128Rem64();
        divRem_q64r64_64x64x64_mu_barrettStep(step, dwG, denom, mu);
        long qG = step.quotDw0;
        long rG = step.remDw0;
        divRem_q64r64_64x64x64_mu_barrettStep(step, (rG << 54) | dwC, denom, mu);
        long qC = step.quotDw0;
        long rC = step.remDw0;
        divRem_q64r64_64x64x64_mu_barrettStep(step, (rC << 54) | dwB, denom, mu);
        long qB = step.quotDw0;
        long rB = step.remDw0;
        divRem_q64r64_64x64x64_mu_barrettStep(step, (rB << 54) | dwA, denom, mu);
        long qA = step.quotDw0;
        long rA = step.remDw0;

        long q3 = ushr_64_64(qG, 30);
        long q2 = (qG << 34) | ushr_64_64(qC, 20);
        long q1 = (qC << 44) | ushr_64_64(qB, 10);
        long q0 = (qB << 54) | qA;
        return new Quot256Rem64(q0, q1, q2, q3, rA);
    }

    private static Quot256Rem64 barrett_256_54_mu_q256r64(U256 x, long denom, long mu) {
        long dwA = x.dw0 & MASK54L;
        long dwB = ((x.dw1 << 10) | ushr_64_64(x.dw0, 54)) & MASK54L;
        long dwC = ((x.dw2 << 20) | ushr_64_64(x.dw1, 44)) & MASK54L;
        long dwD = ((x.dw3 << 30) | ushr_64_64(x.dw2, 34)) & MASK54L;
        long dwG = ushr_64_64(x.dw3, 24);

        Quot128Rem64 step = new Quot128Rem64();
        divRem_q64r64_64x64x64_mu_barrettStep(step, dwG, denom, mu);
        long qG = step.quotDw0;
        long rG = step.remDw0;
        divRem_q64r64_64x64x64_mu_barrettStep(step, (rG << 54) | dwD, denom, mu);
        long qD = step.quotDw0;
        long rD = step.remDw0;
        divRem_q64r64_64x64x64_mu_barrettStep(step, (rD << 54) | dwC, denom, mu);
        long qC = step.quotDw0;
        long rC = step.remDw0;
        divRem_q64r64_64x64x64_mu_barrettStep(step, (rC << 54) | dwB, denom, mu);
        long qB = step.quotDw0;
        long rB = step.remDw0;
        divRem_q64r64_64x64x64_mu_barrettStep(step, (rB << 54) | dwA, denom, mu);
        long qA = step.quotDw0;
        long rA = step.remDw0;

        long q3 = (qG << 24) | ushr_64_64(qD, 30);
        long q2 = (qD << 34) | ushr_64_64(qC, 20);
        long q1 = (qC << 44) | ushr_64_64(qB, 10);
        long q0 = (qB << 54) | qA;
        return new Quot256Rem64(q0, q1, q2, q3, rA);
    }
}
