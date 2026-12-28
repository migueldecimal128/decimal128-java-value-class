// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT
package com.decimal128.java.internal.core.rosetta;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

//
// Rosetta — the Core runner (RosettaHarnessAlignmentWorkOrder.md).
//
// One test per source, and one per native file, so they run in parallel. Each
// runs every file the shared data selects (files.index, or native.index minus
// native.exclude), prints the ROSETTA report lines, and checks every file's
// counts against resources/rosetta/expected.tsv. Green = no failures and every
// count exactly as expected.
//
class TestRosettaRunner {

    @Test
    void rosettaCoreDectest() {
        RosettaRun.source(RosettaRun.CORE, "dectest");
    }

    @Test
    void rosettaCoreFptest() {
        RosettaRun.source(RosettaRun.CORE, "fptest");
    }

    @Test
    void rosettaCoreIntel() {
        RosettaRun.source(RosettaRun.CORE, "intel");
    }

    /// The Cairo University vectors (CairoVectorsWorkOrder.md).
    @Test
    void rosettaCoreCairo() {
        RosettaRun.source(RosettaRun.CORE, "cairo");
    }

    /// The native files run are exactly expected.tsv's native rows.
    @Test
    void rosettaCoreNativeSelection() {
        RosettaRun.nativeSelection(RosettaRun.CORE);
    }

    static List<String> coreFiles() {
        return NativeCorpus.runFiles(RosettaRun.CORE);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("coreFiles")
    void rosettaCoreNative(String file) {
        RosettaRun.nativeFile(RosettaRun.CORE, file);
    }
}
