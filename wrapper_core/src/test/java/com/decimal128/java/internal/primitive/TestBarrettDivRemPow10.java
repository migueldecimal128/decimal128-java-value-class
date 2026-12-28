// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.primitive;

import static com.decimal128.java.internal.primitive.BarrettStep.divRem_q64r64_64x64x64_mu_barrettStep;
import static com.decimal128.java.internal.primitive.DivPow10Barrett.divPow10_q128r64_128_barrett;
import static com.decimal128.java.internal.primitive.DivPow10Barrett.divPow10_q256r64_256_barrett;
import static com.decimal128.java.internal.primitive.PrimitiveTables.BARRETT_POW5_MU;
import static com.decimal128.java.internal.primitive.PrimitiveTables.pow10_128_dw0;
import static com.decimal128.java.internal.primitive.PrimitiveTables.pow5_64;
import static com.decimal128.java.internal.primitive.U256AddSub.add_256_256x64;
import static com.decimal128.java.internal.primitive.U256Mul.mul_256_256x64;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigInteger;
import java.util.SplittableRandom;
import org.junit.jupiter.api.Test;

class TestBarrettDivRemPow10 {

    record TC(String name, String x, int pow10, String expectedQ, long expectedR) {
    }

    private static final TC[] CASES = {
            // ---- pow10 = 1 ----
            new TC("pow10=1, x=0", "0", 1, "0", 0L),
            new TC("pow10=1, x=10 (exact)", "10", 1, "1", 0L),
            new TC("pow10=1, x=27", "27", 1, "2", 7L),
            new TC("pow10=1, x=9 (less than divisor)", "9", 1, "0", 9L),
            new TC("pow10=1, x=UInt64.max", "18446744073709551615", 1, "1844674407370955161", 5L),

            // ---- pow10 = 2..4 (small powers, 64-bit kernel) ----
            new TC("pow10=2, x=12345", "12345", 2, "123", 45L),
            new TC("pow10=3, x=1234567890", "1234567890", 3, "1234567", 890L),
            new TC("pow10=4, x=99999 (exact-1)", "99999", 4, "9", 9999L),

            // ---- pow10 = 4 boundary (last "small pow5" kernel) ----
            new TC("pow10=4, x=2^128-1 (exercises 54_172 kernel)", "340282366920938463463374607431768211455", 4, "34028236692093846346337460743176821", 1455L),
            new TC("pow10=4, x=2^192-1 (exercises 54_226 kernel)", "6277101735386680763835789423207666416102355444464034512895", 4, "627710173538668076383578942320766641610235544446403451", 2895L),
            new TC("pow10=4, x=10^77-1 (max 77-digit value, exercises 54_256 kernel)", "99999999999999999999999999999999999999999999999999999999999999999999999999999", 4, "9999999999999999999999999999999999999999999999999999999999999999999999999", 9999L),

            // ---- pow10 = 5..13 (larger powers, 32-bit chunk kernels) ----
            new TC("pow10=5, x=10^10 (exact)", "10000000000", 5, "100000", 0L),
            new TC("pow10=6, x=10^12+1", "1000000000001", 6, "1000000", 1L),
            new TC("pow10=7, x=10^15-1", "999999999999999", 7, "99999999", 9999999L),
            new TC("pow10=10, x=10^20", "100000000000000000000", 10, "10000000000", 0L),
            new TC("pow10=13, x=10^26 (exact)", "100000000000000000000000000", 13, "10000000000000", 0L),

            // ---- Larger dividends ----
            new TC("pow10=10, x=2^128", "340282366920938463463374607431768211456", 10, "34028236692093846346337460743", 1768211456L),
            new TC("pow10=10, x=2^192-1 (exercises 32_192 kernel)", "6277101735386680763835789423207666416102355444464034512895", 10, "627710173538668076383578942320766641610235544446", 4034512895L),
            new TC("pow10=10, x=10^77-1 (max 77-digit value, exercises 54_256 kernel)", "9999999999_9999999999_9999999999_9999999999_9999999999_9999999999_9999999999_9999999", 10, "9999999999999999999999999999999999999999999999999999999999999999999", 9999999999L),
            new TC("pow10=13, x=10^77-1 (max 77-digit value, exercises 54_256 kernel)", "9999999999_9999999999_9999999999_9999999999_9999999999_9999999999_9999999999_9999999", 13, "9999999999999999999999999999999999999999999999999999999999999999", 9999999999999L),

            // ---- bitLen boundaries ----
            new TC("pow10=5, x=2^64 (just over 64-bit boundary)", "18446744073709551616", 5, "184467440737095", 51616L),
            new TC("pow10=5, x=2^128 (just over 128-bit boundary)", "340282366920938463463374607431768211456", 5, "3402823669209384634633746074317682", 11456L),
            new TC("pow10=5, x=2^192 (just over 192-bit boundary)", "6277101735386680763835789423207666416102355444464034512896", 5, "62771017353866807638357894232076664161023554444640345", 12896L),
    };

    private static BigInteger u(long x) {
        return new BigInteger(Long.toUnsignedString(x));
    }

    private static BigInteger bi128(long dw0, long dw1) {
        return u(dw1).shiftLeft(64).or(u(dw0));
    }

    @Test
    void barrettDivPow10() {
        for (TC tc : CASES) {
            U256 x = U256.from(tc.x());
            U256 expectedQ = U256.from(tc.expectedQ());

            Quot256Rem64 qr = divPow10_q256r64_256_barrett(x.dw0, x.dw1, x.dw2, x.dw3, tc.pow10());
            U256 q = new U256(qr.quotDw0, qr.quotDw1, qr.quotDw2, qr.quotDw3);
            long r = qr.remDw0;

            assertEquals(expectedQ, q, "quotient mismatch for " + tc.name());
            assertEquals(tc.expectedR(), r, "remainder mismatch for " + tc.name());

            // Round-trip: q * 10^pow10 + r == x
            long pow10Value = pow10_128_dw0(tc.pow10());
            U256 product = mul_256_256x64(q.dw0, q.dw1, q.dw2, q.dw3, pow10Value);
            U256 reconstructed = add_256_256x64(product.dw0, product.dw1, product.dw2, product.dw3, r);
            assertEquals(x, reconstructed, "round-trip failed for " + tc.name());
        }
    }

    @Test
    void barrettDivPow10_randomized() {
        SplittableRandom rng = new SplittableRandom();
        for (int i = 0; i < 1_000; i++) {
            U256 x = new U256(rng.nextLong(), rng.nextLong(), rng.nextLong(), rng.nextLong());
            int pow10 = 1 + rng.nextInt(13);

            Quot256Rem64 qr = divPow10_q256r64_256_barrett(x.dw0, x.dw1, x.dw2, x.dw3, pow10);
            U256 q = new U256(qr.quotDw0, qr.quotDw1, qr.quotDw2, qr.quotDw3);
            long r = qr.remDw0;

            long pow10Value = pow10_128_dw0(pow10);
            assertTrue(Long.compareUnsigned(r, pow10Value) < 0, "remainder out of range");

            U256 product = mul_256_256x64(q.dw0, q.dw1, q.dw2, q.dw3, pow10Value);
            U256 reconstructed = add_256_256x64(product.dw0, product.dw1, product.dw2, product.dw3, r);
            assertEquals(x, reconstructed, "random round-trip failed: x=" + x + ", pow10=" + pow10);
        }
    }

    // MARK: - 64-bit Barrett step and the 128-bit divide

    private static final long[] DW64 = {
            0L, 1L, 9L, 10L, 99L, -1L, Long.MIN_VALUE,
            0x0123_4567_89AB_CDEFL, 1_000_000_000_000_000_000L,
    };

    private static final long[][] X128 = {
            {0L, 0L}, {1L, 0L}, {9L, 0L}, {10L, 0L}, {-1L, 0L}, {-1L, -1L},
            {0x0123_4567_89AB_CDEFL, 0x0000_0000_DEAD_BEEFL},
            {-1L, 0x0000_FFFF_FFFF_FFFFL},
    };

    @Test
    void barrettStep_matchesUnsignedDivRem() {
        for (int i = 1; i <= 13; i++) {
            long denom = pow5_64(i);
            long mu = BARRETT_POW5_MU[i];
            Quot128Rem64 r = new Quot128Rem64();
            for (long dw : DW64) {
                divRem_q64r64_64x64x64_mu_barrettStep(r, dw, denom, mu);
                final int ii = i;
                assertEquals(Long.divideUnsigned(dw, denom), r.quotDw0,
                        () -> "q " + Long.toUnsignedString(dw) + " / 5^" + ii);
                assertEquals(Long.remainderUnsigned(dw, denom), r.remDw0,
                        () -> "r " + Long.toUnsignedString(dw) + " % 5^" + ii);
            }
        }
    }

    @Test
    void barrettPow10_exactQuotientAndRemainder() {
        for (long[] x : X128) {
            BigInteger bx = bi128(x[0], x[1]);
            for (int p = 1; p <= 13; p++) {
                final int pp = p;
                BigInteger[] qr = bx.divideAndRemainder(BigInteger.TEN.pow(p));
                Quot128Rem64 r = divPow10_q128r64_128_barrett(x[0], x[1], p);
                assertEquals(qr[0], bi128(r.quotDw0, r.quotDw1), () -> "q " + bx + " / 10^" + pp);
                assertEquals(qr[1], u(r.remDw0), () -> "r " + bx + " % 10^" + pp);
            }
        }
    }
}
