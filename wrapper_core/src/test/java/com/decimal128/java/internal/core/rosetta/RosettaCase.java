// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core.rosetta;

import com.decimal128.java.Decimal128;

import java.util.List;

//
// Rosetta — the canonical test case (Rosetta.md §3). Pure data, identical shape
// across all sources. Operand and result strings stay verbatim; decoding to
// Decimal128/Int/Bool is the dialect's job (§5), done at run time.
//
// No precision/exponent context fields: this library is always and only
// decimal128. dectest's multi-precision transcendental blocks are dropped at
// parse time as a vector filter, so a non-34 block never becomes a RosettaCase.
//
//   text          — original line, for diagnostics
//   canonicalOp   — resolved by the stage-1 include map; the stage-2 dispatch key
//   operands      — 1...3, verbatim from the source
//   resultStr     — verbatim from the source
//   expectedFlags — canonical letter string (xuozi order), see §4
//   rounding      — Round's SCREAMING_SNAKE case name; → Round at ctx build
//   traps         — fptest/cairo trap column; null elsewhere (a cairo case carrying one fails)
//
record RosettaCase(
    Source source,
    String text,
    CanonicalOp canonicalOp,
    List<String> operands,
    String resultStr,
    String expectedFlags,
    String rounding,
    String traps) {

    @Override
    public String toString() {
        return "[" + source.label() + "] " + canonicalOp.name() + ": " + text;
    }
}
