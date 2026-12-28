// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.primitive;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

// Ported from Swift Tests/PrimitiveTests/TestTrivial.swift.
class TestTrivial {

    @Test
    void testTrivialPasses() {
        U256 zero1 = U256.ZERO;
        U256 zero2 = U256.ZERO;
        assertEquals(zero1, zero2);
    }

    @Test
    void testOne() {
        String str = "1234";
        U256 parsed = U256.from(str);
        assertEquals(str, parsed.toString());
    }
}
