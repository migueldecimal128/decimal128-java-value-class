// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.primitive;

import static com.decimal128.java.internal.primitive.Tier0.umulHi_64_64x64;
import static com.decimal128.java.internal.primitive.U128Arith.cmp_int_128x128;
import static com.decimal128.java.internal.primitive.U128DivRem.divRem_q128r64_128x64;
import static com.decimal128.java.internal.primitive.Unsigned.carryBitOf;
import static com.decimal128.java.internal.primitive.Unsigned.unsignedLT;
import static com.decimal128.java.internal.primitive.Verify.verify;

// Moller & Granlund 2011 ("Improved division by invariant integers") reciprocal
// division primitives (tier-1, like barrettStep). Each division STEP estimates a
// quotient word by multiplying the numerator by a precomputed reciprocal v, then
// applies <= 2 compare-subtract corrections -- no hardware divide in the step. One
// 128/64 divide remains in the reciprocal build (vReciprocal_*); a table+Newton build
// would remove even that (MgDivideProductionMigrationWorkOrder.md Section 9).
// Algorithm numbering (M&G): Alg. 3 = single-word reciprocal; Alg. 4 = DIV2BY1 (2-word
// / 1-word); Alg. 5 = DIV3BY2 (3-word / 2-word). GMP symbols: invert_limb, invert_pi1,
// udiv_qrnnd_preinv, udiv_qr_3by2.
//
// In Java: there is no __int128, so the 128-bit intermediates are synthesized from
// longs: umulHi_64_64x64 for the 64x64->high product, hand-rolled carry/borrow chains
// (carryBitOf) for the 128-bit add/sub, and divRem_q128r64_128x64 for the one
// reciprocal-build divide. The hot-loop intermediates stay raw (lo, hi) long pairs (no
// U128 objects), and the steps fill a caller-reused buffer (PrimitiveLayer.md Section
// 6.4), so a divide allocates no per-step garbage. Java longs wrap on overflow,
// matching Swift's & operators.
public final class ReciprocalDivMG {

    private ReciprocalDivMG() {
    }

    // --- Single-word reciprocal (M&G Alg. 3, GMP invert_limb) ---

    /// Single-word reciprocal `v` of a normalized 1-word divisor `d` (top bit set):
    /// `v = floor((2^128 - 1) / d) - 2^64`. The value DIV2BY1 (Alg. 4) consumes.
    /// One 128/64 divide. Precondition: `d` normalized (`d >= 2^63`).
    public static long vReciprocal_64_64_mg(long d) {
        long x = -d - 1L;
        Quot128Rem64 out = new Quot128Rem64();
        U128DivRem.divlu(out, x, -1L, d);
        return out.quotDw0;
    }

    // --- Two-word reciprocal (extends Alg. 3; GMP invert_pi1) ---

    /// Single-word reciprocal `v` of the normalized 2-word divisor `(d1:d0)` (d1's
    /// top bit set): extends the Alg. 3 single-word reciprocal of `d1` to the
    /// two-word divisor. Returns the value DIV3BY2 (Alg. 5) consumes. One 128/64
    /// divide. Precondition: `d1 >= 2^63`.
    public static long vReciprocal_64_128_mg(long d1, long d0) {
        long x = -d1 - 1L;
        Quot128Rem64 out = new Quot128Rem64();
        U128DivRem.divlu(out, x, -1L, d1);
        long v = out.quotDw0; // invert_limb(d1)
        long p = d1 * v + d0;
        if (unsignedLT(p, d0)) {
            v -= 1L;
            if (Long.compareUnsigned(p, d1) >= 0) {
                v -= 1L;
                p -= d1;
            }
            p -= d1;
        }
        long t1 = umulHi_64_64x64(d0, v);
        long t0 = d0 * v;
        p += t1;
        if (unsignedLT(p, t1)) {
            v -= 1L;
            if (Long.compareUnsigned(p, d1) >= 0
                    && (Long.compareUnsigned(p, d1) > 0 || Long.compareUnsigned(t0, d0) >= 0)) {
                v -= 1L;
            }
        }
        return v;
    }

    // --- 2-by-1 word division (M&G Alg. 4, GMP udiv_qrnnd_preinv) ---

    /// Divide the 2-word numerator `(u1:u0)` by the normalized 1-word divisor `d`
    /// (top bit set) using the precomputed reciprocal `v`. Requires `u1 < d`.
    /// Returns the 64-bit quotient and the `< d` remainder. No hardware divide.
    public static void divRem_q64r64_128x64x64_v_mg(
            Quot128Rem64 out, long u1, long u0, long d, long v) {
        // Fill-in form: fills the caller's Quot128Rem64 buffer with the 64-bit quotient
        // (quotDw0) and the < d remainder (remDw0); quotDw1 is demanded 0 on entry and
        // left 0. (Swift/C/Rust value-return a Quot64Rem64.)
        verify("", () -> out.quotDw1 == 0L);
        long pHi = umulHi_64_64x64(u1, v);
        long pLo = u1 * v;
        // (q : q0) = v*u1 + (u1 : u0); then q += 1.
        long qfullLo = pLo + u0;
        long q = pHi + u1 + carryBitOf(qfullLo, pLo);
        long q0 = qfullLo;
        q += 1L;
        long r = u0 - q * d;
        if (Long.compareUnsigned(r, q0) > 0) {
            q -= 1L;
            r += d;
        } // estimate one too large
        if (Long.compareUnsigned(r, d) >= 0) {
            q += 1L;
            r -= d;
        } // still one short (rare)
        out.quotDw0 = q;
        out.remDw0 = r;
    }

    // --- 3-by-2 word division (M&G Alg. 5, GMP udiv_qr_3by2) ---

    /// Divide the 3-word numerator `(n2:n1:n0)` by the normalized 2-word divisor
    /// `(d1:d0)` using the precomputed reciprocal `v`. Requires `(n2:n1) < (d1:d0)`.
    /// Returns the 64-bit quotient and the `< d` 128-bit remainder. No hardware divide.
    public static void divRem_q64r128_192x128x64_v_mg(
            Quot64Rem128 out, long n2, long n1, long n0, long d1, long d0, long v) {
        long pHi = umulHi_64_64x64(n2, v);
        long pLo = n2 * v;
        // (q : q0) = n2*v + (n2 : n1)
        long qfullLo = pLo + n1;
        long q = pHi + n2 + carryBitOf(qfullLo, pLo);
        long q0 = qfullLo;

        // q*d, low 128 bits = (qdHi : qdLo)
        long qdLo = q * d0;
        long qdHi = umulHi_64_64x64(q, d0) + q * d1;

        // rem = (n1 : n0) - (qdHi : qdLo) - (d1 : d0)   (low 128 bits; true rem < d)
        long tLo = n0 - qdLo;
        long tHi = n1 - qdHi - carryBitOf(n0, qdLo);
        long remLo = tLo - d0;
        long remHi = tHi - d1 - carryBitOf(tLo, d0);
        q += 1L;

        // Correction 1: estimate one too large.
        if (Long.compareUnsigned(remHi, q0) >= 0) {
            q -= 1L;
            long nLo = remLo + d0;
            remHi = remHi + d1 + carryBitOf(nLo, remLo);
            remLo = nLo;
        }
        // Correction 2: still one short (rare) — rem >= d.
        if (cmp_int_128x128(remLo, remHi, d0, d1) >= 0) {
            q += 1L;
            long nLo = remLo - d0;
            remHi = remHi - d1 - carryBitOf(remLo, d0);
            remLo = nLo;
        }
        out.quotDw0 = q;
        out.remDw0 = remLo;
        out.remDw1 = remHi;
    }

    // --- Divide-free reciprocals (M&G Alg. 2: a table seed and Newton steps) ---

    /// Single-word reciprocal `v = floor((2^128 - 1) / d) - 2^64` of a normalized 1-word
    /// divisor `d` (top bit set), without a divide: Moller & Granlund 2011, Alg. 2 (a table
    /// seed and three Newton steps, then one adjustment). The same value as
    /// vReciprocal_64_64_mg, whose 128/64 divide is a software routine on arm64.
    public static long vReciprocal_64_64_mgNewton(long d) {
        long d0 = d & 1L;
        long d40 = (d >>> 24) + 1L;
        long d63 = (d >>> 1) + d0;
        long v0 = PrimitiveTables.recip_v0((int) (d >>> 55));
        long v1 = (v0 << 11) - ((v0 * v0 * d40) >>> 40) - 1L;
        long v2 = (v1 << 13) + ((v1 * ((1L << 60) - v1 * d40)) >>> 47);
        long e = ((v2 >>> 1) & -d0) - v2 * d63; // modulo 2^64
        long h = Math.unsignedMultiplyHigh(v2, e);
        long v3 = (v2 << 31) + (h >>> 1);
        long l = v3 * d;
        h = Math.unsignedMultiplyHigh(v3, d);
        long c = (Long.compareUnsigned(l + d, l) < 0) ? 1L : 0L;
        return v3 - (h + d + c);
    }

    /// vReciprocal_64_128_mg for the normalized 2-word divisor (d1:d0), started from the
    /// divide-free vReciprocal_64_64_mgNewton: the same value, no 128/64 divide.
    public static long vReciprocal_64_128_mgNewton(long d1, long d0) {
        long v = vReciprocal_64_64_mgNewton(d1);
        long p = d1 * v + d0;
        if (Long.compareUnsigned(p, d0) < 0) {
            v = v - 1L;
            if (Long.compareUnsigned(p, d1) >= 0) {
                v = v - 1L;
                p = p - d1;
            }
            p = p - d1;
        }
        long t1 = Math.unsignedMultiplyHigh(d0, v);
        long t0 = d0 * v;
        p = p + t1;
        if (Long.compareUnsigned(p, t1) < 0) {
            v = v - 1L;
            if ((Long.compareUnsigned(p, d1) >= 0) && ((Long.compareUnsigned(p, d1) > 0) || (Long.compareUnsigned(t0, d0) >= 0))) {
                v = v - 1L;
            }
        }
        return v;
    }
}
