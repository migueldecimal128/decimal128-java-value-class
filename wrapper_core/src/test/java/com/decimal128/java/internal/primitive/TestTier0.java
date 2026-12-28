// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.primitive;

import static com.decimal128.java.internal.primitive.Tier0.clz_int_64;
import static com.decimal128.java.internal.primitive.Tier0.hi32_64;
import static com.decimal128.java.internal.primitive.Tier0.lo32_64;
import static com.decimal128.java.internal.primitive.Tier0.ucmp_int_64x64;
import static com.decimal128.java.internal.primitive.Tier0.udiv_64_64x64;
import static com.decimal128.java.internal.primitive.Tier0.umulHi_64_64x64;
import static com.decimal128.java.internal.primitive.Tier0.urem_64_64x64;
import static com.decimal128.java.internal.primitive.Tier0.ushr_64_64;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.math.BigInteger;
import org.junit.jupiter.api.Test;

// Tier-0 conformance (PrimitiveLayer.md Section 3.2). The cases deliberately
// exercise the sign boundary, where the unsigned contract diverges from
// Java's signed `long`, since that divergence is the whole reason these ops
// are named.
class TestTier0 {

    private static final long MAX_U = 0xFFFF_FFFF_FFFF_FFFFL; // 2^64 - 1, "-1" signed
    private static final long BIT63 = 0x8000_0000_0000_0000L; // 2^63, "min" signed

    private static BigInteger u(long x) {
        return new BigInteger(Long.toUnsignedString(x));
    }

    @Test
    void umulHi_matchesBigInteger() {
        long[] xs = {0L, 1L, 2L, 10L, BIT63, MAX_U, 0x0123_4567_89AB_CDEFL, 0xDEAD_BEEF_CAFE_BABEL};
        for (long a : xs) {
            for (long b : xs) {
                long expected = u(a).multiply(u(b)).shiftRight(64).longValue();
                assertEquals(expected, umulHi_64_64x64(a, b),
                        () -> "umulHi(" + Long.toUnsignedString(a) + ", " + Long.toUnsignedString(b) + ")");
            }
        }
    }

    @Test
    void udiv_urem_unsignedSemantics() {
        // MAX_U / 2: signed division of -1 would give 0; unsigned must give 2^63 - 1.
        assertEquals(0x7FFF_FFFF_FFFF_FFFFL, udiv_64_64x64(MAX_U, 2L));
        assertEquals(1L, urem_64_64x64(MAX_U, 2L));
        // BIT63 (2^63) / 3.
        assertEquals(u(BIT63).divide(BigInteger.valueOf(3)).longValue(), udiv_64_64x64(BIT63, 3L));
        assertEquals(u(BIT63).mod(BigInteger.valueOf(3)).longValue(), urem_64_64x64(BIT63, 3L));
        assertEquals(0L, udiv_64_64x64(5L, 7L));
        assertEquals(5L, urem_64_64x64(5L, 7L));
    }

    @Test
    void ucmp_isMinusOneZeroPlusOne_acrossSignBoundary() {
        // Signed: BIT63 < 1. Unsigned: BIT63 (2^63) > 1.
        assertEquals(1, ucmp_int_64x64(BIT63, 1L));
        assertEquals(-1, ucmp_int_64x64(1L, BIT63));
        assertEquals(0, ucmp_int_64x64(MAX_U, MAX_U));
        assertEquals(1, ucmp_int_64x64(MAX_U, 0L)); // 2^64-1 > 0
        assertEquals(-1, ucmp_int_64x64(0L, 1L));
    }

    @Test
    void clz_definedAtZeroAndBoundaries() {
        assertEquals(64, clz_int_64(0L));
        assertEquals(0, clz_int_64(BIT63));   // top bit set
        assertEquals(0, clz_int_64(MAX_U));
        assertEquals(63, clz_int_64(1L));
        assertEquals(56, clz_int_64(0xFFL));
    }

    @Test
    void ushr_isLogicalNotArithmetic() {
        // Arithmetic >> on MAX_U (-1) stays -1; logical >>> must zero-fill.
        assertEquals(0x7FFF_FFFF_FFFF_FFFFL, ushr_64_64(MAX_U, 1));
        assertEquals(1L, ushr_64_64(MAX_U, 63));
        assertEquals(MAX_U, ushr_64_64(MAX_U, 0));
        assertEquals(1L, ushr_64_64(BIT63, 63));
    }

    @Test
    void hi32_lo32_splitDword() {
        long v = 0xDEAD_BEEF_CAFE_BABEL;
        assertEquals(0x0000_0000_DEAD_BEEFL, hi32_64(v));
        assertEquals(0x0000_0000_CAFE_BABEL, lo32_64(v));
        // Reassembly round-trips.
        assertEquals(v, (hi32_64(v) << 32) | lo32_64(v));
        assertEquals(0L, hi32_64(0xCAFE_BABEL & 0xFFFF_FFFFL));
    }
}
