// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core;

import static com.decimal128.java.internal.core.D48.d48_digitLen;
import static com.decimal128.java.internal.core.D48.d48_isZero;
import static com.decimal128.java.internal.core.D48.d48_qExp;
import static com.decimal128.java.internal.core.D48.d48_signFlag;
import static com.decimal128.java.internal.core.D48.d48_u160;
import static com.decimal128.java.internal.core.D48Finalize.d48_finalize_320;
import static com.decimal128.java.internal.core.U320Sqrt.sqrtFloorScaled48;
import static com.decimal128.java.internal.primitive.Verify.verify;

// D48 square root (round-half-even) via the exact scaled integer floor root.
public final class D48Sqrt {

    private D48Sqrt() {
    }

    // D48 square root (ties-to-even) via the exact scaled integer floor root.
    public static D48 d48_sqrt(D48 x) {
        if (d48_isZero(x)) {
            // sqrt(±0) = +0 with halved exponent; the internal domain has no −0.
            return new D48(false, d48_qExp(x) >> 1, 0L, 0L, 0L);
        }
        verify("", () -> !d48_signFlag(x));
        U320Sqrt.SqrtFloor48 f = sqrtFloorScaled48(d48_u160(x), d48_qExp(x), d48_digitLen(x));
        return d48_finalize_320(false, f.resultQExp, f.s, f.residue);
    }
}
