// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core.rosetta;

import static com.decimal128.java.internal.core.Round.ROUND_TIES_TO_AWAY;
import static com.decimal128.java.internal.core.Round.ROUND_TIES_TO_EVEN;
import static com.decimal128.java.internal.core.Round.ROUND_TOWARD_NEGATIVE;
import static com.decimal128.java.internal.core.Round.ROUND_TOWARD_POSITIVE;
import static com.decimal128.java.internal.core.Round.ROUND_TOWARD_ZERO;
import static com.decimal128.java.internal.core.Round.ROUND_AWAY_FROM_ZERO;
import static com.decimal128.java.internal.core.Round.ROUND_05_UP;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

//
// Parses a dectest file (or any sequence of dectest lines) into DectestCase
// values. Directive lines (`key: value`) update a running DectestEnv. Test lines
// (containing `->`) are parsed against the current env and emitted in order.
//
// Cases under a directive selecting an unsupported rounding mode (up/05up/
// half_down) are silently dropped (env.isValid() is false). Cases whose operand
// strings contain a bare `#` (an "any encoding" placeholder) are also dropped.
//
final class DectestParser {

    private DectestParser() {
    }

    /// Parse a whole file's contents.
    static List<DectestCase> parse(String input) {
        return parse(input, "");
    }

    static List<DectestCase> parse(String input, String opName) {
        return parseLines(RosettaText.splitLines(input), opName);
    }

    /// Parse an explicit array of lines.
    static List<DectestCase> parseLines(List<String> lines, String opName) {
        DectestEnv env = new DectestEnv();
        List<DectestCase> out = new ArrayList<>();

        for (String line : lines) {
            String raw = RosettaText.trim(stripComment(line));
            if (raw.isEmpty()) {
                continue;
            }

            // Directive?  ("key: value", and not a test case)
            if (raw.contains(":") && !raw.contains("->")) {
                env = applyDirective(env, raw);
                continue;
            }

            // Test case?
            if (env.isValid() && raw.contains("->")) {
                DectestCase c = DectestCase.parse(raw, env);

                // Drop encoding-placeholder cases.
                if ("#".equals(c.operand1Str)) {
                    continue;
                }
                if ("#".equals(c.operand2Str)) {
                    continue;
                }
                if ("#".equals(c.operand3Str)) {
                    continue;
                }

                if (opName.isEmpty() || c.operation.equals(opName)) {
                    out.add(c);
                }
            }
            // Anything else: ignored.
        }
        return out;
    }

    // ----- Directives -----

    private static DectestEnv applyDirective(DectestEnv env, String line) {
        int colon = line.indexOf(':');
        if (colon < 0) {
            return env;
        }
        String key = RosettaText.trim(line.substring(0, colon)).toLowerCase(Locale.ROOT);
        String value = RosettaText.trim(line.substring(colon + 1)).toLowerCase(Locale.ROOT);

        DectestEnv next = env.copy();
        switch (key) {
            case "extended":
                next.extended = value.equals("1");
                break;
            case "clamp":
                next.clamp = value.equals("1");
                break;
            case "precision":
                next.precision = parseIntOrKeep(value, next.precision);
                break;
            case "maxexponent":
                next.maxExp = parseIntOrKeep(value, next.maxExp);
                break;
            case "minexponent":
                next.minExp = parseIntOrKeep(value, next.minExp);
                break;
            case "rounding":
                next.rounding = roundingFromDectestName(value);
                break;
            default:
                break;  // unknown directive: ignore
        }
        return next;
    }

    private static int parseIntOrKeep(String value, int fallback) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    /// Map a dectest rounding-mode name to a ROUND_ code, or null for modes the
    /// library doesn't implement (the parser uses null to skip later cases).
    static Integer roundingFromDectestName(String name) {
        switch (name.toLowerCase(Locale.ROOT)) {
            case "half_even":
                return ROUND_TIES_TO_EVEN;
            case "half_up":
                return ROUND_TIES_TO_AWAY;
            case "ceiling":
                return ROUND_TOWARD_POSITIVE;
            case "floor":
                return ROUND_TOWARD_NEGATIVE;
            case "down":
                return ROUND_TOWARD_ZERO;
            case "up":
                return ROUND_AWAY_FROM_ZERO;
            case "05up":
                return ROUND_05_UP;
            case "half_down":
                return null;
            default:
                throw new RuntimeException("unsupported dectest rounding mode: '" + name + "'");
        }
    }

    /// Strip a trailing `--` comment, if any: the leftmost `--` outside a single- or
    /// double-quoted operand (dqbas504 toSci '--1', dqbas555 toSci '1E--1';
    /// RosettaHarnessAlignmentWorkOrder.md Phase 4). A doubled quote toggles twice.
    private static String stripComment(String line) {
        char quote = 0;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (quote == 0) {
                if (c == '\'' || c == '"') {
                    quote = c;
                } else if (c == '-' && i + 1 < line.length() && line.charAt(i + 1) == '-') {
                    return line.substring(0, i);
                }
            } else if (c == quote) {
                quote = 0;
            }
        }
        return line;
    }
}
