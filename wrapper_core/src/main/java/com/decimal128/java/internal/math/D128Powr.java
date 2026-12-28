// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.math;

import static com.decimal128.java.Decimal128.D128_POS_INFINITY;
import static com.decimal128.java.Decimal128.d128_fromInt64;
import static com.decimal128.java.Decimal128.d128_isInfinite;
import static com.decimal128.java.Decimal128.d128_isNaN;
import static com.decimal128.java.Decimal128.d128_isZero;
import static com.decimal128.java.Decimal128.d128_qExp;
import static com.decimal128.java.Decimal128.d128_signFlag;
import static com.decimal128.java.Decimal128.d128_zero;
import static com.decimal128.java.internal.core.Context.ctxNanOperand2_ctxnull;
import static com.decimal128.java.internal.core.Context.ctxSignalDivByZero_ctxnull;
import static com.decimal128.java.internal.core.Context.ctxSignalInvalidOperation_ctxnull;
import static com.decimal128.java.internal.core.D128ArithCompare.cmpMagFnzFnz;
import static com.decimal128.java.internal.core.InvalidCause.POWER_OF_NEG_BASE_NON_INTEGER_EXPONENT;
import static com.decimal128.java.internal.core.Round.ROUND_05_UP;
import static com.decimal128.java.internal.core.Round.ROUND_TIES_TO_EVEN;
import static com.decimal128.java.internal.core.Round.ROUND_TOWARD_ZERO;
import static com.decimal128.java.internal.core.Round05Up.round05Up_finish_ctxnull;
import static com.decimal128.java.internal.math.D128Pow.d128_pow_rnd_ctxnull;
import static com.decimal128.java.internal.math.MultiPrecisionElementary.multiPrecisionPreferredPowerExponent;
import static com.decimal128.java.internal.math.MultiPrecisionElementary.unpackedFromD128;

import com.decimal128.java.Decimal128;
import com.decimal128.java.internal.core.Context;

// powr(x, y) = x^y as exp(y log(x)) (IEEE 754-2019 9.2): its domain excludes negative x, and its
// special cases are its own (9.2.1). For a finite x above zero and a finite nonzero y it is pow,
// whose value and preferred exponent floor(y Q(x)) it shares. A port of decimal128-c's D128Powr.c.
public final class D128Powr {

    private static final Decimal128 D128_POWR_ONE = d128_fromInt64(1);

    private D128Powr() {
    }

    private static Decimal128 powrInvalid(Context ctxnull) {
        return ctxSignalInvalidOperation_ctxnull(ctxnull, POWER_OF_NEG_BASE_NON_INTEGER_EXPONENT);
    }

    public static Decimal128 d128_powr_tte(Decimal128 x, Decimal128 y) {
        return d128_powr_rnd_ctxnull(x, y, ROUND_TIES_TO_EVEN, null);
    }

    public static Decimal128 d128_powr_rnd(Decimal128 x, Decimal128 y, int rnd) {
        return d128_powr_rnd_ctxnull(x, y, rnd, null);
    }

    public static Decimal128 d128_powr_ctx(Decimal128 x, Decimal128 y, Context ctx) {
        return d128_powr_rnd_ctxnull(x, y, ctx.round, ctx);
    }

    // IEEE 754-2019 Section 9.2 powr(x, y), correctly rounded.
    public static Decimal128 d128_powr_rnd_ctxnull(Decimal128 x, Decimal128 y, int rounding, Context ctxnull) {
        if (rounding == ROUND_05_UP) {
            // Cold route: toward zero, then fix the last digit (Round05Up.java).
            Context tz = new Context(ROUND_TOWARD_ZERO);
            Decimal128 t = d128_powr_rnd_ctxnull(x, y, ROUND_TOWARD_ZERO, tz);
            return round05Up_finish_ctxnull(t, tz.flags, ctxnull);
        }
        // powr(qNaN, y) and powr(x, qNaN) are qNaN; a signaling NaN signals invalid.
        if (d128_isNaN(x) || d128_isNaN(y)) {
            return ctxNanOperand2_ctxnull(ctxnull, x, y);
        }
        boolean xZero = d128_isZero(x), xInf = d128_isInfinite(x);
        if (d128_signFlag(x) && !xZero) {
            return powrInvalid(ctxnull); // x < 0, -inf included
        }
        if (d128_isZero(y)) {
            // powr(+-0, +-0) and powr(+inf, +-0) are invalid; powr(x, +-0) is 1 for finite x > 0.
            return (xZero || xInf) ? powrInvalid(ctxnull) : d128_fromInt64(1);
        }
        boolean yNeg = d128_signFlag(y), yInf = d128_isInfinite(y);
        if (xZero) {
            if (yNeg) {
                // powr(+-0, -inf) is +inf; powr(+-0, y) for finite y < 0 is +inf, a pole: divideByZero.
                return yInf ? D128_POS_INFINITY : ctxSignalDivByZero_ctxnull(ctxnull, false);
            }
            // powr(+-0, y) is +0 for y > 0: exact, with the preferred exponent floor(y Q(x)) for a
            // finite y.
            if (yInf) {
                return d128_zero(false, 0);
            }
            long e = multiPrecisionPreferredPowerExponent(unpackedFromD128(y), d128_qExp(x));
            return d128_zero(false, (int) e); // within +-2^24 + 1; d128_zero clamps it to the range
        }
        if (xInf) {
            if (yInf && !yNeg) {
                return D128_POS_INFINITY;
            }
            return yNeg ? d128_zero(false, 0) : D128_POS_INFINITY;
        }
        // x is finite and above zero.
        if (yInf) {
            int cmp = cmpMagFnzFnz(x, D128_POWR_ONE);
            if (cmp == 0) {
                return powrInvalid(ctxnull); // powr(+1, +-inf)
            }
            return ((cmp < 0) == yNeg) ? D128_POS_INFINITY : d128_zero(false, 0);
        }
        return d128_pow_rnd_ctxnull(x, y, rounding, ctxnull);
    }
}
