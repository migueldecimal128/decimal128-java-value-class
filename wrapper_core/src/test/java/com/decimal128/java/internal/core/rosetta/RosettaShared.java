// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT
package com.decimal128.java.internal.core.rosetta;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

//
// Rosetta — the shared run set (RosettaHarnessAlignmentWorkOrder.md R-1..R-3).
//
// What this harness runs from the dectest, fptest and Intel corpora is data in
// the resources submodule (resources/rosetta, on the test classpath), read here,
// not tables in this port:
//
//   files.index      the corpus files
//   <source>.map     scope filters + operator include (-> CanonicalOp) / exclude
//   <source>.skip    per-line skips, each with a reason tag
//   runner.exclude   operators one port's runner does not run
//   expected.tsv     exact cases / skipped per port x runner x source x file
//
// The only local table is CanonicalOp itself (the dispatch arms). An include
// value that names no CanonicalOp is a load error. A load error never throws:
// the data falls back to empty, every count check fails, and
// TestRosettaCoverage names the error.
//
final class RosettaShared {

    private RosettaShared() {
    }

    static final String PORT = "java";

    static final List<String> MAPPED_SOURCES = List.of("dectest", "fptest", "intel", "cairo");

    static final class SourceMap {
        final Map<String, String> scope = new HashMap<>();
        final Map<String, CanonicalOp> include = new HashMap<>();
        final Map<String, String> exclude = new HashMap<>();
    }

    record AttrSkip(String tag, Set<String> ops, String attribute) {
    }

    static final class Skips {
        final Map<String, String> lines = new HashMap<>(); // exact trimmed line -> reason tag
        final List<AttrSkip> attrs = new ArrayList<>();
    }

    record RunnerExclusion(String port, String runner, String source, String token) {
    }

    record Expected(int cases, int skipped) {
    }

    private static final class Data {
        final Map<String, List<String>> files = new HashMap<>();
        final Map<String, SourceMap> maps = new HashMap<>();
        final Map<String, Skips> skips = new HashMap<>();
        final List<RunnerExclusion> runnerExclusions = new ArrayList<>();
        /// This port's rows: "runner\tsource\tfile" -> counts; keys in row order.
        final Map<String, Expected> expected = new HashMap<>();
        final List<String> expectedKeys = new ArrayList<>();
        final List<String> errors = new ArrayList<>();
    }

    private static final Data LOADED = load();

    // ----- Access -----

    /// Load errors (bad file, unknown canonical op name). Empty when usable.
    static List<String> errors() {
        return Collections.unmodifiableList(LOADED.errors);
    }

    static SourceMap map(String source) {
        SourceMap m = LOADED.maps.get(source);
        return (m == null) ? new SourceMap() : m;
    }

    static SourceMap dectest() {
        return map("dectest");
    }

    static SourceMap fptest() {
        return map("fptest");
    }

    static SourceMap cairo() {
        return map("cairo");
    }

    static SourceMap intel() {
        return map("intel");
    }

    static List<String> files(String source) {
        List<String> f = LOADED.files.get(source);
        return (f == null) ? List.of() : f;
    }

    /// Operator tokens of `source` (native: canonical op names) that this
    /// port's `runner` does not run.
    static Set<String> excludedTokens(String runner, String source) {
        Set<String> out = new HashSet<>();
        for (RunnerExclusion e : LOADED.runnerExclusions) {
            if (e.port().equals(PORT) && e.source().equals(source)
                    && (e.runner().isEmpty() || e.runner().equals(runner))) {
                out.add(e.token());
            }
        }
        return out;
    }

    static Expected expected(String runner, String source, String file) {
        return LOADED.expected.get(runner + "\t" + source + "\t" + file);
    }

    static List<String> expectedKeys() {
        return Collections.unmodifiableList(LOADED.expectedKeys);
    }

    /// The reason tag of the per-line skip that drops `tc`, or null. Native has
    /// no skips; a source without a .skip file has none either.
    static String skipTag(RosettaCase tc) {
        if (tc.source() == Source.NATIVE) {
            return null;
        }
        Skips sk = LOADED.skips.get(tc.source().label());
        if (sk == null) {
            return null;
        }
        if (!sk.attrs.isEmpty()) {
            List<String> tokens = RosettaText.splitWhitespace(tc.text());
            for (AttrSkip a : sk.attrs) {
                if (!tokens.isEmpty() && a.ops().contains(tokens.get(0)) && tokens.contains(a.attribute())) {
                    return a.tag();
                }
            }
        }
        return sk.lines.get(tc.text().trim());
    }

    // ----- Load -----

    private static Data load() {
        Data d = new Data();
        try {
            loadFiles(TestResource.loadRosettaFile("files.index"), d);
            for (String src : MAPPED_SOURCES) {
                d.maps.put(src, loadMap(src, TestResource.loadRosettaFile(src + ".map"), d));
                String skip = null;
                try {
                    skip = TestResource.loadRosettaFile(src + ".skip");
                } catch (RuntimeException absent) {
                    // fptest has no skip file
                }
                d.skips.put(src, loadSkips(src, skip, d));
            }
            loadRunnerExclusions(TestResource.loadRosettaFile("runner.exclude"), d);
            loadExpected(TestResource.loadRosettaFile("expected.tsv"), d);
        } catch (RuntimeException e) {
            d.errors.add(String.valueOf(e.getMessage()));
        }
        return d;
    }

    private record Line(int number, String text) {
    }

    /// Lines that are not blank or `#` comments, with 1-based numbers. The text
    /// keeps its tabs (the field separator).
    private static List<Line> dataLines(String text) {
        List<Line> out = new ArrayList<>();
        String[] raw = text.split("\n", -1);
        for (int i = 0; i < raw.length; i++) {
            String t = raw[i].strip();
            if (!t.isEmpty() && !t.startsWith("#")) {
                out.add(new Line(i + 1, raw[i]));
            }
        }
        return out;
    }

    /// Split on tabs into exactly `count` fields (the last keeps any further
    /// tabs), or null when there are fewer or one is blank.
    private static String[] fields(String text, int count) {
        String[] parts = text.split("\t", count);
        if (parts.length != count) {
            return null;
        }
        for (int i = 0; i < parts.length; i++) {
            parts[i] = parts[i].strip();
            if (parts[i].isEmpty()) {
                return null;
            }
        }
        return parts;
    }

    private static void loadFiles(String text, Data d) {
        for (Line line : dataLines(text)) {
            String[] f = fields(line.text(), 2);
            if (f == null) {
                d.errors.add("files.index:" + line.number() + ": expected <source>\\t<file>");
                continue;
            }
            d.files.computeIfAbsent(f[0], k -> new ArrayList<>()).add(f[1]);
        }
    }

    private static SourceMap loadMap(String source, String text, Data d) {
        SourceMap m = new SourceMap();
        for (Line line : dataLines(text)) {
            String where = source + ".map:" + line.number();
            String[] f = fields(line.text(), 3);
            if (f == null) {
                d.errors.add(where + ": expected 3 tab-separated fields");
                continue;
            }
            switch (f[0]) {
                case "scope" -> m.scope.put(f[1], f[2]);
                case "include" -> {
                    CanonicalOp op = CanonicalOp.byName(f[2]);
                    if (op == null) {
                        d.errors.add(where + ": " + f[1] + " includes " + f[2] + ", which is no CanonicalOp");
                    } else {
                        m.include.put(f[1], op);
                    }
                }
                case "exclude" -> m.exclude.put(f[1], f[2]);
                default -> d.errors.add(where + ": unknown entry kind '" + f[0] + "'");
            }
        }
        return m;
    }

    private static Skips loadSkips(String source, String text, Data d) {
        Skips sk = new Skips();
        if (text == null) {
            return sk;
        }
        for (Line line : dataLines(text)) {
            String t = line.text();
            String where = source + ".skip:" + line.number();
            if (t.startsWith("=")) {
                continue; // a reason definition; the tag is what we report
            }
            if (t.startsWith("line\t")) {
                String[] f = fields(t, 3);
                if (f == null) {
                    d.errors.add(where + ": expected line\\t<tag>\\t<line>");
                } else {
                    sk.lines.put(f[2], f[1]);
                }
                continue;
            }
            if (t.startsWith("attr\t")) {
                String[] f = fields(t, 4);
                if (f == null) {
                    d.errors.add(where + ": expected attr\\t<tag>\\t<ops>\\t<attribute>");
                } else {
                    sk.attrs.add(new AttrSkip(f[1], Set.of(f[2].split(",")), f[3]));
                }
                continue;
            }
            d.errors.add(where + ": unknown entry");
        }
        return sk;
    }

    private static void loadRunnerExclusions(String text, Data d) {
        for (Line line : dataLines(text)) {
            String[] f = fields(line.text(), 4);
            if (f == null) {
                d.errors.add("runner.exclude:" + line.number() + ": expected 4 tab-separated fields");
                continue;
            }
            int colon = f[0].indexOf(':');
            String port = (colon < 0) ? f[0] : f[0].substring(0, colon);
            String runner = (colon < 0) ? "" : f[0].substring(colon + 1);
            d.runnerExclusions.add(new RunnerExclusion(port, runner, f[1], f[2]));
        }
    }

    private static void loadExpected(String text, Data d) {
        for (Line line : dataLines(text)) {
            String[] f = fields(line.text(), 6);
            if (f == null) {
                d.errors.add("expected.tsv:" + line.number() + ": expected 6 tab-separated fields");
                continue;
            }
            if (!f[0].equals(PORT)) {
                continue;
            }
            try {
                String key = f[1] + "\t" + f[2] + "\t" + f[3];
                d.expected.put(key, new Expected(Integer.parseInt(f[4]), Integer.parseInt(f[5])));
                d.expectedKeys.add(key);
            } catch (NumberFormatException e) {
                d.errors.add("expected.tsv:" + line.number() + ": counts are not integers");
            }
        }
        if (d.expected.isEmpty()) {
            d.errors.add("expected.tsv: no rows for port " + PORT);
        }
    }
}
