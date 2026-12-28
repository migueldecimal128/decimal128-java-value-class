// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.primitive;

import static com.decimal128.java.internal.primitive.PrimitiveTables.pow10_128_dw0;
import static com.decimal128.java.internal.primitive.PrimitiveTables.recip5_64_m;
import static com.decimal128.java.internal.primitive.PrimitiveTables.recip5_64_s;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.math.BigInteger;
import java.util.SplittableRandom;
import org.junit.jupiter.api.Test;

// The one-word reciprocals of 5^k behind the quantize entry: the table recomputed
// with BigInteger (m = ceil(2^(64+s) / 5^k), s = floor(log2(5^k))), and the quotient
// ((c >> k) * m) >> 64 >> s against Long.divideUnsigned(c, 10^k).
class TestRecip5_64 {

    @Test
    void table() {
        for (int k = 1; k <= 19; k++) {
            BigInteger p = BigInteger.valueOf(5).pow(k);
            int s = p.bitLength() - 1;
            BigInteger num = BigInteger.ONE.shiftLeft(64 + s);
            BigInteger m = num.add(p).subtract(BigInteger.ONE).divide(p);
            assertEquals(s, recip5_64_s(k), "s k=" + k);
            assertEquals(m.longValue(), recip5_64_m(k), "m k=" + k);
            assertEquals(64, m.bitLength(), "m width k=" + k);
        }
    }

    private static void check(long c, int k) {
        long d = pow10_128_dw0(k);
        long q = Math.unsignedMultiplyHigh(c >>> k, recip5_64_m(k)) >>> recip5_64_s(k);
        assertEquals(Long.divideUnsigned(c, d), q, "c=" + Long.toUnsignedString(c) + " k=" + k);
    }

    @Test
    void quotient() {
        SplittableRandom rng = new SplittableRandom(5);
        for (int k = 1; k <= 19; k++) {
            long d = pow10_128_dw0(k);
            check(-1L, k);
            check(0L, k);
            check(d - 1, k);
            check(d, k);
            for (int i = 0; i < 100000; i++) {
                long c = rng.nextLong() >>> rng.nextInt(64);
                check(c, k);
                long m = Long.divideUnsigned(c, d) * d;
                check(m, k);
                check(m - 1, k);
                check(m + d - 1, k);
            }
        }
    }
}
