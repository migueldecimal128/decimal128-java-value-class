// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT
// The Möller–Granlund DIV3BY2 step (divRem_q64r128_192x128x64_v_mg) against the
// BigInteger oracle, with half the inputs drawn just below the divisor, where
// the quotient estimate reaches 2^64 - 1. The step once computed its remainder
// as (n1:n0) - (q+1)*d, and q + 1 wrapped to 0 there (wrong D128 quotients
// whenever a quotient limb was all ones).

package com.decimal128.java.internal.primitive;

import static com.decimal128.java.internal.primitive.ReciprocalDivMG.divRem_q64r128_192x128x64_v_mg;
import static com.decimal128.java.internal.primitive.ReciprocalDivMG.vReciprocal_64_128_mg;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.math.BigInteger;
import org.junit.jupiter.api.Test;

class TestReciprocalDivMG {

    private long state;

    // SplitMix64.
    private long next() {
        state += 0x9E37_79B9_7F4A_7C15L;
        long z = state;
        z = (z ^ (z >>> 30)) * 0xBF58_476D_1CE4_E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D0_49BB_1331_11EBL;
        return z ^ (z >>> 31);
    }

    private static BigInteger u(long x) {
        return new BigInteger(Long.toUnsignedString(x));
    }

    private static BigInteger big(long hi, long lo) {
        return u(hi).shiftLeft(64).or(u(lo));
    }

    /// One DIV3BY2 step on (n2:n1:n0) / (d1:d0), (n2:n1) < (d1:d0), d1's top bit set.
    private static void check(long n2, long n1, long n0, long d1, long d0) {
        long v = vReciprocal_64_128_mg(d1, d0);
        Quot64Rem128 s = new Quot64Rem128();
        divRem_q64r128_192x128x64_v_mg(s, n2, n1, n0, d1, d0, v);
        BigInteger num = big(n2, n1).shiftLeft(64).or(u(n0));
        BigInteger d = big(d1, d0);
        String at = " n=" + Long.toUnsignedString(n2) + ":" + Long.toUnsignedString(n1) + ":" + Long.toUnsignedString(n0)
                + " d=" + Long.toUnsignedString(d1) + ":" + Long.toUnsignedString(d0);
        assertEquals(num.divide(d), u(s.quotDw0), "q:" + at);
        assertEquals(num.mod(d), big(s.remDw1, s.remDw0), "r:" + at);
    }

    @Test
    void div3by2NearTheTopAndRandom() {
        state = 64;
        for (int t = 0; t < 200_000; t++) {
            long d1 = next() | (1L << 63);
            long d0 = next();
            long n2;
            long n1;
            if (t % 2 == 0) {
                // (n2:n1) = d - 1 - small: the estimate lands on 2^64 - 1.
                long small = next() >>> (int) Long.remainderUnsigned(next(), 64);
                long lo = d0 - small;
                long b = Long.compareUnsigned(d0, small) < 0 ? 1 : 0;
                n1 = lo;
                n2 = d1 - b;
                long lo2 = n1 - 1;
                long b2 = n1 == 0 ? 1 : 0;
                n1 = lo2;
                n2 = n2 - b2;
            } else {
                n2 = Long.remainderUnsigned(next(), d1);
                n1 = next();
            }
            check(n2, n1, next(), d1, d0);
        }
        // The extreme: (n2:n1) = d - 1 and n0 = 2^64 - 1, quotient 2^64 - 1.
        check(-1L, -2L, -1L, -1L, -1L);
        check((1L << 63) - 1, -1L, -1L, 1L << 63, 0L);   // (n2:n1) = d - 1
    }
}
