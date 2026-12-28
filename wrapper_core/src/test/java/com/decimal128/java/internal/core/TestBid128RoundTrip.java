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
import static com.decimal128.java.internal.core.CodecHexParse.bid128ParseIntelHex;
import static com.decimal128.java.internal.core.D128Parse.d128_parse;
import static com.decimal128.java.internal.interchange.D128CodecBid.d128_from_bid128;
import static com.decimal128.java.internal.interchange.D128CodecBid.d128_to_bid128;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.decimal128.java.internal.primitive.U128;
import org.junit.jupiter.api.Test;

/*
 Round-trip tests for bid128Encode / bid128Decode.

 Strategy:
 1. Round-trip from string: parse via d128_parse(D128), encode to BID,
    decode back, verify bitwiseEQ.
 2. Bit-exact known vectors using Intel BID hex format: parse the hex into
    a U128, decode to D128, re-encode and compare against the
    original hex bit pattern.

 Intel hex format examples:
   "[bc92000000000000,0000000000000000]"  comma-separated, 35 chars
   "[291a7e63609fe32501e21199f946252b]"   single run, 34 chars
*/
class TestBid128RoundTrip {

    record TC(String name, String input) {
    }

    private static final TC[] TEST_CASES = {
            // ----- zeros -----
            new TC("posZero_q0", "0"),
            new TC("negZero_q0", "-0"),
            new TC("posZero_q_neg1", "0.0"),
            new TC("posZero_q_neg2", "0.00"),
            new TC("posZero_q_min", "0E-6176"),
            new TC("posZero_q_max", "0E+6111"),
            new TC("negZero_q_min", "-0E-6176"),
            new TC("negZero_q_max", "-0E+6111"),

            // ----- small finite values (Case A: leading bits fit in 3 bits) -----
            new TC("one", "1"),
            new TC("negOne", "-1"),
            new TC("two", "2"),
            new TC("seven", "7"),
            new TC("oneDotZero", "1.0"),
            new TC("oneDotZeroZero", "1.00"),
            new TC("tenE5", "1E+5"),
            new TC("negTenE5", "-1E+5"),

            // ----- Case A vs Case B boundary -----
            // BID switches to "Case B" encoding when the top 3 bits of the
            // coefficient prefix would be >= 100 (binary). For a 113-bit coeff
            // with bit 113 == 1, that means coeff has its bit 113 set.
            new TC("coeff_bit113_set", "10384593717069655257060992658440192"),  // 2^113 region

            // ----- digit-length boundaries -----
            new TC("eighteen_nines", "999999999999999999"),
            new TC("nineteen_ones", "1111111111111111111"),
            new TC("thirtyThree_nines", "999999999999999999999999999999999"),

            // ----- 34-digit max coefficient (10^34 - 1, the largest canonical) -----
            new TC("max34_nines", "9999999999999999999999999999999999"),
            new TC("neg_max34_nines", "-9999999999999999999999999999999999"),
            new TC("max34_q_max", "9999999999999999999999999999999999E+6111"),
            new TC("neg_max34_q_max", "-9999999999999999999999999999999999E+6111"),

            // ----- arbitrary multi-precision values -----
            new TC("pi_34digits", "3.141592653589793238462643383279503"),
            new TC("e_34digits", "2.718281828459045235360287471352662"),
            new TC("varied_digits_34", "1234567890123456789012345678901234"),

            // ----- qExp extremes -----
            new TC("one_q_max", "1E+6111"),
            new TC("one_q_min", "1E-6176"),

            // ----- specials -----
            new TC("posInfinity", "Infinity"),
            new TC("negInfinity", "-Infinity"),
            new TC("posQNaN", "NaN"),
            new TC("negQNaN", "-NaN"),
            new TC("posSNaN", "sNaN"),
            new TC("negSNaN", "-sNaN"),

            // ----- NaN with payloads (digits after NaN/sNaN) -----
            new TC("qnan_payload_1", "NaN1"),
            new TC("qnan_payload_12345", "NaN12345"),
            new TC("snan_payload_12345", "sNaN12345"),
            new TC("negQnan_payload_12345", "-NaN12345"),
            new TC("negSnan_payload_12345", "-sNaN12345"),
            new TC("qnan_payload_18digit", "NaN123456789012345678"),
            new TC("qnan_payload_19digit", "NaN1234567890123456789"),  // forces hi-half population
            new TC("qnan_payload_max33digit", "NaN999999999999999999999999999999999"),
            new TC("snan_payload_max33digit", "sNaN999999999999999999999999999999999"),
            new TC("qnan_payload_leading_eight", "NaN800000000000000000000000000000000"),
            new TC("qnan_payload_leading_nine", "NaN900000000000000000000000000000000"),
    };

    @Test
    void roundTrip_allCases() {
        for (TC tc : TEST_CASES) {
            Decimal128 original = d128_parse(tc.input());
            assertNotNull(original, "Failed to parse input \"" + tc.input() + "\" for " + tc.name());

            U128 bid = d128_to_bid128(original);
            Decimal128 decoded = d128_from_bid128(bid);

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
     Bit-exact known vectors using Intel BID hex strings. Each KV carries the
     expected wire form (hex) and a string spelling of the value. We:
       1. Parse the hex into a U128.
       2. Decode it to a D128.
       3. Verify the decoded value matches what we get by parsing the string spelling.
       4. Re-encode and verify we get back the same bit pattern.

     The hex strings below are derived from the BID encoding rules — easy cases
     useful for catching byte-order / field-position regressions.
    */
    record KV(String name, String hex, String valueStr) {
    }

    // Derivation cheat-sheet for finite Case A values:
    //   biased qExp = qExp - (-6176) = qExp + 6176
    //   For qExp=0 (most "integer" forms): biased = 6176 = 0x1820.
    //   G = (biased << 3) | top3coeff = 0x1820 << 3 = 0xC100 (with top3coeff=0)
    //   hiWord = sign<<63 | G<<46 | (coeff>>64 & 0x3FFF_FFFF_FFFF)
    //          = (for +0) 0xC100 << 46 = 0x3040_0000_0000_0000
    //          = (for -0) 0xB040_0000_0000_0000 (sign bit set) -> 0xB040...
    private static final KV[] KNOWN_VECTORS = {
            // +0 with qExp=0 -> hiWord = 0x3040_0000_0000_0000
            new KV("posZero_q0", "[30400000000000000000000000000000]", "0"),
            new KV("negZero_q0", "[B0400000000000000000000000000000]", "-0"),

            // +1 with qExp=0 -> hiWord = 0x3040_0000_0000_0000, loWord = 1
            new KV("posOne_q0", "[30400000000000000000000000000001]", "1"),
            new KV("negOne_q0", "[B0400000000000000000000000000001]", "-1"),

            // +Infinity: G[0:4] = 11110 -> top byte = 0x78
            new KV("posInfinity", "[78000000000000000000000000000000]", "Infinity"),
            new KV("negInfinity", "[F8000000000000000000000000000000]", "-Infinity"),

            // +qNaN (zero payload): G[0:5] = 111110 -> top byte = 0x7C
            new KV("posQNaN", "[7C000000000000000000000000000000]", "NaN"),
            new KV("negQNaN", "[FC000000000000000000000000000000]", "-NaN"),
            // +sNaN (zero payload): G[0:5] = 111111 -> top byte = 0x7E
            new KV("posSNaN", "[7E000000000000000000000000000000]", "sNaN"),
            new KV("negSNaN", "[FE000000000000000000000000000000]", "-sNaN"),

            // Comma-separated form (35 chars). Same value as posOne_q0.
            new KV("posOne_q0_commaForm", "[3040000000000000,0000000000000001]", "1"),

            // qNaN with payload = 1 (low bit set in the low word).
            new KV("qnan_payload_1", "[7C000000000000000000000000000001]", "NaN1"),

            // sNaN with payload = 12345 (0x3039).
            new KV("snan_payload_12345", "[7E000000000000000000000000003039]", "sNaN12345"),
    };

    @Test
    void knownVectors() {
        for (KV tc : KNOWN_VECTORS) {
            U128 bidExpected = bid128ParseIntelHex(tc.hex());
            assertNotNull(bidExpected, "Failed to parse hex \"" + tc.hex() + "\" for " + tc.name());

            // Decode the wire form, then parse the string spelling, and check they match.
            Decimal128 decodedFromHex = d128_from_bid128(bidExpected);
            Decimal128 parsedFromString = d128_parse(tc.valueStr());
            assertNotNull(parsedFromString, "Failed to parse value \"" + tc.valueStr() + "\" for " + tc.name());
            assertTrue(d128_bitwiseEQ(decodedFromHex, parsedFromString),
                    "decode vs. string-parse mismatch for " + tc.name());

            // Re-encode and check that we recover the same bits.
            assertEquals(bidExpected, d128_to_bid128(parsedFromString), "re-encode mismatch for " + tc.name());
        }
    }

    /*
     Parser tests for bid128ParseIntelHex itself — verify malformed input is
     rejected and well-formed input is parsed correctly in both spellings.
    */
    record HexTC(String name, String input, U128 expected) {   // expected null: the parser rejects
    }

    private static final HexTC[] HEX_CASES = {
            // accepted forms
            new HexTC("zero_single", "[00000000000000000000000000000000]", new U128(0L, 0L)),
            new HexTC("zero_comma", "[0000000000000000,0000000000000000]", new U128(0L, 0L)),
            new HexTC("one_single", "[00000000000000000000000000000001]", new U128(1L, 0L)),
            new HexTC("one_comma", "[0000000000000000,0000000000000001]", new U128(1L, 0L)),
            new HexTC("lowercase_hex", "[bc92000000000000,0000000000000000]", new U128(0L, 0xBC92_0000_0000_0000L)),
            new HexTC("uppercase_hex", "[BC92000000000000,0000000000000000]", new U128(0L, 0xBC92_0000_0000_0000L)),
            new HexTC("mixed_case_hex", "[291a7e63609Fe325,01E21199F946252B]", new U128(0x01E2_1199_F946_252BL, 0x291A_7E63_609F_E325L)),
            new HexTC("all_ones", "[FFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFF]", new U128(0xFFFF_FFFF_FFFF_FFFFL, 0xFFFF_FFFF_FFFF_FFFFL)),

            // rejected forms
            new HexTC("rejected_empty", "", null),
            new HexTC("rejected_missing_open", "30400000000000000000000000000000]", null),
            new HexTC("rejected_missing_close", "[30400000000000000000000000000000", null),
            new HexTC("rejected_no_brackets", "30400000000000000000000000000000", null),
            new HexTC("rejected_too_short", "[3040000000000000000000000000000]", null),
            new HexTC("rejected_too_long", "[304000000000000000000000000000000]", null),
            new HexTC("rejected_comma_wrong_pos", "[304000000000000,00000000000000000]", null),
            new HexTC("rejected_non_hex_char", "[30400000000000G00000000000000000]", null),
            new HexTC("rejected_non_hex_comma_form", "[3040000000000000,000000000000000G]", null),
    };

    @Test
    void parseIntelHex_allCases() {
        for (HexTC tc : HEX_CASES) {
            assertEquals(tc.expected(), bid128ParseIntelHex(tc.input()), "parse result mismatch for " + tc.name());
        }
    }
}
