// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.math;

import com.decimal128.java.internal.core.Context;
import com.decimal128.java.Decimal128;

import static com.decimal128.java.internal.core.Context.ctxNanOperand1_ctxnull;
import static com.decimal128.java.internal.core.Context.ctxSignalDivByZero_ctxnull;
import static com.decimal128.java.internal.core.Context.ctxSignalInvalidOperation_ctxnull;
import static com.decimal128.java.Decimal128.D128_NEG_INFINITY;
import static com.decimal128.java.Decimal128.D128_POS_INFINITY;
import static com.decimal128.java.Decimal128.D128_ZERO;
import static com.decimal128.java.Decimal128.d128_fromInt64;
import static com.decimal128.java.Decimal128.d128_isFinite;
import static com.decimal128.java.Decimal128.d128_isInfinite;
import static com.decimal128.java.Decimal128.d128_isNaN;
import static com.decimal128.java.Decimal128.d128_isZero;
import static com.decimal128.java.Decimal128.d128_signFlag;
import static com.decimal128.java.Decimal128.d128_zero;
import static com.decimal128.java.internal.core.D128ArithDiv.d128_divide_rnd_ctxnull;
import static com.decimal128.java.internal.core.D128Sqrt.d128_sqrt_rnd_ctxnull;
import static com.decimal128.java.internal.core.InvalidCause.ROOTN_BAD_ARGS;
import static com.decimal128.java.internal.core.Round.ROUND_TIES_TO_EVEN;
import static com.decimal128.java.internal.math.MultiPrecisionElementary.multiPrecisionRootn128;
import static com.decimal128.java.internal.math.MultiPrecisionElementary.roundUnroundedResult_ctxnull;
import static com.decimal128.java.internal.math.MultiPrecisionElementary.unpackedFromD128;
import static com.decimal128.java.internal.primitive.Verify.verify;
import static com.decimal128.java.internal.core.Round.ROUND_05_UP;
import static com.decimal128.java.internal.core.Round.ROUND_TOWARD_ZERO;
import static com.decimal128.java.internal.core.Round05Up.round05Up_finish_ctxnull;

// IEEE 754-2019 Section 9.2 rootn(x, n) = x^(1/n) for an integer n != 0. n = 1 is x
// itself, n = 2 a square root and n = -1 a reciprocal: one correctly rounded operation
// each. Any other n is computed in multiple precision to as many digits as the rounding
// needs (MultiPrecisionElementary, Go's math/decimal method), then rounded once:
// correctly rounded in every rounding direction. An exact root takes the preferred
// exponent floor(Q(x) / n).
public final class D128Rootn {

    private static final Decimal128 D128_ROOTN_ONE = d128_fromInt64(1);

    private D128Rootn() {
    }

    public static Decimal128 d128_rootn_tte(Decimal128 x, int n) {
        return d128_rootn_rnd_ctxnull(x, n, ROUND_TIES_TO_EVEN, null);
    }

    public static Decimal128 d128_rootn_rnd(Decimal128 x, int n, int rnd) {
        return d128_rootn_rnd_ctxnull(x, n, rnd, null);
    }

    public static Decimal128 d128_rootn_ctx(Decimal128 x, int n, Context ctx) {
        return d128_rootn_rnd_ctxnull(x, n, ctx.round, ctx);
    }

    // IEEE 754-2019 Section 9.2 rootn(x, n) = x^(1/n) for integer n != 0, correctly rounded.
    public static Decimal128 d128_rootn_rnd_ctxnull(Decimal128 x, int n, int rounding, Context ctxnull) {
        if (rounding == ROUND_05_UP) {
            // Cold route: toward zero, then fix the last digit (Round05Up.java).
            Context tz = new Context(ROUND_TOWARD_ZERO);
            Decimal128 t = d128_rootn_rnd_ctxnull(x, n, ROUND_TOWARD_ZERO, tz);
            return round05Up_finish_ctxnull(t, tz.flags, ctxnull);
        }
        if (n == 0) {
            return ctxSignalInvalidOperation_ctxnull(ctxnull, ROOTN_BAD_ARGS);
        }
        boolean xSign = d128_signFlag(x);
        boolean nIsOdd = (n & 1) != 0;

        if (d128_isFinite(x)) {
            if (d128_isZero(x)) {
                // rootn(+-0, n): n < 0 -> +-inf (divideByZero); n > 0 -> +-0.
                // Sign carries only for odd n.
                boolean resultSign = nIsOdd && xSign;
                if (n < 0) {
                    return ctxSignalDivByZero_ctxnull(ctxnull, resultSign);
                }
                return d128_zero(resultSign, 0);
            }
            if (xSign && !nIsOdd) {
                return ctxSignalInvalidOperation_ctxnull(ctxnull, ROOTN_BAD_ARGS); // even root of negative
            }
            return rootnFNZ(x, n, rounding, ctxnull);
        }
        if (d128_isNaN(x)) {
            return ctxNanOperand1_ctxnull(ctxnull, x);
        }
        verify("", () -> d128_isInfinite(x));
        if (xSign && nIsOdd) {
            return (n < 0) ? d128_zero(true, 0) : D128_NEG_INFINITY; // -inf, odd n
        }
        if (xSign) {
            return ctxSignalInvalidOperation_ctxnull(ctxnull, ROOTN_BAD_ARGS); // -inf, even n
        }
        return (n < 0) ? D128_ZERO : D128_POS_INFINITY; // +inf
    }

    private static Decimal128 rootnFNZ(Decimal128 x, int n, int rounding, Context ctxnull) {
        switch (n) {
            case 1:
                return x;
            case 2:
                return d128_sqrt_rnd_ctxnull(x, rounding, ctxnull);
            case -1:
                return d128_divide_rnd_ctxnull(D128_ROOTN_ONE, x, rounding, ctxnull);
            default:
                break;
        }
        return roundUnroundedResult_ctxnull(multiPrecisionRootn128(unpackedFromD128(x), n), rounding, ctxnull);
    }
}
