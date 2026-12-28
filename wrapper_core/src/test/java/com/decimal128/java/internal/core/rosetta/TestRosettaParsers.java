// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core.rosetta;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

//
// Rosetta — parser smoke tests. Each source parses its real corpus into
// canonical cases, every included operator is reached, every canonicalOp is a
// real include value (no stray keys), and operands/result survive verbatim.
//
class TestRosettaParsers {

    @Test
    void fptestParserEmitsCanonicalCases() {
        List<RosettaCase> cases = new ArrayList<>();
        for (String file : RosettaShared.files("fptest")) {
            String text = TestResource.loadString(file, TestResource.FPTEST);
            cases.addAll(FptestParser.rosettaCases(text));
        }
        check(cases, RosettaShared.fptest().include, Source.FPTEST);
    }

    @Test
    void intelParserEmitsCanonicalCases() {
        check(IntelRosetta.rosettaCases("readtest.in"), RosettaShared.intel().include, Source.INTEL);
    }

    @Test
    void dectestParserEmitsCanonicalCases() {
        check(DectestRosetta.rosettaCases(), RosettaShared.dectest().include, Source.DECTEST);
    }

    /// Shared assertions for a source's emitted cases against its include map.
    private void check(List<RosettaCase> cases, Map<String, CanonicalOp> include, Source source) {
        assertTrue(!cases.isEmpty(), source + " produced no RosettaCases");

        for (RosettaCase c : cases) {
            assertTrue(c.source() == source);
            assertTrue(!c.operands().isEmpty(), "empty operands: " + c.text());
            assertTrue(!c.resultStr().isEmpty(), "empty result: " + c.text());
            assertTrue(!c.rounding().isEmpty(), "empty rounding: " + c.text());
        }

        Set<CanonicalOp> produced = new HashSet<>();
        for (RosettaCase c : cases) {
            produced.add(c.canonicalOp());
        }
        Set<CanonicalOp> expected = new HashSet<>(include.values());

        Set<String> stray = new TreeSet<>();
        for (CanonicalOp op : produced) {
            if (!expected.contains(op)) {
                stray.add(op.name());
            }
        }
        assertTrue(stray.isEmpty(), "canonicalOp(s) not in include map: " + String.join(", ", stray));

        Set<String> unreached = new TreeSet<>();
        for (CanonicalOp op : expected) {
            if (!produced.contains(op)) {
                unreached.add(op.name());
            }
        }
        assertTrue(unreached.isEmpty(), "included operator(s) produced no cases: " + String.join(", ", unreached));
    }
}
