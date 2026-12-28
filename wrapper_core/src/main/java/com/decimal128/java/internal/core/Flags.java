// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core;

import static com.decimal128.java.internal.core.Exception754.EXC754_DIVISION_BY_ZERO;
import static com.decimal128.java.internal.core.Exception754.EXC754_INEXACT;
import static com.decimal128.java.internal.core.Exception754.EXC754_INVALID_OPERATION;
import static com.decimal128.java.internal.core.Exception754.EXC754_OVERFLOW;
import static com.decimal128.java.internal.core.Exception754.EXC754_UNDERFLOW;
import static com.decimal128.java.internal.core.Exception754.exc754Mask;

// Accumulating set of IEEE 754 exception flags: a packed long bit word, bit positions
// per Exception754. Contexts derived from a common parent share a single flag sink, so
// mutations through any of them are visible through all, which is the intended
// behavior for chained calculations under varying rounding modes. Flags performs no
// internal synchronization: a Context (and therefore its Flags) is for use within a
// single task, so with concurrency, construct one context per task.
//
// In Java: Flags is a reference type.
public final class Flags {

    public long bits = 0;

    public Flags() {
    }

    public void set(int exception) {
        bits |= exc754Mask(exception);
    }

    public void clear(int exception) {
        bits &= ~exc754Mask(exception);
    }

    public void clearAll() {
        bits = 0;
    }

    public boolean isSet(int exception) {
        return (bits & exc754Mask(exception)) != 0;
    }

    // Raw flag word. Provided for fast "any flags set?" checks
    // (`flags.raw() == 0`) and for serialization in test harnesses.
    public long raw() {
        return bits;
    }

    // Canonical letter rendering of the signaled exceptions.
    //
    // This is *the* standard flag representation across all three test
    // suites (fptest, Intel, dectest) -- fptest's letter string, promoted to
    // the lingua franca. Maps each flag to its single letter:
    //
    //   `x` = inexact, `u` = underflow, `o` = overflow,
    //   `z` = divisionByZero, `i` = invalidOperation
    //
    // Returned in `xuozi` order regardless of which combination is set.
    public String exceptionLetters() {
        String s = "";
        if (isSet(EXC754_INEXACT)) {
            s += "x";
        }
        if (isSet(EXC754_UNDERFLOW)) {
            s += "u";
        }
        if (isSet(EXC754_OVERFLOW)) {
            s += "o";
        }
        if (isSet(EXC754_DIVISION_BY_ZERO)) {
            s += "z";
        }
        if (isSet(EXC754_INVALID_OPERATION)) {
            s += "i";
        }
        return s;
    }

    // Swift conforms Flags to Equatable, comparing the bit words. The regime
    // sanctions a named equals-style method (the Flags.== overload); this is
    // the Java equivalent. hashCode is kept consistent with it.
    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof Flags)) {
            return false;
        }
        return bits == ((Flags) o).bits;
    }

    @Override
    public int hashCode() {
        return Long.hashCode(bits);
    }

    // Debug rendering uses the canonical `xuozi` letters (the lingua franca of
    // all three test suites) rather than a separate name form.
    @Override
    public String toString() {
        return "Flags[" + exceptionLetters() + "]";
    }
}
