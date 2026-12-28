// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core;

import com.decimal128.java.Decimal128;

import static com.decimal128.java.Decimal128.d128_isSignaling;
import static com.decimal128.java.internal.core.D128MinMax.d128_maximum;
import static com.decimal128.java.internal.core.D128MinMax.d128_maximumMagnitude;
import static com.decimal128.java.internal.core.D128MinMax.d128_maximumMagnitudeNumber;
import static com.decimal128.java.internal.core.D128MinMax.d128_maximumNumber;
import static com.decimal128.java.internal.core.D128MinMax.d128_minimum;
import static com.decimal128.java.internal.core.D128MinMax.d128_minimumMagnitude;
import static com.decimal128.java.internal.core.D128MinMax.d128_minimumMagnitudeNumber;
import static com.decimal128.java.internal.core.D128MinMax.d128_minimumNumber;
import static com.decimal128.java.internal.core.Exception754.EXC754_INVALID_OPERATION;

// Context-aware IEEE 754-2019 Section 5.3.1 min/max. The quiet forms (d128_minimum,
// d128_maximum, ...) raise no flags. The _ctx forms add flag observability: they check
// the inputs before dispatching to the quiet form and record invalidOperation on ctx
// when either operand is a signaling NaN, then return the quiet form's result (a
// quieted NaN per IEEE).
public final class D128CtxMinMax {

    private D128CtxMinMax() {
    }

    public static Decimal128 d128_minimum_ctx(Decimal128 x, Decimal128 y, Context ctx) {
        if (d128_isSignaling(x) || d128_isSignaling(y)) {
            ctx.flags.set(EXC754_INVALID_OPERATION);
        }
        return d128_minimum(x, y);
    }

    public static Decimal128 d128_maximum_ctx(Decimal128 x, Decimal128 y, Context ctx) {
        if (d128_isSignaling(x) || d128_isSignaling(y)) {
            ctx.flags.set(EXC754_INVALID_OPERATION);
        }
        return d128_maximum(x, y);
    }

    public static Decimal128 d128_minimumNumber_ctx(Decimal128 x, Decimal128 y, Context ctx) {
        if (d128_isSignaling(x) || d128_isSignaling(y)) {
            ctx.flags.set(EXC754_INVALID_OPERATION);
        }
        return d128_minimumNumber(x, y);
    }

    public static Decimal128 d128_maximumNumber_ctx(Decimal128 x, Decimal128 y, Context ctx) {
        if (d128_isSignaling(x) || d128_isSignaling(y)) {
            ctx.flags.set(EXC754_INVALID_OPERATION);
        }
        return d128_maximumNumber(x, y);
    }

    public static Decimal128 d128_minimumMagnitude_ctx(Decimal128 x, Decimal128 y, Context ctx) {
        if (d128_isSignaling(x) || d128_isSignaling(y)) {
            ctx.flags.set(EXC754_INVALID_OPERATION);
        }
        return d128_minimumMagnitude(x, y);
    }

    public static Decimal128 d128_maximumMagnitude_ctx(Decimal128 x, Decimal128 y, Context ctx) {
        if (d128_isSignaling(x) || d128_isSignaling(y)) {
            ctx.flags.set(EXC754_INVALID_OPERATION);
        }
        return d128_maximumMagnitude(x, y);
    }

    public static Decimal128 d128_minimumMagnitudeNumber_ctx(Decimal128 x, Decimal128 y, Context ctx) {
        if (d128_isSignaling(x) || d128_isSignaling(y)) {
            ctx.flags.set(EXC754_INVALID_OPERATION);
        }
        return d128_minimumMagnitudeNumber(x, y);
    }

    public static Decimal128 d128_maximumMagnitudeNumber_ctx(Decimal128 x, Decimal128 y, Context ctx) {
        if (d128_isSignaling(x) || d128_isSignaling(y)) {
            ctx.flags.set(EXC754_INVALID_OPERATION);
        }
        return d128_maximumMagnitudeNumber(x, y);
    }
}
