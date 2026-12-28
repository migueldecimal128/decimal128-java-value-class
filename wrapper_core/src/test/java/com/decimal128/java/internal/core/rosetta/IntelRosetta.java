// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core.rosetta;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

//
// Rosetta — Intel → RosettaCase adapter (Rosetta.md §5).
//
// Reuses IntelParser/IntelCase line tokenization and flag/rounding decode, then
// maps each case to a canonical RosettaCase. A case survives iff its function
// name is an include-map key (excluded bid128 ops and every non-decimal128 op
// are absent from the map, so both are dropped here).
//
final class IntelRosetta {

    private IntelRosetta() {
    }

    /// Parse the named Intel resource and emit canonical cases for the included
    /// (decimal128) operators only.
    static List<RosettaCase> rosettaCases(String fileName) {
        return rosettaCases(fileName, Set.of());
    }

    /// As above, minus the tokens in `excluding` (a runner's runner.exclude
    /// entries).
    static List<RosettaCase> rosettaCases(String fileName, Set<String> excluding) {
        List<IntelCase> cases = IntelParser.parseTestsInFile(fileName);
        List<RosettaCase> out = new ArrayList<>();
        for (IntelCase c : cases) {
            if (excluding.contains(c.funcStr)) {
                continue;
            }
            RosettaCase tc = toRosettaCase(c);
            if (tc != null) {
                out.add(tc);
            }
        }
        return out;
    }

    /// Map one IntelCase to a RosettaCase, or null if its operator is not an
    /// include key of resources/rosetta/intel.map. Operand and result strings stay verbatim; the flag byte
    /// renders to the canonical letter string and the rounding int to its name.
    static RosettaCase toRosettaCase(IntelCase c) {
        CanonicalOp canonical = RosettaShared.intel().include.get(c.funcStr);
        if (canonical == null) {
            return null;
        }
        List<String> operands = new ArrayList<>();
        operands.add(c.op1Str);
        if (c.op2Str != null) {
            operands.add(c.op2Str);
        }
        if (c.op3Str != null) {
            operands.add(c.op3Str);
        }
        return new RosettaCase(
            Source.INTEL,
            c.text,
            canonical,
            operands,
            c.resStr,
            c.decFlags().exceptionLetters(),
            RosettaRender.roundName(c.decRounding()),
            null);
    }
}
