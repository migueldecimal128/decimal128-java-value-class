// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.primitive;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static com.decimal128.java.internal.primitive.U256AddSub.add_256_256x64;
import static com.decimal128.java.internal.primitive.U256DivRem64.divRem_q256r64_256x64;
import static com.decimal128.java.internal.primitive.U256Mul.mul_256_256x64;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigInteger;
import org.junit.jupiter.api.Test;

// Ported from Swift Tests/PrimitiveTests/TestDivRem64.swift. Each case checks
// the remainder is below the divisor and the round-trip invariant
// q * y0 + r == x (via mul_256_256x64 + add_256_256x64).
class TestU256DivRem64 {

    private static final long MAX = 0xFFFF_FFFF_FFFF_FFFFL;

    // {name index implied}, fields: dw0, dw1, dw2, dw3, y0
    private static final long[][] CASES = {
            {0L, 0L, 0L, 0L, 1L},                                   // y=1, x=0
            {MAX, MAX, MAX, MAX, 1L},                               // y=1, x=max256
            {1_000_000L, 0L, 0L, 0L, 1_000L},                       // exact
            {1_000_007L, 0L, 0L, 0L, 1_000L},                       // remainder
            {12345L, 0L, 0L, 0L, 12345L},                           // x==y
            {99L, 0L, 0L, 0L, 100L},                                // x<y
            {MAX, 0L, 0L, 0L, 3L},                                  // x==u64.max
            {0xFFFF_FFFF_FFFF_FFFEL, 0L, 0L, 0L, 2L},               // pow2, even
            {MAX, 0L, 0L, 0L, 2L},                                  // pow2, odd
            {0xDEAD_BEEF_CAFE_BABEL, 0x1234_5678L, 0L, 0L, 256L},   // pow2 spanning
            {MAX, MAX, MAX, MAX, 1L << 32},                         // pow2 2^32 full
            {0L, 1L << 8, 0L, 0L, 1L << 63},                        // pow2 2^63
            {10L, 0L, 0L, 0L, 3L},                                  // x16 y=3
            {0L, 1L, 0L, 0L, 7L},                                   // x16 y=7, x=2^64
            {0x6BC7_5E2D_6310_0000L, 0x5L, 0L, 0L, 10L},            // x16 y=10, x=10^20
            {0L, 0L, 0L, 1L, 0xFFFFL},                              // x16 y=65535, x=2^192
            {MAX, MAX, MAX, MAX, 9_999L},                           // x16 y=9999, max256
            {0L, 1L, 0L, 0L, 100_003L},                             // x32 ~17 bits
            {MAX, MAX, 0L, 0L, 0x7FFF_FFFFL},                       // x32 Mersenne
            {0L, 0L, 0L, MAX, 0xFFFF_FFFFL},                        // x32 u32.max
            {MAX, MAX, MAX, MAX, 0xDEAD_BEEFL},                     // x32, max256
            {0L, 1L, 0L, 0L, 1L << 33},                             // knuth 2^33
            {0x2345_6789_ABCD_EF01L, 0xABCD_EF01L, 0L, 0L, 0xF_FFFF_FFFBL}, // knuth 2^40-5
            {MAX, MAX, MAX, MAX, MAX},                              // knuth u64.max
            {MAX, MAX, MAX, MAX, MAX - 1L},                         // knuth u64.max-1
            {MAX, MAX, MAX, MAX, 0x8AC7_2304_89E8_0000L},           // knuth 10^19
            {0x4444_4444_4444_4444L, 0x3333_3333_3333_3333L,
                    0x2222_2222_2222_2222L, 0x1111_1111_1111_1111L, 0x9E37_79B9_7F4A_7C15L},
    };

    @Test
    void testCase() {
        for (long[] c : CASES) {
            long x0 = c[0];
            long x1 = c[1];
            long x2 = c[2];
            long x3 = c[3];
            long y0 = c[4];

            Quot256Rem64 qr = divRem_q256r64_256x64(x0, x1, x2, x3, y0);
            long r = qr.remDw0;

            assertTrue(Long.compareUnsigned(r, y0) < 0,
                    "remainder >= divisor for y=" + Long.toUnsignedString(y0));

            // q * y0 + r == x
            U256 prod = mul_256_256x64(qr.quotDw0, qr.quotDw1, qr.quotDw2, qr.quotDw3, y0);
            U256 reconstructed = add_256_256x64(prod.dw0, prod.dw1, prod.dw2, prod.dw3, r);
            assertEquals(new U256(x0, x1, x2, x3), reconstructed,
                    "round-trip failed for y=" + Long.toUnsignedString(y0));
        }
    }

    private static final U256[] DIVIDENDS = {
            new U256(0L, 0L, 0L, 0L),
            new U256(12345L, 0L, 0L, 0L),
            new U256(MAX, 0L, 0L, 0L),
            new U256(0x0123_4567_89AB_CDEFL, 0xCAFEL, 0L, 0L),
            new U256(MAX, MAX, 0L, 0L),
            new U256(0x1111_2222_3333_4444L, 0x5555_6666_7777_8888L, 0xABCDL, 0L),
            new U256(MAX, MAX, MAX, 0L),
            new U256(MAX, MAX, MAX, MAX),
            new U256(0x0123_4567_89AB_CDEFL, 0x89AB_CDEF_0123_4567L,
                    0xFEDC_BA98_7654_3210L, 0x0011_2233_4455_6677L),
            new U256(1L, 0L, 0L, 1L),
    };

    private static final long[] DIVISORS = {
            1L, 2L, 3L, 7L, 100L, 1024L,                 // tiny / power-of-two
            65521L, 0xFFFFL,                              // < 2^16 (prime, max16)
            0x1_0000L, 1_000_003L, 0xFFFF_FFFBL,         // 2^16 .. < 2^32
            (1L << 40),                                  // power-of-two > 2^32
            0x1_0000_0007L,                              // just over 2^32
            0x8000_0000_0000_0001L,                      // 64-bit, top bit set
            0xFFFF_FFFF_FFFF_FFFFL,                      // 2^64 - 1
            7_237_005_577_332_262_213L,                  // a 63-bit prime
    };

    private static BigInteger u(long x) {
        return new BigInteger(Long.toUnsignedString(x));
    }

    private static BigInteger bi(long dw0, long dw1, long dw2, long dw3) {
        return u(dw3).shiftLeft(192).or(u(dw2).shiftLeft(128))
                .or(u(dw1).shiftLeft(64)).or(u(dw0));
    }

    @Test
    void divRem_matchesBigInteger_acrossAllBranches() {
        for (U256 x : DIVIDENDS) {
            BigInteger bx = bi(x.dw0, x.dw1, x.dw2, x.dw3);
            for (long y : DIVISORS) {
                BigInteger by = u(y);
                BigInteger[] qr = bx.divideAndRemainder(by);
                Quot256Rem64 r = divRem_q256r64_256x64(x.dw0, x.dw1, x.dw2, x.dw3, y);
                assertEquals(qr[0], bi(r.quotDw0, r.quotDw1, r.quotDw2, r.quotDw3),
                        () -> "quot " + bx + " / " + Long.toUnsignedString(y));
                assertEquals(qr[1], u(r.remDw0),
                        () -> "rem " + bx + " % " + Long.toUnsignedString(y));
            }
        }
    }

    @Test
    void divisionByZeroTraps() {
        assertThrows(AssertionError.class,
                () -> divRem_q256r64_256x64(1L, 2L, 3L, 4L, 0L));
    }
}
