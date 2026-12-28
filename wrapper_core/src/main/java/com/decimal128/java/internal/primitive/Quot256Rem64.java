// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.primitive;

// Result aggregate for the 256-bit division kernels: a 256-bit quotient
// magnitude paired with a 64-bit remainder.
//
// Stored as dword limbs (PrimitiveLayer.md D23): the field list -- names,
// types, declaration order (role-major, ascending) -- is the uniform
// cross-platform surface; constructors and typed accessors are
// platform-local spellings.
//
// Cross-platform shape (CrossPlatformArchitecture.md Section 5): Swift and C
// return this struct by value; Java and Kotlin value-return an immutable
// instance.
public final class Quot256Rem64 {

    public final long quotDw0;
    public final long quotDw1;
    public final long quotDw2;
    public final long quotDw3;
    public long remDw0;

    public Quot256Rem64(long quotDw0, long quotDw1, long quotDw2, long quotDw3, long remDw0) {
        this.quotDw0 = quotDw0;
        this.quotDw1 = quotDw1;
        this.quotDw2 = quotDw2;
        this.quotDw3 = quotDw3;
        this.remDw0 = remDw0;
    }

    public Quot256Rem64(U256 quotient, long remDw0) {
        this(quotient.dw0, quotient.dw1, quotient.dw2, quotient.dw3, remDw0);
    }
}
