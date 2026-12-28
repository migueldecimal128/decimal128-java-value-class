// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core;

import com.decimal128.java.Decimal128;

import static com.decimal128.java.Decimal128.d128_bitwiseEQ;
import static com.decimal128.java.Decimal128.d128_isFiniteNonzero;
import static com.decimal128.java.Decimal128.d128_isInfinite;
import static com.decimal128.java.Decimal128.d128_isNaN;
import static com.decimal128.java.Decimal128.d128_isSignaling;
import static com.decimal128.java.Decimal128.d128_isZero;
import static com.decimal128.java.Decimal128.d128_nanPayload;
import static com.decimal128.java.Decimal128.d128_qExp;
import static com.decimal128.java.Decimal128.d128_signFlag;
import static com.decimal128.java.internal.core.CodecHexParse.dpd128ParseDecTestHex;
import static com.decimal128.java.internal.core.D128Parse.d128_parse;
import static com.decimal128.java.internal.interchange.D128CodecDpd.d128_from_dpd128;
import static com.decimal128.java.internal.interchange.D128CodecDpd.d128_to_dpd128;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.decimal128.java.internal.primitive.U128;
import org.junit.jupiter.api.Test;

/*
 Round-trip tests for dpd128Encode / dpd128Decode.

 Strategy: for each test case, parse the input string into a D128,
 encode to DPD, decode back, and check bitwiseEQ. DPD encodes the cohort
 (qExp) on the wire, so "1", "1.0", "1.00" are distinct round trips —
 all must survive.

 For NaN cases, we additionally verify that sign, signaling flag, and
 payload survive the round trip.
*/
class TestDpd128RoundTrip {

    record TC(String name, String input) {
    }

    private static final TC[] TEST_CASES = {
            // ----- zeros (both signs, cohort variations) -----
            new TC("posZero_q0", "0"),
            new TC("negZero_q0", "-0"),
            new TC("posZero_q_neg1", "0.0"),
            new TC("posZero_q_neg2", "0.00"),
            new TC("posZero_q_min", "0E-6176"),
            new TC("posZero_q_max", "0E+6111"),
            new TC("negZero_q_min", "-0E-6176"),
            new TC("negZero_q_max", "-0E+6111"),

            // ----- small finite values — exercise Case A (leading digit 0..7) -----
            new TC("one", "1"),
            new TC("negOne", "-1"),
            new TC("two", "2"),
            new TC("seven", "7"),
            new TC("oneDotZero", "1.0"),  // distinct cohort
            new TC("oneDotZeroZero", "1.00"),  // distinct cohort
            new TC("tenE5", "1E+5"),
            new TC("negTenE5", "-1E+5"),

            // ----- Case B leading digits (8, 9) -----
            new TC("eight", "8"),
            new TC("nine", "9"),
            new TC("negEight", "-8"),
            new TC("negNine", "-9"),
            new TC("nineE100", "9E+100"),
            new TC("eightE_neg100", "8E-100"),

            // ----- single declet boundary (3 digits) -----
            new TC("threeDigits_999", "999"),
            new TC("threeDigits_100", "100"),

            // ----- digitLen 18 boundary (entire coeff in dw0, no high chunk) -----
            new TC("eighteen_nines", "999999999999999999"),
            new TC("eighteen_ones", "111111111111111111"),
            new TC("nineteen_ones", "1111111111111111111"),  // forces hi-chunk path

            // ----- digitLen 33 (mostSigBcd4 still 0; binHi < 10^15) -----
            new TC("thirtyThree_nines", "999999999999999999999999999999999"),

            // ----- digitLen 34 with leading digit ≤ 7 (Case A) -----
            new TC("max34_leadingSeven", "7999999999999999999999999999999999"),
            new TC("max34_leadingOne", "1234567890123456789012345678901234"),

            // ----- digitLen 34 with leading digit 8 or 9 (Case B) -----
            new TC("max34_leadingEight", "8000000000000000000000000000000000"),
            new TC("max34_leadingNine", "9999999999999999999999999999999999"),  // canonical maximum
            new TC("neg_max34_leadingNine", "-9999999999999999999999999999999999"),

            // ----- qExp extremes -----
            new TC("one_q_max", "1E+6111"),
            new TC("one_q_min", "1E-6176"),
            new TC("nineNines34_q_max", "9999999999999999999999999999999999E+6111"),  // +D128.max
            new TC("neg_nineNines34_q_max", "-9999999999999999999999999999999999E+6111"),  // -D128.max
            new TC("one_smallest_subnormal", "1E-6176"),  // smallest in magnitude

            // ----- specials -----
            new TC("posInfinity", "Infinity"),
            new TC("negInfinity", "-Infinity"),
            new TC("posQNaN", "NaN"),
            new TC("negQNaN", "-NaN"),
            new TC("posSNaN", "sNaN"),
            new TC("negSNaN", "-sNaN"),

            // ----- NaN with payloads (digits placed directly after NaN/sNaN) -----
            new TC("qnan_payload_1", "NaN1"),
            new TC("qnan_payload_12345", "NaN12345"),
            new TC("snan_payload_12345", "sNaN12345"),
            new TC("negQnan_payload_12345", "-NaN12345"),
            new TC("negSnan_payload_12345", "-sNaN12345"),
            new TC("qnan_payload_18digit", "NaN123456789012345678"),
            new TC("qnan_payload_19digit", "NaN1234567890123456789"),  // forces hi-chunk path
            new TC("qnan_payload_max33digit", "NaN999999999999999999999999999999999"),  // 10^33 - 1
            new TC("snan_payload_max33digit", "sNaN999999999999999999999999999999999"),
            new TC("qnan_payload_leadingNine", "NaN900000000000000000000000000000000"),  // exercises top declet near limit
            new TC("qnan_payload_leadingEight", "NaN800000000000000000000000000000000"),
            new TC("negQnan_payload_max33digit", "-NaN999999999999999999999999999999999"),

            // ----- declet bit-pattern coverage (each digit 0..9 in each position) -----
            new TC("digits_0123456789012345678", "123456789012345678"),  // 18 digits, varied
            new TC("digits_alternating_90", "909090909090909090909090909090909"),  // 33 digits
            new TC("all_eights_34", "8888888888888888888888888888888888"),
            new TC("all_threes_34", "3333333333333333333333333333333333"),
    };

    @Test
    void roundTrip_allCases() {
        for (TC tc : TEST_CASES) {
            Decimal128 original = d128_parse(tc.input());
            assertNotNull(original, "Failed to parse input \"" + tc.input() + "\" for " + tc.name());

            U128 dpd = d128_to_dpd128(original);
            Decimal128 decoded = d128_from_dpd128(dpd);

            assertTrue(d128_bitwiseEQ(decoded, original), "Round-trip mismatch for " + tc.name());
            assertEquals(d128_isNaN(original), d128_isNaN(decoded), "isNaN mismatch in " + tc.name());
            assertEquals(d128_isSignaling(original), d128_isSignaling(decoded), "isSignaling mismatch in " + tc.name());
            assertEquals(d128_isInfinite(original), d128_isInfinite(decoded), "isInfinite mismatch in " + tc.name());
            assertEquals(d128_isZero(original), d128_isZero(decoded), "isZero mismatch in " + tc.name());
            assertEquals(d128_signFlag(original), d128_signFlag(decoded), "signFlag mismatch in " + tc.name());
            if (d128_isFiniteNonzero(original)) {
                assertEquals(d128_qExp(original), d128_qExp(decoded), "qExp mismatch in " + tc.name());
            }
            if (d128_isNaN(original)) {
                assertEquals(d128_nanPayload(original), d128_nanPayload(decoded), "NaN payload mismatch in " + tc.name());
            }
        }
    }

    /*
     Bit-exact known vectors using IBM dectest hex strings. Each KV carries the
     expected wire form (`#` + 32 hex digits) and a string spelling of the value.
     We:
       1. Parse the hex into a U128.
       2. Decode it to a D128.
       3. Verify the decoded value matches what we get by parsing the string spelling.
       4. Re-encode and verify we get back the same bit pattern.

     The hex strings below are derived from the DPD encoding rules — easy cases
     useful for catching byte-order / declet-packing mistakes.
    */
    record KV(String name, String hex, String valueStr) {
    }

    // Derivation cheat-sheet for +0 with qExp=0:
    //   sign=0, biased qExp = 6176 = 0x1820
    //   biased exponent MSBs (bits 13..12) = 0b01
    //   biased exponent LSBs (12 bits) = 0x820
    //   leading digit d0 = 0 (Case A)
    //   gPrefix = (01 << 3) | 000 = 0b01000 = 8
    //   gField  = (8 << 12) | 0x820 = 0x8820
    //   signCombo = 0x8820
    //   dpdHi = 0x8820 << 46 = 0x2208_0000_0000_0000
    //   dpdLo = 0
    private static final KV[] KNOWN_VECTORS = {
            new KV("posZero_q0", "#22080000000000000000000000000000", "0"),
            new KV("negZero_q0", "#A2080000000000000000000000000000", "-0"),

            // +Infinity: G[0:4] = 11110 -> top byte = 0x78
            new KV("posInfinity", "#78000000000000000000000000000000", "Infinity"),
            new KV("negInfinity", "#F8000000000000000000000000000000", "-Infinity"),

            // +qNaN (zero payload): G[0:5] = 111110 -> top byte = 0x7C
            new KV("posQNaN", "#7C000000000000000000000000000000", "NaN"),
            new KV("negQNaN", "#FC000000000000000000000000000000", "-NaN"),
            // +sNaN (zero payload): G[0:5] = 111111 -> top byte = 0x7E
            new KV("posSNaN", "#7E000000000000000000000000000000", "sNaN"),
            new KV("negSNaN", "#FE000000000000000000000000000000", "-sNaN"),
    };

    @Test
    void knownVectors() {
        for (KV tc : KNOWN_VECTORS) {
            U128 dpdExpected = dpd128ParseDecTestHex(tc.hex());
            assertNotNull(dpdExpected, "Failed to parse hex \"" + tc.hex() + "\" for " + tc.name());

            // Decode the wire form, then parse the string spelling, and check they match.
            Decimal128 decodedFromHex = d128_from_dpd128(dpdExpected);
            Decimal128 parsedFromString = d128_parse(tc.valueStr());
            assertNotNull(parsedFromString, "Failed to parse value \"" + tc.valueStr() + "\" for " + tc.name());
            assertTrue(d128_bitwiseEQ(decodedFromHex, parsedFromString),
                    "decode vs. string-parse mismatch for " + tc.name());

            // Re-encode and check that we recover the same bits.
            assertEquals(dpdExpected, d128_to_dpd128(parsedFromString), "re-encode mismatch for " + tc.name());
        }
    }

    /*
     Parser tests for dpd128ParseDecTestHex itself — verify malformed input is
     rejected and well-formed input is parsed correctly.
    */
    record HexTC(String name, String input, U128 expected) {   // expected null: the parser rejects
    }

    private static final HexTC[] HEX_CASES = {
            // accepted forms
            new HexTC("zero", "#00000000000000000000000000000000", new U128(0L, 0L)),
            new HexTC("one", "#00000000000000000000000000000001", new U128(1L, 0L)),
            new HexTC("lowercase_hex", "#bc92000000000000000000000000abcd", new U128(0x0000_0000_0000_ABCDL, 0xBC92_0000_0000_0000L)),
            new HexTC("uppercase_hex", "#BC92000000000000000000000000ABCD", new U128(0x0000_0000_0000_ABCDL, 0xBC92_0000_0000_0000L)),
            new HexTC("mixed_case_hex", "#291a7e63609Fe32501E21199F946252B", new U128(0x01E2_1199_F946_252BL, 0x291A_7E63_609F_E325L)),
            new HexTC("all_ones", "#FFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFF", new U128(0xFFFF_FFFF_FFFF_FFFFL, 0xFFFF_FFFF_FFFF_FFFFL)),

            // rejected forms
            new HexTC("rejected_empty", "", null),
            new HexTC("rejected_missing_hash", "00000000000000000000000000000000", null),
            new HexTC("rejected_wrong_prefix", "$00000000000000000000000000000000", null),
            new HexTC("rejected_too_short", "#0000000000000000000000000000000", null),
            new HexTC("rejected_too_long", "#000000000000000000000000000000000", null),
            new HexTC("rejected_brackets", "#[0000000000000000000000000000000]", null),
            new HexTC("rejected_comma", "#0000000000000000,0000000000000000", null),
            new HexTC("rejected_non_hex_char_first_half", "#0000000000000G000000000000000000", null),
            new HexTC("rejected_non_hex_char_second_half", "#0000000000000000000000000000000G", null),
    };

    @Test
    void parseDecTestHex_allCases() {
        for (HexTC tc : HEX_CASES) {
            assertEquals(tc.expected(), dpd128ParseDecTestHex(tc.input()), "parse result mismatch for " + tc.name());
        }
    }
}
