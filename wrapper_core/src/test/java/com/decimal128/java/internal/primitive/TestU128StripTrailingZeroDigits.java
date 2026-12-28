// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.primitive;

import static com.decimal128.java.internal.primitive.U128Strip.strip_s128sc_128;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.math.BigInteger;
import org.junit.jupiter.api.Test;

// Ported from Swift Tests/PrimitiveTests/TestU128StripTrailingZeroDigits.swift.
class TestU128StripTrailingZeroDigits {

    private record TC(String name, String cStr, int maxToStrip,
                      String expectedStrippedStr, int expectedStripCount) {
    }

    private static String zeros(int n) {
        return "0".repeat(n);
    }

    private static final TC[] TCS = {
            new TC("one_noZeros", "1", 10, "1", 0),
            new TC("odd_noZeros", "12345", 10, "12345", 0),
            new TC("budgetZero_evenWithZeros", "1000", 0, "1000", 0),
            new TC("strip1", "10", 5, "1", 1),
            new TC("strip3", "123000", 5, "123", 3),
            new TC("budgetCapsBelowAvailable", "1000000", 2, "10000", 2),
            new TC("strip14_exact", "1" + zeros(14), 14, "1", 14),
            new TC("strip28_twoFullChunks", "7" + zeros(28), 30, "7", 28),
            new TC("remNonzero_tailStrips5", "12345" + zeros(5), 20, "12345", 5),
            new TC("budgetExactlyInsideChunk", "1" + zeros(20), 7, "1" + zeros(13), 7),
            new TC("above_u64_strip20", "1" + zeros(20), 25, "1", 20),
            new TC("near_u128_max_strip38", "1" + zeros(38), 38, "1", 38),
            new TC("above_u64_mixed", "987654321" + zeros(25), 30, "987654321", 25),
    };

    private static U128 u128(String s) {
        BigInteger v = new BigInteger(s);
        return new U128(v.longValue(), v.shiftRight(64).longValue());
    }

    @Test
    void testCase() {
        for (TC tc : TCS) {
            U128 c = u128(tc.cStr);
            U128 expectedStripped = u128(tc.expectedStrippedStr);
            Stripped128StripCount ss = strip_s128sc_128(c.dw0, c.dw1, tc.maxToStrip);
            assertEquals(expectedStripped, new U128(ss.strippedDw0, ss.strippedDw1),
                    "stripped mismatch: " + tc.name);
            assertEquals(tc.expectedStripCount, ss.stripCount, "stripCount mismatch: " + tc.name);
        }
    }

    private static final BigInteger MOD128 = BigInteger.ONE.shiftLeft(128);
    private static final BigInteger TEN = BigInteger.TEN;

    private static long lo(BigInteger v) {
        return v.longValue();
    }

    private static long hi(BigInteger v) {
        return v.shiftRight(64).longValue();
    }

    private static BigInteger bi(long dw0, long dw1) {
        return new BigInteger(Long.toUnsignedString(dw1)).shiftLeft(64)
                .add(new BigInteger(Long.toUnsignedString(dw0)));
    }

    private static void check(BigInteger c, int maxToStrip) {
        // Reference: strip trailing zeros up to the cap.
        BigInteger v = c;
        int count = 0;
        while (count < maxToStrip && v.signum() != 0
                && v.mod(TEN).signum() == 0) {
            v = v.divide(TEN);
            count++;
        }
        Stripped128StripCount r = strip_s128sc_128(lo(c), hi(c), maxToStrip);
        assertEquals(v, bi(r.strippedDw0, r.strippedDw1),
                "stripped " + c + " max=" + maxToStrip);
        assertEquals(count, r.stripCount, "count " + c + " max=" + maxToStrip);
    }

    @Test
    void strip_acrossDigitsAndCaps() {
        long[] leaders = {1L, 7L, 123L, 99_999L, 1_000_000_007L};
        int[] zeros = {0, 1, 2, 5, 13, 20, 30, 36};
        int[] caps = {0, 1, 3, 8, 13, 20, 40};
        for (long d : leaders) {
            BigInteger base = BigInteger.valueOf(d);
            for (int k : zeros) {
                BigInteger c = base.multiply(TEN.pow(k));
                if (c.signum() == 0 || c.compareTo(MOD128) >= 0) {
                    continue; // must be nonzero and fit 128 bits
                }
                for (int cap : caps) {
                    check(c, cap);
                }
            }
        }
    }

    @Test
    void strip_maxMagnitudeNoTrailingZero() {
        // 2^128 - 1 ends in ...455 (no trailing zero): nothing stripped.
        BigInteger c = MOD128.subtract(BigInteger.ONE);
        check(c, 40);
    }
}
