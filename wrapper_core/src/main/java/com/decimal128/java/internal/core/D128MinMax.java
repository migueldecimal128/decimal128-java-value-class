// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core;

import com.decimal128.java.Decimal128;

import static com.decimal128.java.internal.core.Context.signalInvalidCmp754_quiet;
import static com.decimal128.java.Decimal128.d128_bothFinite;
import static com.decimal128.java.Decimal128.d128_isFiniteNonzero;
import static com.decimal128.java.Decimal128.d128_isInfinite;
import static com.decimal128.java.Decimal128.d128_isNaN;
import static com.decimal128.java.Decimal128.d128_isSignaling;
import static com.decimal128.java.Decimal128.d128_isZero;
import static com.decimal128.java.Decimal128.d128_quieted;
import static com.decimal128.java.Decimal128.d128_signFlag;
import static com.decimal128.java.internal.core.D128ArithCompare.cmpMagFnzFnz;
import static com.decimal128.java.internal.core.D128TotalOrder.d128_cmpTotal;
import static com.decimal128.java.internal.primitive.Verify.verify;

// IEEE 754-2019 Section 5.3.1 minimum / maximum operations. Eight variants from three
// orthogonal axes:
//   - min vs max
//   - numeric vs not (numeric: NaN treated as missing operand)
//   - magnitude vs not (compare |x| vs |y|; numeric value used to break ties)
// On magnitude ties, the numeric-value comparison determines the result (e.g.
// minimumMagnitude(-3, +3) returns -3). On numeric-value ties between distinct cohorts
// or signed zeros, totalOrder breaks the tie. These quiet forms raise no flags, even on
// a signaling NaN; the _ctx forms in D128CtxMinMax add flag observability.
public final class D128MinMax {

    private D128MinMax() {
    }

    public static Decimal128 d128_minimum(Decimal128 x, Decimal128 y) {
        return minMaxImpl(x, y, MIN_OP);
    }

    public static Decimal128 d128_maximum(Decimal128 x, Decimal128 y) {
        return minMaxImpl(x, y, MAX_OP);
    }

    public static Decimal128 d128_minimumNumber(Decimal128 x, Decimal128 y) {
        return minMaxImpl(x, y, MIN_NUM_OP);
    }

    public static Decimal128 d128_maximumNumber(Decimal128 x, Decimal128 y) {
        return minMaxImpl(x, y, MAX_NUM_OP);
    }

    public static Decimal128 d128_minimumMagnitude(Decimal128 x, Decimal128 y) {
        return minMaxImpl(x, y, MIN_MAG_OP);
    }

    public static Decimal128 d128_maximumMagnitude(Decimal128 x, Decimal128 y) {
        return minMaxImpl(x, y, MAX_MAG_OP);
    }

    public static Decimal128 d128_minimumMagnitudeNumber(Decimal128 x, Decimal128 y) {
        return minMaxImpl(x, y, MIN_MAG_NUM_OP);
    }

    public static Decimal128 d128_maximumMagnitudeNumber(Decimal128 x, Decimal128 y) {
        return minMaxImpl(x, y, MAX_MAG_NUM_OP);
    }

    private static final int MAX_MASK = 1;
    private static final int MAG_MASK = 2;
    private static final int NUM_MASK = 4;

    private static final int MIN_OP = 0;
    private static final int MAX_OP = MAX_MASK;
    private static final int MIN_MAG_OP = MAG_MASK;
    private static final int MAX_MAG_OP = MAX_MASK | MAG_MASK;
    private static final int MIN_NUM_OP = NUM_MASK;
    private static final int MAX_NUM_OP = MAX_MASK | NUM_MASK;
    private static final int MIN_MAG_NUM_OP = MAG_MASK | NUM_MASK;
    private static final int MAX_MAG_NUM_OP = MAX_MASK | MAG_MASK | NUM_MASK;

    private static Decimal128 minMaxImpl(Decimal128 x, Decimal128 y, int op) {
        if (!d128_isNaN(x) && !d128_isNaN(y)) {
            return minMaxNonNaN(x, y, op);
        }
        return minMaxNaN(x, y, op);
    }

    private static Decimal128 minMaxNonNaN(Decimal128 x, Decimal128 y, int op) {
        int cmp;
        if ((op & MAG_MASK) != 0) {
            cmp = cmpNumericMagnitude(x, y);
        } else {
            cmp = cmpNumericSigned(x, y);
        }
        if (cmp == 0) {
            cmp = d128_cmpTotal(x, y);
        }
        // cmp >= 0 means x >= y. For max we want x; for min we want y.
        boolean pickX = (cmp >= 0) == ((op & MAX_MASK) != 0);
        return (pickX) ? x : y;
    }

    private static Decimal128 minMaxNaN(Decimal128 x, Decimal128 y, int op) {
        verify("", () -> d128_isNaN(x) || d128_isNaN(y));
        if ((op & NUM_MASK) != 0) {
            // numeric variant: NaN treated as missing operand
            if (!d128_isNaN(x)) {
                if (d128_isSignaling(y)) {
                    signalInvalidCmp754_quiet();
                }
                return x;
            }
            if (!d128_isNaN(y)) {
                if (d128_isSignaling(x)) {
                    signalInvalidCmp754_quiet();
                }
                return y;
            }
            // both NaN: fall through to propagation
        }
        return propagateNaN(x, y);
    }

    private static Decimal128 propagateNaN(Decimal128 x, Decimal128 y) {
        verify("", () -> d128_isNaN(x) || d128_isNaN(y));
        if (d128_isSignaling(x)) {
            return d128_quieted(x);
        }
        if (d128_isSignaling(y)) {
            return d128_quieted(y);
        }
        if (d128_isNaN(x)) {
            return d128_quieted(x);
        }
        return d128_quieted(y);
    }

    // Signed numeric compare for min/max. Returns -1/0/1. Assumes no NaN.
    // Treats +0 == -0. Cohort differences yield 0.
    private static int cmpNumericSigned(Decimal128 x, Decimal128 y) {
        verify("", () -> !d128_isNaN(x) && !d128_isNaN(y));
        if (d128_bothFinite(x, y)) {
            if (d128_isZero(x) && d128_isZero(y)) {
                return 0;
            }
            if (d128_isZero(x)) {
                return (d128_signFlag(y)) ? 1 : -1;
            }
            if (d128_isZero(y)) {
                return (d128_signFlag(x)) ? -1 : 1;
            }
            boolean xSignFlag = d128_signFlag(x);
            if (xSignFlag != d128_signFlag(y)) {
                return (xSignFlag) ? -1 : 1;
            }
            int cmpMag = cmpMagFnzFnz(x, y);
            return (xSignFlag) ? -cmpMag : cmpMag;
        }
        if (d128_isInfinite(x) && d128_isInfinite(y)) {
            if (d128_signFlag(x) == d128_signFlag(y)) {
                return 0;
            }
            return (d128_signFlag(x)) ? -1 : 1;
        }
        if (d128_isInfinite(x)) {
            return (d128_signFlag(x)) ? -1 : 1;
        }
        return (d128_signFlag(y)) ? 1 : -1;
    }

    // Unsigned magnitude compare for min/max. Returns -1/0/1. Assumes no NaN.
    private static int cmpNumericMagnitude(Decimal128 x, Decimal128 y) {
        verify("", () -> !d128_isNaN(x) && !d128_isNaN(y));
        if (d128_isFiniteNonzero(x) && d128_isFiniteNonzero(y)) {
            return cmpMagFnzFnz(x, y);
        }
        int xInf = (d128_isInfinite(x)) ? 1 : 0;
        int yInf = (d128_isInfinite(y)) ? 1 : 0;
        int xZer = (d128_isZero(x)) ? 1 : 0;
        int yZer = (d128_isZero(y)) ? 1 : 0;
        return (xInf - yInf) | (yZer - xZer);
    }
}
