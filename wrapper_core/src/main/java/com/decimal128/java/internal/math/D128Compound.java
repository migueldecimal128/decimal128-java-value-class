// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.math;

import com.decimal128.java.internal.core.Context;
import com.decimal128.java.Decimal128;
import com.decimal128.java.internal.core.D48;
import com.decimal128.java.internal.primitive.Quot320Residue;
import com.decimal128.java.internal.primitive.U128;
import com.decimal128.java.internal.primitive.U320;

import static com.decimal128.java.internal.core.Context.ctxNanOperand1_ctxnull;
import static com.decimal128.java.internal.core.Context.ctxSignalDivByZero_ctxnull;
import static com.decimal128.java.internal.core.Context.ctxSignalInvalidOperation_ctxnull;
import static com.decimal128.java.Decimal128.D128_POS_INFINITY;
import static com.decimal128.java.Decimal128.D128_ZERO;
import static com.decimal128.java.Decimal128.d128_fromInt64;
import static com.decimal128.java.Decimal128.d128_isFIN;
import static com.decimal128.java.Decimal128.d128_isINF;
import static com.decimal128.java.Decimal128.d128_isNAN;
import static com.decimal128.java.Decimal128.d128_isQNAN;
import static com.decimal128.java.Decimal128.d128_isZER;
import static com.decimal128.java.Decimal128.d128_qExp;
import static com.decimal128.java.Decimal128.d128_sciExp;
import static com.decimal128.java.internal.core.D48.D48_DIGITS;
import static com.decimal128.java.internal.core.D48.d48_fromInt32;
import static com.decimal128.java.internal.core.D48.d48_fromSignQExp_64x64x64;
import static com.decimal128.java.internal.core.D48.d48_isZero;
import static com.decimal128.java.internal.core.D48.d48_qExp;
import static com.decimal128.java.internal.core.D48.d48_signFlag;
import static com.decimal128.java.internal.core.D48.d48_u320;
import static com.decimal128.java.internal.core.D48AddSub.d48_add;
import static com.decimal128.java.internal.core.D48AddSub.d48_subtract;
import static com.decimal128.java.internal.math.D128LogD48.d48_fromD128;
import static com.decimal128.java.internal.math.D128Pown.pown_d48Negative;
import static com.decimal128.java.internal.math.D128Pown.pown_d48Positive;
import static com.decimal128.java.internal.math.D128Pown.pown_negativeExactCoeff;
import static com.decimal128.java.internal.math.D128Pown.pown_positiveExactCoeff;
import static com.decimal128.java.internal.primitive.DivPow10RecipMul320.divPow10_q320res_320_recipmul_1;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_EXACT;
import static com.decimal128.java.internal.primitive.U320.add_320_320x320;
import static com.decimal128.java.internal.primitive.U320.sub_320_320x320;
import static com.decimal128.java.internal.primitive.U320Mul.mulPow10_320;
import static com.decimal128.java.internal.primitive.U320Pow10.digitLen_320;
import static com.decimal128.java.Decimal128.d128_signFlag;
import static com.decimal128.java.Decimal128.d128_zero;
import static com.decimal128.java.internal.core.D128ArithAdd.d128_add_rnd_ctxnull;
import static com.decimal128.java.internal.math.D128Pown.d128_pown_rnd_ctxnull;
import static com.decimal128.java.internal.core.InvalidCause.COMPOUND_X_LT_NEG_ONE;
import static com.decimal128.java.internal.core.Round.ROUND_TIES_TO_EVEN;
import static com.decimal128.java.internal.primitive.Verify.verify;
import static com.decimal128.java.internal.core.Round.ROUND_05_UP;
import static com.decimal128.java.internal.core.Round.ROUND_TOWARD_ZERO;
import static com.decimal128.java.internal.core.Round05Up.round05Up_finish_ctxnull;

// IEEE 754-2019 Section 9.2 compound(x, n) = (1+x)^n for x >= -1 and integer n.
// Form t = 1+x, reject x < -1, then raise t to the n -- never from a t rounded to 34
// digits, whose error the power multiplies by |n| (CompoundD48OnePlusXWorkOrder.md).
// Three cases by the digit span of 1 + x:
//   - at most 34 digits: t is an exact D128, so the D128 add and pown are already
//     correctly rounded (the fast path, and the common case for rates);
//   - 35..48 digits: t is exact in D48;
//   - more than 48: t is 1 + x rounded to odd at 48 digits, which keeps the side
//     of the dropped part for the final rounding in the directed modes.
// Past the fast path, t^n runs on pown's D48 bodies (n = 2 and n = -1 included,
// CX-3) and is rounded once; n = 1 is the single D128 add. x = -1 (t = 0) and the
// special classes are handled directly; a zero result carries the preferred
// exponent |n| * min(0, Q(x)), clamped to the exponent range.
public final class D128Compound {

    private static final D48 D48_COMPOUND_ONE = d48_fromInt32(1);

    private static final Decimal128 D128_COMPOUND_ONE = d128_fromInt64(1);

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

    // IEEE 754-2019 Section 9.2 compound(x, n) = (1 + x)^n for x >= -1 and integer
    // n. Correctly rounded, except within the documented 1-ulp gap
    // (CrossPlatformArchitecture.md, "Transcendental accuracy").
    public static Decimal128 d128_compound_rnd_ctxnull(Decimal128 x, int n, int rounding, Context ctxnull) {
        if (rounding == ROUND_05_UP) {
            // Cold route: toward zero, then fix the last digit (Round05Up.java).
            Context tz = new Context(ROUND_TOWARD_ZERO);
            Decimal128 t = d128_compound_rnd_ctxnull(x, n, ROUND_TOWARD_ZERO, tz);
            return round05Up_finish_ctxnull(t, tz.flags, ctxnull);
        }
        if (d128_isFIN(x)) {
            if (d128_isZER(x)) {
                return d128_fromInt64(1); // (1 +- 0)^n = 1
            }
            return compoundFNZ(x, n, rounding, ctxnull);
        }
        if (d128_isNAN(x)) {
            // compound(x, 0) is 1 for a quiet NaN (IEEE 754-2019 §9.2).
            if (n == 0 && d128_isQNAN(x)) {
                return d128_fromInt64(1);
            }
            return ctxNanOperand1_ctxnull(ctxnull, x);
        }
        verify("", () -> d128_isINF(x));
        if (d128_signFlag(x)) {
            return ctxSignalInvalidOperation_ctxnull(ctxnull, COMPOUND_X_LT_NEG_ONE); // -inf < -1
        }
        if (n > 0) {
            return D128_POS_INFINITY; // (1 + inf)^(n>0) = +inf
        }
        if (n == 0) {
            return d128_fromInt64(1); // compound(+inf, 0) = 1
        }
        return D128_ZERO; // n < 0 -> +0
    }

    private static Decimal128 compoundFNZ(Decimal128 x, int n, int rounding, Context ctxnull) {
        int span = compoundOnePlusXSpan(x);
        if (span <= 34) {
            // 1 + x is an exact D128: the add below never rounds.
            Decimal128 t = d128_add_rnd_ctxnull(D128_COMPOUND_ONE, x, rounding, ctxnull);
            if (d128_signFlag(t) && !d128_isZER(t)) {
                return ctxSignalInvalidOperation_ctxnull(ctxnull, COMPOUND_X_LT_NEG_ONE); // x < -1
            }
            if (n == 0) {
                return d128_fromInt64(1);
            }
            if (d128_isZER(t)) {
                return compoundMinusOne(x, n, ctxnull);
            }
            return compoundZeroResult(x, n, d128_pown_rnd_ctxnull(t, n, rounding, ctxnull));
        }
        // t = 1 + x in D48. Rounding to 48 digits never changes the sign or makes a
        // non-zero sum zero, so the sign and zero tests below are exact.
        D48 t = d48_add(D48_COMPOUND_ONE, d48_fromD128(x, d128_signFlag(x)));
        if (d48_signFlag(t) && !d48_isZero(t)) {
            return ctxSignalInvalidOperation_ctxnull(ctxnull, COMPOUND_X_LT_NEG_ONE); // x < -1
        }
        if (n == 0) {
            return d128_fromInt64(1);
        }
        if (d48_isZero(t)) {
            return compoundMinusOne(x, n, ctxnull);
        }
        if (n == 1) {
            return d128_add_rnd_ctxnull(D128_COMPOUND_ONE, x, rounding, ctxnull); // one rounding already
        }
        if (span > D48_DIGITS) {
            t = compoundRoundToOdd(x, t);
        }
        return compoundZeroResult(x, n, compoundPowerD48(t, span <= D48_DIGITS, n, rounding, ctxnull));
    }

    /// x = -1 exactly (n != 0): +inf with divideByZero for n < 0, else +0 with the
    /// preferred exponent floor(n*min(0, Q(x))).
    private static Decimal128 compoundMinusOne(Decimal128 x, int n, Context ctxnull) {
        if (n < 0) {
            return ctxSignalDivByZero_ctxnull(ctxnull, false); // +inf
        }
        int nCapped = Math.min(n, 10000);
        return d128_zero(false, nCapped * Math.min(0, d128_qExp(x)));
    }

    /// A zero power takes the preferred exponent floor(|n|*min(0, Q(x))).
    private static Decimal128 compoundZeroResult(Decimal128 x, int n, Decimal128 result) {
        if (d128_isZER(result)) {
            // |n| capped so the product stays in range; Q(x) <= -1 already gives <= -10^4.
            long absN = Math.min(Math.abs((long) n), 10_000L);
            int qPreferred = (int) Math.max(Math.min(absN * (long) Math.min(0, d128_qExp(x)), 6111L), -6176L);
            return d128_zero(false, qPreferred);
        }
        return result;
    }

    /// t^n (n not in {0, 1}) for t = 1 + x > 0 held in D48, rounded once into
    /// decimal128. `tExact`: t is 1 + x exactly (else it is rounded to odd and the
    /// result inexact).
    private static Decimal128 compoundPowerD48(D48 t, boolean tExact, int n, int rounding, Context ctxnull) {
        // The exact rules need t exact and its stripped coefficient in a U128.
        D48 s = t;
        boolean rulesApply = false;
        if (tExact) {
            s = compoundStripToU128(t);
            rulesApply = (s.coeffDw2 == 0L);
        }
        if (n > 0) {
            boolean exact = rulesApply && pown_positiveExactCoeff(new U128(s.coeffDw0, s.coeffDw1), n);
            return pown_d48Positive(t, n, exact, rounding, ctxnull);
        }
        long absPow = -(long) n;   // Integer.MIN_VALUE safe
        if (rulesApply) {
            // The preferred exponent is -absPow*Q(t), from t before stripping.
            Decimal128 exact = pown_negativeExactCoeff(false, new U128(s.coeffDw0, s.coeffDw1), d48_qExp(s), d48_qExp(t), absPow, rounding, ctxnull);
            if (exact != null) {
                return exact;
            }
        }
        return pown_d48Negative(t, absPow, rounding, ctxnull);
    }

    /// The digit span of 1 + x: from 10^max(sciExp(x), 0) down to 10^min(qExp(x), 0).
    /// A span of at most k means 1 + x is exact in k digits. Over 48 it is not exact:
    /// that needs |x| < 10^-14 or x >= 10^48, where nothing cancels. (Cancellation only
    /// shortens span-35 sums, x in (-1, -0.1] with qExp -34; they take the D48 path.)
    private static int compoundOnePlusXSpan(Decimal128 x) {
        return Math.max(d128_sciExp(x), 0) - Math.min(d128_qExp(x), 0) + 1;
    }

    /// 1 + x rounded to odd at 48 digits, from t = 1 + x rounded ties-to-even (span >
    /// 48). Round-to-odd truncates and, if anything was dropped, makes the last digit
    /// odd: of the two 48-digit neighbours of 1 + x exactly one is odd, and t is one
    /// of them. If t is even, step one unit toward 1 + x. The side comes from the
    /// residual r = (1 + x) - t, whose inner difference is exact in D48: span > 48
    /// means x >= 10^48 (t - x is a few units of t's last digit) or |x| < 10^-14
    /// (t - 1 has at most 34 digits); the outer one only needs its sign, which
    /// rounding keeps.
    private static D48 compoundRoundToOdd(Decimal128 x, D48 t48) {
        D48 one = D48_COMPOUND_ONE;
        D48 x48 = d48_fromD128(x, d128_signFlag(x));
        D48 r = (d128_sciExp(x) >= D48_DIGITS)
            ? d48_subtract(one, d48_subtract(t48, x48))
            : d48_subtract(x48, d48_subtract(t48, one));
        if (d48_isZero(r)) {
            return t48;   // 1 + x was exact after all
        }
        // Put t on the 48-digit grid so a unit is its last digit.
        U320 c = d48_u320(t48);
        int q = d48_qExp(t48);
        int len = digitLen_320(c.dw0, c.dw1, c.dw2, c.dw3, c.dw4);
        if (len < D48_DIGITS) {
            c = mulPow10_320(c.dw0, c.dw1, c.dw2, c.dw3, c.dw4, D48_DIGITS - len);
            q -= D48_DIGITS - len;
        }
        if ((c.dw0 & 1L) == 0L) {
            // t is even: 999...9 is odd, so a step up never reaches 49 digits.
            c = (d48_signFlag(r))
                ? sub_320_320x320(c.dw0, c.dw1, c.dw2, c.dw3, c.dw4, 1L, 0L, 0L, 0L, 0L)
                : add_320_320x320(c.dw0, c.dw1, c.dw2, c.dw3, c.dw4, 1L, 0L, 0L, 0L, 0L);
        }
        return d48_fromSignQExp_64x64x64(false, q, c.dw0, c.dw1, c.dw2);
    }

    /// t with trailing zeros stripped while its coefficient needs the third limb.
    /// A stripped coefficient >= 2^128 satisfies neither exact rule for t = 1 + x
    /// with a 34-digit x: c'^n < 10^34 fails outright, and c' = 5^b >= 2^128 (b = 56,
    /// m = 2) would need x to span at least 39 digits.
    private static D48 compoundStripToU128(D48 t) {
        U320 c = d48_u320(t);
        int q = d48_qExp(t);
        while (c.dw2 != 0L) {
            Quot320Residue qr = divPow10_q320res_320_recipmul_1(c.dw0, c.dw1, c.dw2, c.dw3, c.dw4);
            if (qr.residue != RESIDUE_EXACT) {
                break;
            }
            c = qr.quot();
            q += 1;
        }
        return d48_fromSignQExp_64x64x64(false, q, c.dw0, c.dw1, c.dw2);
    }
}
