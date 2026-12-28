// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

rootProject.name = "decimal128-java-value-class"
// `wrapper_core` now holds both the public front door (com.decimal128.java.Decimal128
// and friends) and the internal engine — the former `wrapper` module was folded in so
// that Decimal128 (the value type) and the internal.* engine that takes/returns it
// can form the legal intra-module package cycle the merge requires.
include("wrapper_core", "benchmark")
