// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core.rosetta;

//
// The pair a dispatch arm produces: the value our library computed and the
// value the corpus expects, both as same-kind ResultValue (Rosetta.md §7). A
// struct/record, not a tuple, so it maps cleanly to C/Kotlin.
//
record DispatchResult(ResultValue observed, ResultValue expected) {
}
