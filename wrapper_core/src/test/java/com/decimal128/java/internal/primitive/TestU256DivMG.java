// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT
//
// Correctness sweep for the Möller–Granlund reciprocal divides that replaced
// Knuth Algorithm D. The oracle is the independent round-trip identity
// `q*y + r == x` with `0 <= r < y`, which uniquely determines (q, r) — so these
// checks need no reference divider. Covers all three production entry points:
//   - div_256_128_q128r128_mg   (≤128-bit-quotient divide hot path, Alg. 5 ×2)
//   - div_256_128_q256r128_mg   (full-quotient sqrt/D38 path, Alg. 5 loop)
//   - divRem_q256r64_256x64     (33–64-bit divisor arm, Alg. 4 ×4)

package com.decimal128.java.internal.primitive;

import static com.decimal128.java.internal.primitive.U256AddSub.add_256_256x128;
import static com.decimal128.java.internal.primitive.U256DivMG.div_256_128_q128r128_mg;
import static com.decimal128.java.internal.primitive.U256DivMG.div_256_128_q256r128_mg;
import static com.decimal128.java.internal.primitive.U256DivRem64.divRem_q256r64_256x64;
import static com.decimal128.java.internal.primitive.U256Mul.mul_256_256x128;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigInteger;
import java.util.SplittableRandom;
import org.junit.jupiter.api.Test;

class TestU256DivMG {

    // 10^34 — the divFnzFnz numerator scale for equal-length operands.
    private static final BigInteger P10_34 = BigInteger.TEN.pow(34);
    private static final BigInteger LO33 = BigInteger.TEN.pow(33);

    private final SplittableRandom rng = new SplittableRandom();

    private static BigInteger u(long x) {
        return new BigInteger(Long.toUnsignedString(x));
    }

    private static U256 u256(BigInteger v) {
        return new U256(v.longValue(), v.shiftRight(64).longValue(),
                v.shiftRight(128).longValue(), v.shiftRight(192).longValue());
    }

    private static U128 u128(BigInteger v) {
        return new U128(v.longValue(), v.shiftRight(64).longValue());
    }

    private BigInteger random128() {
        return u(rng.nextLong()).shiftLeft(64).or(u(rng.nextLong()));
    }

    /// Deterministic class-N divide input: scaledNumerator = cx * 10^34 (U256),
    /// divisor = cy (U128), cx, cy ∈ [10^33, 10^34) → ~34-digit quotient (< 2^128)
    /// and cy > 2^96 (the common D128 divide shape).
    private BigInteger[] makeCase() {
        BigInteger span = P10_34.subtract(LO33);
        BigInteger cx = LO33.add(random128().mod(span));
        BigInteger cy = LO33.add(random128().mod(span));
        return new BigInteger[] {cx.multiply(P10_34), cy};
    }

    /// Round-trip oracle: q*y + r == x and r < y (y is 128-bit).
    private static void checkRoundTrip(U256 x, U128 y, U256 q, U128 r, String label) {
        assertTrue(Long.compareUnsigned(r.dw1, y.dw1) < 0
                || (r.dw1 == y.dw1 && Long.compareUnsigned(r.dw0, y.dw0) < 0),
                "remainder >= divisor (" + label + ")");
        U256 prod = mul_256_256x128(q.dw0, q.dw1, q.dw2, q.dw3, y.dw0, y.dw1);
        U256 recon = add_256_256x128(prod.dw0, prod.dw1, prod.dw2, prod.dw3, r.dw0, r.dw1);
        assertEquals(x, recon, "round-trip q*y+r != x (" + label + ")");
    }

    // MARK: - 2-step divide hot path (q ≤ 128 bits)

    @Test
    void divHotPath_classN_randomized() {
        for (int i = 0; i < 50_000; i++) {
            BigInteger[] c = makeCase();
            U256 x = u256(c[0]);
            U128 y = u128(c[1]);
            Quot128Rem128 mg = div_256_128_q128r128_mg(x, y);
            U256 q = new U256(mg.quotDw0, mg.quotDw1, 0L, 0L);
            U128 r = new U128(mg.remDw0, mg.remDw1);
            checkRoundTrip(x, y, q, r, "classN");
        }
    }

    @Test
    void divHotPath_broadSweep() {
        int checked = 0;
        for (int i = 0; i < 200_000; i++) {
            // Divisor: random, forced > 2^64, varied top-limb bit-length.
            int yShift = rng.nextInt(64);
            long yHi = ((rng.nextLong() | 1L) >>> yShift) | 1L;
            BigInteger y = u(yHi).shiftLeft(64).or(u(rng.nextLong()));
            // Dividend: random 256-bit, varied size.
            int xShift = rng.nextInt(128);
            BigInteger xLo = random128();
            BigInteger xHi = random128().shiftRight(xShift);
            // In-contract for the 2-step wrapper: x > 2^128 and quotient ≤ 128 bits (xHi < y).
            if (xHi.signum() == 0) {
                continue;
            }
            if (xHi.compareTo(y) >= 0) {
                continue;
            }
            U256 x = u256(xHi.shiftLeft(128).or(xLo));
            U128 yy = u128(y);
            Quot128Rem128 mg = div_256_128_q128r128_mg(x, yy);
            U256 q = new U256(mg.quotDw0, mg.quotDw1, 0L, 0L);
            U128 r = new U128(mg.remDw0, mg.remDw1);
            checkRoundTrip(x, yy, q, r, "broad2step");
            checked++;
        }
        assertTrue(checked > 50_000, "too few in-contract cases (" + checked + ")");
    }

    // MARK: - Full-quotient path (q up to ~192 bits; sqrt / D38)

    @Test
    void divFullQuotient_broadSweep() {
        int checked = 0;
        for (int i = 0; i < 200_000; i++) {
            int yShift = rng.nextInt(64);
            long yHi = ((rng.nextLong() | 1L) >>> yShift) | 1L;
            BigInteger y = u(yHi).shiftLeft(64).or(u(rng.nextLong()));
            BigInteger xLo = random128();
            BigInteger xHi = random128();
            // General path contract: x > 2^128 and y > 2^64. Quotient may exceed 128 bits.
            if (xHi.signum() == 0) {
                continue;
            }
            U256 x = u256(xHi.shiftLeft(128).or(xLo));
            U128 yy = u128(y);
            Quot256Rem128 mg = div_256_128_q256r128_mg(x, yy);
            U256 q = new U256(mg.quotDw0, mg.quotDw1, mg.quotDw2, mg.quotDw3);
            U128 r = new U128(mg.remDw0, mg.remDw1);
            checkRoundTrip(x, yy, q, r, "fullQuot");
            checked++;
        }
        assertTrue(checked > 50_000, "too few in-contract cases (" + checked + ")");
    }

    // MARK: - 33–64-bit divisor arm (Alg. 4 ×4, via the canonical dispatcher)

    @Test
    void div256by64_arm_broadSweep() {
        int checked = 0;
        for (int i = 0; i < 200_000; i++) {
            // 33–64-bit divisor, not a power of two (so it reaches the M&G arm).
            long d0 = rng.nextLong() | 1L;
            d0 |= 1L << 32;                          // ensure > 2^32
            if ((d0 & (d0 - 1)) == 0) {
                d0 |= 3;                             // avoid power of two
            }
            U256 x = u256(random128().shiftLeft(128).or(random128()));
            Quot256Rem64 qr = divRem_q256r64_256x64(x.dw0, x.dw1, x.dw2, x.dw3, d0);
            U256 q = new U256(qr.quotDw0, qr.quotDw1, qr.quotDw2, qr.quotDw3);
            U128 r = new U128(qr.remDw0, 0L);
            checkRoundTrip(x, new U128(d0, 0L), q, r, "arm256by64");
            checked++;
        }
        assertTrue(checked > 100_000, "too few cases (" + checked + ")");
    }
}
