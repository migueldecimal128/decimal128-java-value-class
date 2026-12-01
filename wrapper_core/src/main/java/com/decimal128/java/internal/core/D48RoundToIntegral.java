// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core;

import static com.decimal128.java.internal.core.D48.d48_digitLen;
import static com.decimal128.java.internal.core.D48.d48_isZero;
import static com.decimal128.java.internal.core.D48.d48_qExp;
import static com.decimal128.java.internal.core.D48.d48_signFlag;
import static com.decimal128.java.internal.primitive.DivPow10RecipMul320.divPow10_checked_q320res;
import static com.decimal128.java.internal.primitive.DivPow10RecipMul320.divPow10_q320res;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_EXACT;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_GT_HALF;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_HALF;
import static com.decimal128.java.internal.primitive.U320.add_320_320x64;
import static com.decimal128.java.internal.primitive.U320Mul.mulPow10_320;

import com.decimal128.java.internal.primitive.Quot320Residue;
import com.decimal128.java.internal.primitive.U320;

// D48 round-to-integral (ties-to-away and toward-negative) and the exact D48 -> long
// conversion used by the integer-exponent math kernels.
public final class D48RoundToIntegral {

    private D48RoundToIntegral() {
    }

    /// Rounds x to an integral value, ties away from zero (the exp range reduction).
    public static D48 d48_roundToIntegralTiesToAway(D48 x) {
        int q = d48_qExp(x);
        if (q >= 0) {
            return x;   // already integral
        }
        boolean sign = d48_signFlag(x);
        if (d48_isZero(x)) {
            return new D48(sign, 0, 0L, 0L, 0L);
        }
        Quot320Residue qr = divPow10_checked_q320res(x.coeffDw0, x.coeffDw1, x.coeffDw2, 0L, 0L, -q);
        U320 quot = qr.quot();
        if (qr.residue == RESIDUE_HALF || qr.residue == RESIDUE_GT_HALF) {
            quot = add_320_320x64(quot.dw0, quot.dw1, quot.dw2, quot.dw3, quot.dw4, 1L);   // ties away from zero
        }
        return D48.d48_fromSignQExp_160(sign, 0, quot.u192());
    }

    /// floor(x): positive truncates toward zero; negative with any remainder steps
    /// one more negative (magnitude + 1).
    public static D48 d48_roundToIntegralTowardNegative(D48 x) {
        int q = d48_qExp(x);
        if (q >= 0) {
            return x;   // already integral
        }
        boolean sign = d48_signFlag(x);
        if (d48_isZero(x)) {
            return new D48(sign, 0, 0L, 0L, 0L);
        }
        Quot320Residue qr = divPow10_checked_q320res(x.coeffDw0, x.coeffDw1, x.coeffDw2, 0L, 0L, -q);
        U320 quot = qr.quot();
        if (sign && (qr.residue != RESIDUE_EXACT)) {
            quot = add_320_320x64(quot.dw0, quot.dw1, quot.dw2, quot.dw3, quot.dw4, 1L);
        }
        return D48.d48_fromSignQExp_160(sign, 0, quot.u192());
    }

    /// Returns x's exact integer value when x is an exact integer in long range;
    /// otherwise the sentinel `Long.MIN_VALUE`.
    public static long d48_toLongOrMin(D48 x) {
        if (d48_isZero(x)) {
            return 0L;
        }
        int q = d48_qExp(x);
        boolean sign = d48_signFlag(x);
        int digitLen = d48_digitLen(x);

        U320 mag;
        if (q == 0) {
            mag = new U320(x.coeffDw0, x.coeffDw1, x.coeffDw2, 0L, 0L);
        } else if (q > 0) {
            if (q > 18) {
                return Long.MIN_VALUE;
            }
            mag = mulPow10_320(x.coeffDw0, x.coeffDw1, x.coeffDw2, 0L, 0L, q);   // <= 66 digits, fits U320
        } else {
            int dropDigits = -q;
            if (dropDigits >= digitLen) {
                return Long.MIN_VALUE;   // |x| < 1
            }
            Quot320Residue qr = divPow10_q320res(x.coeffDw0, x.coeffDw1, x.coeffDw2, 0L, 0L, dropDigits);
            if (qr.residue != RESIDUE_EXACT) {
                return Long.MIN_VALUE;
            }
            mag = qr.quot();
        }

        if ((mag.dw1 | mag.dw2 | mag.dw3 | mag.dw4) != 0L) {
            return Long.MIN_VALUE;   // >= 2^64
        }
        long m = mag.dw0;
        if (sign) {
            // m > 2^63 (unsigned) is out of range; m == 2^63 is Long.MIN_VALUE itself.
            if (Long.compareUnsigned(m, Long.MIN_VALUE) > 0) {
                return Long.MIN_VALUE;
            }
            return -m;
        }
        if (m < 0L) {
            return Long.MIN_VALUE;   // > Long.MAX_VALUE
        }
        return m;
    }
}
