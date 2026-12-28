// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.math;

import com.decimal128.java.internal.core.Context;
import com.decimal128.java.internal.math.MultiPrecisionElementary.UnroundedResult;
import com.decimal128.java.Decimal128;

import static com.decimal128.java.internal.core.Context.ctxNanOperand1_ctxnull;
import static com.decimal128.java.internal.core.Context.ctxSignalDivByZero_ctxnull;
import static com.decimal128.java.internal.core.Context.ctxSignalInvalidOperation_ctxnull;
import static com.decimal128.java.Decimal128.D128_POS_INFINITY;
import static com.decimal128.java.Decimal128.d128_fromInt64;
import static com.decimal128.java.Decimal128.d128_isInfinite;
import static com.decimal128.java.Decimal128.d128_isNaN;
import static com.decimal128.java.Decimal128.d128_isQuietNaN;
import static com.decimal128.java.internal.core.InvalidCause.COMPOUND_X_LT_NEG_ONE;
import static com.decimal128.java.internal.core.Round.ROUND_TIES_TO_EVEN;
import static com.decimal128.java.internal.math.MultiPrecisionElementary.UNPACKED_INFINITY;
import static com.decimal128.java.internal.math.MultiPrecisionElementary.UNPACKED_NAN;
import static com.decimal128.java.internal.math.MultiPrecisionElementary.multiPrecisionCompound128;
import static com.decimal128.java.internal.math.MultiPrecisionElementary.roundUnroundedResult_ctxnull;
import static com.decimal128.java.internal.math.MultiPrecisionElementary.unpackedFromD128;
import static com.decimal128.java.internal.core.Round.ROUND_05_UP;
import static com.decimal128.java.internal.core.Round.ROUND_TOWARD_ZERO;
import static com.decimal128.java.internal.core.Round05Up.round05Up_finish_ctxnull;

// IEEE 754-2019 Section 9.2 compound(x, n) = (1+x)^n, Go's math/decimal Compound: the
// special cases and the exact powers decided from the coefficients, and the rest
// computed in multiple precision (MultiPrecisionElementary) and rounded once, so that
// the results are Go's bit for bit under ties to even. Go rounds only to nearest with
// ties to even; the other rounding directions round the same 37 digits and sticky bit,
// which serve any direction. The flags are decimal128-c's: an x below -1 (and -inf) is
// an invalid operation, -1 to a negative power a division by zero, and the rounding
// signals inexact, overflow and underflow.
public final class D128Compound {

    private D128Compound() {
    }

    public static Decimal128 d128_compound_tte(Decimal128 x, int n) {
        return d128_compound_rnd_ctxnull(x, n, ROUND_TIES_TO_EVEN, null);
    }

    public static Decimal128 d128_compound_rnd(Decimal128 x, int n, int rnd) {
        return d128_compound_rnd_ctxnull(x, n, rnd, null);
    }

    public static Decimal128 d128_compound_ctx(Decimal128 x, int n, Context ctx) {
        return d128_compound_rnd_ctxnull(x, n, ctx.round, ctx);
    }

    // IEEE 754-2019 Section 9.2 compound(x, n) = (1+x)^n, correctly rounded.
    public static Decimal128 d128_compound_rnd_ctxnull(Decimal128 x, int n, int rounding, Context ctxnull) {
        if (rounding == ROUND_05_UP) {
            // Cold route: toward zero, then fix the last digit (Round05Up.java).
            Context tz = new Context(ROUND_TOWARD_ZERO);
            Decimal128 t = d128_compound_rnd_ctxnull(x, n, ROUND_TOWARD_ZERO, tz);
            return round05Up_finish_ctxnull(t, tz.flags, ctxnull);
        }
        if (d128_isNaN(x)) {
            // compound(x, 0) is 1 for a quiet NaN (IEEE 754-2019 Section 9.2).
            if (n == 0 && d128_isQuietNaN(x)) {
                return d128_fromInt64(1);
            }
            return ctxNanOperand1_ctxnull(ctxnull, x);
        }
        UnroundedResult r = multiPrecisionCompound128(unpackedFromD128(x), n);
        if (r.value.kind == UNPACKED_NAN) {
            return ctxSignalInvalidOperation_ctxnull(ctxnull, COMPOUND_X_LT_NEG_ONE);
        }
        if (r.value.kind == UNPACKED_INFINITY) {
            if (!d128_isInfinite(x)) {
                return ctxSignalDivByZero_ctxnull(ctxnull, false); // (1 + -1)^(n<0)
            }
            return D128_POS_INFINITY; // (1 + inf)^(n>0)
        }
        // r has 37 digits when sticky is set, so the rounding drops at least three and the
        // fraction below its last digit only breaks a tie among them.
        return roundUnroundedResult_ctxnull(r, rounding, ctxnull);
    }
}
