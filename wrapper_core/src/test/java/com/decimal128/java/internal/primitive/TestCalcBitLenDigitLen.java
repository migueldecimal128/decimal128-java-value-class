// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.primitive;

import static com.decimal128.java.internal.primitive.CalcBitLenDigitLen.bitLen_int_256;
import static com.decimal128.java.internal.primitive.CalcBitLenDigitLen.bitLen_int_128;
import static com.decimal128.java.internal.primitive.CalcBitLenDigitLen.digitLen_int_128;
import static com.decimal128.java.internal.primitive.CalcBitLenDigitLen.digitLen_int_256;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.math.BigInteger;
import java.util.Random;
import org.junit.jupiter.api.Test;

// Ported from Swift Tests/PrimitiveTests/TestCalcDigitLen.swift. Random tests
// use a fixed seed for reproducibility (the Swift original used the system
// RNG); randomized256 also exercises U256.from.
class TestCalcBitLenDigitLen {

    private static long lo(BigInteger v) {
        return v.longValue();
    }

    private static long limb(BigInteger v, int i) {
        return v.shiftRight(64 * i).longValue();
    }

    @Test
    void testCases() {
        assertEquals(1, digitLen_int_128(1L, 0L));
        BigInteger p38 = BigInteger.TEN.pow(38);
        BigInteger below = p38.subtract(BigInteger.ONE);
        assertEquals(38, digitLen_int_128(lo(below), limb(below, 1)));
        assertEquals(39, digitLen_int_128(lo(p38), limb(p38, 1)));
        assertEquals(39, digitLen_int_128(lo(p38.add(BigInteger.ONE)), limb(p38.add(BigInteger.ONE), 1)));
    }

    @Test
    void boundarySweep128() {
        assertEquals(0, digitLen_int_128(0L, 0L));
        assertEquals(39, digitLen_int_128(-1L, -1L)); // u128 max

        BigInteger p = BigInteger.ONE;
        for (int k = 0; k <= 38; k++) {
            BigInteger pm1 = p.subtract(BigInteger.ONE);
            BigInteger pp1 = p.add(BigInteger.ONE);
            assertEquals(k, digitLen_int_128(lo(pm1), limb(pm1, 1)), "10^" + k + " - 1");
            assertEquals(k + 1, digitLen_int_128(lo(p), limb(p, 1)), "10^" + k);
            assertEquals(k + 1, digitLen_int_128(lo(pp1), limb(pp1, 1)), "10^" + k + " + 1");
            p = p.multiply(BigInteger.TEN);
        }
    }

    @Test
    void boundarySweep256() {
        assertEquals(0, digitLen_int_256(0L, 0L, 0L, 0L));
        assertEquals(78, digitLen_int_256(-1L, -1L, -1L, -1L)); // u256 max
        assertEquals(39, digitLen_int_256(0L, 0L, 1L, 0L));     // bitLen 129, max(_,39) clamp

        BigInteger p = BigInteger.ONE;
        for (int k = 0; k <= 77; k++) {
            BigInteger pm1 = p.subtract(BigInteger.ONE);
            BigInteger pp1 = p.add(BigInteger.ONE);
            assertEquals(k, digitLen_int_256(limb(pm1, 0), limb(pm1, 1), limb(pm1, 2), limb(pm1, 3)),
                    "10^" + k + " - 1");
            assertEquals(k + 1, digitLen_int_256(limb(p, 0), limb(p, 1), limb(p, 2), limb(p, 3)),
                    "10^" + k);
            assertEquals(k + 1, digitLen_int_256(limb(pp1, 0), limb(pp1, 1), limb(pp1, 2), limb(pp1, 3)),
                    "10^" + k + " + 1");
            p = p.multiply(BigInteger.TEN);
        }
    }

    @Test
    void randomized128() {
        Random rng = new Random(0x1234_5678L);
        for (int t = 0; t < 10_000; t++) {
            int bitLen = 1 + rng.nextInt(128);
            BigInteger full = new BigInteger(128, rng);
            BigInteger x = full.shiftRight(128 - bitLen);
            int expected = (x.signum() == 0) ? 0 : x.toString().length();
            assertEquals(expected, digitLen_int_128(limb(x, 0), limb(x, 1)), "x=" + x);
        }
    }

    @Test
    void randomized256() {
        Random rng = new Random(0x9ABC_DEF0L);
        for (int t = 0; t < 2_000; t++) {
            int digitLen = 1 + rng.nextInt(77);
            StringBuilder s = new StringBuilder();
            s.append((char) ('1' + rng.nextInt(9)));
            for (int d = 1; d < digitLen; d++) {
                s.append((char) ('0' + rng.nextInt(10)));
            }
            U256 v = U256.from(s.toString());
            assertEquals(digitLen, digitLen_int_256(v.dw0, v.dw1, v.dw2, v.dw3), "s=" + s);
        }
    }

    private static BigInteger u(long x) {
        return new BigInteger(Long.toUnsignedString(x));
    }

    private static int expectedDigitLen(BigInteger v) {
        if (v.signum() == 0) {
            return 0;
        }
        return v.toString().length();
    }

    @Test
    void bitLen_and_digitLen_128() {
        long[] limbs = {0L, 1L, 0xFFFF_FFFF_FFFF_FFFFL, 0x8000_0000_0000_0000L,
                0x0123_4567_89AB_CDEFL};
        for (long hi : limbs) {
            for (long lo : limbs) {
                BigInteger v = u(hi).shiftLeft(64).or(u(lo));
                assertEquals(v.bitLength(), bitLen_int_128(lo, hi), "bitLen " + v);
                assertEquals(expectedDigitLen(v), digitLen_int_128(lo, hi), "digitLen " + v);
            }
        }
    }

    @Test
    void bitLen_and_digitLen_256() {
        long M = 0xFFFF_FFFF_FFFF_FFFFL;
        long[][] vals = {
                {0L, 0L, 0L, 0L},
                {1L, 0L, 0L, 0L},
                {M, M, 0L, 0L},
                {M, M, M, 0L},
                {M, M, M, M},
                {0x0123_4567_89AB_CDEFL, 0xCAFEL, 0xBEEFL, 0x42L},
                {0L, 0L, 1L, 0L},
                {0L, 0L, 0L, 1L},
        };
        for (long[] x : vals) {
            BigInteger v = u(x[3]).shiftLeft(192).or(u(x[2]).shiftLeft(128))
                    .or(u(x[1]).shiftLeft(64)).or(u(x[0]));
            assertEquals(v.bitLength(), bitLen_int_256(x[0], x[1], x[2], x[3]), "bitLen " + v);
            assertEquals(expectedDigitLen(v), digitLen_int_256(x[0], x[1], x[2], x[3]),
                    "digitLen " + v);
        }
    }
}
