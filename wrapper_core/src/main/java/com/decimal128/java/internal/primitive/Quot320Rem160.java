// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.primitive;

// Division result aggregate for divRem_320_160_mg: a 320-bit quotient and a
// remainder below the (<= 160-bit) divisor (D48JavaWorkOrder.md J-1, Swift
// Quot320.swift). Stored as dword limbs (D23); immutable final class,
// value-returned (P5). No int field, so no header-gap reordering.
public value class Quot320Rem160 {

    public final long quotDw0;
    public final long quotDw1;
    public final long quotDw2;
    public final long quotDw3;
    public final long quotDw4;
    public final long remDw0;
    public final long remDw1;
    public final long remDw2;

    public Quot320Rem160(long quotDw0, long quotDw1, long quotDw2, long quotDw3, long quotDw4,
            long remDw0, long remDw1, long remDw2) {
        this.quotDw0 = quotDw0;
        this.quotDw1 = quotDw1;
        this.quotDw2 = quotDw2;
        this.quotDw3 = quotDw3;
        this.quotDw4 = quotDw4;
        this.remDw0 = remDw0;
        this.remDw1 = remDw1;
        this.remDw2 = remDw2;
    }

    public U320 quot() {
        return new U320(quotDw0, quotDw1, quotDw2, quotDw3, quotDw4);
    }

    public U192 rem() {
        return new U192(remDw0, remDw1, remDw2);
    }
}
