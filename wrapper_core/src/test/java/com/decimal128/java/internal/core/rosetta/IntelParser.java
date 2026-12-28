// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core.rosetta;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

//
// Parses an Intel `readtest.in` file (or any sequence of Intel-format lines)
// into a list of IntelCase. Comment-only lines (whose `-- …` strip leaves empty)
// are skipped; every other non-empty line must be a valid case. The file load is
// memoized — readtest.in is ~9 MB and is walked by several tests.
//
final class IntelParser {

    private IntelParser() {
    }

    /// Parse every line in `fileText` into an IntelCase.
    static List<IntelCase> parseAllCases(String fileText) {
        List<IntelCase> out = new ArrayList<>();
        for (String line : RosettaText.splitLines(fileText)) {
            int dash = line.indexOf("--");
            String stripped = dash >= 0 ? RosettaText.trim(line.substring(0, dash)) : RosettaText.trim(line);
            if (stripped.isEmpty()) {
                continue;
            }
            out.add(IntelCase.parseIntelCase(line));
        }
        return out;
    }

    /// Parse an explicit array of lines (hand-written Intel fragments).
    static List<IntelCase> parseCases(List<String> cases) {
        List<IntelCase> out = new ArrayList<>(cases.size());
        for (String line : cases) {
            out.add(IntelCase.parseIntelCase(line));
        }
        return out;
    }

    private static final ConcurrentHashMap<String, List<IntelCase>> FILE_CACHE = new ConcurrentHashMap<>();

    /// Load and parse a named Intel test resource, caching the result.
    static List<IntelCase> parseTestsInFile(String fileName) {
        return FILE_CACHE.computeIfAbsent(fileName, name -> {
            String fileText = TestResource.loadString(name, TestResource.INTEL);
            return parseAllCases(fileText);
        });
    }
}
