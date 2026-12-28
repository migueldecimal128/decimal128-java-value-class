// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core.rosetta;

import static com.decimal128.java.internal.core.CodecHexParse.bid128ParseIntelHex;
import static com.decimal128.java.internal.interchange.D128CodecBid.d128_from_bid128;
import static com.decimal128.java.internal.core.D128Parse.d128_parse;
import static com.decimal128.java.internal.core.Exception754.EXC754_DIVISION_BY_ZERO;
import static com.decimal128.java.internal.core.Exception754.EXC754_INEXACT;
import static com.decimal128.java.internal.core.Exception754.EXC754_INVALID_OPERATION;
import static com.decimal128.java.internal.core.Exception754.EXC754_OVERFLOW;
import static com.decimal128.java.internal.core.Exception754.EXC754_UNDERFLOW;
import static com.decimal128.java.internal.core.Round.ROUND_TIES_TO_AWAY;
import static com.decimal128.java.internal.core.Round.ROUND_TIES_TO_EVEN;
import static com.decimal128.java.internal.core.Round.ROUND_TOWARD_NEGATIVE;
import static com.decimal128.java.internal.core.Round.ROUND_TOWARD_POSITIVE;
import static com.decimal128.java.internal.core.Round.ROUND_TOWARD_ZERO;

import com.decimal128.java.Decimal128;
import com.decimal128.java.internal.core.Flags;
import com.decimal128.java.internal.primitive.U128;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

//
// One parsed Intel test line: function name, rounding mode (integer), up to
// three operand strings, expected result string, expected flag register, and
// any tail attributes. Operand/result strings are kept verbatim; conversion to
// Decimal128 is deferred. Lines:
//
//     <func> <rnd> <op1> [<op2>] [<op3>] <result> <flags-hex> [tail-attrs]
//
final class IntelCase {

    final String text;
    final String funcStr;
    final int rounding;
    final String op1Str;
    final String op2Str;  // nullable
    final String op3Str;  // nullable
    final String resStr;
    final int flagRegister;
    final Map<String, String> attrs;

    private IntelCase(String text, String funcStr, int rounding, String op1Str, String op2Str,
            String op3Str, String resStr, int flagRegister, Map<String, String> attrs) {
        this.text = text;
        this.funcStr = funcStr;
        this.rounding = rounding;
        this.op1Str = op1Str;
        this.op2Str = op2Str;
        this.op3Str = op3Str;
        this.resStr = resStr;
        this.flagRegister = flagRegister;
        this.attrs = attrs;
    }

    // ----- Flag / rounding decode -----

    /// Build the Flags matching this case's expected flag register, per Intel's
    /// hex bit encoding (0x02 "unnormal" has no mapping and is ignored):
    ///   0x01 invalid, 0x04 divByZero, 0x08 overflow, 0x10 underflow, 0x20 inexact
    Flags decFlags() {
        Flags f = new Flags();
        if ((flagRegister & 0x01) != 0) {
            f.set(EXC754_INVALID_OPERATION);
        }
        if ((flagRegister & 0x04) != 0) {
            f.set(EXC754_DIVISION_BY_ZERO);
        }
        if ((flagRegister & 0x08) != 0) {
            f.set(EXC754_OVERFLOW);
        }
        if ((flagRegister & 0x10) != 0) {
            f.set(EXC754_UNDERFLOW);
        }
        if ((flagRegister & 0x20) != 0) {
            f.set(EXC754_INEXACT);
        }
        return f;
    }

    private static final int[] ROUNDING_MAP = {
        ROUND_TIES_TO_EVEN, ROUND_TOWARD_NEGATIVE, ROUND_TOWARD_POSITIVE,
        ROUND_TOWARD_ZERO, ROUND_TIES_TO_AWAY,
    };

    /// Map this case's rounding integer (0..4) to a library ROUND_ code.
    int decRounding() {
        return ROUNDING_MAP[rounding];
    }

    // ----- Parsing -----

    private static final Set<String> ALLOWED_TAIL_KEYS = Set.of(
        "ulp", "longintsize", "undefrlow_before_only", "underflow_before_only", "str_prefix");

    private static final Pattern FLAG_REGISTER_REGEX =
        Pattern.compile("\\s((?:0x)?[0-9A-Fa-f]{1,2})(?=\\s|$)");
    private static final Pattern STR_PREFIX_REGEX =
        Pattern.compile("str_prefix=\\|(.*?)\\|");

    /// Parse a single Intel test line into an IntelCase.
    static IntelCase parseIntelCase(String text) {
        // Strip trailing "--" comments.
        String noComments;
        int dash = text.indexOf("--");
        if (dash >= 0) {
            noComments = RosettaText.trim(text.substring(0, dash));
        } else {
            noComments = RosettaText.trim(text);
        }

        // Find the rightmost flag-register match; head = up through it, tail = rest.
        Matcher m = FLAG_REGISTER_REGEX.matcher(noComments);
        int lastEnd = -1;
        while (m.find()) {
            lastEnd = m.end();
        }
        if (lastEnd < 0) {
            throw new RuntimeException("no flag register in: " + text);
        }
        String head = noComments.substring(0, lastEnd);
        String tail = RosettaText.trim(noComments.substring(lastEnd));

        List<String> baseTokens = RosettaText.splitWhitespace(head);
        if (baseTokens.size() < 5 || baseTokens.size() > 7) {
            throw new RuntimeException("expected 5..7 head tokens, got " + baseTokens.size() + ": " + text);
        }

        // Pull str_prefix out of the tail before tokenizing (its value may contain
        // whitespace).
        Map<String, String> tailAttrs = new HashMap<>();
        String cleanTail;
        Matcher sp = STR_PREFIX_REGEX.matcher(tail);
        if (sp.find()) {
            tailAttrs.put("str_prefix", sp.group(1));
            cleanTail = RosettaText.trim(tail.substring(0, sp.start()) + tail.substring(sp.end()));
        } else {
            cleanTail = tail;
        }

        // Tokenize remaining tail; each token is "key=value" or a bare "key=true".
        for (String tok : RosettaText.splitWhitespace(cleanTail)) {
            int eq = tok.indexOf('=');
            if (eq >= 0) {
                tailAttrs.put(tok.substring(0, eq), tok.substring(eq + 1));
            } else {
                tailAttrs.put(tok, "true");
            }
        }

        // Catch drift: any unknown tail key is a hard error.
        for (String k : tailAttrs.keySet()) {
            if (!ALLOWED_TAIL_KEYS.contains(k)) {
                throw new RuntimeException("unknown tail attribute: " + k + " in: " + text);
            }
        }

        // Head layout: <func> <rnd> <op1> [<op2>] [<op3>] <result> <flags>
        String res = baseTokens.get(baseTokens.size() - 2);
        String flagToken = baseTokens.get(baseTokens.size() - 1);
        String flagHex = flagToken.startsWith("0x") ? flagToken.substring(2) : flagToken;
        int status;
        try {
            status = Integer.parseInt(flagHex, 16);
        } catch (NumberFormatException e) {
            throw new RuntimeException("bad flag register hex '" + flagToken + "' in: " + text);
        }
        List<String> chopped = baseTokens.subList(0, baseTokens.size() - 2);

        String funcStr = chopped.get(0);
        int rounding;
        try {
            rounding = Integer.parseInt(chopped.get(1));
        } catch (NumberFormatException e) {
            throw new RuntimeException("bad rounding integer '" + chopped.get(1) + "' in: " + text);
        }
        String op1 = chopped.get(2);
        String op2 = chopped.size() > 3 ? chopped.get(3) : null;
        String op3 = chopped.size() > 4 ? chopped.get(4) : null;

        return new IntelCase(text, funcStr, rounding, op1, op2, op3, res, status, tailAttrs);
    }

    // ----- BID128 / decimal-string decode -----

    private static final Pattern HEX16_BRACKETED = Pattern.compile("^\\[[0-9A-Fa-f]{16}\\]$");
    private static final Pattern HEX8_BRACKETED = Pattern.compile("^\\[[0-9A-Fa-f]{8}\\]$");

    /// Decode an Intel operand or result string to a Decimal128. Accepts [<32 hex>],
    /// [<16 hex>,<16 hex>], or any decimal string. Rejects legacy bid64/bid32
    /// bracketed forms.
    static Decimal128 parseBid128(String str) {
        if (str.startsWith("[")) {
            if (HEX16_BRACKETED.matcher(str).matches() || HEX8_BRACKETED.matcher(str).matches()) {
                throw new RuntimeException("not bid128 (legacy bid64/bid32 form): " + str);
            }
            U128 bid = bid128ParseIntelHex(str);
            if (bid == null) {
                throw new RuntimeException("malformed bid128 hex: " + str);
            }
            return d128_from_bid128(bid);
        }
        Decimal128 d = d128_parse(str);
        if (d == null) {
            throw new RuntimeException("malformed decimal-string operand: " + str);
        }
        return d;
    }
}
