// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core;

import static com.decimal128.java.Decimal128.d128_bitwiseEQ;
import static com.decimal128.java.Decimal128.d128_nanPayload;
import static com.decimal128.java.internal.core.D128Parse.d128_parse;
import static com.decimal128.java.internal.core.D128Parse.d128_parseOrNaN;
import static com.decimal128.java.internal.print.D128Print.FORMAT_AUTO;
import static com.decimal128.java.internal.print.D128Print.d128_format;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.decimal128.java.Decimal128;
import com.decimal128.java.internal.primitive.U128;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

// The parenthesised NaN payload — NanParenPayloadWorkOrder.md §5.
//
// "NaN(123)" is an alternative spelling of "NaN123", positional and balanced:
// the '(' must follow the word immediately, at least one digit must appear,
// and the ')' must be the last character of the input. The two spellings are
// required to produce bit-identical values, so every acceptance case here
// asserts against its bare twin rather than against a second table of expected
// encodings — the forms cannot drift apart.
//
// The reject set fails as FAILURE_PARSING_NAN, which the boundary API surfaces
// only as null; ParseStatus does not cross d128_parse.
class TestNanParenPayload {

    // Parenthesised spelling paired with the bare spelling it must equal.
    static Stream<String[]> equivalentPairs() {
        return Stream.of(
            new String[] {"NaN(123)", "NaN123"},
            new String[] {"sNaN(5)", "sNaN5"},
            new String[] {"-qNaN(7)", "-qNaN7"},
            new String[] {"nan(0)", "nan0"},
            new String[] {"NaN(0001)", "NaN0001"},
            new String[] {"-sNaN(45)", "-sNaN45"});
    }

    @ParameterizedTest
    @MethodSource("equivalentPairs")
    void parenFormEqualsBareForm(String parenSpelling, String bareSpelling) {
        // A Stream<String[]> element is spread across the parameter list, so the
        // pair arrives as two arguments rather than one array.
        Decimal128 paren = d128_parse(parenSpelling);
        Decimal128 bare = d128_parse(bareSpelling);
        assertNotNull(paren, "d128_parse(\"" + parenSpelling + "\") expected to succeed");
        assertNotNull(bare, "d128_parse(\"" + bareSpelling + "\") expected to succeed");
        assertTrue(d128_bitwiseEQ(paren, bare),
            "\"" + parenSpelling + "\" and \"" + bareSpelling + "\" must encode identically");
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "NaN()",      // no digit inside the parentheses
        "NaN(",       // unbalanced, no digit
        "NaN(1",      // unbalanced
        "NaN(1]",     // mismatched closer
        "NaN(1)2(3)", // the legacy base read this as payload 123; not this form
        "NaN(1)x",    // ')' is not the last character
        "NaN)1(",     // reversed
        "NaN (1)",    // '(' does not follow the word immediately
        "NaN[1]",     // square brackets are not this form
        "NaN{1}",     // curly braces are not this form
        "NaN(abc)",   // the payload alphabet is decimal digits, not strtod's
        "NaN(0x1c8)", // likewise
        "NaN(1_2)",   // the underscore separator does not reach NaN payloads
    })
    void rejectsMalformedParenPayload(String input) {
        assertNull(d128_parse(input), "d128_parse(\"" + input + "\") expected to fail");
    }

    // The spellings the restructured digit loop must not regress.
    @ParameterizedTest
    @ValueSource(strings = {
        "NaN", "nan", "-NaN", "qNaN", "sNaN", "-sNaN",
        "NaN123", "qNaN7", "sNaN5", "-sNaN45", "NaN0",
    })
    void bareSpellingsStillParse(String input) {
        assertNotNull(d128_parse(input), "d128_parse(\"" + input + "\") expected to succeed");
    }

    // Rendering never emits parentheses — a value parsed from the parenthesised
    // form prints back in the bare form.
    @Test
    void rendersBare() {
        assertEquals("NaN123", d128_format(d128_parseOrNaN("NaN(123)"), FORMAT_AUTO));
        assertEquals("-sNaN45", d128_format(d128_parseOrNaN("-sNaN(45)"), FORMAT_AUTO));
        assertEquals("NaN1", d128_format(d128_parseOrNaN("NaN(0001)"), FORMAT_AUTO));
        assertEquals("NaN", d128_format(d128_parseOrNaN("NaN(0)"), FORMAT_AUTO));
    }

    // The 33-digit limit counts digits AS WRITTEN, inside the parentheses
    // exactly as it counts bare ones: 34 digits is non-canonical and reads as
    // payload zero (IEEE 754-2019 §3.5.2).
    @Test
    void digitLimitCountsAsWritten() {
        String nines33 = "9".repeat(33);
        String nines34 = "9".repeat(34);

        Decimal128 paren33 = d128_parse("NaN(" + nines33 + ")");
        Decimal128 bare33 = d128_parse("NaN" + nines33);
        assertNotNull(paren33);
        assertNotNull(bare33);
        assertTrue(d128_bitwiseEQ(paren33, bare33), "33-digit paren payload equals its bare twin");
        U128 payload33 = d128_nanPayload(paren33);
        assertTrue(payload33.dw0 != 0L || payload33.dw1 != 0L, "33-digit payload is kept");

        Decimal128 paren34 = d128_parse("NaN(" + nines34 + ")");
        assertNotNull(paren34);
        U128 payload34 = d128_nanPayload(paren34);
        assertTrue(payload34.dw0 == 0L && payload34.dw1 == 0L,
            "34-digit payload is non-canonical and reads as zero");
    }
}
