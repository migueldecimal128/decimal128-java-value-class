// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.primitive;

import static com.decimal128.java.internal.primitive.U128DivRem.divRem_q128r128_128x128;
import static com.decimal128.java.internal.primitive.U128DivRem.divRem_q128r64_128x64;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigInteger;
import org.junit.jupiter.api.Test;

// 128-bit divRem conformance (PrimitiveLayer.md D15), cross-checked against
// BigInteger. Divisors span < 2^64 (delegates to 128/64) and >= 2^64 (the
// normalized single-digit path), plus the x < y short-circuit.
class TestU128DivRem {

    private static final long MAX = 0xFFFF_FFFF_FFFF_FFFFL;

    private static final long[] LIMBS = {
            0L, 1L, 2L, MAX, 0x8000_0000_0000_0000L, 0x7FFF_FFFF_FFFF_FFFFL,
            0x0123_4567_89AB_CDEFL, 0xDEAD_BEEF_CAFE_BABEL
    };

    private static BigInteger u(long x) {
        return new BigInteger(Long.toUnsignedString(x));
    }

    private static BigInteger bi(long dw0, long dw1) {
        return u(dw1).shiftLeft(64).or(u(dw0));
    }

    @Test
    void divRem_128x64_matchesBigInteger() {
        long[] divisors = {1L, 2L, 3L, 7L, 0xFFFFL, 0xFFFF_FFFBL,
                0x1_0000_0007L, 0x8000_0000_0000_0001L, MAX, (1L << 40)};
        for (long x1 : LIMBS) {
            for (long x0 : LIMBS) {
                BigInteger bx = bi(x0, x1);
                for (long y : divisors) {
                    BigInteger[] qr = bx.divideAndRemainder(u(y));
                    Quot128Rem64 r = divRem_q128r64_128x64(x0, x1, y);
                    assertEquals(qr[0], bi(r.quotDw0, r.quotDw1),
                            () -> "quot " + bx + " / " + Long.toUnsignedString(y));
                    assertEquals(qr[1], u(r.remDw0),
                            () -> "rem " + bx + " % " + Long.toUnsignedString(y));
                }
            }
        }
    }

    @Test
    void divRem_128x128_matchesBigInteger() {
        long[][] divisors = {
                {1L, 0L}, {7L, 0L}, {MAX, 0L},                       // < 2^64
                {0L, 1L}, {1L, 1L}, {MAX, MAX},                      // >= 2^64
                {0x1L, 0x8000_0000_0000_0000L},                     // top bit set, s == 0
                {0xCAFE_BABEL, 0x0000_0000_DEAD_BEEFL},             // mid-range >= 2^64
                {3L, 5L},
        };
        for (long x1 : LIMBS) {
            for (long x0 : LIMBS) {
                BigInteger bx = bi(x0, x1);
                for (long[] y : divisors) {
                    BigInteger by = bi(y[0], y[1]);
                    BigInteger[] qr = bx.divideAndRemainder(by);
                    Quot128Rem128 r = divRem_q128r128_128x128(x0, x1, y[0], y[1]);
                    assertEquals(qr[0], bi(r.quotDw0, r.quotDw1),
                            () -> "quot " + bx + " / " + by);
                    assertEquals(qr[1], bi(r.remDw0, r.remDw1),
                            () -> "rem " + bx + " % " + by);
                }
            }
        }
    }

    @Test
    void divisionByZeroTraps() {
        assertThrows(AssertionError.class, () -> divRem_q128r64_128x64(1L, 2L, 0L));
        assertThrows(AssertionError.class, () -> divRem_q128r128_128x128(1L, 2L, 0L, 0L));
    }
}
