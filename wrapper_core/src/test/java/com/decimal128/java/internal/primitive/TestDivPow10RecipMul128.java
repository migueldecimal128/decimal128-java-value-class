// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.primitive;

import static com.decimal128.java.internal.primitive.DivPow10RecipMul128.divPow10_q128res_128_recipmul;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.math.BigInteger;
import org.junit.jupiter.api.Test;

/// Validates divPow10_q128res_128_recipmul (the single-multiply reciprocal
/// kernel for U128 / 10^pow10, pow10 in 1..38) against an independent
/// BigInteger divide/mod reference. The reference is the definition of the
/// result, so any disagreement is a kernel (or M/S table) defect. The random
/// sweep is the real exercise of the table: large dividends are the worst case
/// for reciprocal exactness.
class TestDivPow10RecipMul128 {

    private static final BigInteger MOD128 = BigInteger.ONE.shiftLeft(128);
    private static final BigInteger U128_MAX = MOD128.subtract(BigInteger.ONE);

    private static BigInteger u(long x) {
        return new BigInteger(Long.toUnsignedString(x));
    }

    /// The defining result: floor quotient plus the residue of the discarded
    /// remainder relative to half an ulp.
    private static int referenceResidue(BigInteger r, BigInteger tenK) {
        if (r.signum() == 0) {
            return Residue.RESIDUE_EXACT;
        }
        int c = r.compareTo(tenK.shiftRight(1));   // exact: tenK is even for k >= 1
        return c < 0 ? Residue.RESIDUE_LT_HALF : (c == 0 ? Residue.RESIDUE_HALF : Residue.RESIDUE_GT_HALF);
    }

    private static void check(BigInteger x, int k, String label) {
        BigInteger tenK = BigInteger.TEN.pow(k);
        BigInteger[] qr = x.divideAndRemainder(tenK);
        Quot128Residue got = divPow10_q128res_128_recipmul(x.longValue(), x.shiftRight(64).longValue(), k);
        BigInteger gotQ = u(got.quotDw1).shiftLeft(64).or(u(got.quotDw0));
        assertEquals(qr[0], gotQ, () -> "quotient mismatch [" + label + "] x=" + x + " k=" + k);
        assertEquals(referenceResidue(qr[1], tenK), got.residue,
                () -> "residue mismatch [" + label + "] x=" + x + " k=" + k);
    }

    // MARK: - Explicit edge vectors

    @Test
    void explicitEdges() {
        // Each residue class at k=1, plus k=0-adjacent magnitudes.
        check(BigInteger.ZERO, 1, "zero");
        check(BigInteger.valueOf(100), 2, "exact_100/100");
        check(BigInteger.valueOf(102), 2, "ltHalf_102/100");
        check(BigInteger.valueOf(150), 2, "half_150/100");
        check(BigInteger.valueOf(107), 2, "gtHalf_107/100");
        check(u(-1L), 1, "u64max");
        check(U128_MAX, 1, "u128max/10");
        check(U128_MAX, 38, "u128max/1e38");
        // Quotient that just spills past 64 bits.
        check(BigInteger.ONE.shiftLeft(70), 3, "2^70/1000");
    }

    // MARK: - Per-k boundary vectors

    /// Around each residue boundary m·10^k + {0, 1, half-1, half, half+1, tenK-1},
    /// for several multipliers m including the largest that keeps x <= U128.max.
    @Test
    void boundariesAllK() {
        for (int k = 1; k <= 38; k++) {
            BigInteger tenK = BigInteger.TEN.pow(k);
            BigInteger half = tenK.shiftRight(1);
            BigInteger maxM = U128_MAX.subtract(tenK.subtract(BigInteger.ONE)).divide(tenK);
            BigInteger[] ms = {BigInteger.ZERO, BigInteger.ONE, BigInteger.TWO, BigInteger.valueOf(3),
                    maxM.shiftRight(1), maxM.subtract(BigInteger.ONE), maxM};
            for (BigInteger m : ms) {
                // Wrapping, as in the Swift original: m = 3 exceeds maxM at k = 38.
                BigInteger base = m.multiply(tenK).mod(MOD128);
                check(base, k, "exact m=" + m);
                check(base.add(BigInteger.ONE).mod(MOD128), k, "lt-low m=" + m);
                check(base.add(half.subtract(BigInteger.ONE)).mod(MOD128), k, "lt-near m=" + m);
                check(base.add(half).mod(MOD128), k, "half m=" + m);
                check(base.add(half.add(BigInteger.ONE)).mod(MOD128), k, "gt-near m=" + m);
                check(base.add(tenK.subtract(BigInteger.ONE)).mod(MOD128), k, "gt-high m=" + m);
            }
        }
    }

    // MARK: - Deterministic random sweep

    private long state;

    private long next() {
        state += 0x9E37_79B9_7F4A_7C15L;
        long z = state;
        z = (z ^ (z >>> 30)) * 0xBF58_476D_1CE4_E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D0_49BB_1331_11EBL;
        return z ^ (z >>> 31);
    }

    @Test
    void randomSweepAllK() {
        state = 0x1234_5678_9ABC_DEF0L;
        int perK = 3000;
        for (int k = 1; k <= 38; k++) {
            for (int i = 0; i < perK; i++) {
                // Vary magnitude: mask to a random bit length so small
                // dividends are covered alongside full-width ones.
                int bits = (int) Long.remainderUnsigned(next(), 128) + 1;   // 1..128
                long lo = next();
                long hi = next();
                BigInteger raw = u(hi).shiftLeft(64).or(u(lo));
                BigInteger x = bits >= 128 ? raw : raw.and(BigInteger.ONE.shiftLeft(bits).subtract(BigInteger.ONE));
                check(x, k, "rand#" + i);
            }
        }
    }
}
