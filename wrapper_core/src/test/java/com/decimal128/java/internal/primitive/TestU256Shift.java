// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.primitive;

import static com.decimal128.java.internal.primitive.U256.shl1_256_256;
import static com.decimal128.java.internal.primitive.U256.shr1_256_256;
import static com.decimal128.java.internal.primitive.U256.shr_256_256;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.math.BigInteger;
import org.junit.jupiter.api.Test;

class TestU256Shift {

    private static final BigInteger MOD256 = BigInteger.ONE.shiftLeft(256);
    private static final long MAX = 0xFFFF_FFFF_FFFF_FFFFL;

    private static final U256[] S = {
            new U256(0L, 0L, 0L, 0L),
            new U256(1L, 0L, 0L, 0L),
            new U256(MAX, MAX, MAX, MAX),
            new U256(0x0123_4567_89AB_CDEFL, 0x89AB_CDEF_0123_4567L, 0xDEAD_BEEF_CAFE_BABEL, 0x42L),
            new U256(MAX, 0L, MAX, 0L),
    };

    private static BigInteger u(long x) {
        return new BigInteger(Long.toUnsignedString(x));
    }

    private static BigInteger bi(U256 v) {
        return u(v.dw3).shiftLeft(192).or(u(v.dw2).shiftLeft(128))
                .or(u(v.dw1).shiftLeft(64)).or(u(v.dw0));
    }

    @Test
    void shr_acrossAllBoundaries() {
        int[] counts = {0, 1, 7, 63, 64, 65, 127, 128, 129, 191, 200, 255};
        for (U256 x : S) {
            BigInteger bx = bi(x);
            for (int n : counts) {
                assertEquals(bx.shiftRight(n),
                        bi(shr_256_256(x.dw0, x.dw1, x.dw2, x.dw3, n)), () -> "shr " + n);
            }
        }
    }

    @Test
    void shl1_and_shr1() {
        for (U256 x : S) {
            BigInteger bx = bi(x);
            assertEquals(bx.shiftLeft(1).mod(MOD256), bi(shl1_256_256(x.dw0, x.dw1, x.dw2, x.dw3)));
            assertEquals(bx.shiftRight(1), bi(shr1_256_256(x.dw0, x.dw1, x.dw2, x.dw3)));
        }
    }
}
