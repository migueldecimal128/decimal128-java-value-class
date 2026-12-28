// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core.rosetta;

import static com.decimal128.java.internal.core.Exception754.EXC754_DIVISION_BY_ZERO;
import static com.decimal128.java.internal.core.Exception754.EXC754_INEXACT;
import static com.decimal128.java.internal.core.Exception754.EXC754_INVALID_OPERATION;
import static com.decimal128.java.internal.core.Exception754.EXC754_OVERFLOW;
import static com.decimal128.java.internal.core.Exception754.EXC754_UNDERFLOW;
import static com.decimal128.java.internal.core.Round.ROUND_TIES_TO_AWAY;
import static com.decimal128.java.internal.core.Round.ROUND_TIES_TO_EVEN;
import static com.decimal128.java.internal.core.Round.ROUND_TOWARD_NEGATIVE;
import static com.decimal128.java.internal.core.Round.ROUND_TOWARD_POSITIVE;
import static com.decimal128.java.internal.core.Round.ROUND_TOWARD_ZERO;
import static com.decimal128.java.internal.primitive.Verify.impossible;
import static com.decimal128.java.internal.core.Round.ROUND_AWAY_FROM_ZERO;
import static com.decimal128.java.internal.core.Round.ROUND_05_UP;

import com.decimal128.java.internal.core.Flags;

//
// Rosetta — shared rendering helpers used by all parsers when they build a
// RosettaCase. Kept in one place so the canonical vocabulary (rounding names,
// flag letters) is identical across sources.
//
final class RosettaRender {

    private RosettaRender() {
    }

    /// A ROUND_ code → its canonical SCREAMING_SNAKE name, the vocabulary stored
    /// in RosettaCase.rounding (so the runner's string→Round step is a direct
    /// lookup).
    static String roundName(int r) {
        if (r == ROUND_TIES_TO_EVEN) {
            return "TIES_TO_EVEN";
        }
        if (r == ROUND_TIES_TO_AWAY) {
            return "TIES_TO_AWAY";
        }
        if (r == ROUND_TOWARD_ZERO) {
            return "TOWARD_ZERO";
        }
        if (r == ROUND_TOWARD_POSITIVE) {
            return "TOWARD_POSITIVE";
        }
        if (r == ROUND_TOWARD_NEGATIVE) {
            return "TOWARD_NEGATIVE";
        }
        if (r == ROUND_AWAY_FROM_ZERO) {
            return "AWAY_FROM_ZERO";
        }
        if (r == ROUND_05_UP) {
            return "05_UP";
        }
        throw impossible("unmapped Round: " + r);
    }

    /// Inverse of roundName: the canonical SCREAMING_SNAKE name → a ROUND_ code.
    static int round(String name) {
        switch (name) {
            case "TIES_TO_EVEN":
                return ROUND_TIES_TO_EVEN;
            case "TIES_TO_AWAY":
                return ROUND_TIES_TO_AWAY;
            case "TOWARD_ZERO":
                return ROUND_TOWARD_ZERO;
            case "TOWARD_POSITIVE":
                return ROUND_TOWARD_POSITIVE;
            case "TOWARD_NEGATIVE":
                return ROUND_TOWARD_NEGATIVE;
            case "AWAY_FROM_ZERO":
                return ROUND_AWAY_FROM_ZERO;
            case "05_UP":
                return ROUND_05_UP;
            default:
                throw impossible("unknown rounding name: '" + name + "'");
        }
    }

    /// Render a set of exception *letters* (any order) to the canonical xuozi
    /// flag string, by setting the bits on a Flags and rendering through the one
    /// function (§4) — never by hand-concatenating, so "ox" can't miscompare
    /// against "xo". Unknown letters are a hard error (parser drift).
    static String flagLetters(String letters) {
        Flags f = new Flags();
        int i = 0;
        int n = letters.length();
        while (i < n) {
            char ch = letters.charAt(i);
            switch (ch) {
                case 'x':
                    f.set(EXC754_INEXACT);
                    break;
                case 'u':
                    f.set(EXC754_UNDERFLOW);
                    break;
                case 'o':
                    f.set(EXC754_OVERFLOW);
                    break;
                case 'z':
                    f.set(EXC754_DIVISION_BY_ZERO);
                    break;
                case 'i':
                    f.set(EXC754_INVALID_OPERATION);
                    break;
                default:
                    throw impossible("unknown exception letter '" + ch + "' in '" + letters + "'");
            }
            i += 1;
        }
        return f.exceptionLetters();
    }
}
