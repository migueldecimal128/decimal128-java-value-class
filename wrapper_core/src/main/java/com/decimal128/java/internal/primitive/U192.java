// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.primitive;

// U192 — a 48-digit coefficient as a value (< 10^48 < 2^160, three limbs)
// (D48JavaWorkOrder.md J-1; Swift U320.swift). Three signed `long` dwords, dw0
// least significant (D23); immutable final class, value-returned (P5), as U256.
public value class U192 {

    public static final U192 ZERO = new U192(0L, 0L, 0L);

    public final long dw0;
    public final long dw1;
    public final long dw2;

    public U192(long dw0, long dw1, long dw2) {
        this.dw0 = dw0;
        this.dw1 = dw1;
        this.dw2 = dw2;
    }

    /// The one-limb U192 (Swift U192(dw0:)).
    public U192(long dw0) {
        this(dw0, 0L, 0L);
    }

    public boolean isZero() {
        return (dw0 | dw1 | dw2) == 0L;
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof U192)) {
            return false;
        }
        U192 v = (U192) o;
        return dw0 == v.dw0 && dw1 == v.dw1 && dw2 == v.dw2;
    }

    @Override
    public int hashCode() {
        long h = dw0 ^ (dw1 * 31L) ^ (dw2 * 131L);
        return (int) (h ^ (h >>> 32));
    }
}
