// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core.rosetta;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

//
// Rosetta — test entry points the native-converted and inline-case tests
// delegate to, so execution flows through the one Rosetta core. Each builds the
// canonical cases and asserts they all pass the runner.
//
final class RosettaShim {

    private RosettaShim() {
    }

    /// Run the given cases through the Rosetta core and assert zero failures,
    /// printing the (capped) diagnostics on failure.
    static void assertParity(List<RosettaCase> cases, String label) {
        RosettaRunner.Outcome out = RosettaRunner.run(cases);
        if (!out.failures.isEmpty()) {
            System.out.println("=== " + label + ": " + out.failed + " Rosetta failures ===");
            for (String f : out.failures) {
                System.out.println(f);
            }
        }
        assertEquals(0, out.failed, label + ": " + out.failed + " failures under Rosetta");
    }

    private static List<RosettaCase> casesFromNative(List<String> lines) {
        List<RosettaCase> out = new ArrayList<>();
        for (String line : lines) {
            RosettaCase tc = NativeParser.parseLine(line);
            if (tc != null) {
                out.add(tc);
            }
        }
        return out;
    }

    // ----- native -----

    /// Run native cases through the Rosetta core and assert zero failures. Native
    /// is stricter than assertParity on skips: it has no skip filters, so a
    /// skipped case is a failure. (An unwired op can no longer occur — the
    /// dispatch switch is exhaustive over CanonicalOp.)
    private static void assertNative(List<RosettaCase> cases, String label) {
        assertNative(cases, RosettaRunner.run(cases), label);
    }

    private static void assertNative(List<RosettaCase> cases, RosettaRunner.Outcome out, String label) {
        if (!out.failures.isEmpty()) {
            System.out.println("=== " + label + ": " + out.failed + " Rosetta failures ===");
            for (String f : out.failures) {
                System.out.println(f);
            }
        }
        assertEquals(0, out.skipped, label + ": " + out.skipped + " cases skipped (native has no skip filters)");
        assertEquals(0, out.failed, label + ": " + out.failed + " failures under Rosetta");
    }

    /// Single-case debugging: parse one native line, dispatch, reconcile, assert.
    static void assertOne(String line) {
        RosettaCase tc = NativeParser.parseLine(line);
        if (tc == null) {
            assertTrue(false, "native assertOne: blank/comment line — nothing to run: '" + line + "'");
            return;
        }
        assertNative(List.of(tc), "native assertOne");
    }

    /// Run hand-written native lines (the inline-case path).
    static void nativeLines(List<String> lines) {
        assertNative(casesFromNative(lines), "native inline");
    }

    /// Run a native resource file (e.g. add.txt under resources/native/): every
    /// active line is a case, every case runs and passes (no skips), and the
    /// per-file counts are printed.
    static void native_(String fileName) {
        String text = TestResource.loadString(fileName, TestResource.NATIVE);
        List<RosettaCase> cases = NativeParser.rosettaCases(fileName, text);
        int active = NativeParser.activeLines(text);
        RosettaRunner.Outcome out = RosettaRunner.run(cases);
        System.out.println("=== native core " + fileName + ": " + cases.size() + " cases (" + active
            + " active lines), " + out.passed + " passed, " + out.failed + " failed, " + out.skipped
            + " skipped ===");
        if (!out.failedByOp.isEmpty()) {
            System.out.println("    failed by op: " + out.failedByOp);
        }
        assertEquals(active, cases.size(), "native " + fileName + ": cases != active lines");
        assertEquals(active, out.passed + out.failed + out.skipped, "native " + fileName + ": cases lost in the run");
        assertNative(cases, out, "native " + fileName);
    }
}
