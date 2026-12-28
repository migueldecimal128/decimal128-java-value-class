// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core.rosetta;

import static com.decimal128.java.internal.primitive.Verify.demand;

import java.util.ArrayList;
import java.util.List;

//
// Rosetta — the native dialect (the 4th Source; Rosetta.md §12).
//
// A native line IS a printed RosettaCase, in canonical order:
//
//     <canonicalOp> <ROUNDING> <op1> [op2 [op3]] -> <result> [flags]
//
// canonicalOp is a canonical NAME directly (no stage-1 map — born canonical);
// rounding is Round's SCREAMING_SNAKE name; operands/result are decimal strings
// with Q/S, #DPD, [hex] BID available; flags are the canonical xuozi letters.
// Blank lines and `//` comment lines are ignored.
//
final class NativeParser {

    private NativeParser() {
    }

    /// Parse one native line into a RosettaCase, or null for a blank/`//` comment
    /// line. A non-blank but malformed line is a loud authoring error.
    static RosettaCase parseLine(String line) {
        String trimmed = RosettaText.trim(line);
        if (trimmed.isEmpty() || RosettaText.hasPrefix(trimmed, "//")) {
            return null;
        }

        List<String> tokens = RosettaText.splitWhitespace(trimmed);
        int arrow = RosettaText.indexOf(tokens, "->");
        demand("native: missing '->' in line: '" + line + "'", arrow >= 0);
        // op rounding op1 [op2 op3] -> result [flags]
        demand("native: need <op> <rounding> <op1...> before '->': '" + line + "'", arrow >= 3);
        CanonicalOp canonicalOp = CanonicalOp.byName(tokens.get(0));
        demand("native: unknown canonical op '" + tokens.get(0) + "' in line: '" + line + "'",
            canonicalOp != null);
        String rounding = tokens.get(1);
        List<String> operands = new ArrayList<>();
        int k = 2;
        while (k < arrow) {
            operands.add(tokens.get(k));
            k += 1;
        }
        demand("native: missing result after '->': '" + line + "'", arrow + 1 < tokens.size());
        String resultStr = tokens.get(arrow + 1);
        String flags = arrow + 2 < tokens.size() ? tokens.get(arrow + 2) : "";

        return new RosettaCase(
            Source.NATIVE,
            trimmed,
            canonicalOp,
            operands,
            resultStr,
            RosettaRender.flagLetters(flags),
            rounding,
            null);
    }

    /// Parse a whole native resource file's text into canonical cases, dropping
    /// blank/comment lines. Each case's text is prefixed `file:line: ` for
    /// diagnostics; a malformed line or an unknown op fails with its `file:line`,
    /// so no line is ever dropped silently.
    static List<RosettaCase> rosettaCases(String file, String fileText) {
        List<RosettaCase> out = new ArrayList<>();
        List<String> lines = RosettaText.splitLines(fileText);
        for (int i = 0; i < lines.size(); i++) {
            String where = file + ":" + (i + 1);
            RosettaCase tc;
            try {
                tc = parseLine(lines.get(i));
            } catch (RuntimeException | AssertionError e) {
                throw new AssertionError(where + ": " + e.getMessage(), e);
            }
            if (tc != null) {
                out.add(new RosettaCase(tc.source(), where + ": " + tc.text(), tc.canonicalOp(), tc.operands(),
                    tc.resultStr(), tc.expectedFlags(), tc.rounding(), tc.traps()));
            }
        }
        return out;
    }

    /// The file's active lines (not blank, not a `//` comment), counted without
    /// the parser: each runner checks its case count against this.
    static int activeLines(String fileText) {
        int n = 0;
        for (String line : fileText.split("\n", -1)) {
            String t = line.strip();
            if (!t.isEmpty() && !t.startsWith("//")) {
                n += 1;
            }
        }
        return n;
    }
}
