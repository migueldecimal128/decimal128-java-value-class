// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core;

import com.decimal128.java.Decimal128;

import static com.decimal128.java.internal.core.D128Parse.d128_parse;
import static com.decimal128.java.internal.core.D128ToIntegral.d128_fitsInt64;
import static com.decimal128.java.internal.core.D128ToIntegral.d128_fitsUInt64;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

// Range predicates d128_fitsInt64 / d128_fitsUInt64 (rounding-independent,
// conservative closed-interval semantics). See D128ToIntegral.java.
class TestFitsInt64 {

    private static Decimal128 d(String s) {
        return d128_parse(s);
    }

    @Test
    void fitsInt64_inRange() {
        assertTrue(d128_fitsInt64(d("0")));
        assertTrue(d128_fitsInt64(d("-0")));
        assertTrue(d128_fitsInt64(d("1")));
        assertTrue(d128_fitsInt64(d("-1")));
        assertTrue(d128_fitsInt64(d("3.7")));                    // range only, not integrality
        assertTrue(d128_fitsInt64(d("-3.7")));
        assertTrue(d128_fitsInt64(d("1E-10")));                  // tiny nonzero
        assertTrue(d128_fitsInt64(d("9223372036854775807")));    // Long.MAX_VALUE exactly
        assertTrue(d128_fitsInt64(d("-9223372036854775808")));   // Long.MIN_VALUE exactly
    }

    @Test
    void fitsInt64_outOfRange() {
        assertFalse(d128_fitsInt64(d("9223372036854775808")));   // Long.MAX_VALUE + 1
        assertFalse(d128_fitsInt64(d("-9223372036854775809")));  // Long.MIN_VALUE - 1
        assertFalse(d128_fitsInt64(d("9223372036854775807.5"))); // conservative: real value > max
        assertFalse(d128_fitsInt64(d("18446744073709551615")));  // UInt64.max (> Long.MAX_VALUE)
        assertFalse(d128_fitsInt64(d("1E100")));
    }

    @Test
    void fitsInt64_nonFinite() {
        assertFalse(d128_fitsInt64(d("NaN")));
        assertFalse(d128_fitsInt64(d("Infinity")));
        assertFalse(d128_fitsInt64(d("-Infinity")));
    }

    @Test
    void fitsUInt64_inRange() {
        assertTrue(d128_fitsUInt64(d("0")));
        assertTrue(d128_fitsUInt64(d("-0")));                    // negative zero converts to 0
        assertTrue(d128_fitsUInt64(d("1")));
        assertTrue(d128_fitsUInt64(d("3.7")));
        assertTrue(d128_fitsUInt64(d("9223372036854775808")));   // > Long.MAX_VALUE, fits UInt64
        assertTrue(d128_fitsUInt64(d("18446744073709551615")));  // UInt64.max exactly
    }

    @Test
    void fitsUInt64_rejectsNegativeAndOverflow() {
        assertFalse(d128_fitsUInt64(d("-1")));
        assertFalse(d128_fitsUInt64(d("-0.3")));                 // negative nonzero, even though trunc -> 0
        assertFalse(d128_fitsUInt64(d("18446744073709551616"))); // UInt64.max + 1
        assertFalse(d128_fitsUInt64(d("18446744073709551615.5"))); // conservative
        assertFalse(d128_fitsUInt64(d("NaN")));
        assertFalse(d128_fitsUInt64(d("Infinity")));
    }
}
