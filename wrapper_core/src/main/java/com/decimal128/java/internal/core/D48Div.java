// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core;

import static com.decimal128.java.internal.core.D48.D48_ZERO;
import static com.decimal128.java.internal.core.D48.d48_digitLen;
import static com.decimal128.java.internal.core.D48.d48_isZero;
import static com.decimal128.java.internal.core.D48.d48_qExp;
import static com.decimal128.java.internal.core.D48.d48_signFlag;
import static com.decimal128.java.internal.core.D48Finalize.d48_finalize_320;
import static com.decimal128.java.internal.primitive.U320DivMG.divRem_320_160_mg;
import static com.decimal128.java.internal.primitive.U320Mul.mulPow10_320;
import static com.decimal128.java.internal.primitive.U320Pow10.residueFromRemainderDivisor_320;
import static com.decimal128.java.internal.primitive.Verify.verify;

import com.decimal128.java.internal.primitive.Quot320Rem160;
import com.decimal128.java.internal.primitive.U320;

// D48 divide (round-half-even): the numerator is scaled so the quotient lands in
// [10^47, 10^49) -- 48 or 49 digits -- and the full U320 quotient goes to
// d48_finalize_320, which scales the 49-digit case down. So the result always has
// exactly 48 digits, exact quotients included. The division is the 320/160 MG kernel.
public final class D48Div {

    private D48Div() {
    }

    // D48 divide (ties-to-even). Mirrors d38_divide: the numerator is scaled so
    // the quotient lands in [10^47, 10^49) -- 48 or 49 digits -- and the full U320
    // quotient goes to d48_finalize_320, which scales the 49-digit case down. So
    // the result always has exactly 48 digits, exact quotients included. The
    // division is the 320/160 MG kernel.
    public static D48 d48_divide(D48 x, D48 y) {
        verify("", () -> !d48_isZero(y));
        if (d48_isZero(x)) {
            return D48_ZERO;
        }
        boolean zSign = d48_signFlag(x) != d48_signFlag(y);
        int digitLenDelta = d48_digitLen(x) - d48_digitLen(y);
        int numeratorScale = 48 - digitLenDelta;
        verify("", () -> numeratorScale > 0);

        // At most 48 + digitLen(y) <= 96 digits: fits U320.
        U320 n = mulPow10_320(x.coeffDw0, x.coeffDw1, x.coeffDw2, 0L, 0L, numeratorScale);
        Quot320Rem160 qr = divRem_320_160_mg(n.dw0, n.dw1, n.dw2, n.dw3, n.dw4, y.coeffDw0, y.coeffDw1, y.coeffDw2);
        int residue = residueFromRemainderDivisor_320(qr.remDw0, qr.remDw1, qr.remDw2, 0L, 0L,
            y.coeffDw0, y.coeffDw1, y.coeffDw2, 0L, 0L);

        // x/y = quotient × 10^(qExp(x) − qExp(y) − numeratorScale).
        int qExp = d48_qExp(x) - d48_qExp(y) - numeratorScale;
        return d48_finalize_320(zSign, qExp, qr.quot(), residue);
    }
}
