// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.primitive;

// Result aggregate for the 128-bit subAbs form (PrimitiveLayer.md D2, D14):
// the absolute difference |x - y| paired with a flag reporting whether the
// operands were swapped (i.e. y > x).
//
// Stored as dword limbs (PrimitiveLayer.md D23): the field list -- names,
// types, declaration order (role-major, ascending; non-limb scalars
// last) -- is the uniform cross-platform surface; constructors and typed
// accessors are platform-local spellings.
//
// Cross-platform shape (CrossPlatformArchitecture.md Section 5): Swift and C
// return this struct by value; Java and Kotlin value-return under
// verified escape analysis, with measured fallback to fill-in.
//
// In Java: an immutable final class, value-returned (P5; see U128).
public value class Diff128Swap {

    public final long diffDw0;
    public final long diffDw1;
    public final boolean swap;

    public Diff128Swap(long diffDw0, long diffDw1, boolean swap) {
        this.diffDw0 = diffDw0;
        this.diffDw1 = diffDw1;
        this.swap = swap;
    }
}
