// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core;

import com.decimal128.java.Decimal128;

import static com.decimal128.java.internal.core.Context.ctxSignalSNanOperandFound_ctxnull;
import static com.decimal128.java.internal.core.Context.signalSNanOperandFound_quiet;
import static com.decimal128.java.Decimal128.d128_digitLen;
import static com.decimal128.java.Decimal128.d128_infinity;
import static com.decimal128.java.Decimal128.d128_isFinite;
import static com.decimal128.java.Decimal128.d128_isFiniteNonzero;
import static com.decimal128.java.Decimal128.d128_isInfinite;
import static com.decimal128.java.Decimal128.d128_isNaN;
import static com.decimal128.java.Decimal128.d128_isQuietNaN;
import static com.decimal128.java.Decimal128.d128_isZero;
import static com.decimal128.java.Decimal128.d128_qExp;
import static com.decimal128.java.Decimal128.d128_signFlag;
import static com.decimal128.java.Decimal128.d128_u128;
import static com.decimal128.java.Decimal128.d128_zero;
import static com.decimal128.java.Decimal128.decimalFNZ_128;
import static com.decimal128.java.Decimal128.decimalFNZ_64x64;
import static com.decimal128.java.internal.primitive.MulPow10.mulPow10_128_128;
import static com.decimal128.java.internal.primitive.PrimitiveTables.cmp_int_128x128_pow10;
import static com.decimal128.java.internal.primitive.PrimitiveTables.pow10_128_dw0;
import static com.decimal128.java.internal.primitive.PrimitiveTables.pow10_128_dw1;
import static com.decimal128.java.internal.primitive.U128Arith.add_128_128x128;
import static com.decimal128.java.internal.primitive.U128Arith.fromLoHi_128_64x64;
import static com.decimal128.java.internal.primitive.U128Arith.isZero_bool_128;
import static com.decimal128.java.internal.primitive.U128Arith.sub_128_128x128;
import static com.decimal128.java.internal.primitive.Verify.verify;

import com.decimal128.java.internal.primitive.U128;

// IEEE 754-2019 Section 5.3.1 nextUp / nextDown, plus the extreme finite-magnitude
// factories (maxFiniteMagnitude, minFiniteMagnitude). nextUp / nextDown return the
// immediately-larger / immediately-smaller representable value. The two are duals:
// nextDown(x) == -nextUp(-x). For finite values, the operation walks one ulp in the
// chosen direction. To handle decade boundaries cleanly (so that nextUp(0.99999...) ->
// 1.00000... in the natural cohort), the coefficient is first promoted to full
// precision (34 digits) by absorbing headroom from the representation, then the +-1
// step is applied. Carry across a decade boundary increments the exponent; underflow
// below the smallest subnormal collapses to zero or saturates depending on direction.
public final class D128NextUpDown {

    private D128NextUpDown() {
    }

    // The largest finite magnitude, (10^34 - 1) * 10^6111, with the given sign
    // (also finalize's overflow saturation value).
    public static Decimal128 maxFiniteMagnitude(boolean sign) {
        return decimalFNZ_128(sign, 6111, sub_128_128x128(pow10_128_dw0(34), pow10_128_dw1(34), 1, 0));
    }

    // The smallest finite (subnormal) magnitude, 1 * 10^-6176, with the given
    // sign.
    public static Decimal128 minFiniteMagnitude(boolean sign) {
        return decimalFNZ_64x64(sign, -6176, 1, 0);
    }

    // Returns the smallest representable value greater than `x`.
    // IEEE 754-2019 Section 5.3.1 `nextUp`.
    //
    // - For finite values, walks one ulp toward +inf.
    // - `+inf` returns `+inf`; `-inf` returns the most-negative finite.
    // - `+0` and `-0` return the smallest positive subnormal.
    // - A quiet NaN is returned unchanged.
    // - A signaling NaN is quieted; under a context, `invalidOperation`
    //   is signaled. Under Quiet (`ctx == nil`), no flag is raised.
    public static Decimal128 d128_nextUp_ctxnull(Decimal128 x, Context ctxnull) {
        return nextUpOrDown_ctxnull(x, true, ctxnull);
    }

    // Returns the largest representable value smaller than `x`.
    // IEEE 754-2019 Section 5.3.1 `nextDown`.
    //
    // - For finite values, walks one ulp toward -inf.
    // - `-inf` returns `-inf`; `+inf` returns the most-positive finite.
    // - `+0` and `-0` return the smallest negative subnormal magnitude.
    // - A quiet NaN is returned unchanged.
    // - A signaling NaN is quieted; under a context, `invalidOperation`
    //   is signaled. Under Quiet (`ctx == nil`), no flag is raised.
    public static Decimal128 d128_nextDown_ctxnull(Decimal128 x, Context ctxnull) {
        return nextUpOrDown_ctxnull(x, false, ctxnull);
    }

    static Decimal128 nextUpOrDown_ctxnull(Decimal128 x, boolean isUp, Context ctxnull) {
        boolean signX = d128_signFlag(x);
        if (d128_isFinite(x)) {
            if (d128_isZero(x)) {
                // nextUp(+/-0) -> +minFinite; nextDown(+/-0) -> -minFinite.
                return minFiniteMagnitude(!isUp);
            }
            // FNZ: toward zero when sign matches direction, else away.
            if (signX == isUp) {
                return nextFnzTowardZero(x);
            } else {
                return nextFnzAwayFromZero(x);
            }
        }
        if (d128_isInfinite(x)) {
            if (signX == isUp) {
                return maxFiniteMagnitude(signX);
            }
            return x;
        }
        verify("", () -> d128_isNaN(x));
        if (d128_isQuietNaN(x)) {
            return x;
        }
        if (ctxnull != null) {
            return ctxSignalSNanOperandFound_ctxnull(ctxnull, x);
        }
        return signalSNanOperandFound_quiet(x);
    }

    // Walk one ulp away from zero (increase magnitude).
    static Decimal128 nextFnzAwayFromZero(Decimal128 x) {
        verify("", () -> d128_isFiniteNonzero(x));
        boolean signX = d128_signFlag(x);
        int qExp = d128_qExp(x);
        U128 coeff = d128_u128(x);

        int headroom = Math.min(34 - d128_digitLen(x), qExp - (-6176));
        if (headroom > 0) {
            coeff = mulPow10_128_128(coeff.dw0, coeff.dw1, headroom);
            qExp -= headroom;
        }

        coeff = add_128_128x128(coeff.dw0, coeff.dw1, 1, 0);

        // Carry across the decade boundary: 10^34 -> 10^33 with qExp+1.
        if (cmp_int_128x128_pow10(coeff.dw0, coeff.dw1, 34) == 0) {
            coeff = fromLoHi_128_64x64(pow10_128_dw0(33), pow10_128_dw1(33));
            qExp += 1;
            if (qExp > 6111) {
                return d128_infinity(signX);
            }
        }
        return decimalFNZ_128(signX, qExp, coeff);
    }

    // Walk one ulp toward zero (decrease magnitude).
    static Decimal128 nextFnzTowardZero(Decimal128 x) {
        verify("", () -> d128_isFiniteNonzero(x));
        boolean signX = d128_signFlag(x);
        int qExp = d128_qExp(x);
        U128 coeff = d128_u128(x);

        int headroom = Math.min(34 - d128_digitLen(x), qExp - (-6176));
        if (headroom > 0) {
            coeff = mulPow10_128_128(coeff.dw0, coeff.dw1, headroom);
            qExp -= headroom;
        }

        // Decade-boundary: if coefficient is exactly 10^33 with exponent room,
        // drop a decade to the full 34-digit form before decrementing.
        if (cmp_int_128x128_pow10(coeff.dw0, coeff.dw1, 33) == 0 && qExp > -6176) {
            coeff = fromLoHi_128_64x64(pow10_128_dw0(34), pow10_128_dw1(34));
            qExp -= 1;
        }
        coeff = sub_128_128x128(coeff.dw0, coeff.dw1, 1, 0);
        if (isZero_bool_128(coeff.dw0, coeff.dw1)) {
            return d128_zero(signX, qExp);
        }
        return decimalFNZ_128(signX, qExp, coeff);
    }
}
