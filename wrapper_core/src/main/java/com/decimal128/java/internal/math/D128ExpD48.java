// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.math;

import static com.decimal128.java.Decimal128.d128_sciExp;
import static com.decimal128.java.Decimal128.d128_signFlag;
import static com.decimal128.java.internal.core.D48.d48_qExp;
import static com.decimal128.java.internal.core.D48.d48_signFlag;
import static com.decimal128.java.internal.core.D48.d48_square;
import static com.decimal128.java.internal.core.D48AddSub.d48_subtract;
import static com.decimal128.java.internal.core.D48Decide.TINY_SCI_EXP;
import static com.decimal128.java.internal.core.D48Decide.d48_ambiguous;
import static com.decimal128.java.internal.core.D48Decide.d48_forceInexact;
import static com.decimal128.java.internal.core.D48Decide.d48_onePlusTiny;
import static com.decimal128.java.internal.core.D48Div.d48_divide;
import static com.decimal128.java.internal.core.D48Fma.d48_addWide;
import static com.decimal128.java.internal.core.D48RoundToIntegral.d48_roundToIntegralTiesToAway;
import static com.decimal128.java.internal.core.D48RoundToIntegral.d48_toLongOrMin;
import static com.decimal128.java.internal.core.Finalize.finalizeOverflow_ctxnull;
import static com.decimal128.java.internal.core.Finalize.finalizeUnderflowFullySwamped;
import static com.decimal128.java.internal.core.Finalize.finalize_128_ctxnull;
import static com.decimal128.java.internal.core.Finalize.finalize_256_ctxnull;
import static com.decimal128.java.internal.math.D128LogD48.d48_fromD128;
import static com.decimal128.java.internal.math.D128LogD48.d48_padeEval;
import static com.decimal128.java.internal.math.D48ExpConstants.D48_EIGHT;
import static com.decimal128.java.internal.math.D48ExpConstants.LN10_WIDE_QEXP;
import static com.decimal128.java.internal.math.D48ExpConstants.U320_LN10_WIDE_COEFF;
import static com.decimal128.java.internal.math.D48ExpConstants.padeExp10PWeights;
import static com.decimal128.java.internal.math.D48ExpConstants.padeExp10QWeights;
import static com.decimal128.java.internal.math.D48ExpConstants.padeExpPWeights;
import static com.decimal128.java.internal.math.D48ExpConstants.padeExpQWeights;
import static com.decimal128.java.internal.math.D48LogConstants.D48_LN10;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_EXACT;
import static com.decimal128.java.internal.primitive.U320Mul.mul_320_320x64;

import com.decimal128.java.Decimal128;
import com.decimal128.java.internal.core.Context;
import com.decimal128.java.internal.core.D48;
import com.decimal128.java.internal.primitive.U128;
import com.decimal128.java.internal.primitive.U256;
import com.decimal128.java.internal.primitive.U320;

// exp / exp10 over the 48-digit D48 domain: range reduction, then exp(r) = exp(r/8)^8
// via the [12/12] Pade kernel (D48ExpConstants) and three squarings; exp's reduction
// uses ln10 at 90 digits in U320. Then the rounding of the result into D128
// (finalizeScaled), with the tiny-argument rule behind the boundary test.
//
// In Java: imports only the D48 constants (J-14).
public final class D128ExpD48 {

    private D128ExpD48() {
    }

    /// A D48 value z scaled by 10^n: the exp / exp10 result before the final round.
    static value class Scaled {
        final D48 z;
        final int n;

        Scaled(D48 z, int n) {
            this.z = z;
            this.n = n;
        }
    }

    /// exp(x) = z*10^n via range reduction + [12/12] Pade of r/8 + three squarings.
    /// The caller has checked sciExp(x) < 6, so n = round(x/ln10) is small.
    static Scaled expScaled_d48(Decimal128 x) {
        D48 xd = d48_fromD128(x, d128_signFlag(x));

        // Range reduction: n = round(x/ln10), r = x − n·ln10 (ln10 at 90 digits).
        D48 nDec = d48_roundToIntegralTiesToAway(d48_divide(xd, D48_LN10));
        int n = (int) d48_toLongOrMin(nDec);
        D48 r = xd;
        if (n != 0) {
            // n·ln10 < 10^96 for |n| <= 4.4e5; r = x − n·ln10 via the wide signed add.
            U320 w = U320_LN10_WIDE_COEFF;
            U320 nLn10 = mul_320_320x64(w.dw0, w.dw1, w.dw2, w.dw3, w.dw4, Math.abs((long) n));
            r = d48_addWide(d48_signFlag(xd), d48_qExp(xd), new U320(xd.coeffDw0, xd.coeffDw1, xd.coeffDw2, 0L, 0L),
                n > 0, LN10_WIDE_QEXP, nLn10);
        }

        // exp(r) = exp(r/8)^8 -- three squarings.
        D48 rPrime = d48_divide(r, D48_EIGHT);
        D48 e = d48_padeEval(rPrime, padeExpPWeights, padeExpQWeights);
        e = d48_square(e);
        e = d48_square(e);
        e = d48_square(e);
        return new Scaled(e, n);
    }

    /// 10^xd = z*10^n for a non-integer xd with |round(xd)| <= 6200.
    static Scaled exp10Scaled_d48(D48 xd) {
        D48 nDec = d48_roundToIntegralTiesToAway(xd);
        int nLong = (int) d48_toLongOrMin(nDec);
        D48 r = d48_subtract(xd, nDec);
        D48 rPrime = d48_divide(r, D48_EIGHT);
        D48 z = d48_padeEval(rPrime, padeExp10PWeights, padeExp10QWeights);
        z = d48_square(z);
        z = d48_square(z);
        z = d48_square(z);
        return new Scaled(z, nLong);
    }

    // ----- Rounding into Decimal128 -----

    /// Error bound of the D48 exp / exp10 kernels in units of the last digit: the
    /// measured maximum on transc_truth.txt is 42 (TestD48Bounds); ×250 slack.
    static final U320 E_EXP_D48 = new U320(10_000L);

    /// +/-exp(z)^8 scaled by 10^n, rounded once into decimal128; a non-special exp /
    /// exp10 / pow / large-n pown result is irrational, hence Inexact. `sign` is the
    /// result's sign: false except for pown of a negative base to an odd large n
    /// (PownLargeNWorkOrder.md LN-5).
    static Decimal128 finalizeScaled(boolean sign, D48 e, int n, int rounding, Context ctxnull) {
        Decimal128 result = finalize_256_ctxnull(sign, d48_qExp(e) + n,
            new U256(e.coeffDw0, e.coeffDw1, e.coeffDw2, 0L), RESIDUE_EXACT, rounding, ctxnull);
        return d48_forceInexact(result, ctxnull);
    }

    static boolean ambiguousScaled(Scaled s, U320 e) {
        return d48_ambiguous(new U320(s.z.coeffDw0, s.z.coeffDw1, s.z.coeffDw2, 0L, 0L), d48_qExp(s.z) + s.n, e);
    }

    /// +/-10^xd when it needs no kernel: an exact integer power, or certain overflow /
    /// underflow. nil otherwise. `sign` as for finalizeScaled.
    static Decimal128 exp10Trivial(boolean sign, D48 xd, int rounding, Context ctxnull) {
        long l = d48_toLongOrMin(xd);
        if (l != Long.MIN_VALUE) {
            if (l > 6144) {
                return finalizeOverflow_ctxnull(sign, rounding, ctxnull);
            }
            if (l < -6176) {
                return finalizeUnderflowFullySwamped(sign, rounding, ctxnull);
            }
            return finalize_128_ctxnull(sign, (int) l, new U128(1L, 0L), RESIDUE_EXACT, rounding, ctxnull);
        }
        long nLong = d48_toLongOrMin(d48_roundToIntegralTiesToAway(xd));
        if (nLong == Long.MIN_VALUE) {
            return (d48_signFlag(xd)) ? finalizeUnderflowFullySwamped(sign, rounding, ctxnull)
                : finalizeOverflow_ctxnull(sign, rounding, ctxnull);
        }
        if (nLong > 6200) {
            return finalizeOverflow_ctxnull(sign, rounding, ctxnull);
        }
        if (nLong < -6200) {
            return finalizeUnderflowFullySwamped(sign, rounding, ctxnull);
        }
        return null;
    }

    /// exp(x) for a finite non-zero x. Results within 10^4 units of a rounding
    /// boundary go to the tiny-argument rule; one it doesn't decide is rounded as
    /// is (the documented 1-ulp gap, CrossPlatformArchitecture.md).
    static Decimal128 expImplFNZ_d48(Decimal128 x, int rounding, Context ctxnull) {
        // |x| ≥ 10^6: exp certainly overflows (x > 0) or underflows to 0 (x < 0).
        if (d128_sciExp(x) >= 6) {
            return (d128_signFlag(x)) ? finalizeUnderflowFullySwamped(false, rounding, ctxnull)
                : finalizeOverflow_ctxnull(false, rounding, ctxnull);
        }
        Scaled s = expScaled_d48(x);
        if (ambiguousScaled(s, E_EXP_D48) && (d128_sciExp(x) < TINY_SCI_EXP)) {
            return d48_forceInexact(d48_onePlusTiny(!d128_signFlag(x), rounding, ctxnull), ctxnull);
        }
        return finalizeScaled(false, s.z, s.n, rounding, ctxnull);
    }

    /// 10^xd for a D48 argument, rounded once (the exp10 entry; also tests).
    static Decimal128 d128_exp10_from_d48(D48 xd, int rounding, Context ctxnull) {
        Decimal128 t = exp10Trivial(false, xd, rounding, ctxnull);
        if (t != null) {
            return t;
        }
        Scaled s = exp10Scaled_d48(xd);
        return finalizeScaled(false, s.z, s.n, rounding, ctxnull);
    }

    /// exp10(x) for a finite non-zero x; the tiny rule as for exp, on u = x*ln10.
    static Decimal128 exp10ImplFNZ_d48(Decimal128 x, int rounding, Context ctxnull) {
        D48 xd = d48_fromD128(x, d128_signFlag(x));
        Decimal128 t = exp10Trivial(false, xd, rounding, ctxnull);
        if (t != null) {
            return t;
        }
        Scaled s = exp10Scaled_d48(xd);
        if (ambiguousScaled(s, E_EXP_D48) && (d128_sciExp(x) < TINY_SCI_EXP - 1)) {
            return d48_forceInexact(d48_onePlusTiny(!d128_signFlag(x), rounding, ctxnull), ctxnull);
        }
        return finalizeScaled(false, s.z, s.n, rounding, ctxnull);
    }
}
