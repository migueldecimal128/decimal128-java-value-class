// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.primitive;

// U128 -- a pure 128-bit arithmetic magnitude (PrimitiveLayer.md Section 4.2). No
// role-specific meaning: coefficient, quotient and intermediate are roles layered on by
// usage, not subtypes. Core sees only the signed dword surface dw0/dw1, dw0 least
// significant (D23); the arithmetic vocabulary over this type lives in U128Arith.
//
// In Java: there is no native 128-bit type, so the dwords are physically real fields,
// and bodies that need 128-bit arithmetic synthesize it from the two limbs with the
// unsigned idioms of PrimitiveLayer.md Section 6.2 (see U128Arith). A Valhalla value
// class (JEP 401): immutable, value-returned (P5, PrimitiveLayer.md Section 6.4), and
// returned in registers by the JIT, so the value-returning kernels allocate nothing.
public value class U128 {

    // The dword surface (parent §4.2). Public fields, read as `x.dw0`
    // identically to Swift — no getter (the regime excludes computed-property
    // accessors and method dispatch in core).
    public final long dw0;
    public final long dw1;

    public U128() {
        this.dw0 = 0L;
        this.dw1 = 0L;
    }

    public U128(long dw0, long dw1) {
        this.dw0 = dw0;
        this.dw1 = dw1;
    }

    // Debug aid only (Section 9.4 scaffolding); not consumed by core logic.
    @Override
    public String toString() {
        return "U128(0x" + Long.toHexString(dw1) + "_" + Long.toHexString(dw0) + ")";
    }

    // Mirrors Swift's Equatable conformance (used by tests).
    @Override
    public boolean equals(Object o) {
        if (!(o instanceof U128)) {
            return false;
        }
        U128 v = (U128) o;
        return dw0 == v.dw0 && dw1 == v.dw1;
    }

    @Override
    public int hashCode() {
        long h = dw0 ^ (dw1 * 31L);
        return (int) (h ^ (h >>> 32));
    }
}
