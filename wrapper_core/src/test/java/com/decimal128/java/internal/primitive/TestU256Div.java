// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.primitive;

import static com.decimal128.java.internal.primitive.U256AddSub.add_256_256x128;
import static com.decimal128.java.internal.primitive.U256Div.u256DivRem128;
import static com.decimal128.java.internal.primitive.U256Mul.mul_256_256x128;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.SplittableRandom;
import org.junit.jupiter.api.Test;

// u256DivRem128: 256-bit dividend by a 128-bit divisor. Each case checks the
// remainder is below the divisor and the round-trip q * y + r == x. The table
// spans y within 64 bits, x and y both within 128 bits, the Knuth D path
// (y > 2^64, x > 2^128) with messy bit patterns, exact cases, and the
// bitLenDelta = 1 boundary.
class TestU256Div {

    record TC(String name, U256 x, U128 y) {
    }

    private static final TC[] CASES = {
            new TC("y in 64 bits, small", new U256(0xdeadbeefcafebabeL, 0x12345678L, 0x0L, 0x0L), new U128(0xf4243L, 0x0L)),
            new TC("y=1 (identity)", new U256(0xffffffffffffffffL, 0xffffffffffffffffL, 0xffffffffffffffffL, 0xffffffffffffffffL), new U128(0x1L, 0x0L)),
            new TC("y=UInt64.max, x=max256", new U256(0xffffffffffffffffL, 0xffffffffffffffffL, 0xffffffffffffffffL, 0xffffffffffffffffL), new U128(0xffffffffffffffffL, 0x0L)),
            new TC("x<y, both 128-bit", new U256(0x23456789abcdef01L, 0x1L, 0x0L, 0x0L), new U128(0x0L, 0x2L)),
            new TC("x=y, both 128-bit", new U256(0x123456789abcdef0L, 0xdeadbeefcafebabeL, 0x0L, 0x0L), new U128(0x123456789abcdef0L, 0xdeadbeefcafebabeL)),
            new TC("x>y, both 128-bit, exact", new U256(0x0L, 0x5L, 0x0L, 0x0L), new U128(0x0L, 0x1L)),
            new TC("x>y, both 128-bit, with remainder", new U256(0x7L, 0x100L, 0x0L, 0x0L), new U128(0x0L, 0x1L)),
            new TC("x=2^128-1, y=2^65", new U256(0xffffffffffffffffL, 0xffffffffffffffffL, 0x0L, 0x0L), new U128(0x0L, 0x2L)),
            new TC("x=2^128-1, y=2^128-1", new U256(0xffffffffffffffffL, 0xffffffffffffffffL, 0x0L, 0x0L), new U128(0xffffffffffffffffL, 0xffffffffffffffffL)),
            new TC("knuth y=2^65, x=2^200", new U256(0x0L, 0x0L, 0x100L, 0x0L), new U128(0x0L, 0x2L)),
            new TC("knuth y=2^65+1, x=max256", new U256(0xffffffffffffffffL, 0xffffffffffffffffL, 0xffffffffffffffffL, 0xffffffffffffffffL), new U128(0x1L, 0x2L)),
            new TC("knuth y=2^96-1, x=max256", new U256(0xffffffffffffffffL, 0xffffffffffffffffL, 0xffffffffffffffffL, 0xffffffffffffffffL), new U128(0xffffffffffffffffL, 0xffffffffL)),
            new TC("knuth y=2^96, x=max256 (boundary n=3 vs n=4)", new U256(0xffffffffffffffffL, 0xffffffffffffffffL, 0xffffffffffffffffL, 0xffffffffffffffffL), new U128(0x0L, 0x100000000L)),
            new TC("knuth y=2^96+1, x=max256 (just over n=4 boundary)", new U256(0xffffffffffffffffL, 0xffffffffffffffffL, 0xffffffffffffffffL, 0xffffffffffffffffL), new U128(0x1L, 0x100000000L)),
            new TC("knuth y=2^127 (top bit only), x=max256", new U256(0xffffffffffffffffL, 0xffffffffffffffffL, 0xffffffffffffffffL, 0xffffffffffffffffL), new U128(0x0L, 0x8000000000000000L)),
            new TC("knuth y=UInt128.max, x=max256", new U256(0xffffffffffffffffL, 0xffffffffffffffffL, 0xffffffffffffffffL, 0xffffffffffffffffL), new U128(0xffffffffffffffffL, 0xffffffffffffffffL)),
            new TC("knuth y=UInt128.max-1, x=max256", new U256(0xffffffffffffffffL, 0xffffffffffffffffL, 0xffffffffffffffffL, 0xffffffffffffffffL), new U128(0xfffffffffffffffeL, 0xffffffffffffffffL)),
            new TC("knuth messy n=3", new U256(0xfedcba987654321L, 0xfedcba9876543210L, 0x123456789abcdef0L, 0xdeadbeefcafebabeL), new U128(0x9e3779b97f4a7c15L, 0x100000001L)),
            new TC("knuth messy n=4", new U256(0x6666777788889999L, 0x2222333344445555L, 0xeeeeffff00001111L, 0xaaaabbbbccccddddL), new U128(0x9e3779b97f4a7c15L, 0xdeadbeefcafebabeL)),
            new TC("knuth y=2^96+3, x=y*7", new U256(0x15L, 0x0L, 0x7L, 0x0L), new U128(0x3L, 0x100000000L)),
            new TC("knuth y=10^20, x=y*10", new U256(0x35c9adc5dea00000L, 0x36L, 0x0L, 0x0L), new U128(0x6bc75e2d63100000L, 0x5L)),
            new TC("knuth y=10^25, x=y*7 (exact)", new U256(0x9a8c08fa06000000L, 0x39e713L, 0x0L, 0x0L), new U128(0x161401484a000000L, 0x84595L)),
            new TC("knuth bitLenDelta=1, n=3", new U256(0xffffffffffffffffL, 0xffffffffffffffffL, 0x1L, 0x0L), new U128(0x8000000000000000L, 0x100000000L)),
            new TC("knuth bitLenDelta=1, n=4", new U256(0x0L, 0x0L, 0x0L, 0xffffffffffffffffL), new U128(0x0L, 0x8000000000000000L)),
    };

    private static boolean below(U128 r, U128 y) {
        return Long.compareUnsigned(r.dw1, y.dw1) < 0
                || (r.dw1 == y.dw1 && Long.compareUnsigned(r.dw0, y.dw0) < 0);
    }

    private static void check(U256 x, U128 y, String label) {
        Quot256Rem128 qr = u256DivRem128(x, y);
        U128 r = new U128(qr.remDw0, qr.remDw1);
        // Remainder strictly less than divisor.
        assertTrue(below(r, y), "remainder >= divisor for " + label);
        // Round-trip invariant: q * y + r == x.
        U256 product = mul_256_256x128(qr.quotDw0, qr.quotDw1, qr.quotDw2, qr.quotDw3, y.dw0, y.dw1);
        U256 reconstructed = add_256_256x128(product.dw0, product.dw1, product.dw2, product.dw3, r.dw0, r.dw1);
        assertEquals(x, reconstructed, "round-trip failed for " + label);
    }

    @Test
    void testCase() {
        for (TC tc : CASES) {
            check(tc.x(), tc.y(), tc.name());
        }
    }

    @Test
    void divRem128_randomized() {
        SplittableRandom rng = new SplittableRandom();
        for (int i = 0; i < 2_000; i++) {
            U256 x = new U256(rng.nextLong(), rng.nextLong(), rng.nextLong(), rng.nextLong());
            // Random y in (1, U128.max]; force at least 2.
            U128 y = new U128(rng.nextLong(), rng.nextLong());
            if (y.dw1 == 0 && Long.compareUnsigned(y.dw0, 2) < 0) {
                y = new U128(2L, 0L);
            }
            check(x, y, "random x=" + x + " y=" + y);
        }
    }
}
