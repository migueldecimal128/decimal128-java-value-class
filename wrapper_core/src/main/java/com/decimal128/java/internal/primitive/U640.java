// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.primitive;

// The full 640-bit product of mulWide_640_320x320 as its (lo, hi) U320 halves
// (D48JavaWorkOrder.md J-3; Swift returns the tuple (lo:, hi:)). For the tests
// and any non-hot caller: the recipmul kernel carries its 5x5 comba inline.
public final class U640 {

    public final U320 lo;
    public final U320 hi;

    public U640(U320 lo, U320 hi) {
        this.lo = lo;
        this.hi = hi;
    }
}
