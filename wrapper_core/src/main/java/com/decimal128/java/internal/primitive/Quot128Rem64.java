// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.primitive;

// Division result aggregate: quotient magnitude paired with remainder.
//
// Stored as dword limbs (PrimitiveLayer.md D23): the field list -- names,
// types, declaration order (role-major, ascending) -- is the uniform
// cross-platform surface; constructors and typed accessors are
// platform-local spellings.
//
// Cross-platform shape (CrossPlatformArchitecture.md Section 5): Swift and C
// return this struct by value; Java and Kotlin fill a caller-supplied mutable
// instance (fill-in, PrimitiveLayer.md Section 6.4).
public final class Quot128Rem64 {

    public long quotDw0;
    public long quotDw1;
    public long remDw0;

    public Quot128Rem64() {
    }

    public Quot128Rem64(long quotDw0, long quotDw1, long remDw0) {
        this.quotDw0 = quotDw0;
        this.quotDw1 = quotDw1;
        this.remDw0 = remDw0;
    }

    public Quot128Rem64(U128 quotient, long remDw0) {
        this(quotient.dw0, quotient.dw1, remDw0);
    }
}
