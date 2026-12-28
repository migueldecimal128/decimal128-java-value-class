// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

// Exercises the public quiet comparison predicates on Decimal128
// (the named IEEE forms). See DecimalComparison.java.
class TestQuietComparison {

    private static Decimal128 d(String s) {
        return Decimal128.parse(s);
    }

    @Test
    void namedQuietPredicates() {
        Decimal128 two = d("2");
        Decimal128 three = d("3");

        assertTrue(two.isEqual(d("2.0")));
        assertTrue(two.isNotEqual(three));
        assertFalse(two.isNotEqual(d("2.0")));

        assertTrue(two.isLess(three));
        assertTrue(two.isLessThanOrEqualTo(d("2.0")));

        assertTrue(three.isGreater(two));
        assertFalse(two.isGreater(three));
        assertFalse(two.isGreater(d("2.0")));

        assertTrue(three.isGreaterThanOrEqualTo(two));
        assertTrue(two.isGreaterThanOrEqualTo(d("2.0")));
        assertFalse(two.isGreaterThanOrEqualTo(three));
    }

    @Test
    void nanIsUnordered() {
        Decimal128 two = d("2");
        Decimal128 nan = Decimal128.NAN;

        // NaN is unordered: not-equal is true; ordering predicates are false.
        assertTrue(two.isNotEqual(nan));
        assertFalse(two.isGreater(nan));
        assertFalse(two.isGreaterThanOrEqualTo(nan));
        assertFalse(nan.isGreater(two));
        assertTrue(two.isUnordered(nan));
    }
}
