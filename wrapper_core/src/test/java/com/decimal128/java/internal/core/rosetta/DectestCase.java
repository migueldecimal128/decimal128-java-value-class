// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core.rosetta;

import com.decimal128.java.Decimal128;

import static com.decimal128.java.internal.core.Exception754.EXC754_DIVISION_BY_ZERO;
import static com.decimal128.java.internal.core.Exception754.EXC754_INEXACT;
import static com.decimal128.java.internal.core.Exception754.EXC754_INVALID_OPERATION;
import static com.decimal128.java.internal.core.Exception754.EXC754_OVERFLOW;
import static com.decimal128.java.internal.core.Exception754.EXC754_UNDERFLOW;

import com.decimal128.java.internal.core.Flags;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

//
// One parsed dectest line: id, operation, up to three operand strings, expected
// result string, and the conditions (flag names) the operation is expected to
// raise. Operand/result strings are kept verbatim; conversion to Decimal128 is
// deferred to the runner. The runner builds an expected Flags via
// makeExpectedFlags() at comparison time.
//
final class DectestCase {

    final String text;
    final String id;
    final String operation;
    final String operand1Str;
    final String operand2Str;  // nullable
    final String operand3Str;  // nullable
    final String resultStr;
    final List<String> conditions;
    final DectestEnv env;

    private DectestCase(String text, String id, String operation, String operand1Str,
            String operand2Str, String operand3Str, String resultStr, List<String> conditions,
            DectestEnv env) {
        this.text = text;
        this.id = id;
        this.operation = operation;
        this.operand1Str = operand1Str;
        this.operand2Str = operand2Str;
        this.operand3Str = operand3Str;
        this.resultStr = resultStr;
        this.conditions = conditions;
        this.env = env;
    }

    /// Build a fresh Flags matching the conditions on this case.
    Flags makeExpectedFlags() {
        return conditionsToFlags(conditions);
    }

    // ----- Condition decode -----

    static final Set<String> CONDITION_SET = Set.of(
        "clamped", "conversion_syntax", "division_by_zero", "division_impossible",
        "division_undefined", "inexact", "insufficient_storage", "invalid_context",
        "invalid_operation", "lost_digits", "overflow", "rounded", "subnormal", "underflow");

    /// Map a recognized condition to an Exception754 code, or -1 if it has no
    /// flag counterpart in this library (clamped, rounded, subnormal, …).
    private static int exception(String condition) {
        switch (condition) {
            case "invalid_operation":
            case "division_undefined":
            case "division_impossible":
            case "conversion_syntax":
                return EXC754_INVALID_OPERATION;
            case "division_by_zero":
                return EXC754_DIVISION_BY_ZERO;
            case "overflow":
                return EXC754_OVERFLOW;
            case "underflow":
                return EXC754_UNDERFLOW;
            case "inexact":
                return EXC754_INEXACT;
            default:
                return -1;
        }
    }

    static Flags conditionsToFlags(List<String> conditions) {
        Flags f = new Flags();
        for (String c : conditions) {
            int e = exception(c.toLowerCase(Locale.ROOT));
            if (e >= 0) {
                f.set(e);
            }
        }
        return f;
    }

    // ----- Parsing -----

    /// Parse a single dectest test line (already stripped of `--` comments). The
    /// caller must have determined the line is a test case (contains `->`).
    static DectestCase parse(String line, DectestEnv env) {
        int arrow = line.indexOf("->");
        if (arrow < 0) {
            throw new RuntimeException("not a test case (no '->'): " + line);
        }
        String lhs = line.substring(0, arrow);
        String rhs = line.substring(arrow + 2);

        // LHS: "<id> <op> <operandText...>"
        List<String> lhsTokens = splitWhitespaceLimit(lhs, 3);
        if (lhsTokens.size() < 3) {
            throw new RuntimeException("bad test case (need id op operands): " + line);
        }
        String id = lhsTokens.get(0);
        String operation = lhsTokens.get(1);
        String operandText = lhsTokens.get(2);

        List<String> operands = extractOperands(operandText, 3);
        if (operands.isEmpty()) {
            throw new RuntimeException("missing operand1 in: " + line);
        }

        String rhsTrimmed = RosettaText.trim(rhs);
        List<String> rhsTokens = extractOperands(rhsTrimmed, 1);
        if (rhsTokens.isEmpty()) {
            throw new RuntimeException("missing result in: " + line);
        }
        String resultStr = rhsTokens.get(0);

        // Conditions are unquoted identifiers anywhere on the RHS, lower-cased and
        // intersected with the known set.
        List<String> conditions = new ArrayList<>();
        for (String tok : RosettaText.splitWhitespace(rhsTrimmed)) {
            String low = tok.toLowerCase(Locale.ROOT);
            if (CONDITION_SET.contains(low)) {
                conditions.add(low);
            }
        }

        return new DectestCase(
            line, id, operation,
            operands.get(0),
            operands.size() > 1 ? operands.get(1) : null,
            operands.size() > 2 ? operands.get(2) : null,
            resultStr, conditions, env);
    }

    // ----- Tokenizers -----

    /// Split `s` on whitespace into at most `limit` tokens; the final token
    /// retains any trailing text (including embedded whitespace) verbatim.
    private static List<String> splitWhitespaceLimit(String s, int limit) {
        List<String> result = new ArrayList<>();
        int i = 0;
        int end = s.length();

        while (i < end && result.size() < limit - 1) {
            while (i < end && isWs(s.charAt(i))) {
                i += 1;
            }
            if (i >= end) {
                break;
            }
            int start = i;
            while (i < end && !isWs(s.charAt(i))) {
                i += 1;
            }
            result.add(s.substring(start, i));
        }

        while (i < end && isWs(s.charAt(i))) {
            i += 1;
        }
        if (i < end) {
            result.add(RosettaText.trim(s.substring(i, end)));
        }
        return result;
    }

    /// Extract up to `max` operands from a whitespace-separated string. Tokens
    /// may be single-/double-quoted (with doubled quote as a literal) or bare.
    private static List<String> extractOperands(String text, int max) {
        List<String> result = new ArrayList<>();
        int i = 0;
        int n = text.length();
        while (i < n && result.size() < max) {
            while (i < n && isWs(text.charAt(i))) {
                i += 1;
            }
            if (i >= n) {
                break;
            }
            int[] next = new int[1];
            result.add(parseQuotedToken(text, i, next));
            i = next[0];
        }
        return result;
    }

    /// Parse one token starting at index `start`; returns the unquoted value and
    /// writes the index immediately past it into `nextOut[0]`.
    private static String parseQuotedToken(String s, int start, int[] nextOut) {
        int n = s.length();
        if (start >= n) {
            nextOut[0] = start;
            return "";
        }
        char first = s.charAt(start);

        if (first != '\'' && first != '"') {
            int i = start;
            while (i < n && !isWs(s.charAt(i))) {
                i += 1;
            }
            nextOut[0] = i;
            return s.substring(start, i);
        }

        char quote = first;
        StringBuilder sb = new StringBuilder();
        int i = start + 1;
        while (i < n) {
            char c = s.charAt(i);
            if (c == quote) {
                if (i + 1 < n && s.charAt(i + 1) == quote) {
                    sb.append(quote);
                    i += 2;
                    continue;
                }
                nextOut[0] = i + 1;
                return sb.toString();
            }
            sb.append(c);
            i += 1;
        }
        throw new RuntimeException("unterminated quoted token: " + s.substring(start));
    }

    private static boolean isWs(char c) {
        return c == ' ' || c == '\t' || c == '\r' || c == '\n' || c == '\f' || c == 0x0B;
    }
}
