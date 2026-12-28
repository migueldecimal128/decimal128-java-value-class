// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT
package com.decimal128.java.internal.core.rosetta;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

//
// Rosetta parity through the PUBLIC `Decimal128` API (the wrapper variant).
//
// Same corpora and files as TestRosettaRunner (the shared data, minus this
// port's wrapper exclusions: Java's public API has no unsigned conversions,
// resources/rosetta/runner.exclude), but every case is driven through public
// methods. Green here means the wrapper faithfully transduces the validated
// Core, with every file's counts exactly as resources/rosetta/expected.tsv says.
//
class TestWrapperRosetta {

    @Test
    void rosettaWrapperDectest() {
        RosettaRun.source(RosettaRun.WRAPPER, "dectest");
    }

    @Test
    void rosettaWrapperFptest() {
        RosettaRun.source(RosettaRun.WRAPPER, "fptest");
    }

    @Test
    void rosettaWrapperIntel() {
        RosettaRun.source(RosettaRun.WRAPPER, "intel");
    }

    /// The Cairo University vectors (CairoVectorsWorkOrder.md).
    @Test
    void rosettaWrapperCairo() {
        RosettaRun.source(RosettaRun.WRAPPER, "cairo");
    }

    /// The native files run are exactly expected.tsv's native rows.
    @Test
    void rosettaWrapperNativeSelection() {
        RosettaRun.nativeSelection(RosettaRun.WRAPPER);
    }

    static List<String> wrapperFiles() {
        return NativeCorpus.runFiles(RosettaRun.WRAPPER);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("wrapperFiles")
    void rosettaWrapperNative(String file) {
        RosettaRun.nativeFile(RosettaRun.WRAPPER, file);
    }
}
