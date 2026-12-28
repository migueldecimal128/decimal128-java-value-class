// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.primitive;

import static com.decimal128.java.internal.primitive.DivMagic.div1e1_q128res_128_magic;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_EXACT;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_GT_HALF;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_HALF;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_LT_HALF;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.math.BigInteger;
import org.junit.jupiter.api.Test;

// Ported from Swift Tests/PrimitiveTests/TestU128Div10.swift.
class TestU128Div10 {

    private static final BigInteger U64_MAX = BigInteger.ONE.shiftLeft(64).subtract(BigInteger.ONE);
    private static final BigInteger U128_MAX = BigInteger.ONE.shiftLeft(128).subtract(BigInteger.ONE);

    private record TC(String name, BigInteger n, int expectedResidue) {
    }

    private static final TC[] TCS = {
            new TC("zero", BigInteger.ZERO, RESIDUE_EXACT),
            new TC("small_exact", BigInteger.valueOf(100), RESIDUE_EXACT),
            new TC("small_ltHalf", BigInteger.valueOf(102), RESIDUE_LT_HALF),
            new TC("small_half", BigInteger.valueOf(105), RESIDUE_HALF),
            new TC("small_gtHalf", BigInteger.valueOf(107), RESIDUE_GT_HALF),
            new TC("uint64_boundary", U64_MAX, RESIDUE_HALF),
            new TC("uint128_max", U128_MAX, RESIDUE_HALF),
    };

    private static BigInteger u(long x) {
        return new BigInteger(Long.toUnsignedString(x));
    }

    @Test
    void testCases() {
        for (TC tc : TCS) {
            long dw0 = tc.n.longValue();
            long dw1 = tc.n.shiftRight(64).longValue();
            Quot128Residue qr = div1e1_q128res_128_magic(dw0, dw1);
            BigInteger q = u(qr.quotDw1).shiftLeft(64).or(u(qr.quotDw0));
            assertEquals(tc.n.divide(BigInteger.TEN), q, "quotient: " + tc.name);
            assertEquals(tc.expectedResidue, qr.residue, "residue: " + tc.name);
        }
    }
}
