// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.primitive;

import static com.decimal128.java.internal.primitive.CalcBitLenDigitLen.bitLen_int_256;
import static com.decimal128.java.internal.primitive.ReciprocalDivMG.divRem_q64r64_128x64x64_v_mg;
import static com.decimal128.java.internal.primitive.ReciprocalDivMG.vReciprocal_64_64_mg;
import static com.decimal128.java.internal.primitive.Tier0.udiv_64_64x64;
import static com.decimal128.java.internal.primitive.U256.shr_256_256;
import static com.decimal128.java.internal.primitive.Verify.demand;
import static com.decimal128.java.internal.primitive.Verify.impossible;
import static com.decimal128.java.internal.primitive.Verify.verify;

// The simple-division unit (PrimitiveLayer.md D3, Section 4.4): the full 256/64
// quotient and 64-bit remainder, divisor nonzero. It calls only downward, so the whole
// ladder ships behind the single uniform entry point divRem_q256r64_256x64; the
// dispatcher specializes by divisor width (power-of-two, 16-bit, 32-bit, 33-64-bit),
// and everything below it is platform-local decomposition (PrimitiveLayer.md Section
// 3.4). In every port but Zig, the 33-64-bit case uses Moller-Granlund Algorithm 4
// (DIV2BY1): one single-word reciprocal build, then four reciprocal-multiply steps
// with <= 2 corrections each -- no per-limb hardware divide.
public final class U256DivRem64 {

    private U256DivRem64() {
    }

    private static final long MASK16L = 0x0000_0000_0000_FFFFL;
    private static final long MASK32L = 0x0000_0000_FFFF_FFFFL;
    private static final long MASK48L = 0x0000_FFFF_FFFF_FFFFL;

    /// Returns `(x / y0, x % y0)` -- the simple-division unit
    /// (PrimitiveLayer.md D3, Section 4.4), full 256/64 quotient and 64-bit
    /// remainder, divisor nonzero.
    public static Quot256Rem64 divRem_q256r64_256x64(
            long xDw0, long xDw1, long xDw2, long xDw3, long y0) {
        if (Long.compareUnsigned(y0, 1L) <= 0) {
            if (y0 == 0L) {
                throw impossible("division by zero");
            }
            // y0 == 1
            return new Quot256Rem64(xDw0, xDw1, xDw2, xDw3, 0L);
        }

        // bitLen <= 64: single hardware divide.
        if (bitLen_int_256(xDw0, xDw1, xDw2, xDw3) <= 64) {
            long q0 = udiv_64_64x64(xDw0, y0);
            return new Quot256Rem64(q0, 0L, 0L, 0L,
                    xDw0 - q0 * y0); // xDw0 % y0 via mul-back; reuses q0
        }

        // Power-of-two divisor: shift + mask.
        if ((y0 & (y0 - 1L)) == 0L) {
            int ntz = Long.numberOfTrailingZeros(y0); // >= 1 since y0 >= 2
            long mask = (1L << ntz) - 1L;
            long r = xDw0 & mask;
            U256 q = shr_256_256(xDw0, xDw1, xDw2, xDw3, ntz);
            return new Quot256Rem64(q, r);
        }

        // Specialize by divisor width (unsigned).
        if ((y0 >>> 32) == 0L) {
            if ((y0 >>> 16) == 0L) {
                return divRem16(xDw0, xDw1, xDw2, xDw3, y0);
            }
            return divRem32(xDw0, xDw1, xDw2, xDw3, y0);
        }

        // 33-64 bit divisor: Möller–Granlund Algorithm 4 (DIV2BY1).
        return divRem256by64(xDw0, xDw1, xDw2, xDw3, y0);
    }

    // Moller-Granlund Algorithm 4 division: U256 / UInt64, base 2^64, for the
    // 33-64-bit-divisor strategy of `divRem_q256r64_256x64`. One reciprocal build
    // (`vReciprocal_64_64_mg`) + four DIV2BY1 steps replace the four serial
    // hardware divides -- no per-limb hardware divide, no Knuth machinery.
    // Module-internal (not Core-facing), so Core reaches 256/64 only through the
    // canonical dispatcher. Precondition: 33-64-bit divisor (`y >> 32 != 0`), so
    // the normalization shift <= 31 and the top normalized limb `u4 < dn`.
    private static Quot256Rem64 divRem256by64(
            long xDw0, long xDw1, long xDw2, long xDw3, long y) {
        verify("", () -> (y >>> 32) != 0L); // 33-64-bit divisor: shift <= 31

        int shift = Long.numberOfLeadingZeros(y); // 0..31
        long dn = (shift == 0) ? y : (y << shift); // normalized, top bit set
        long v = vReciprocal_64_64_mg(dn);

        long u0 = (shift == 0) ? xDw0 : (xDw0 << shift);
        long u1 = (shift == 0) ? xDw1 : (xDw1 << shift) | (xDw0 >>> (64 - shift));
        long u2 = (shift == 0) ? xDw2 : (xDw2 << shift) | (xDw1 >>> (64 - shift));
        long u3 = (shift == 0) ? xDw3 : (xDw3 << shift) | (xDw2 >>> (64 - shift));
        long u4 = (shift == 0) ? 0L : (xDw3 >>> (64 - shift));

        // One DIV2BY1 per quotient limb, high to low; running remainder starts at
        // the top normalized limb (< dn) and stays < dn after each step.
        Quot128Rem64 step = new Quot128Rem64();
        divRem_q64r64_128x64x64_v_mg(step, u4, u3, dn, v);
        long q3 = step.quotDw0;
        long r = step.remDw0;
        divRem_q64r64_128x64x64_v_mg(step, r, u2, dn, v);
        long q2 = step.quotDw0;
        r = step.remDw0;
        divRem_q64r64_128x64x64_v_mg(step, r, u1, dn, v);
        long q1 = step.quotDw0;
        r = step.remDw0;
        divRem_q64r64_128x64x64_v_mg(step, r, u0, dn, v);
        long q0 = step.quotDw0;
        r = step.remDw0;

        long remainder = (shift == 0) ? r : (r >>> shift);
        return new Quot256Rem64(q0, q1, q2, q3, remainder);
    }

    // MARK: - 32-bit divisor dispatch

    private static Quot256Rem64 divRem32(
            long xDw0, long xDw1, long xDw2, long xDw3, long y0) {
        if ((y0 >>> 16) == 0L) {
            return divRem16(xDw0, xDw1, xDw2, xDw3, y0);
        }
        verify("", () -> (y0 >>> 32) == 0L);
        int bitLen = bitLen_int_256(xDw0, xDw1, xDw2, xDw3);
        if (bitLen <= 64) {
            return divMod64x32(xDw0, y0);
        }
        if (bitLen <= 128) {
            return divMod128x32(xDw1, xDw0, y0);
        }
        if (bitLen <= 192) {
            return divMod192x32(xDw2, xDw1, xDw0, y0);
        }
        return divMod256x32(xDw3, xDw2, xDw1, xDw0, y0);
    }

    // MARK: - 16-bit divisor dispatch

    private static Quot256Rem64 divRem16(
            long xDw0, long xDw1, long xDw2, long xDw3, long y0) {
        demand("", y0 > 1L && (y0 >>> 16) == 0L);
        int bitLen = bitLen_int_256(xDw0, xDw1, xDw2, xDw3);
        if (bitLen <= 64) {
            return divMod64x32(xDw0, y0); // intentionally x32
        }
        if (bitLen <= 128) {
            return divMod128x16(xDw1, xDw0, y0);
        }
        if (bitLen <= 192) {
            return divMod192x16(xDw2, xDw1, xDw0, y0);
        }
        return divMod256x16(xDw3, xDw2, xDw1, xDw0, y0);
    }

    // MARK: - x32 kernels

    private static Quot256Rem64 divMod64x32(long x0, long y0) {
        verify("", () -> (y0 >>> 32) == 0L);
        long q0 = udiv_64_64x64(x0, y0);
        long r = x0 - q0 * y0;
        return new Quot256Rem64(q0, 0L, 0L, 0L, r);
    }

    private static Quot256Rem64 divMod128x32(long x1, long x0, long y0) {
        verify("", () -> (y0 >>> 32) == 0L);
        long q1 = udiv_64_64x64(x1, y0);
        long rem = x1 - q1 * y0;

        long d1 = (rem << 32) | (x0 >>> 32);
        long w1 = udiv_64_64x64(d1, y0);
        rem = d1 - w1 * y0;
        long d0 = (rem << 32) | (x0 & MASK32L);
        long w0 = udiv_64_64x64(d0, y0);
        rem = d0 - w0 * y0;

        long q0 = (w1 << 32) | w0;
        return new Quot256Rem64(q0, q1, 0L, 0L, rem);
    }

    private static Quot256Rem64 divMod192x32(long x2, long x1, long x0, long y0) {
        verify("", () -> (y0 >>> 32) == 0L);
        long q2 = udiv_64_64x64(x2, y0);
        long rem = x2 - q2 * y0;

        long d3 = (rem << 32) | (x1 >>> 32);
        long w3 = udiv_64_64x64(d3, y0);
        rem = d3 - w3 * y0;
        long d2 = (rem << 32) | (x1 & MASK32L);
        long w2 = udiv_64_64x64(d2, y0);
        rem = d2 - w2 * y0;
        long d1 = (rem << 32) | (x0 >>> 32);
        long w1 = udiv_64_64x64(d1, y0);
        rem = d1 - w1 * y0;
        long d0 = (rem << 32) | (x0 & MASK32L);
        long w0 = udiv_64_64x64(d0, y0);
        rem = d0 - w0 * y0;

        long q1 = (w3 << 32) | w2;
        long q0 = (w1 << 32) | w0;
        return new Quot256Rem64(q0, q1, q2, 0L, rem);
    }

    private static Quot256Rem64 divMod256x32(long x3, long x2, long x1, long x0, long y0) {
        verify("", () -> (y0 >>> 32) == 0L);
        long q3 = udiv_64_64x64(x3, y0);
        long rem = x3 - q3 * y0;

        long d5 = (rem << 32) | (x2 >>> 32);
        long w5 = udiv_64_64x64(d5, y0);
        rem = d5 - w5 * y0;
        long d4 = (rem << 32) | (x2 & MASK32L);
        long w4 = udiv_64_64x64(d4, y0);
        rem = d4 - w4 * y0;
        long d3 = (rem << 32) | (x1 >>> 32);
        long w3 = udiv_64_64x64(d3, y0);
        rem = d3 - w3 * y0;
        long d2 = (rem << 32) | (x1 & MASK32L);
        long w2 = udiv_64_64x64(d2, y0);
        rem = d2 - w2 * y0;
        long d1 = (rem << 32) | (x0 >>> 32);
        long w1 = udiv_64_64x64(d1, y0);
        rem = d1 - w1 * y0;
        long d0 = (rem << 32) | (x0 & MASK32L);
        long w0 = udiv_64_64x64(d0, y0);
        rem = d0 - w0 * y0;

        long q2 = (w5 << 32) | w4;
        long q1 = (w3 << 32) | w2;
        long q0 = (w1 << 32) | w0;
        return new Quot256Rem64(q0, q1, q2, q3, rem);
    }

    // MARK: - x16 kernels (48-bit chunking)

    private static Quot256Rem64 divMod128x16(long x1, long x0, long y0) {
        verify("", () -> (y0 >>> 16) == 0L);
        long q1 = udiv_64_64x64(x1, y0);
        long rem = x1 - q1 * y0;

        long d1 = (rem << 32) | (x0 >>> 32);
        long w1 = udiv_64_64x64(d1, y0);
        rem = d1 - w1 * y0;
        long d0 = (rem << 32) | (x0 & MASK32L);
        long w0 = udiv_64_64x64(d0, y0);
        rem = d0 - w0 * y0;

        long q0 = (w1 << 32) | w0;
        return new Quot256Rem64(q0, q1, 0L, 0L, rem);
    }

    private static Quot256Rem64 divMod192x16(long x2, long x1, long x0, long y0) {
        verify("", () -> (y0 >>> 16) == 0L);
        long q2 = udiv_64_64x64(x2, y0);
        long rem = x2 - q2 * y0;

        long d2 = (rem << 48) | (x1 >>> 16);
        long w2 = udiv_64_64x64(d2, y0);
        rem = d2 - w2 * y0;
        long d1 = (rem << 48) | ((x1 & MASK16L) << 32) | (x0 >>> 32);
        long w1 = udiv_64_64x64(d1, y0);
        rem = d1 - w1 * y0;
        long d0 = (rem << 32) | (x0 & MASK32L);
        long w0 = udiv_64_64x64(d0, y0);
        rem = d0 - w0 * y0;

        long q1 = (w2 << 16) | (w1 >>> 32);
        long q0 = (w1 << 32) | w0;
        return new Quot256Rem64(q0, q1, q2, 0L, rem);
    }

    private static Quot256Rem64 divMod256x16(long x3, long x2, long x1, long x0, long y0) {
        verify("", () -> (y0 >>> 16) == 0L);
        long q3 = udiv_64_64x64(x3, y0);
        long rem = x3 - q3 * y0;

        long d3 = (rem << 48) | (x2 >>> 16);
        long w3 = udiv_64_64x64(d3, y0);
        rem = d3 - w3 * y0;
        long d2 = (rem << 48) | ((x2 & MASK16L) << 32) | (x1 >>> 32);
        long w2 = udiv_64_64x64(d2, y0);
        rem = d2 - w2 * y0;
        long d1 = (rem << 48) | ((x1 & MASK32L) << 16) | (x0 >>> 48);
        long w1 = udiv_64_64x64(d1, y0);
        rem = d1 - w1 * y0;
        long d0 = (rem << 48) | (x0 & MASK48L);
        long w0 = udiv_64_64x64(d0, y0);
        rem = d0 - w0 * y0;

        long q2 = (w3 << 16) | (w2 >>> 32);
        long q1 = (w2 << 32) | (w1 >>> 16);
        long q0 = (w1 << 48) | w0;
        return new Quot256Rem64(q0, q1, q2, q3, rem);
    }
}
