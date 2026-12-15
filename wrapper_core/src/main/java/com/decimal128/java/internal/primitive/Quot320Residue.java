// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.primitive;

// Division result aggregate for the 320-bit divPow10 kernel: a 320-bit quotient with the
// residue of the discarded digits (divPow10_q320res_*; D48JavaWorkOrder.md J-1,
// Swift Quot320.swift). Stored as dword limbs (D23); immutable final class,
// value-returned (P5). The int `residue` is declared FIRST (JVM header-gap
// packing, CrossPlatformArchitecture.md Section 4.8, as Quot256Residue);
// constructor parameter order keeps the quotient first.
public value class Quot320Residue {

    public final int residue;
    public final long quotDw0;
    public final long quotDw1;
    public final long quotDw2;
    public final long quotDw3;
    public final long quotDw4;

    public Quot320Residue(long quotDw0, long quotDw1, long quotDw2, long quotDw3, long quotDw4, int residue) {
        this.quotDw0 = quotDw0;
        this.quotDw1 = quotDw1;
        this.quotDw2 = quotDw2;
        this.quotDw3 = quotDw3;
        this.quotDw4 = quotDw4;
        this.residue = residue;
    }

    public Quot320Residue(U320 quotient, int residue) {
        this(quotient.dw0, quotient.dw1, quotient.dw2, quotient.dw3, quotient.dw4, residue);
    }

    public U320 quot() {
        return new U320(quotDw0, quotDw1, quotDw2, quotDw3, quotDw4);
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof Quot320Residue)) {
            return false;
        }
        Quot320Residue v = (Quot320Residue) o;
        return residue == v.residue && quotDw0 == v.quotDw0 && quotDw1 == v.quotDw1 && quotDw2 == v.quotDw2
            && quotDw3 == v.quotDw3 && quotDw4 == v.quotDw4;
    }

    @Override
    public int hashCode() {
        long h = quotDw0 ^ (quotDw1 * 31L) ^ (quotDw2 * 131L) ^ (quotDw3 * 1311L) ^ (quotDw4 * 13111L) ^ residue;
        return (int) (h ^ (h >>> 32));
    }
}
