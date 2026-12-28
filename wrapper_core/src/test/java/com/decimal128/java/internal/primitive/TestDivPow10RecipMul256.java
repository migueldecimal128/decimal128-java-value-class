// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.primitive;

import static com.decimal128.java.internal.primitive.DivPow10RecipMul256.divPow10_q128res_256_recipmul;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.math.BigInteger;
import org.junit.jupiter.api.Test;

// Conformance for divPow10_q128res_256_recipmul (256-bit dividend / coefficient
// > 128 bits -> 128-bit quotient, pow10 1..77; PrimitiveLayer.md D47), checked
// against BigInteger: per-k boundary vectors hitting the EXACT/HALF/GT residue
// transitions exactly, plus a deterministic random sweep over all k. The
// 256-path constraint is q = x/10^k < 2^128 with x < 2^256.
class TestDivPow10RecipMul256 {

    private static final BigInteger TWO128 = BigInteger.ONE.shiftLeft(128);
    private static final BigInteger TWO256 = BigInteger.ONE.shiftLeft(256);

    private static BigInteger u(long x) {
        return new BigInteger(Long.toUnsignedString(x));
    }

    private static BigInteger bi128(long dw0, long dw1) {
        return u(dw1).shiftLeft(64).or(u(dw0));
    }

    private static int expectedResidue(BigInteger rem, BigInteger div) {
        if (rem.signum() == 0) {
            return Residue.RESIDUE_EXACT;
        }
        int c = rem.compareTo(div.shiftRight(1)); // rem vs div/2 (div even)
        return c < 0 ? Residue.RESIDUE_LT_HALF : (c == 0 ? Residue.RESIDUE_HALF : Residue.RESIDUE_GT_HALF);
    }

    // x must be < 2^256 with x/10^k < 2^128.
    private static void check(BigInteger x, int k) {
        BigInteger div = BigInteger.TEN.pow(k);
        BigInteger[] qr = x.divideAndRemainder(div);
        long dw0 = x.longValue();
        long dw1 = x.shiftRight(64).longValue();
        long dw2 = x.shiftRight(128).longValue();
        long dw3 = x.shiftRight(192).longValue();
        Quot128Residue g = divPow10_q128res_256_recipmul(dw0, dw1, dw2, dw3, k);
        assertEquals(qr[0], bi128(g.quotDw0, g.quotDw1), () -> "recipmul256 q " + x + " / 10^" + k);
        assertEquals(expectedResidue(qr[1], div), g.residue,
                () -> "recipmul256 residue " + x + " / 10^" + k);
    }

    // maxQ = min(2^128 - 1, (2^256 - 1) / 10^k): the largest quotient keeping
    // x < 2^256 and < 2^128.
    private static BigInteger maxQ(BigInteger tenK) {
        BigInteger byX = TWO256.subtract(BigInteger.ONE).divide(tenK);
        BigInteger by128 = TWO128.subtract(BigInteger.ONE);
        return byX.compareTo(by128) < 0 ? byX : by128;
    }

    @Test
    void recipmul256_boundaryVectorsAllK() {
        for (int k = 1; k <= 77; k++) {
            BigInteger tenK = BigInteger.TEN.pow(k);
            BigInteger half = tenK.shiftRight(1);
            BigInteger maxQ = maxQ(tenK);
            BigInteger[] ms = {
                BigInteger.ZERO, BigInteger.ONE, BigInteger.TWO, BigInteger.valueOf(3),
                maxQ.shiftRight(1), maxQ.subtract(BigInteger.ONE), maxQ
            };
            for (BigInteger m : ms) {
                if (m.signum() < 0 || m.compareTo(maxQ) > 0) {
                    continue;
                }
                BigInteger base = m.multiply(tenK);
                BigInteger[] offsets = {
                    BigInteger.ZERO, BigInteger.ONE, half.subtract(BigInteger.ONE),
                    half, half.add(BigInteger.ONE), tenK.subtract(BigInteger.ONE)
                };
                for (BigInteger off : offsets) {
                    BigInteger v = base.add(off);
                    if (v.compareTo(TWO256) >= 0) {
                        continue; // keep x < 2^256
                    }
                    check(v, k);
                }
            }
        }
    }

    @Test
    void recipmul256_randomSweepAllK() {
        long smState = 0x0F1E_2D3C_4B5A_6987L;
        for (int k = 1; k <= 77; k++) {
            BigInteger tenK = BigInteger.TEN.pow(k);
            BigInteger maxQexcl = maxQ(tenK).add(BigInteger.ONE);
            // xHiK = min(2^256 - 1, 10^k * 2^128 - 1)
            BigInteger xHiK = tenK.multiply(TWO128).subtract(BigInteger.ONE);
            BigInteger cap = TWO256.subtract(BigInteger.ONE);
            if (xHiK.compareTo(cap) > 0) {
                xHiK = cap;
            }
            BigInteger xHiKincl = xHiK.add(BigInteger.ONE);
            for (int i = 0; i < 1500; i++) {
                // (a) q*10^k + r: hits every residue, q < 2^128 by construction.
                smState += 0x9E37_79B9_7F4A_7C15L;
                BigInteger q = randBelow(maxQexcl, smState);
                smState += 0x9E37_79B9_7F4A_7C15L;
                BigInteger r = randBelow(tenK, smState);
                BigInteger xa = q.multiply(tenK).add(r);
                if (xa.compareTo(TWO256) < 0) {
                    check(xa, k);
                }
                // (b) a uniform full-range x (exercises hi != 0, the 256-path).
                smState += 0x9E37_79B9_7F4A_7C15L;
                check(randBelow(xHiKincl, smState), k);
            }
        }
    }

    // 256 deterministic random bits (4 SplitMix64 words from `seed`) reduced
    // mod `bound`.
    private static BigInteger randBelow(BigInteger bound, long seed) {
        long s = seed;
        BigInteger v = BigInteger.ZERO;
        for (int w = 0; w < 4; w++) {
            s += 0x9E37_79B9_7F4A_7C15L;
            long z = s;
            z = (z ^ (z >>> 30)) * 0xBF58_476D_1CE4_E5B9L;
            z = (z ^ (z >>> 27)) * 0x94D0_49BB_1331_11EBL;
            z = z ^ (z >>> 31);
            v = v.shiftLeft(64).or(u(z));
        }
        return v.mod(bound);
    }
}
