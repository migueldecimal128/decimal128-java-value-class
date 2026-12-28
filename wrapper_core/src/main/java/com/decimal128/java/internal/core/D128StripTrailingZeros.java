// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core;

import static com.decimal128.java.Decimal128.d128_ubdLo64;
import com.decimal128.java.Decimal128;

import static com.decimal128.java.internal.core.Context.ctxNanOperand1_ctxnull;
import static com.decimal128.java.Decimal128.d128_hi49;
import static com.decimal128.java.Decimal128.d128_isInfinite;
import static com.decimal128.java.Decimal128.d128_isNaN;
import static com.decimal128.java.Decimal128.d128_isZero;
import static com.decimal128.java.Decimal128.d128_qExp;
import static com.decimal128.java.Decimal128.d128_signFlag;
import static com.decimal128.java.Decimal128.d128_zero;
import static com.decimal128.java.Decimal128.decimalFNZ_64x64;
import static com.decimal128.java.internal.primitive.U128Strip.strip_s128sc_128;

import com.decimal128.java.internal.primitive.Stripped128StripCount;

// stripTrailingZeros, an extended operation: removes up to maxToStrip trailing decimal
// zeros from a finite value's coefficient and raises its exponent by the same count,
// capped by the upward exponent room. The numeric value is unchanged; only the cohort
// representation differs. sqrt uses it for its GDAS ideal-exponent reduction.
public final class D128StripTrailingZeros {

    private D128StripTrailingZeros() {
    }

    // Returns this value with up to `maxToStrip` trailing decimal zeros
    // removed from the coefficient, increasing `qExp` by the same count.
    // The numeric value is unchanged.
    //
    // Non-finite values: infinities are returned unchanged; NaNs propagate
    // (with sNaN quieted -- no flag raised under Quiet).
    // Zeros collapse to the canonical zero with `qExp = 0`.
    //
    // - Parameter maxToStrip: Upper bound on zeros to remove. Defaults
    //   to 99 which effectively means "strip all available".
    public static Decimal128 d128_stripTrailingZeros(Decimal128 x, int maxToStrip) {
        return stripTrailingZerosImpl(x, maxToStrip, null);
    }

    public static Decimal128 d128_stripTrailingZeros_ctx(Decimal128 x, int maxToStrip, Context ctx) {
        return stripTrailingZerosImpl(x, maxToStrip, ctx);
    }

    // Shared implementation. `ctx == nil` for Quiet, non-nil for ctx-aware.
    static Decimal128 stripTrailingZerosImpl(Decimal128 x, int maxToStrip, Context ctxnull) {
        if (d128_isNaN(x)) {
            return ctxNanOperand1_ctxnull(null, x);
        }
        if (d128_isInfinite(x)) {
            return x;
        }
        if (d128_isZero(x)) {
            return d128_zero(d128_signFlag(x), 0);
        }
        if (maxToStrip <= 0) {
            return x;
        }
        int xQ = d128_qExp(x);
        int effectiveMax = Math.min(maxToStrip, 6111 - xQ);
        if (effectiveMax <= 0) {
            return x;
        }
        Stripped128StripCount ss = strip_s128sc_128(d128_ubdLo64(x), d128_hi49(x), effectiveMax);
        if (ss.stripCount == 0) {
            return x;
        }
        return decimalFNZ_64x64(d128_signFlag(x), xQ + ss.stripCount, ss.strippedDw0, ss.strippedDw1);
    }
}
