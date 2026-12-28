// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core.rosetta;

import static com.decimal128.java.internal.core.Round.ROUND_TIES_TO_EVEN;

//
// Environment state accumulated from dectest directive lines (precision:,
// maxExponent:, minExponent:, rounding:, extended:, clamp:). A fresh DectestEnv
// carries the IEEE 754 decimal128 defaults; the parser updates a copy as it
// walks directives.
//
// `rounding == null` means "rounding mode not supported by this harness" (e.g.
// dectest up/05up/half_down); cases under such a directive are skipped.
//
final class DectestEnv {

    boolean extended = true;
    boolean clamp = true;
    int precision = 34;
    int maxExp = 6144;
    int minExp = -6143;
    Integer rounding = ROUND_TIES_TO_EVEN;

    DectestEnv() {
    }

    private DectestEnv(DectestEnv other) {
        this.extended = other.extended;
        this.clamp = other.clamp;
        this.precision = other.precision;
        this.maxExp = other.maxExp;
        this.minExp = other.minExp;
        this.rounding = other.rounding;
    }

    /// A copy of this env (the parser mutates copies, leaving prior cases' env
    /// snapshots intact — the value semantics the Swift struct had).
    DectestEnv copy() {
        return new DectestEnv(this);
    }

    boolean isValid() {
        return rounding != null;
    }
}
