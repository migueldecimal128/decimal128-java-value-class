// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.primitive;

import static com.decimal128.java.internal.primitive.MulPow10.mulPow10_128_128;
import static com.decimal128.java.internal.primitive.MulPow10.mulPow10_256_128;
import static com.decimal128.java.internal.primitive.MulPow10.mulPow10_256_256;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigInteger;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

// mulPow10 conformance (PrimitiveLayer.md D4), cross-checked against
// BigInteger.
class TestMulPow10 {

    private static final BigInteger MOD128 = BigInteger.ONE.shiftLeft(128);
    private static final BigInteger MOD256 = BigInteger.ONE.shiftLeft(256);
    private static final long MAX = 0xFFFF_FFFF_FFFF_FFFFL;

    private static BigInteger u(long x) {
        return new BigInteger(Long.toUnsignedString(x));
    }

    private static BigInteger bi128(long dw0, long dw1) {
        return u(dw1).shiftLeft(64).or(u(dw0));
    }

    private static BigInteger bi(U256 v) {
        return u(v.dw3).shiftLeft(192).or(u(v.dw2).shiftLeft(128))
                .or(u(v.dw1).shiftLeft(64)).or(u(v.dw0));
    }

    private static BigInteger ten(int p) {
        return BigInteger.TEN.pow(p);
    }

    // fits 256 -> exact equals; otherwise must trap.
    private static void fitOrTrap(BigInteger expected, Supplier<U256> op) {
        if (expected.compareTo(MOD256) < 0) {
            assertEquals(expected, bi(op.get()));
        } else {
            assertThrows(AssertionError.class, op::get);
        }
    }

    private static final long[][] X128 = {
            {0L, 0L}, {1L, 0L}, {MAX, 0L}, {MAX, MAX},
            {0x0123_4567_89AB_CDEFL, 0x0000_0000_DEAD_BEEFL}, {0L, 1L}
    };

    @Test
    void mulPow10_128_128_wrapsMod2pow128() {
        for (long[] x : X128) {
            for (int p = 0; p <= 38; p++) {
                BigInteger expected = bi128(x[0], x[1]).multiply(ten(p)).mod(MOD128);
                U128 r = mulPow10_128_128(x[0], x[1], p);
                assertEquals(expected, bi128(r.dw0, r.dw1), "10^" + p);
            }
        }
    }

    @Test
    void mulPow10_256_128_fitOrTrap() {
        for (long[] x : X128) {
            for (int p = 0; p <= 77; p++) {
                BigInteger expected = bi128(x[0], x[1]).multiply(ten(p));
                int pp = p;
                fitOrTrap(expected, () -> mulPow10_256_128(x[0], x[1], pp));
            }
        }
    }

    @Test
    void mulPow10_256_256_hiZero_allPaths() {
        // x <= 128 bits: every path here uses an exact multiply, so fit/trap
        // is exact across the full power range.
        for (long[] x : X128) {
            for (int p = 0; p <= 77; p++) {
                BigInteger expected = bi128(x[0], x[1]).multiply(ten(p));
                int pp = p;
                fitOrTrap(expected, () -> mulPow10_256_256(x[0], x[1], 0L, 0L, pp));
            }
        }
    }

    @Test
    void mulPow10_256_256_wideX_smallPow_exact() {
        // x > 128 bits, pow <= 38: routes through exact 256x64 / 256x128.
        U256[] wide = {
                new U256(MAX, MAX, 1L, 0L),
                new U256(0x1234L, 0x5678L, 0x9ABCL, 0L),
                new U256(MAX, MAX, MAX, 0L),
                new U256(1L, 0L, 0L, 1L),
        };
        for (U256 x : wide) {
            for (int p = 0; p <= 38; p++) {
                BigInteger expected = bi(x).multiply(ten(p));
                int pp = p;
                fitOrTrap(expected, () -> mulPow10_256_256(x.dw0, x.dw1, x.dw2, x.dw3, pp));
            }
        }
    }

    @Test
    void mulPow10_256_256_wideX_bigPow_traps() {
        // x > 2^128 and pow in 39..77: the product exceeds 2^256 (x >= 2^131,
        // 10^39 > 2^129), so mulPow10_256_256 must trap.
        U256[] wide = {
                new U256(0x1234L, 0x5678L, 0x0000_00ABL, 0L),
                new U256(MAX, 0x00FFL, 0x000FL, 0L),
                new U256(7L, 0L, 0L, 1L),
        };
        for (U256 x : wide) {
            for (int p = 39; p <= 77; p++) {
                assertTrue(bi(x).multiply(ten(p)).compareTo(MOD256) >= 0);
                int pp = p;
                assertThrows(AssertionError.class, () -> mulPow10_256_256(x.dw0, x.dw1, x.dw2, x.dw3, pp));
            }
        }
    }
}
