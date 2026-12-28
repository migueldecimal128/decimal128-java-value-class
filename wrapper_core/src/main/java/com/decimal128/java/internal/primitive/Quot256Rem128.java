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
// return this struct by value; Java and Kotlin value-return an immutable
// instance.
public value class Quot256Rem128 {

    public final long quotDw0;
    public final long quotDw1;
    public final long quotDw2;
    public final long quotDw3;
    public final long remDw0;
    public final long remDw1;

    public Quot256Rem128(
        long quotDw0, long quotDw1, long quotDw2, long quotDw3,
        long remDw0, long remDw1) {
        this.quotDw0 = quotDw0;
        this.quotDw1 = quotDw1;
        this.quotDw2 = quotDw2;
        this.quotDw3 = quotDw3;
        this.remDw0 = remDw0;
        this.remDw1 = remDw1;
    }

    public Quot256Rem128(U256 quotient, U128 remainder) {
        this(quotient.dw0, quotient.dw1, quotient.dw2, quotient.dw3,
            remainder.dw0, remainder.dw1);
    }
}
