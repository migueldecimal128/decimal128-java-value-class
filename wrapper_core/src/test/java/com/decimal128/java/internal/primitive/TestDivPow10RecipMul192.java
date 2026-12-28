// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.primitive;

import static com.decimal128.java.internal.core.DivPow10.div_256_pow10_q128res;
import static com.decimal128.java.internal.primitive.CalcBitLenDigitLen.bitLen_int_256;
import static com.decimal128.java.internal.primitive.DivPow10RecipMul192.divPow10_q128res_192_recipmul;
import static com.decimal128.java.internal.primitive.DivPow10RecipMul256.divPow10_q128res_256_recipmul;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigInteger;
import org.junit.jupiter.api.Test;

// Conformance for divPow10_q128res_192_recipmul (the 3x3 narrowed kernel: x/10^k
// when A = x>>(k-1) < 2^191, pow10 1..77 -> 128-bit quotient;
// DivPow10RecipMul192WorkOrder.md), checked against BigInteger AND -- PRIMARY --
// against the 4x4 divPow10_q128res_256_recipmul (must be bit-identical). Domain:
// x < 2^256, q = x/10^k < 2^128, AND the 3x3 gate A < 2^191 (x < 2^(190+k)).
class TestDivPow10RecipMul192 {

    private static final BigInteger TWO128 = BigInteger.ONE.shiftLeft(128);
    private static final BigInteger TWO256 = BigInteger.ONE.shiftLeft(256);
    private static final BigInteger TWO191 = BigInteger.ONE.shiftLeft(191);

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
        int c = rem.compareTo(div.shiftRight(1));
        return c < 0 ? Residue.RESIDUE_LT_HALF : (c == 0 ? Residue.RESIDUE_HALF : Residue.RESIDUE_GT_HALF);
    }

    private static boolean aFits191(BigInteger x, int k) {
        return x.shiftRight(k - 1).compareTo(TWO191) < 0;
    }

    private static void check(BigInteger x, int k) {
        BigInteger div = BigInteger.TEN.pow(k);
        BigInteger[] qr = x.divideAndRemainder(div);
        long dw0 = x.longValue();
        long dw1 = x.shiftRight(64).longValue();
        long dw2 = x.shiftRight(128).longValue();
        long dw3 = x.shiftRight(192).longValue();
        Quot128Residue g = divPow10_q128res_192_recipmul(dw0, dw1, dw2, dw3, k);
        assertEquals(qr[0], bi128(g.quotDw0, g.quotDw1), () -> "recipmul192 q " + x + " / 10^" + k);
        assertEquals(expectedResidue(qr[1], div), g.residue,
                () -> "recipmul192 residue " + x + " / 10^" + k);
        // PRIMARY: bit-identical to the 4x4 256-kernel.
        Quot128Residue g256 = divPow10_q128res_256_recipmul(dw0, dw1, dw2, dw3, k);
        assertTrue(g.quotDw0 == g256.quotDw0 && g.quotDw1 == g256.quotDw1 && g.residue == g256.residue,
                () -> "3x3 != 4x4 " + x + " / 10^" + k);
    }

    // xCap = min(2^256-1, 10^k*2^128-1, 2^(190+k)-1); maxQ = xCap / 10^k.
    private static BigInteger xCap(BigInteger tenK, int k) {
        BigInteger cap = TWO256.subtract(BigInteger.ONE);
        BigInteger byQuot = tenK.multiply(TWO128).subtract(BigInteger.ONE);
        if (byQuot.compareTo(cap) < 0) {
            cap = byQuot;
        }
        BigInteger byA = BigInteger.ONE.shiftLeft(190 + k).subtract(BigInteger.ONE);
        if (byA.compareTo(cap) < 0) {
            cap = byA;
        }
        return cap;
    }

    @Test
    void recipmul192_boundaryVectorsAllK() {
        for (int k = 1; k <= 77; k++) {
            BigInteger tenK = BigInteger.TEN.pow(k);
            BigInteger half = tenK.shiftRight(1);
            BigInteger cap = xCap(tenK, k);
            BigInteger maxQ = cap.divide(tenK);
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
                    if (v.compareTo(cap) > 0 || !aFits191(v, k)) {
                        continue;
                    }
                    check(v, k);
                }
            }
        }
    }

    @Test
    void recipmul192_randomSweepAllK() {
        long smState = 0x0192_0192_0192_0192L;
        for (int k = 1; k <= 77; k++) {
            BigInteger tenK = BigInteger.TEN.pow(k);
            BigInteger cap = xCap(tenK, k);
            BigInteger maxQexcl = cap.divide(tenK).add(BigInteger.ONE);
            BigInteger capIncl = cap.add(BigInteger.ONE);
            for (int i = 0; i < 1500; i++) {
                // (a) q*10^k + r: hits every residue, respects all bounds.
                smState += 0x9E37_79B9_7F4A_7C15L;
                BigInteger q = randBelow(maxQexcl, smState);
                smState += 0x9E37_79B9_7F4A_7C15L;
                BigInteger r = randBelow(tenK, smState);
                BigInteger xa = q.multiply(tenK).add(r);
                if (xa.compareTo(cap) <= 0 && aFits191(xa, k)) {
                    check(xa, k);
                }
                // (b) a uniform x in [0, xCap] (A near 2^191 for large k).
                smState += 0x9E37_79B9_7F4A_7C15L;
                BigInteger xb = randBelow(capIncl, smState);
                if (aFits191(xb, k)) {
                    check(xb, k);
                }
            }
        }
    }

    @Test
    void dispatch_gateEquivalence() {
        long smState = 0x0DE7_0DE7_0DE7_0DE7L;
        int checked = 0;
        for (int k = 1; k <= 77; k++) {
            for (int i = 0; i < 500; i++) {
                smState += 0x9E37_79B9_7F4A_7C15L;
                BigInteger x = randBelow(TWO256, smState);
                int bl = bitLen_int_256(x.longValue(), x.shiftRight(64).longValue(),
                        x.shiftRight(128).longValue(), x.shiftRight(192).longValue());
                final int kk = k;
                assertEquals(aFits191(x, k), bl <= 190 + k, () -> "gate mismatch k=" + kk + " x=" + x);
                checked += 1;
            }
        }
        assertTrue(checked > 0);
    }

    @Test
    void dispatch_correctBothBranches() {
        long smState = 0x0C0F_FEE0_C0FF_EE00L;
        BigInteger two256m1 = TWO256.subtract(BigInteger.ONE);
        int took192 = 0;
        int took256 = 0;
        for (int k = 1; k <= 77; k++) {
            BigInteger powK = BigInteger.TEN.pow(k);
            BigInteger maxQ = TWO128.subtract(BigInteger.ONE);
            BigInteger maxQByX = two256m1.divide(powK);
            if (maxQByX.compareTo(maxQ) < 0) {
                maxQ = maxQByX;
            }
            BigInteger maxQexcl = maxQ.add(BigInteger.ONE);
            for (int i = 0; i < 400; i++) {
                smState += 0x9E37_79B9_7F4A_7C15L;
                BigInteger q = randBelow(maxQexcl, smState);
                smState += 0x9E37_79B9_7F4A_7C15L;
                BigInteger r = randBelow(powK, smState);
                BigInteger x = q.multiply(powK).add(r);
                if (x.compareTo(TWO128) < 0 || x.compareTo(two256m1) > 0) {
                    continue;   // x.hi != 0, < 2^256
                }
                U256 xU = new U256(x.longValue(), x.shiftRight(64).longValue(),
                        x.shiftRight(128).longValue(), x.shiftRight(192).longValue());
                Quot128Residue g = div_256_pow10_q128res(xU, k);
                final int kk = k;
                assertEquals(q, bi128(g.quotDw0, g.quotDw1), () -> "dispatch quot 10^" + kk + " x=" + x);
                assertEquals(expectedResidue(r, powK), g.residue, () -> "dispatch residue 10^" + kk + " x=" + x);
                if (aFits191(x, k)) {
                    took192 += 1;
                } else {
                    took256 += 1;
                }
            }
        }
        assertTrue(took192 > 0 && took256 > 0);   // both branches genuinely exercised
    }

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
