// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core;

import com.decimal128.java.Decimal128;

import static com.decimal128.java.internal.core.Context.ctxNanOperand1_ctxnull;
import static com.decimal128.java.internal.core.Context.ctxSignalInvalidOperation_ctxnull;
import static com.decimal128.java.Decimal128.D128_POS_INFINITY;
import static com.decimal128.java.Decimal128.d128_digitLen;
import static com.decimal128.java.Decimal128.d128_isFIN;
import static com.decimal128.java.Decimal128.d128_isINF;
import static com.decimal128.java.Decimal128.d128_isNAN;
import static com.decimal128.java.Decimal128.d128_isZER;
import static com.decimal128.java.Decimal128.d128_qExp;
import static com.decimal128.java.Decimal128.d128_signFlag;
import static com.decimal128.java.Decimal128.d128_u128;
import static com.decimal128.java.Decimal128.d128_zero;
import static com.decimal128.java.internal.core.D128StripTrailingZeros.d128_stripTrailingZeros;
import static com.decimal128.java.internal.core.Finalize.finalize_256_ctxnull;
import static com.decimal128.java.internal.core.InvalidCause.SQUARE_ROOT_OF_NEG_FINITE_NON_ZERO;
import static com.decimal128.java.internal.core.InvalidCause.SQUARE_ROOT_OF_NEG_INFINITY;
import static com.decimal128.java.internal.core.Round.ROUND_TIES_TO_EVEN;
import static com.decimal128.java.internal.primitive.U256Div.u256DivRem128;
import static com.decimal128.java.internal.core.U256Sqrt.sqrtFloorScaled;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_EXACT;
import static com.decimal128.java.internal.primitive.U128Arith.isZero_bool_128;
import static com.decimal128.java.internal.primitive.Verify.verify;

import com.decimal128.java.internal.primitive.Quot256Rem128;
import com.decimal128.java.internal.primitive.U128;
import com.decimal128.java.internal.primitive.U256;
import static com.decimal128.java.internal.core.Round.ROUND_05_UP;
import static com.decimal128.java.internal.core.Round.ROUND_TOWARD_ZERO;
import static com.decimal128.java.internal.core.Round05Up.round05Up_finish_ctxnull;

// IEEE 754-2019 Section 5.4.1 squareRoot. The dispatch handles the special classes;
// the finite non-zero magnitude is computed by sqrtMagnitudeFnz_ctxnull as an exact
// integer square root in the unsigned-integer domain, which yields a correctly-rounded
// result for every input. An exact (perfect-square) result is then reduced toward the
// GDAS ideal exponent floor(Q/2).
public final class D128Sqrt {

    private D128Sqrt() {
    }

    public static Decimal128 d128_sqrt_tte(Decimal128 x) {
        return d128_sqrt_rnd_ctxnull(x, ROUND_TIES_TO_EVEN, null);
    }

    public static Decimal128 d128_sqrt_rnd(Decimal128 x, int rnd) {
        return d128_sqrt_rnd_ctxnull(x, rnd, null);
    }

    public static Decimal128 d128_sqrt_ctx(Decimal128 x, Context ctx) {
        return d128_sqrt_rnd_ctxnull(x, ctx.round, ctx);
    }

    public static Decimal128 d128_sqrt_rnd_ctxnull(Decimal128 x, int rounding, Context ctxnull) {
        if (rounding == ROUND_05_UP) {
            // Cold route: toward zero, then fix the last digit (Round05Up.java).
            Context tz = new Context(ROUND_TOWARD_ZERO);
            Decimal128 t = d128_sqrt_rnd_ctxnull(x, ROUND_TOWARD_ZERO, tz);
            return round05Up_finish_ctxnull(t, tz.flags, ctxnull);
        }
        if (d128_isFIN(x)) {
            if (d128_isZER(x)) {
                // squareRoot(+/-0) = +/-0; exponent floor(Q/2).
                return d128_zero(d128_signFlag(x), d128_qExp(x) >> 1);
            }
            if (d128_signFlag(x)) {
                return ctxSignalInvalidOperation_ctxnull(ctxnull, SQUARE_ROOT_OF_NEG_FINITE_NON_ZERO);
            }
            return sqrtMagnitudeFnz_ctxnull(x, rounding, ctxnull);
        }
        if (d128_isNAN(x)) {
            return ctxNanOperand1_ctxnull(ctxnull, x);
        }
        verify("", () -> d128_isINF(x));
        if (d128_signFlag(x)) {
            return ctxSignalInvalidOperation_ctxnull(ctxnull, SQUARE_ROOT_OF_NEG_INFINITY);
        }
        return D128_POS_INFINITY;
    }

    // Square root of a positive, finite, non-zero value, correctly rounded.
    //
    // The coefficient is scaled to a 75-76 digit integer `R` (parity chosen so
    // `(scaleUp - rQExp)` is even, keeping the exponent halving exact). Its exact
    // integer floor root `s = floor(sqrtR)` then has 38 digits -- 34 for the result
    // plus 4 guard digits -- and the exact remainder `rem = R - s^2` gives the
    // residue for the final round. `R`, `s^2` and the Newton intermediates all
    // stay below U256's 1.157*10^77 ceiling.
    private static Decimal128 sqrtMagnitudeFnz_ctxnull(Decimal128 x, int rounding, Context ctxnull) {
        U256Sqrt.SqrtFloor f = sqrtFloorScaled(d128_u128(x), d128_qExp(x), d128_digitLen(x));
        Decimal128 result = finalize_256_ctxnull(false, f.resultQExp(), f.s(), f.residue(), rounding, ctxnull);

        // GDAS ideal exponent floor(Q/2): reduce toward it ONLY for exact results
        // (a perfect square whose root fits in <=34 digits). Inexact results keep
        // full precision.
        boolean isExact = (f.residue() == RESIDUE_EXACT) && isMultipleOfPow10_4(f.s());
        if (isExact) {
            int maxToStrip = (d128_qExp(x) >> 1) - d128_qExp(result);
            if (maxToStrip > 0) {
                return d128_stripTrailingZeros(result, maxToStrip);
            }
        }
        return result;
    }

    // True iff `s` is divisible by 10^4. Since `s` is always exactly 38 digits,
    // this holds exactly when its root reduces to <=34 significant digits.
    private static boolean isMultipleOfPow10_4(U256 s) {
        Quot256Rem128 qr = u256DivRem128(s, new U128(10000, 0));
        return isZero_bool_128(qr.remDw0, qr.remDw1);
    }
}
