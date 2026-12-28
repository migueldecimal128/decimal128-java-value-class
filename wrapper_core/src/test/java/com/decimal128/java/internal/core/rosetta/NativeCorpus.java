// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core.rosetta;

import java.util.ArrayList;
import java.util.List;

//
// The native corpus files a Rosetta runner runs: every file in
// resources/rosetta/native.index, minus this port's lines in
// resources/rosetta/native.exclude (NativeCorpusExclusionWorkOrder.md). Ports
// never list native/ themselves, so excluding or re-enabling a file is a change
// in decimal128-resources only.
//
// native.exclude lines: `<port>[:<runner>] <file> <reason>`, `#` comments. A
// line without a runner applies to every runner of the port. Errors (D-4): an
// exclusion of ours naming a file not in the index, an exclusion with no reason,
// an index entry with no file on disk. Mirrors the Swift reference
// (Tests/Decimal128Tests/rosetta/NativeCorpus.swift).
//
final class NativeCorpus {

    private NativeCorpus() {
    }

    static final String PORT = "java";

    record Exclusion(String file, String reason) {
    }

    static final class Selection {
        final List<String> run = new ArrayList<>();
        final List<Exclusion> excluded = new ArrayList<>();
    }

    static final class NativeCorpusException extends RuntimeException {
        NativeCorpusException(String message) {
            super(message);
        }
    }

    private record Line(int number, String text) {
    }

    /// Lines that are not blank or `#` comments, trimmed, with 1-based numbers.
    private static List<Line> contentLines(String text) {
        List<Line> out = new ArrayList<>();
        String[] raw = text.split("\n", -1);
        for (int i = 0; i < raw.length; i++) {
            String t = raw[i].strip();
            if (t.isEmpty() || t.startsWith("#")) {
                continue;
            }
            out.add(new Line(i + 1, t));
        }
        return out;
    }

    /// The selection for port/runner from the two files' text. Pure: no
    /// classpath access.
    static Selection select(String index, String exclude, String port, String runner) {
        List<String> files = new ArrayList<>();
        for (Line l : contentLines(index)) {
            files.add(l.text());
        }
        Selection sel = new Selection();
        List<String> excluded = new ArrayList<>();
        for (Line l : contentLines(exclude)) {
            String[] fields = l.text().split("[ \t]+", 3);
            String scope = fields[0];
            int colon = scope.indexOf(':');
            String linePort = (colon < 0) ? scope : scope.substring(0, colon);
            String lineRunner = (colon < 0) ? "" : scope.substring(colon + 1);
            if (!linePort.equals(port) || (!lineRunner.isEmpty() && !lineRunner.equals(runner))) {
                continue; // another port's or another runner's line
            }
            if ((fields.length < 3) || fields[2].isBlank()) {
                throw new NativeCorpusException("native.exclude:" + l.number() + ": exclusion has no reason");
            }
            if (!files.contains(fields[1])) {
                throw new NativeCorpusException("native.exclude:" + l.number() + ": " + fields[1]
                        + " is not in native.index (stale exclusion)");
            }
            if (!excluded.contains(fields[1])) {
                excluded.add(fields[1]);
                sel.excluded.add(new Exclusion(fields[1], fields[2].strip()));
            }
        }
        for (String f : files) {
            if (!excluded.contains(f)) {
                sel.run.add(f);
            }
        }
        return sel;
    }

    /// The selection for one of this port's runners ("core" or "wrapper"), read
    /// from the test classpath; also checks that every indexed file exists.
    static Selection selection(String runner) {
        Selection sel = select(TestResource.loadRosettaFile("native.index"),
                TestResource.loadRosettaFile("native.exclude"), PORT, runner);
        for (String f : sel.run) {
            if (!TestResource.exists(f, TestResource.NATIVE)) {
                throw new NativeCorpusException("native.index lists " + f + ", which is not in native/");
            }
        }
        return sel;
    }

    /// The files to run, for @MethodSource. Empty when the index can't be read;
    /// each runner's selection test reports that error.
    static List<String> runFiles(String runner) {
        try {
            return selection(runner).run;
        } catch (RuntimeException e) {
            return List.of();
        }
    }

    /// Print the run count and each excluded file with its reason (D-6).
    static void report(String runner, Selection sel) {
        System.out.println("=== native " + runner + ": " + sel.run.size() + " files, "
                + sel.excluded.size() + " excluded ===");
        for (Exclusion e : sel.excluded) {
            System.out.println("    excluded " + e.file() + ": " + e.reason());
        }
    }
}
