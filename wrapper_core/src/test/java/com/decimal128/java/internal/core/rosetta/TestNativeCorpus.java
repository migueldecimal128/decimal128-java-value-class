// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core.rosetta;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

//
// NativeCorpus.select: native.index minus this port's native.exclude lines
// (NativeCorpusExclusionWorkOrder.md D-1..D-4), on inline text.
//
class TestNativeCorpus {

    private static final String INDEX = "# header comment\nadd.txt\npow.txt\n\npown.txt\n";

    private static List<String> run(String exclude, String runner) {
        return NativeCorpus.select(INDEX, exclude, "java", runner).run;
    }

    @Test
    void noExclusionsRunsTheIndexInOrder() {
        NativeCorpus.Selection sel = NativeCorpus.select(INDEX, "# nothing excluded\n", "java", "core");
        assertEquals(List.of("add.txt", "pow.txt", "pown.txt"), sel.run);
        assertTrue(sel.excluded.isEmpty());
    }

    @Test
    void portWideExclusionAppliesToEveryRunner() {
        for (String runner : List.of("core", "wrapper")) {
            NativeCorpus.Selection sel = NativeCorpus.select(INDEX,
                    "java  pow.txt  still on D38; remove at the D48 switch\n", "java", runner);
            assertEquals(List.of("add.txt", "pown.txt"), sel.run);
            assertEquals(List.of(new NativeCorpus.Exclusion("pow.txt", "still on D38; remove at the D48 switch")),
                    sel.excluded);
        }
    }

    @Test
    void runnerExclusionAppliesToThatRunnerOnly() {
        String ex = "java:wrapper pown.txt not exposed on the wrapper\n";
        assertEquals(List.of("add.txt", "pow.txt"), run(ex, "wrapper"));
        assertEquals(List.of("add.txt", "pow.txt", "pown.txt"), run(ex, "core"));
    }

    @Test
    void otherPortsLinesAreIgnored() {
        String ex = "kotlin pow.txt a Kotlin reason\njavascript pow.txt a longer name is another port\n"
                + "c gone.txt another port's stale line is not ours to report\n";
        assertEquals(List.of("add.txt", "pow.txt", "pown.txt"), run(ex, "core"));
    }

    @Test
    void staleExclusionFails() {
        var e = assertThrows(NativeCorpus.NativeCorpusException.class,
                () -> run("# comment\njava gone.txt removed long ago\n", "core"));
        assertEquals("native.exclude:2: gone.txt is not in native.index (stale exclusion)", e.getMessage());
    }

    @Test
    void exclusionWithoutReasonFails() {
        var e = assertThrows(NativeCorpus.NativeCorpusException.class, () -> run("java:core pow.txt\n", "core"));
        assertEquals("native.exclude:1: exclusion has no reason", e.getMessage());
    }

    @Test
    void realIndexLoadsAndEveryFileExists() {
        assertTrue(NativeCorpus.selection("core").run.contains("transcendental_pown.txt"));
    }
}
