// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core.rosetta;

import static com.decimal128.java.internal.core.Round.ROUND_TIES_TO_AWAY;
import static com.decimal128.java.internal.core.Round.ROUND_TIES_TO_EVEN;
import static com.decimal128.java.internal.core.Round.ROUND_TOWARD_NEGATIVE;
import static com.decimal128.java.internal.core.Round.ROUND_TOWARD_POSITIVE;
import static com.decimal128.java.internal.core.Round.ROUND_TOWARD_ZERO;
import static com.decimal128.java.internal.primitive.Verify.impossible;

import java.util.ArrayList;
import java.util.List;

//
// Rosetta — fptest parser (Rosetta.md §5).
//
// One parsed fptest line, kept verbatim. Line shape:
//
//     <format><op> <round> [<traps>] <op1> [<op2>] -> <result> [<exceptions>]
//
// The `traps` column (xuozi letters) marks which exceptions are trap-enabled for
// this vector — input metadata for the trap un-wrap step, NOT the signaled
// exceptions. The format pre-filter (d128 only) and the operator include map
// live in resources/rosetta/fptest.map.
//
final class FptestParser {

    private FptestParser() {
    }

    static final class FptestLine {
        /// FPTEST or CAIRO: the two share this line syntax. The source picks the
        /// map (fptest.map / cairo.map) and the rounding-token dialect.
        final Source source;
        final String fptestStr;
        final String format;
        final String op;
        final String round;
        final String traps;
        final List<String> operands;
        final String result;
        final String exceptions;

        FptestLine(Source source, String fptestStr, String format, String op, String round, String traps,
                List<String> operands, String result, String exceptions) {
            this.source = source;
            this.fptestStr = fptestStr;
            this.format = format;
            this.op = op;
            this.round = round;
            this.traps = traps;
            this.operands = operands;
            this.result = result;
            this.exceptions = exceptions;
        }

        int roundingDirection() {
            switch (round) {
                case "=0":
                    return ROUND_TIES_TO_EVEN;
                case "=^":
                    return ROUND_TIES_TO_AWAY;
                case ">":
                    return ROUND_TOWARD_POSITIVE;
                case "<":
                    return ROUND_TOWARD_NEGATIVE;
                case "0":
                    return ROUND_TOWARD_ZERO;
                case "h>":
                    // Cairo spells ties-to-away `h>`; fptest has no such token.
                    if (source == Source.CAIRO) {
                        return ROUND_TIES_TO_AWAY;
                    }
                    throw impossible("what is '" + round + "' ?");
                default:
                    throw impossible("what is '" + round + "' ?");
            }
        }

        /// Map this line to a canonical RosettaCase, or null if out of scope: a
        /// non-d128 format (the coarse width pre-filter) or an operator not in the
        /// include map. Operand/result strings kept verbatim; the signaled-
        /// exceptions column renders to the canonical flag string and the trap
        /// column (if any) is carried for the runner's un-wrap step.
        RosettaCase toRosettaCase() {
            RosettaShared.SourceMap map = RosettaShared.map(source.label());
            if (!format.equals(map.scope.get("format"))) {
                return null;
            }
            CanonicalOp canonical = map.include.get(op);
            if (canonical == null) {
                return null;
            }
            return new RosettaCase(
                source,
                fptestStr,
                canonical,
                operands,
                result,
                RosettaRender.flagLetters(exceptions),
                RosettaRender.roundName(roundingDirection()),
                traps.isEmpty() ? null : traps);
        }
    }

    /// Parse a single fptest line, or null if it is not a d128/d64 case (comment,
    /// blank, or other format).
    static FptestLine parseLine(String fptestStr) {
        return parseLine(fptestStr, Source.FPTEST);
    }

    /// As above, for `source` (FPTEST or CAIRO).
    static FptestLine parseLine(String fptestStr, Source source) {
        List<String> tokens = RosettaText.splitWhitespace(fptestStr);
        if (tokens.isEmpty()) {
            return null;
        }
        String tokens0 = tokens.get(0);
        boolean isDecimal128 = RosettaText.hasPrefix(tokens0, "d128");
        boolean isDecimal64 = RosettaText.hasPrefix(tokens0, "d64");
        if (!isDecimal128 && !isDecimal64) {
            return null;
        }
        int prefixLen = isDecimal64 ? 3 : 4;
        String format = RosettaText.take(tokens0, prefixLen);
        String op = RosettaText.drop(tokens0, prefixLen);
        String round = tokens.get(1);

        int i = 2;
        String traps;
        if (isTrappedException(tokens.get(2))) {
            traps = tokens.get(2);
            i += 1;
        } else {
            traps = "";
        }

        List<String> operands = new ArrayList<>();
        while (!tokens.get(i).equals("->")) {
            operands.add(tokens.get(i));
            i += 1;
        }
        i += 1;
        String result = tokens.get(i);
        i += 1;

        String exceptions = i < tokens.size() ? tokens.get(i) : "";

        return new FptestLine(source, fptestStr, format, op, round, traps, operands, result, exceptions);
    }

    private static boolean isTrappedException(String str) {
        if (str.isEmpty()) {
            return false;
        }
        return RosettaText.allCharsIn(str, "xuozi");
    }

    /// Parse a whole fptest file's text into canonical cases, dropping
    /// out-of-scope lines.
    static List<RosettaCase> rosettaCases(String fileText) {
        return rosettaCases(fileText, java.util.Set.of());
    }

    /// As above, minus the operator tokens in `excluding` (a runner's
    /// runner.exclude entries).
    static List<RosettaCase> rosettaCases(String fileText, java.util.Set<String> excluding) {
        return rosettaCases(RosettaText.splitLines(fileText), excluding, Source.FPTEST);
    }

    /// The cases of `lines` for `source` (FPTEST or CAIRO), minus the operator
    /// tokens in `excluding`.
    static List<RosettaCase> rosettaCases(List<String> lines, java.util.Set<String> excluding, Source source) {
        List<RosettaCase> out = new ArrayList<>();
        for (String line : lines) {
            FptestLine fl = parseLine(line, source);
            if (fl != null && !excluding.contains(fl.op)) {
                RosettaCase tc = fl.toRosettaCase();
                if (tc != null) {
                    out.add(tc);
                }
            }
        }
        return out;
    }
}
