// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT
package com.decimal128.java.internal.core.rosetta;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

//
// Rosetta — the shared report and count check (RosettaHarnessAlignmentWorkOrder.md
// R-3, R-4).
//
// Each runner runs one test per source, and one per native file (native is most
// of the vectors, so its files run in parallel). Each prints, per file and
// (except native) once for the source:
//
//   ROSETTA <port> <runner> <source> <file> cases=<n> passed=<n> skipped=<n> failed=<n>
//   ROSETTA <port> <runner> <source> TOTAL cases=<n> passed=<n> skipped=<n> failed=<n>
//   ROSETTA-SKIP <port> <runner> <source> <count> <reason-tag>
//
// and checks each file against its expected.tsv row: cases and skipped must be
// exactly the expected values, and no case may fail. A file run without a row,
// or a row of this runner and source never run, is a mismatch too.
//
final class RosettaReport {

    private final String runner;
    private final String source;
    private final List<String> mismatches = new ArrayList<>();
    private final Set<String> reported = new HashSet<>();
    private final Map<String, Integer> skipReasons = new TreeMap<>();
    private int cases;
    private int passed;
    private int skipped;
    private int failed;

    RosettaReport(String runner, String source) {
        this.runner = runner;
        this.source = source;
    }

    private String prefix() {
        return "ROSETTA " + RosettaShared.PORT + " " + runner + " " + source;
    }

    /// Print one report line. With ROSETTA_REPORT_DIR set (CI), the line is
    /// appended to <dir>/<port>-<runner>-<source>.txt instead of going to
    /// stdout: opened, written whole and closed, so that runners in parallel
    /// never split a line. The CI step prints the totals and problems from
    /// those files.
    private void emit(String line) {
        String dir = System.getenv("ROSETTA_REPORT_DIR");
        if (dir != null && !dir.isEmpty()) {
            Path path = Path.of(dir, RosettaShared.PORT + "-" + runner + "-" + source + ".txt");
            try {
                Files.write(path, (line + "\n").getBytes(StandardCharsets.UTF_8),
                        StandardOpenOption.CREATE, StandardOpenOption.WRITE, StandardOpenOption.APPEND);
                return;
            } catch (IOException e) {
                System.err.println("rosetta: cannot append to " + path);
            }
        }
        System.out.println(line);
    }

    private static String counts(int c, int p, int s, int f) {
        return "cases=" + c + " passed=" + p + " skipped=" + s + " failed=" + f;
    }

    /// Record and print one file's outcome, and check it against expected.tsv.
    void file(String file, int p, int s, int f, Map<String, Integer> reasons) {
        int c = p + s + f;
        emit(prefix() + " " + file + " " + counts(c, p, s, f));
        cases += c;
        passed += p;
        skipped += s;
        failed += f;
        reasons.forEach((tag, n) -> skipReasons.merge(tag, n, Integer::sum));
        reported.add(file);
        RosettaShared.Expected want = RosettaShared.expected(runner, source, file);
        if (want == null) {
            mismatches.add(file + ": ran, but expected.tsv has no " + RosettaShared.PORT + " " + runner + " "
                    + source + " row");
        } else if (want.cases() != c || want.skipped() != s) {
            mismatches.add(file + ": cases=" + c + " skipped=" + s + ", expected cases=" + want.cases()
                    + " skipped=" + want.skipped());
        }
    }

    /// Print the source total and its skip reasons; every expected row of this
    /// runner and source must have been reported.
    void finish() {
        emit(prefix() + " TOTAL " + counts(cases, passed, skipped, failed));
        skipReasons.forEach((tag, n) -> emit(
                "ROSETTA-SKIP " + RosettaShared.PORT + " " + runner + " " + source + " " + n + " " + tag));
        checkRows(reported);
    }

    /// Every expected.tsv row of this runner and source is in `files`, and each
    /// of `files` has a row.
    void checkRows(Set<String> files) {
        for (String f : files) {
            if (RosettaShared.expected(runner, source, f) == null) {
                mismatches.add(f + ": selected, but expected.tsv has no " + RosettaShared.PORT + " " + runner + " "
                        + source + " row");
            }
        }
        String want = runner + "\t" + source + "\t";
        int rows = 0;
        for (String key : RosettaShared.expectedKeys()) {
            if (key.startsWith(want)) {
                rows += 1;
                String f = key.substring(want.length());
                if (!files.contains(f)) {
                    mismatches.add("expected.tsv row never run: " + runner + " " + source + " " + f);
                }
            }
        }
        if (rows == 0) {
            mismatches.add("expected.tsv has no " + RosettaShared.PORT + " " + runner + " " + source + " rows");
        }
    }

    private void printMismatches() {
        for (String m : mismatches) {
            emit("ROSETTA-MISMATCH " + RosettaShared.PORT + " " + runner + " " + source + " " + m);
        }
    }

    /// The test-side verdict: cases ran, no failures, no count mismatches.
    void assertClean() {
        printMismatches();
        assertTrue(cases > 0, runner + " " + source + ": no Rosetta cases ran");
        assertEquals(0, failed, runner + " " + source + ": " + failed + " Rosetta cases failed");
        assertTrue(mismatches.isEmpty(), runner + " " + source + ": " + mismatches.size()
                + " file(s) differ from expected.tsv (see ROSETTA-MISMATCH)");
    }

    /// The verdict for a selection-only check (no cases run).
    void assertSelection() {
        printMismatches();
        assertTrue(mismatches.isEmpty(),
                runner + " " + source + ": the selected files differ from expected.tsv (see ROSETTA-MISMATCH)");
    }
}
