// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core.rosetta;

import static com.decimal128.java.Decimal128.d128_bitwiseEQ;
import static com.decimal128.java.internal.print.D128Print.FORMAT_AUTO;
import static com.decimal128.java.internal.print.D128Print.d128_format;
import static com.decimal128.java.internal.primitive.Verify.impossible;

import com.decimal128.java.Decimal128;

//
// Rosetta — a result without generics, the portable tagged union (Rosetta.md §7).
// Every dispatch arm returns BOTH observed and expected as a ResultValue of the
// same kind, and the runner compares by kind: Dec → d128_bitwiseEQ, everything
// else → value equality.
//
// In Swift this is an enum; the portable C form is a { kind; union } struct; in
// Java a sealed interface with one record per kind. The compare currency
// Comparison754 is a bare int (CMP754_*) in this library, so Cmp wraps an int.
//
sealed interface ResultValue
    permits ResultValue.Dec, ResultValue.IntVal, ResultValue.BoolVal,
        ResultValue.Cmp, ResultValue.Str {

    record Dec(Decimal128 v) implements ResultValue {
    }

    record IntVal(long v) implements ResultValue {
    }

    record BoolVal(boolean v) implements ResultValue {
    }

    record Cmp(int v) implements ResultValue {
    }

    record Str(String v) implements ResultValue {
    }

    /// By-kind equality, as a NAMED function (not an operator overload, so it
    /// ports to C/Kotlin). Dec uses bitwise equality (Rosetta P3); all other
    /// kinds use value equality; mismatched kinds are never equal.
    static boolean equalsByKind(ResultValue a, ResultValue b) {
        if (a instanceof Dec x && b instanceof Dec y) {
            return d128_bitwiseEQ(x.v(), y.v());
        }
        if (a instanceof IntVal x && b instanceof IntVal y) {
            return x.v() == y.v();
        }
        if (a instanceof BoolVal x && b instanceof BoolVal y) {
            return x.v() == y.v();
        }
        if (a instanceof Cmp x && b instanceof Cmp y) {
            return x.v() == y.v();
        }
        if (a instanceof Str x && b instanceof Str y) {
            return x.v().equals(y.v());
        }
        return false;
    }

    /// Tagged-union accessors: isDec is the kind check, decValue pulls the
    /// payload and is an invariant violation on any other kind.
    static boolean isDec(ResultValue v) {
        return v instanceof Dec;
    }

    static Decimal128 decValue(ResultValue v) {
        if (v instanceof Dec d) {
            return d.v();
        }
        throw impossible("decValue on a non-Dec ResultValue");
    }

    /// Human-readable rendering for failure diagnostics.
    default String describe() {
        return switch (this) {
            case Dec d -> d128_format(d.v(), FORMAT_AUTO);
            case IntVal n -> Long.toString(n.v());
            case BoolVal b -> Boolean.toString(b.v());
            case Cmp c -> Integer.toString(c.v());
            case Str s -> s.v();
        };
    }
}
