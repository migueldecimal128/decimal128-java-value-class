// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT
package com.decimal128.java.internal.core.rosetta;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Map;
import java.util.TreeMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

//
// One runner over the shared run set (RosettaHarnessAlignmentWorkOrder.md): the
// body of each per-source and per-native-file test, for the core runner
// (RosettaRunner) and the wrapper runner (WrapperRosetta).
//
final class RosettaRun {

    private RosettaRun() {
    }

    static final String CORE = "core";
    static final String WRAPPER = "wrapper";

    /// The cases one runner runs from one corpus file.
    static List<RosettaCase> cases(String source, String file, Set<String> excluding) {
        return switch (source) {
            case "dectest" -> DectestRosetta.rosettaCases(file, excluding);
            case "fptest" -> FptestParser.rosettaCases(TestResource.loadString(file, TestResource.FPTEST), excluding);
            case "intel" -> IntelRosetta.rosettaCases(file, excluding);
            case "native" -> {
                // runner.exclude names native ops by canonical op name.
                List<RosettaCase> all = new ArrayList<>(
                        NativeParser.rosettaCases(file, TestResource.loadString(file, TestResource.NATIVE)));
                all.removeIf(tc -> excluding.contains(tc.canonicalOp().name()));
                yield all;
            }
            default -> throw new IllegalArgumentException("unknown Rosetta source '" + source + "'");
        };
    }

    /// dectest, fptest, Intel or cairo: every file in files.index, then the source total.
    static void source(String runner, String source) {
        Set<String> excluded = RosettaShared.excludedTokens(runner, source);
        RosettaReport report = new RosettaReport(runner, source);
        for (String file : RosettaShared.files(source)) {
            runFile(runner, source, file, excluded, report);
        }
        report.finish();
        report.assertClean();
    }

    /// One native file (a parameterized test runs them in parallel).
    static void nativeFile(String runner, String file) {
        RosettaReport report = new RosettaReport(runner, "native");
        runFile(runner, "native", file, RosettaShared.excludedTokens(runner, "native"), report);
        report.assertClean();
    }

    /// The native files this runner runs (native.index minus native.exclude)
    /// are exactly expected.tsv's native rows for it; prints the exclusions.
    static void nativeSelection(String runner) {
        NativeCorpus.Selection sel = NativeCorpus.selection(runner);
        NativeCorpus.report(runner, sel);
        RosettaReport report = new RosettaReport(runner, "native");
        report.checkRows(new HashSet<>(sel.run));
        report.assertSelection();
    }

    /// Cairo lines are parsed and run in batches of this many, so a large file
    /// (the biggest has 402,130 cases) never sits in the test heap whole.
    private static final int CAIRO_BATCH = 8192;

    /// One cairo file, read from the submodule in place (resources.dir) a batch
    /// at a time, its counts reported as the file's.
    private static void runCairoFile(String runner, String file, Set<String> excluded, RosettaReport report) {
        Path path = Path.of(System.getProperty("resources.dir"), "rosetta", "cairo", file);
        int passed = 0;
        int skipped = 0;
        int failed = 0;
        Map<String, Integer> reasons = new TreeMap<>();
        List<String> failures = new ArrayList<>();
        try (BufferedReader in = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            List<String> lines = new ArrayList<>(CAIRO_BATCH);
            boolean more = true;
            while (more) {
                String line = in.readLine();
                more = line != null;
                if (more) {
                    lines.add(line);
                }
                if (lines.size() == CAIRO_BATCH || (!more && !lines.isEmpty())) {
                    List<RosettaCase> cases = FptestParser.rosettaCases(lines, excluded, Source.CAIRO);
                    if (runner.equals(CORE)) {
                        RosettaRunner.Outcome out = RosettaRunner.run(cases);
                        passed += out.passed;
                        skipped += out.skipped;
                        failed += out.failed;
                        out.skipReasons.forEach((k, v) -> reasons.merge(k, v, Integer::sum));
                        failures.addAll(out.failures);
                    } else {
                        WrapperRosetta.Outcome out = WrapperRosetta.run(cases);
                        passed += out.passed;
                        skipped += out.skipped;
                        failed += out.failed;
                        out.skipReasons.forEach((k, v) -> reasons.merge(k, v, Integer::sum));
                        failures.addAll(out.failures);
                    }
                    lines.clear();
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException("failed reading " + path, e);
        }
        printFailures(runner, "cairo", file, failed, failures.subList(0, Math.min(failures.size(), 40)));
        report.file(file, passed, skipped, failed, reasons);
    }

    private static void runFile(String runner, String source, String file, Set<String> excluded,
            RosettaReport report) {
        if (source.equals("cairo")) {
            runCairoFile(runner, file, excluded, report);
            return;
        }
        List<RosettaCase> cases = cases(source, file, excluded);
        if (runner.equals(CORE)) {
            RosettaRunner.Outcome out = RosettaRunner.run(cases);
            printFailures(runner, source, file, out.failed, out.failures);
            report.file(file, out.passed, out.skipped, out.failed, out.skipReasons);
        } else {
            WrapperRosetta.Outcome out = WrapperRosetta.run(cases);
            printFailures(runner, source, file, out.failed, out.failures);
            report.file(file, out.passed, out.skipped, out.failed, out.skipReasons);
        }
    }

    private static void printFailures(String runner, String source, String file, int failed, List<String> failures) {
        if (failures.isEmpty()) {
            return;
        }
        System.out.println("=== " + runner + " " + source + " " + file + " failures (" + failed + " total) ===");
        for (String f : failures) {
            System.out.println(f);
        }
    }
}
