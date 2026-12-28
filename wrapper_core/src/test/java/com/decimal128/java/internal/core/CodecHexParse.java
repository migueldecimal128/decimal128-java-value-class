// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core;

import static com.decimal128.java.internal.primitive.U128Arith.fromLoHi_128_64x64;

import com.decimal128.java.internal.primitive.U128;
import java.nio.charset.StandardCharsets;

/*
 Parsers for the test-corpus operand dialects used by the conformance suites.
 These decode a test-vector's textual hex spelling into a raw 128-bit
 encoding; they are NOT a core codec concern (the public interchange surface
 is d128_from_bid128 / d128_from_dpd128) and so live in the test harness.

 Both parsers share ONE hex-nibble helper (parseHex16). Each returns null on
 any malformed input (the Swift U128? optional becomes a nullable U128 here).
*/
public final class CodecHexParse {

    private CodecHexParse() {
    }

    // ----- Intel BID test-vector hex parser -----

    /*
     Parser for the Intel RDFP-Math-Lib test format used in
     IntelRDFPMathLib20U3/TESTS/readtest.in.

     Two accepted spellings:
       "[bc92000000000000,0000000000000000]"  — comma-separated hi,lo (35 chars)
       "[291a7e63609fe32501e21199f946252b]"   — single 32-digit run     (34 chars)

     Returns null on any malformed input. The returned U128 has the BID's
     high 64-bit word in its upper half (dw1) and the low word in dw0.
    */
    public static U128 bid128ParseIntelHex(String str) {
        byte[] chars = str.getBytes(StandardCharsets.US_ASCII);
        int n = chars.length;
        if (!(n == 34 || n == 35)) {
            return null;
        }
        if (chars[0] != '[' || chars[n - 1] != ']') {
            return null;
        }

        int hiStart;
        int loStart;
        if (n == 35) {
            // Comma-separated form. Comma at index 17 (after '[' + 16 hex chars).
            if (chars[17] != ',') {
                return null;
            }
            hiStart = 1;
            loStart = 18;
        } else {
            hiStart = 1;
            loStart = 17;
        }
        Long hi = parseHex16(chars, hiStart);
        if (hi == null) {
            return null;
        }
        Long lo = parseHex16(chars, loStart);
        if (lo == null) {
            return null;
        }
        return fromLoHi_128_64x64(lo, hi);
    }

    // ----- IBM dectest hex parser -----

    /*
     Parser for the IBM dectest-style 128-bit hex format: a '#' prefix followed
     by exactly 32 hex digits, no brackets, no comma. Example:
       "#A20780000000000000000000000003D2"

     The 32 hex digits are the 16-byte big-endian DPD-128 encoding: the first 16
     digits are the high 64-bit word (dw1), the next 16 the low word (dw0).
     Returns null on any malformed input.
    */
    public static U128 dpd128ParseDecTestHex(String str) {
        byte[] chars = str.getBytes(StandardCharsets.US_ASCII);
        if (chars.length != 33) {
            return null;
        }
        if (chars[0] != '#') {
            return null;
        }
        Long hi = parseHex16(chars, 1);
        if (hi == null) {
            return null;
        }
        Long lo = parseHex16(chars, 17);
        if (lo == null) {
            return null;
        }
        return fromLoHi_128_64x64(lo, hi);
    }

    /*
     Parse a DPD-64 (decimal64) value in IBM dectest hex format: a '#' prefix
     followed by exactly 16 hex digits, e.g. "#2238000000000001" (17 chars).
     Returns the raw 64-bit word (sign included), mirroring the d128_from_dpd64
     seam; null on any malformed input.
    */
    public static Long dpd64ParseDecTestHex(String str) {
        byte[] chars = str.getBytes(StandardCharsets.US_ASCII);
        if (chars.length != 17) {
            return null;
        }
        if (chars[0] != '#') {
            return null;
        }
        return parseHex16(chars, 1);
    }

    // ----- Shared hex-nibble helper -----

    // Parses exactly 16 hex digits starting at offset off into an unsigned
    // 64-bit word. Returns null if any of the 16 characters is not a hex digit.
    private static Long parseHex16(byte[] chars, int off) {
        long dw = 0;
        int i = 0;
        while (i < 16) {
            int ch = chars[off + i];
            long nib;
            if (ch >= '0' && ch <= '9') {
                nib = ch - '0';
            } else if (ch >= 'A' && ch <= 'F') {
                nib = ch - 'A' + 10;
            } else if (ch >= 'a' && ch <= 'f') {
                nib = ch - 'a' + 10;
            } else {
                return null;
            }
            dw = (dw << 4) | nib;
            i += 1;
        }
        return dw;
    }
}
