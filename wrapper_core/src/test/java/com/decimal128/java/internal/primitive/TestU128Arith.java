// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.primitive;

import static com.decimal128.java.internal.primitive.U128Arith.add_128_128x128;
import static com.decimal128.java.internal.primitive.U128Arith.and_128_128x128;
import static com.decimal128.java.internal.primitive.U128Arith.cmp_int_128x128;
import static com.decimal128.java.internal.primitive.U128Arith.fromLoHi_128_64x64;
import static com.decimal128.java.internal.primitive.U128Arith.isZero_bool_128;
import static com.decimal128.java.internal.primitive.U128Arith.mul_128_128x128;
import static com.decimal128.java.internal.primitive.U128Arith.mul_128_64x64;
import static com.decimal128.java.internal.primitive.U128Arith.not_128_128;
import static com.decimal128.java.internal.primitive.U128Arith.or_128_128x128;
import static com.decimal128.java.internal.primitive.U128Arith.shl_128_128;
import static com.decimal128.java.internal.primitive.U128Arith.shr_128_128;
import static com.decimal128.java.internal.primitive.U128Arith.sub_128_128x128;
import static com.decimal128.java.internal.primitive.U256AddSub.subAbs_d128swap_128x128;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigInteger;
import org.junit.jupiter.api.Test;

// U128 vocabulary conformance (PrimitiveLayer.md Section 5), cross-checked
// against BigInteger as the unsigned 128-bit oracle. Operand pairs span the
// sign boundary and the carry/borrow boundary, where the synthesized
// 128-bit arithmetic diverges from naive signed `long` work.
class TestU128Arith {

    private static final BigInteger MOD128 = BigInteger.ONE.shiftLeft(128);

    // Representative limbs: zero, one, max, top-bit set, and arbitrary.
    private static final long[] LIMBS = {
            0L, 1L, 2L, 0xFFFF_FFFF_FFFF_FFFFL, 0x8000_0000_0000_0000L,
            0x7FFF_FFFF_FFFF_FFFFL, 0x0123_4567_89AB_CDEFL, 0xDEAD_BEEF_CAFE_BABEL
    };

    private static BigInteger u(long x) {
        return new BigInteger(Long.toUnsignedString(x));
    }

    private static BigInteger val(long dw0, long dw1) {
        return u(dw1).shiftLeft(64).or(u(dw0));
    }

    private static BigInteger val(U128 v) {
        return val(v.dw0, v.dw1);
    }

    private static U128[] sampleValues() {
        U128[] out = new U128[LIMBS.length * LIMBS.length];
        int k = 0;
        for (long hi : LIMBS) {
            for (long lo : LIMBS) {
                out[k++] = new U128(lo, hi);
            }
        }
        return out;
    }

    @Test
    void add_sub_mul_wrapMod2pow128() {
        for (U128 x : sampleValues()) {
            for (U128 y : sampleValues()) {
                BigInteger bx = val(x);
                BigInteger by = val(y);

                assertEquals(bx.add(by).mod(MOD128),
                        val(add_128_128x128(x.dw0, x.dw1, y.dw0, y.dw1)), "add");
                assertEquals(bx.subtract(by).mod(MOD128),
                        val(sub_128_128x128(x.dw0, x.dw1, y.dw0, y.dw1)), "sub");
                assertEquals(bx.multiply(by).mod(MOD128),
                        val(mul_128_128x128(x.dw0, x.dw1, y.dw0, y.dw1)), "mul");
            }
        }
    }

    @Test
    void bitwise_perLimb() {
        for (U128 x : sampleValues()) {
            for (U128 y : sampleValues()) {
                BigInteger bx = val(x);
                BigInteger by = val(y);
                assertEquals(bx.and(by), val(and_128_128x128(x.dw0, x.dw1, y.dw0, y.dw1)), "and");
                assertEquals(bx.or(by), val(or_128_128x128(x.dw0, x.dw1, y.dw0, y.dw1)), "or");
            }
            assertEquals(MOD128.subtract(BigInteger.ONE).xor(val(x)),
                    val(not_128_128(x.dw0, x.dw1)), "not");
        }
    }

    @Test
    void shifts_acrossAllBoundaries() {
        int[] counts = {0, 1, 7, 31, 63, 64, 65, 100, 127};
        for (U128 x : sampleValues()) {
            BigInteger bx = val(x);
            for (int n : counts) {
                assertEquals(bx.shiftLeft(n).mod(MOD128),
                        val(shl_128_128(x.dw0, x.dw1, n)), () -> "shl by " + n);
                assertEquals(bx.shiftRight(n),
                        val(shr_128_128(x.dw0, x.dw1, n)), () -> "shr by " + n);
            }
        }
    }

    @Test
    void cmp_isUnsignedMinusOneZeroPlusOne() {
        for (U128 x : sampleValues()) {
            for (U128 y : sampleValues()) {
                int expected = val(x).compareTo(val(y)); // -1/0/1
                assertEquals(expected, cmp_int_128x128(x.dw0, x.dw1, y.dw0, y.dw1),
                        "cmp " + x + " " + y);
            }
        }
        // Spot-check the sign boundary explicitly: 2^64 vs 1.
        assertEquals(1, cmp_int_128x128(0L, 1L, 1L, 0L));
        assertEquals(-1, cmp_int_128x128(1L, 0L, 0L, 1L));
    }

    @Test
    void isZero_fromLoHi() {
        assertTrue(isZero_bool_128(0L, 0L));
        assertFalse(isZero_bool_128(1L, 0L));
        assertFalse(isZero_bool_128(0L, 1L));
        U128 v = fromLoHi_128_64x64(0xAAAAL, 0xBBBBL);
        assertEquals(0xAAAAL, v.dw0);
        assertEquals(0xBBBBL, v.dw1);
    }

    @Test
    void mul64x64_isExactFullWidth() {
        for (long a : LIMBS) {
            for (long b : LIMBS) {
                assertEquals(u(a).multiply(u(b)), val(mul_128_64x64(a, b)),
                        "mul_128_64x64");
            }
        }
    }

    @Test
    void subAbs_absoluteDifferenceAndSwapFlag() {
        for (U128 x : sampleValues()) {
            for (U128 y : sampleValues()) {
                BigInteger bx = val(x);
                BigInteger by = val(y);
                Diff128Swap d = subAbs_d128swap_128x128(x.dw0, x.dw1, y.dw0, y.dw1);
                assertEquals(bx.subtract(by).abs(), val(d.diffDw0, d.diffDw1), "|x-y|");
                assertEquals(by.compareTo(bx) > 0, d.swap, "swap == (y > x)");
            }
        }
    }
}
