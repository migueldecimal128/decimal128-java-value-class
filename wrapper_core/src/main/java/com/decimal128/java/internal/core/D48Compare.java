// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core;

import static com.decimal128.java.internal.core.D48.d48_isZero;
import static com.decimal128.java.internal.core.D48.d48_qExp;
import static com.decimal128.java.internal.core.D48.d48_sciExp;
import static com.decimal128.java.internal.primitive.U320.cmp_int_320x320;
import static com.decimal128.java.internal.primitive.U320Mul.mulPow10_320;

import com.decimal128.java.internal.primitive.U320;

// Magnitude comparison over D48: -1 / 0 / +1. The scientific exponents are compared
// first (exact for nonzero values), so any exponent gap is safe; alignment then needs
// at most 47 extra digits.
public final class D48Compare {

    private D48Compare() {
    }

    // Magnitude comparison over D48: -1 / 0 / +1.
    //
    // One deliberate difference from d38_cmpMag: D38 aligns by multiplying the
    // larger-exponent coefficient up, which needs the exponent gap to fit the wide
    // type. D48 first compares scientific
    // exponents (exact for nonzero values), so any gap is safe; alignment then
    // needs at most 47 extra digits.
    public static int d48_cmpMag(D48 x, D48 y) {
        boolean xZero = d48_isZero(x);
        boolean yZero = d48_isZero(y);
        if (xZero || yZero) {
            return ((xZero) ? 0 : 1) - ((yZero) ? 0 : 1);
        }
        int xs = d48_sciExp(x);
        int ys = d48_sciExp(y);
        if (xs != ys) {
            return (xs > ys) ? 1 : -1;
        }
        // Same leading-digit position: |qDelta| = |digitLen difference| <= 47.
        int qDelta = d48_qExp(x) - d48_qExp(y);
        if (qDelta >= 0) {
            U320 xa = mulPow10_320(x.coeffDw0, x.coeffDw1, x.coeffDw2, 0L, 0L, qDelta);
            return cmp_int_320x320(xa.dw0, xa.dw1, xa.dw2, xa.dw3, xa.dw4, y.coeffDw0, y.coeffDw1, y.coeffDw2, 0L, 0L);
        }
        U320 ya = mulPow10_320(y.coeffDw0, y.coeffDw1, y.coeffDw2, 0L, 0L, -qDelta);
        return cmp_int_320x320(x.coeffDw0, x.coeffDw1, x.coeffDw2, 0L, 0L, ya.dw0, ya.dw1, ya.dw2, ya.dw3, ya.dw4);
    }
}
