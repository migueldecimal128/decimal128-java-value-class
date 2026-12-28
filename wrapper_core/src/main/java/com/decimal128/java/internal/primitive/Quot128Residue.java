// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.primitive;

// Result aggregate for the `div_*_pow10_q128res_*` family: a 128-bit
// quotient magnitude paired with the `Residue` categorizing the digits
// shifted out to the right (the remainder).
//
// Stored as dword limbs (PrimitiveLayer.md D23): the field list -- names,
// types, declaration order (role-major, ascending; non-limb scalars
// last) -- is the uniform cross-platform surface; constructors and typed
// accessors are platform-local spellings.
//
// Primitive-owned by the D11 shape rule since D17 made `Residue` a
// 2-bit Int: every field is a regime scalar. Cross-platform shape
// (CrossPlatformArchitecture.md Section 5): Swift and C return this struct by
// value; Java and Kotlin value-return under verified escape analysis,
// with measured fallback to fill-in.
public value class Quot128Residue {

    public final int residue;
    public final long quotDw0;
    public final long quotDw1;

    public Quot128Residue(long quotDw0, long quotDw1, int residue) {
        this.quotDw0 = quotDw0;
        this.quotDw1 = quotDw1;
        this.residue = residue;
    }

    public Quot128Residue(U128 quotient, int residue) {
        this(quotient.dw0, quotient.dw1, residue);
    }
}
