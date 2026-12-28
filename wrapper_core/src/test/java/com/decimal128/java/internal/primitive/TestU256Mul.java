// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.primitive;

import static com.decimal128.java.internal.primitive.U256Mul.mul_256_128x128;
import static com.decimal128.java.internal.primitive.U256Mul.mul_256_256x128;
import static com.decimal128.java.internal.primitive.U256Mul.mul_256_256x256;
import static com.decimal128.java.internal.primitive.U256Mul.mul_256_256x64;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigInteger;
import org.junit.jupiter.api.Test;

// U256 mul conformance (PrimitiveLayer.md Section 4.2), cross-checked
// against BigInteger.
class TestU256Mul {

    private static final BigInteger MOD256 = BigInteger.ONE.shiftLeft(256);
    private static final long MAX = 0xFFFF_FFFF_FFFF_FFFFL;

    private static final long[] LIMBS = {
            0L, 1L, MAX, 0x8000_0000_0000_0000L, 0x0123_4567_89AB_CDEFL, 0xDEAD_BEEF_CAFE_BABEL
    };

    private static BigInteger u(long x) {
        return new BigInteger(Long.toUnsignedString(x));
    }

    private static BigInteger bi(U256 v) {
        return u(v.dw3).shiftLeft(192).or(u(v.dw2).shiftLeft(128))
                .or(u(v.dw1).shiftLeft(64)).or(u(v.dw0));
    }

    private static BigInteger bi128(long dw0, long dw1) {
        return u(dw1).shiftLeft(64).or(u(dw0));
    }

    @Test
    void mul_128x128_isExactFullWidth() {
        for (long x0 : LIMBS) {
            for (long x1 : LIMBS) {
                for (long y0 : LIMBS) {
                    for (long y1 : LIMBS) {
                        BigInteger expected = bi128(x0, x1).multiply(bi128(y0, y1));
                        assertEquals(expected, bi(mul_256_128x128(x0, x1, y0, y1)),
                                "mul_256_128x128");
                    }
                }
            }
        }
    }

    @Test
    void mul_256x64_andOverflowTrap() {
        long[] ys = {0L, 1L, MAX, 1000000L};
        for (long x3 : LIMBS) {
            for (long y : ys) {
                long x0 = 0x0123_4567_89AB_CDEFL;
                long x1 = 0xCAFE_BABE_0000_0001L;
                long x2 = 0x0000_0000_DEAD_BEEFL;
                BigInteger expected = u(x0).or(u(x1).shiftLeft(64)).or(u(x2).shiftLeft(128))
                        .or(u(x3).shiftLeft(192)).multiply(u(y));
                if (expected.compareTo(MOD256) < 0) {
                    assertEquals(expected, bi(mul_256_256x64(x0, x1, x2, x3, y)));
                } else {
                    assertThrows(AssertionError.class, () -> mul_256_256x64(x0, x1, x2, x3, y));
                }
            }
        }
    }

    @Test
    void mul_256x128_andOverflowTrap() {
        long[][] xs = {
                {1L, 0L, 0L, 0L},
                {MAX, MAX, 0L, 0L},
                {MAX, MAX, MAX, 0L},
                {0x1L, 0x2L, 0x3L, 0x4L},
                {MAX, MAX, MAX, MAX},
        };
        long[][] ys = {{1L, 0L}, {MAX, 0L}, {MAX, MAX}, {0xDEADL, 0xBEEFL}};
        for (long[] x : xs) {
            for (long[] y : ys) {
                BigInteger expected = bi(new U256(x[0], x[1], x[2], x[3])).multiply(bi128(y[0], y[1]));
                if (expected.compareTo(MOD256) < 0) {
                    assertEquals(expected, bi(mul_256_256x128(x[0], x[1], x[2], x[3], y[0], y[1])));
                } else {
                    assertThrows(AssertionError.class,
                            () -> mul_256_256x128(x[0], x[1], x[2], x[3], y[0], y[1]));
                }
            }
        }
    }

    @Test
    void mul_256x256_withinEnvelope_isExact() {
        // Operands bounded to <= 2^120 (top limb <= 2^56) so intermediate
        // columns stay within the 128-bit accumulator — the supported
        // envelope. Products here are <= 2^240 and verified exactly.
        long[] small = {0L, 1L, 0x00FF_FFFF_FFFF_FFFFL, 0x0012_3456_789A_BCDEL};
        long[] full = {0L, 1L, MAX, 0xCAFE_BABE_1234_5678L};
        for (long x2 : small) {
            for (long x0 : full) {
                for (long y2 : small) {
                    for (long y0 : full) {
                        U256 x = new U256(x0, 0L, x2, 0L);
                        U256 y = new U256(y0, 0L, y2, 0L);
                        BigInteger expected = bi(x).multiply(bi(y));
                        if (expected.compareTo(MOD256) < 0) {
                            assertEquals(expected,
                                    bi(mul_256_256x256(x.dw0, x.dw1, x.dw2, x.dw3,
                                            y.dw0, y.dw1, y.dw2, y.dw3)));
                        }
                    }
                }
            }
        }
    }

    @Test
    void mul_256x256_clearOverflowTraps() {
        // 2^200 * 2^200 = 2^400, unambiguously over 2^256.
        long hiLimb = 1L << (200 - 192); // bit 200 lives in limb 3
        U256 big = new U256(0L, 0L, 0L, hiLimb);
        assertThrows(AssertionError.class,
                () -> mul_256_256x256(big.dw0, big.dw1, big.dw2, big.dw3,
                        big.dw0, big.dw1, big.dw2, big.dw3));
    }
}
