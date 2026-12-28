// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT
package com.decimal128.java.internal.core.rosetta;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

//
// Rosetta — what this port checks about the shared run set
// (RosettaHarnessAlignmentWorkOrder.md R-2).
//
// The partition itself (every corpus token in exactly one of include / exclude,
// no stale keys, every skip matching a case, file lists matching the corpus
// directories) is checked once, in resources/rosetta/check_rosetta.py, run by
// the resources CI. This port checks the part only it can:
//
//   - the shared data loads, and every include value names a CanonicalOp (the
//     runner fails any included op that has no dispatch arm, R-7);
//   - the scope rules this port's parsers apply themselves agree with the data.
//
class TestRosettaCoverage {

    @Test
    void sharedDataLoads() {
        List<String> errors = RosettaShared.errors();
        assertTrue(errors.isEmpty(), "shared Rosetta data:\n  " + String.join("\n  ", errors));
        for (String src : RosettaShared.MAPPED_SOURCES) {
            assertFalse(RosettaShared.files(src).isEmpty(), "files.index lists no " + src + " files");
            assertFalse(RosettaShared.map(src).include.isEmpty(), src + ".map includes nothing");
        }
    }

    /// DectestParser applies dectest.map's `rounding` and `null-operand` scope
    /// rules itself; they must be exactly the data's. (`precision` is read from
    /// the data by DectestRosetta, fptest `format` by FptestParser, Intel
    /// `prefix` via the include map.)
    @Test
    void dectestScopeMatchesParser() {
        var scope = RosettaShared.dectest().scope;

        List<String> gdas = List.of("ceiling", "down", "floor", "half_down", "half_even", "half_up", "up", "05up");
        Set<String> parserRuns = new TreeSet<>();
        for (String mode : gdas) {
            if (DectestParser.roundingFromDectestName(mode) != null) {
                parserRuns.add(mode);
            }
        }
        Set<String> listed = new TreeSet<>(Arrays.asList(scope.getOrDefault("rounding", "").split(",")));
        assertEquals(parserRuns, listed, "dectest.map rounding vs the parser's");

        assertEquals("#", scope.get("null-operand"), "dectest.map null-operand is not '#', which the parser drops");
        assertTrue(DectestParser.parseLines(List.of("rounding: half_even", "t1 add # 1 -> NaN"), "").isEmpty(),
                "the parser no longer drops a bare '#' operand");

        assertEquals("34", scope.get("precision"), "dectest.map precision is not 34");
    }
}
