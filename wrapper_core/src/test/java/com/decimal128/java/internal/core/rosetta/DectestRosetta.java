// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core.rosetta;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

//
// Rosetta — dectest → RosettaCase adapter (Rosetta.md §5).
//
// Reuses DectestParser/DectestCase and maps each case to a canonical
// RosettaCase. Two Rosetta filters are added here: the parse-time PRECISION
// vector filter (only precision-34 blocks survive) and the operator partition (a
// case survives iff its operation, lower-cased, is an include key of
// resources/rosetta/dectest.map).
//
final class DectestRosetta {

    private DectestRosetta() {
    }

    /// Parse every dectest corpus file (files.index) and emit canonical cases for
    /// the included, precision-34 vectors.
    static List<RosettaCase> rosettaCases() {
        List<RosettaCase> out = new ArrayList<>();
        for (String file : RosettaShared.files("dectest")) {
            out.addAll(rosettaCases(file, Set.of()));
        }
        return out;
    }

    /// One corpus file's cases, minus the operator tokens in `excluding` (a
    /// runner's runner.exclude entries).
    static List<RosettaCase> rosettaCases(String file, Set<String> excluding) {
        String text = TestResource.loadString(file, TestResource.DECTEST);
        List<RosettaCase> out = new ArrayList<>();
        for (DectestCase c : DectestParser.parse(text)) {
            if (excluding.contains(c.operation.toLowerCase(Locale.ROOT))) {
                continue;
            }
            RosettaCase tc = toRosettaCase(c);
            if (tc != null) {
                out.add(tc);
            }
        }
        return out;
    }

    /// Map one DectestCase to a RosettaCase, or null if it is outside the
    /// dectest.map `precision` scope or its operation is not included. Tokens
    /// match lower-cased. (The parser itself applies the `rounding` and
    /// `null-operand` scope rules; TestRosettaCoverage checks that they agree
    /// with dectest.map.)
    static RosettaCase toRosettaCase(DectestCase c) {
        RosettaShared.SourceMap map = RosettaShared.dectest();
        String precision = map.scope.get("precision");
        if (precision == null || c.env.precision != Integer.parseInt(precision)) {
            return null;
        }
        CanonicalOp canonical = map.include.get(c.operation.toLowerCase(Locale.ROOT));
        if (canonical == null) {
            return null;
        }
        Integer rounding = c.env.rounding;
        if (rounding == null) {
            return null;
        }
        List<String> operands = new ArrayList<>();
        operands.add(c.operand1Str);
        if (c.operand2Str != null) {
            operands.add(c.operand2Str);
        }
        if (c.operand3Str != null) {
            operands.add(c.operand3Str);
        }
        return new RosettaCase(
            Source.DECTEST,
            c.text,
            canonical,
            operands,
            c.resultStr,
            c.makeExpectedFlags().exceptionLetters(),
            RosettaRender.roundName(rounding),
            null);
    }
}
