// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core;

import com.decimal128.java.Decimal128;

import static com.decimal128.java.Decimal128.d128_bitwiseEQ;
import static com.decimal128.java.Decimal128.d128_infinity;
import static com.decimal128.java.Decimal128.d128_isFiniteNonzero;
import static com.decimal128.java.Decimal128.d128_isInfinite;
import static com.decimal128.java.Decimal128.d128_isNaN;
import static com.decimal128.java.Decimal128.d128_isSignaling;
import static com.decimal128.java.Decimal128.d128_isZero;
import static com.decimal128.java.Decimal128.d128_nan_64x64;
import static com.decimal128.java.Decimal128.d128_nanPayload;
import static com.decimal128.java.Decimal128.d128_qExp;
import static com.decimal128.java.Decimal128.d128_signFlag;
import static com.decimal128.java.Decimal128.d128_zero;
import static com.decimal128.java.Decimal128.decimalFNZ_64x64;
import static com.decimal128.java.internal.core.CodecHexParse.dpd64ParseDecTestHex;
import static org.junit.jupiter.api.Assertions.assertNull;
import static com.decimal128.java.internal.interchange.D128CodecDpd.d128_from_dpd64;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/*
 Decode tests for the decimal64 (DPD) decoder `d128_from_dpd64`.

 decimal64 is a strict subset of decimal128, so decoding a 64-bit DPD word is
 exact: the resulting D128 must be bitwise-equal to the same value built from the
 Core factories. There is no decimal64 ENCODER (decode-only scope), so each case
 pairs a hand-derived 64-bit DPD pattern with its expected D128 rather than
 round-tripping.

 decimal64 field layout (IEEE 754-2019 §3.5.2, Table 3.6):
   bit 63:      sign
   bits 62..50: 13-bit G combination field (biased exp + leading digit, or
                non-finite tag). bias = 398.
   bits 49..0:  50-bit trailing significand T = 5 DPD declets (15 digits).

 DPD declets whose value is a single digit 0..9 encode as that digit verbatim
 (dpdDecodeDeclet(n) == n), which keeps the hand-built T patterns below legible.
 The specials share the BID combination tags exactly (0x7800/0x7C00/0x7E00…).
*/
class TestDpd64Decode {

    record TC(String name, long dpd64, Decimal128 expected) {
    }

    private static final TC[] TEST_CASES = {
            // ----- Case A finite (leading digit 0..7) -----
            // 0x2238000000000001: combination 0x88E (biased exp 398 = qExp 0), T = 1.
            new TC("one", 0x2238_0000_0000_0001L, decimalFNZ_64x64(false, 0, 1, 0)),
            // sign bit set -> -1
            new TC("negOne", 0xA238_0000_0000_0001L, decimalFNZ_64x64(true, 0, 1, 0)),
            // seven, still a single low declet
            new TC("seven", 0x2238_0000_0000_0007L, decimalFNZ_64x64(false, 0, 7, 0)),
            // 1000: declet[1] = 1 (T = 1 << 10 = 0x400), declet[0] = 0
            new TC("thousand", 0x2238_0000_0000_0400L, decimalFNZ_64x64(false, 0, 1000, 0)),
            // 1.00 (biased exp 396 = qExp -2, combination 0x88C), coeff 100 -> declet 0x80
            new TC("oneDotZeroZero", 0x2230_0000_0000_0080L, decimalFNZ_64x64(false, -2, 100, 0)),
            // leading digit path: 10^15 = "1000000000000000" -> d0 = 1, T = 0, combination 0x98E
            new TC("tenToThe15_leadingDigit", 0x2638_0000_0000_0000L, decimalFNZ_64x64(false, 0, 1_000_000_000_000_000L, 0)),

            // ----- Case B finite (leading digit 8, 9) -----
            // 9*10^15 = "9000000000000000" -> d0 = 9, T = 0, combination 0x1B8E.
            new TC("caseB_nineLeading", 0x6E38_0000_0000_0000L, decimalFNZ_64x64(false, 0, 9_000_000_000_000_000L, 0)),

            // ----- zero preserves sign and quantum -----
            new TC("posZero_q0", 0x2238_0000_0000_0000L, d128_zero(false, 0)),
            new TC("negZero_q0", 0xA238_0000_0000_0000L, d128_zero(true, 0)),

            // ----- specials (share the BID combination tags) -----
            new TC("posInfinity", 0x7800_0000_0000_0000L, d128_infinity(false)),
            new TC("negInfinity", 0xF800_0000_0000_0000L, d128_infinity(true)),
            new TC("posQNaN", 0x7C00_0000_0000_0000L, d128_nan_64x64(false, false, 0, 0)),
            new TC("posSNaN", 0x7E00_0000_0000_0000L, d128_nan_64x64(false, true, 0, 0)),
            new TC("negQNaN", 0xFC00_0000_0000_0000L, d128_nan_64x64(true, false, 0, 0)),

            // NaN payloads (payload declets, leading digit not encoded in G)
            new TC("qnan_payload_5", 0x7C00_0000_0000_0005L, d128_nan_64x64(false, false, 5, 0)),
            new TC("qnan_payload_1000", 0x7C00_0000_0000_0400L, d128_nan_64x64(false, false, 1000, 0)),
            new TC("snan_payload_5", 0x7E00_0000_0000_0005L, d128_nan_64x64(false, true, 5, 0)),
    };

    @Test
    void decodeAllCases() {
        for (TC tc : TEST_CASES) {
            Decimal128 decoded = d128_from_dpd64(tc.dpd64());
            assertTrue(d128_bitwiseEQ(decoded, tc.expected()), "dpd64 decode mismatch for " + tc.name());
            assertEquals(d128_isNaN(tc.expected()), d128_isNaN(decoded), "isNaN " + tc.name());
            assertEquals(d128_isSignaling(tc.expected()), d128_isSignaling(decoded), "isSignaling " + tc.name());
            assertEquals(d128_isInfinite(tc.expected()), d128_isInfinite(decoded), "isInfinite " + tc.name());
            assertEquals(d128_isZero(tc.expected()), d128_isZero(decoded), "isZero " + tc.name());
            assertEquals(d128_signFlag(tc.expected()), d128_signFlag(decoded), "signFlag " + tc.name());
            if (d128_isFiniteNonzero(tc.expected())) {
                assertEquals(d128_qExp(tc.expected()), d128_qExp(decoded), "qExp " + tc.name());
            }
            if (d128_isNaN(tc.expected())) {
                assertEquals(d128_nanPayload(tc.expected()), d128_nanPayload(decoded), "payload " + tc.name());
            }
        }
    }

    /// Parser round-trip: the '#' + 16-hex-digit dectest spelling must yield the
    /// same bits, and malformed input must return null.
    @Test
    void hexParser() {
        assertEquals(0x2238_0000_0000_0001L, dpd64ParseDecTestHex("#2238000000000001"));
        assertEquals(0x7C00_0000_0000_0005L, dpd64ParseDecTestHex("#7c00000000000005"));
        assertNull(dpd64ParseDecTestHex("2238000000000001"));   // missing '#'
        assertNull(dpd64ParseDecTestHex("#22380000000000"));    // too short
        assertNull(dpd64ParseDecTestHex("#2238000000000001A")); // too long
        assertNull(dpd64ParseDecTestHex("#22380000000000GG"));  // non-hex
    }
}
