// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.primitive;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.math.BigInteger;
import org.junit.jupiter.api.Test;

// Ported from Swift Tests/PrimitiveTests/TestU256ParsePrint.swift, extended
// to round-trip every case in the table (the Swift testOne only ran "1234").
class TestU256ParsePrint {

    private static final String[] TCS = {
            "0",
            "1",
            "9",
            "1234",
            "1_234_567",
            "1234567890123456789",   // 19 digits, single chunk
            "12345678901234567890",  // 20 digits, one mid-flush
            "1234567890123456789012345678901234567890",  // 40 digits
            "9999999999999999999999999999999999999999999999999999999999999999999999999999",  // 76 nines
            "99999999999999999999999999999999999999999999999999999999999999999999999999999",  // 77 nines
            "1" + "0".repeat(76),    // 10^76, 77 digits
    };

    // from() strips underscores and leading zeros; toString() emits neither.
    private static String normalize(String s) {
        String t = s.replace("_", "");
        return new BigInteger(t).toString(); // canonical decimal (drops leading zeros)
    }

    @Test
    void testOne() {
        assertEquals("1234", U256.from("1234").toString());
    }

    @Test
    void roundTripAllCases() {
        for (String s : TCS) {
            assertEquals(normalize(s), U256.from(s).toString(), "round-trip " + s);
        }
    }
}
