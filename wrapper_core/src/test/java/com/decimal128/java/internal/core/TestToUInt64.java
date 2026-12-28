// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core;

import com.decimal128.java.Decimal128;

import static com.decimal128.java.internal.core.D128Parse.d128_parse;
import static com.decimal128.java.internal.core.D128ToIntegral.d128_toUInt64TowardZero_ctxnull;
import static com.decimal128.java.internal.core.Exception754.EXC754_INVALID_OPERATION;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

// d128_toUInt64TowardZero_ctxnull: truncate toward zero to UInt64; returns 0 and
// raises invalidOperation out of [0, UInt64.max]. Quiet on a discarded fraction
// (the non-exact toward-zero form, mirroring d128_toInt64TowardZero_ctxnull).
// See D128ToIntegral.java. The UInt64 is carried as its bit pattern in a long.
class TestToUInt64 {

    private static Decimal128 d(String s) {
        return d128_parse(s);
    }

    private static long u(String s) {
        return d128_toUInt64TowardZero_ctxnull(d(s), null);
    }

    // A UInt64 bit pattern from its unsigned decimal spelling.
    private static long bits(String decimal) {
        return Long.parseUnsignedLong(decimal);
    }

    @Test
    void toUInt64_valid() {
        assertEquals(0L, u("0"));
        assertEquals(0L, u("-0"));                                                   // -0 -> 0
        assertEquals(1L, u("1"));
        assertEquals(3L, u("3.7"));                                                  // truncates toward zero
        assertEquals(0L, u("-0.3"));                                                 // (-1, 0] -> 0
        assertEquals(255L, u("255"));
        assertEquals(1000L, u("1E3"));                                               // coeff × 10^qExp
        assertEquals(bits("9223372036854775807"), u("9223372036854775807"));         // Int64.max
        assertEquals(bits("9223372036854775808"), u("9223372036854775808"));         // > Int64.max, valid unsigned
        assertEquals(bits("10000000000000000000"), u("10000000000000000000"));       // 1e19 < 2^64
        assertEquals(bits("18446744073709551615"), u("18446744073709551615"));       // UInt64.max
        assertEquals(bits("18446744073709551615"), u("18446744073709551615.9"));     // truncates to max
    }

    @Test
    void toUInt64_invalid_returnsZeroAndSignals() {
        for (String s : new String[] {"-1", "-3.7", "18446744073709551616", "1E20", "1E100", "NaN", "Infinity", "-Infinity"}) {
            Context ctx = new Context();
            long r = d128_toUInt64TowardZero_ctxnull(d(s), ctx);
            assertEquals(0L, r, s + ": expected 0 sentinel");
            assertTrue(ctx.isSet(EXC754_INVALID_OPERATION), s + ": expected invalidOperation");
        }
    }

    @Test
    void toUInt64_inRangeDoesNotSignalInvalid() {
        Context ctx = new Context();
        d128_toUInt64TowardZero_ctxnull(d("18446744073709551615"), ctx);
        d128_toUInt64TowardZero_ctxnull(d("3.7"), ctx);   // fraction discarded quietly
        assertFalse(ctx.isSet(EXC754_INVALID_OPERATION));
    }
}
