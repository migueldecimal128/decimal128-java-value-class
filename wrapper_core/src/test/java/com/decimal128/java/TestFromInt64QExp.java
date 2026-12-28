// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java;

import static com.decimal128.java.Decimal128.d128_ubdHi64;
import static com.decimal128.java.Decimal128.d128_ubdLo64;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

// fromInt64QExp: n * 10^qExp from a signed coefficient and a quantum exponent.
// In range it packs exactly; out of range it is scaleB. The reference for both
// is scaleB of the parsed integer, compared bit for bit with the same flags, in
// every rounding direction.
class TestFromInt64QExp {

    private static boolean sameBits(Decimal128 x, Decimal128 y) {
        return d128_ubdLo64(x) == d128_ubdLo64(y) && d128_ubdHi64(x) == d128_ubdHi64(y);
    }

    @Test
    void packsInRange() {
        Object[][] cases = {
            {1234L, -2, "12.34"},
            {-1234L, -2, "-12.34"},
            {0L, -2, "0.00"},
            {Long.MIN_VALUE, 0, "-9223372036854775808"},
            {Long.MAX_VALUE, 6111, "9.223372036854775807E+6129"},
            {-1L, -6176, "-1E-6176"},
        };
        for (Object[] tc : cases) {
            long n = (Long) tc[0];
            int qExp = (Integer) tc[1];
            Decimal128 x = Decimal128.fromInt64QExp(n, qExp);
            assertEquals(tc[2], x.toString(), "fromInt64QExp(" + n + ", " + qExp + ")");
            assertEquals(qExp, x.quantumExponent(), "fromInt64QExp(" + n + ", " + qExp + ") quantum exponent");
        }
        assertFalse(Decimal128.fromInt64QExp(0, -2).isNegative(), "fromInt64QExp(0, -2) is -0");
    }

    @Test
    void outOfRange() {
        DecimalContext c = new DecimalContext();
        Decimal128 x = c.fromInt64QExp(5, 6112);
        assertEquals("5.0E+6112", x.toString());
        assertTrue(c.raisedFlags().isEmpty(), "5e6112 flags " + c.raisedFlags());

        x = c.fromInt64QExp(1, 6200);
        assertTrue(x.isInfinite() && !x.isNegative(), "1e6200 = " + x);
        assertTrue(c.raisedFlags().contains(DecimalFlags.OVERFLOW.union(DecimalFlags.INEXACT)),
                "1e6200 flags " + c.raisedFlags());

        c.clearFlags();
        x = c.fromInt64QExp(15, -6177);
        assertEquals("2E-6176", x.toString());
        assertTrue(c.raisedFlags().contains(DecimalFlags.UNDERFLOW.union(DecimalFlags.INEXACT)),
                "15e-6177 flags " + c.raisedFlags());

        x = Decimal128.fromInt64QExp(-1, Integer.MAX_VALUE);
        assertTrue(x.isInfinite() && x.isNegative(), "-1e(MAX_VALUE) = " + x);

        x = Decimal128.fromInt64QExp(1, Integer.MIN_VALUE);
        assertTrue(x.isZero(), "1e(MIN_VALUE) = " + x);
    }

    @Test
    void matchesScaleB() {
        long[] ns = {
            0, 1, -1, 9, -10, 1234, -1234, 999999999999999999L, Long.MAX_VALUE, -Long.MAX_VALUE, Long.MIN_VALUE,
            5000000000000000000L, 15, 25, -35,
        };
        // The Go test's exponents limited to int: its MinInt32/MinInt and MaxInt32/MaxInt
        // both become int's limits.
        int[] qs = {
            Integer.MIN_VALUE, -100000, -6200, -6195, -6177, -6176, -6175, -2, 0, 2, 6100, 6110,
            6111, 6112, 6125, 6129, 6130, 6145, 6146, 6200, 100000, Integer.MAX_VALUE,
        };
        for (long n : ns) {
            Decimal128 parsed = Decimal128.parse(Long.toString(n));
            for (int q : qs) {
                for (Rounding r : Rounding.values()) {
                    DecimalContext got = new DecimalContext(r);
                    DecimalContext want = new DecimalContext(r);
                    Decimal128 x = got.fromInt64QExp(n, q);
                    Decimal128 y = want.scaleB(parsed, q);
                    assertTrue(sameBits(x, y) && got.raisedFlags().equals(want.raisedFlags()),
                            "n=" + n + " qExp=" + q + " " + r + ": " + x + " flags " + got.raisedFlags()
                                    + ", scaleB " + y + " flags " + want.raisedFlags());
                }
                Decimal128 x = Decimal128.fromInt64QExp(n, q);
                Decimal128 y = parsed.scaleB(q);
                assertTrue(sameBits(x, y), "n=" + n + " qExp=" + q + ": " + x + ", scaleB " + y);
            }
        }
    }
}
