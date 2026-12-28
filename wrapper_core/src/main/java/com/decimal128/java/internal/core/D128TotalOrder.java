// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core;

import com.decimal128.java.Decimal128;

import static com.decimal128.java.Decimal128.d128_isFiniteNonzero;
import static com.decimal128.java.Decimal128.d128_isInfinite;
import static com.decimal128.java.Decimal128.d128_isNaN;
import static com.decimal128.java.Decimal128.d128_isSignaling;
import static com.decimal128.java.Decimal128.d128_isZero;
import static com.decimal128.java.Decimal128.d128_nanPayload;
import static com.decimal128.java.Decimal128.d128_qExp;
import static com.decimal128.java.Decimal128.d128_signMask;
import static com.decimal128.java.internal.core.D128ArithCompare.cmpMagFnzFnz;
import static com.decimal128.java.internal.primitive.U128Arith.cmp_int_128x128;
import static com.decimal128.java.internal.primitive.Verify.verify;

import com.decimal128.java.internal.primitive.U128;

// IEEE 754 Section 5.10 totalOrder, and totalOrderMag on |x| and |y|. Ordering (least
// to greatest):
//   -qNaN < -sNaN < -Inf < -finite < -0 < +0 < +finite < +Inf < +sNaN < +qNaN
// Within a finite cohort: for positives, smaller exponent comes first (1.0 < 1.00);
// for negatives, larger exponent comes first (-1.00 < -1.0). NaNs are ordered by
// payload (sign-adjusted).
public final class D128TotalOrder {

    private D128TotalOrder() {
    }

    // Returns `true` iff `x` totalOrders before-or-equal-to `other`.
    public static boolean d128_isTotallyOrdered(Decimal128 x, Decimal128 other) {
        return d128_cmpTotal(x, other) <= 0;
    }

    // Returns `true` iff `|x|` totalOrders before-or-equal-to `|other|`.
    public static boolean d128_isTotallyOrderedMag(Decimal128 x, Decimal128 other) {
        return d128_cmpTotalMag(x, other) <= 0;
    }

    // Internal: returns negative / 0 / positive, like memcmp.
    public static int d128_cmpTotal(Decimal128 x, Decimal128 y) {
        int xSignMask = d128_signMask(x); // 0 or -1
        int ySignMask = d128_signMask(y);
        if (xSignMask != ySignMask) {
            // x negative, y non-negative -> x first (-1); else +1
            return (xSignMask << 1) + 1;
        }
        int cmpMag = d128_cmpTotalMag(x, y);
        return negateForSign(cmpMag, xSignMask);
    }

    public static int d128_cmpTotalMag(Decimal128 x, Decimal128 y) {
        boolean xNaN = d128_isNaN(x);
        boolean yNaN = d128_isNaN(y);
        if (!xNaN && !yNaN) {
            return cmpTotalMagNotNaN(x, y);
        }
        return cmpTotalMagNaN(x, y, xNaN, yNaN);
    }

    private static int cmpTotalMagNotNaN(Decimal128 x, Decimal128 y) {
        if (d128_isFiniteNonzero(x) && d128_isFiniteNonzero(y)) {
            return cmpTotalMagFnzFnz(x, y);
        }
        if (d128_isInfinite(x)) {
            return (d128_isInfinite(y)) ? 0 : 1;
        }
        if (d128_isInfinite(y)) {
            return -1;
        }
        // No INF, no NaN. FNZ has greater magnitude than ZER.
        if (d128_isFiniteNonzero(x)) {
            return 1;
        }
        if (d128_isFiniteNonzero(y)) {
            return -1;
        }
        verify("", () -> d128_isZero(x) && d128_isZero(y));
        return cmpInt(d128_qExp(x), d128_qExp(y));
    }

    private static int cmpTotalMagFnzFnz(Decimal128 x, Decimal128 y) {
        int cmpMag = cmpMagFnzFnz(x, y);
        int cmpExp = cmpInt(d128_qExp(x), d128_qExp(y));
        // If magnitudes are equal (same cohort), tie-break on exponent.
        // Branchless: mask = -1 iff cmpMag == 0, else 0.
        int cmpMagIsZeroMask = ~(cmpMag | -cmpMag) >> 31;
        return cmpMag | (cmpExp & cmpMagIsZeroMask);
    }

    private static int cmpTotalMagNaN(Decimal128 x, Decimal128 y, boolean xNaN, boolean yNaN) {
        verify("", () -> xNaN || yNaN);
        if (!xNaN) {
            return -1; // non-NaN < NaN in magnitude
        }
        if (!yNaN) {
            return 1;
        }
        // Both NaN. sNaN sorts after qNaN in the positive half.
        boolean xSNAN = d128_isSignaling(x);
        boolean ySNAN = d128_isSignaling(y);
        if (xSNAN != ySNAN) {
            return (xSNAN) ? -1 : 1;
        }
        U128 xPayload = d128_nanPayload(x);
        U128 yPayload = d128_nanPayload(y);
        return cmp_int_128x128(xPayload.dw0, xPayload.dw1, yPayload.dw0, yPayload.dw1);
    }

    private static int cmpInt(int a, int b) {
        if (a < b) {
            return -1;
        }
        if (a > b) {
            return 1;
        }
        return 0;
    }

    // (cmp ^ signMask) - signMask: cmp when signMask == 0, -cmp when signMask ==
    // -1.
    private static int negateForSign(int cmp, int signMask) {
        return (cmp ^ signMask) - signMask;
    }
}
