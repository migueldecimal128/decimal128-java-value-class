// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.math;

import static com.decimal128.java.Decimal128.d128_hi49;
import static com.decimal128.java.Decimal128.d128_qExp;
import static com.decimal128.java.Decimal128.d128_ubdLo64;
import static com.decimal128.java.internal.core.D48.d48_digitLen;
import static com.decimal128.java.internal.core.D48.d48_fromInt32;
import static com.decimal128.java.internal.core.D48.d48_multiply;
import static com.decimal128.java.internal.core.D48.d48_sciExp;
import static com.decimal128.java.internal.core.D48AddSub.d48_add;
import static com.decimal128.java.internal.core.D48AddSub.d48_subtract;
import static com.decimal128.java.internal.core.D48Compare.d48_cmpMag;
import static com.decimal128.java.internal.core.D48Div.d48_divide;
import static com.decimal128.java.internal.core.D48Fma.d48_fma;
import static com.decimal128.java.internal.core.D48Sqrt.d48_sqrt;
import static com.decimal128.java.internal.math.D48LogConstants.D48_LN10;
import static com.decimal128.java.internal.math.D48LogConstants.D48_LN_TABLE;
import static com.decimal128.java.internal.math.D48LogConstants.D48_LOG10_TABLE;
import static com.decimal128.java.internal.math.D48LogConstants.D48_ONE;
import static com.decimal128.java.internal.math.D48LogConstants.D48_Z_THRESHOLD;
import static com.decimal128.java.internal.math.D48LogConstants.padeLnPWeights;
import static com.decimal128.java.internal.math.D48LogConstants.padeLog10PWeights;
import static com.decimal128.java.internal.math.D48LogConstants.padeLogQWeights;
import static com.decimal128.java.internal.primitive.DivPow10RecipMul320.divPow10_checked_q320res;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_GT_HALF;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_HALF;

import com.decimal128.java.Decimal128;
import com.decimal128.java.internal.core.D48;
import com.decimal128.java.internal.primitive.Quot320Residue;

// ln / log10 over the 48-digit D48 domain: argument reduction x = k * 10^e,
// square-root reduction until |c' - 1| < 0.02, then the [11/12] Pade kernel
// (D48LogConstants).
//
// In Java: imports only the D48 constants (J-14).
public final class D128LogD48 {

    private D128LogD48() {
    }

    /// Decimal128 -> D48, exact: a 34-digit coefficient fits the low two limbs.
    static D48 d48_fromD128(Decimal128 x, boolean sign) {
        return new D48(sign, d128_qExp(x), d128_ubdLo64(x), d128_hi49(x), 0L);
    }

    /// P(z)/Q(z) by Horner's method with fused multiply-adds. Shared by the
    /// ln/log10 and exp/exp10 kernels.
    static D48 d48_padeEval(D48 zArg, D48[] P, D48[] Q) {
        D48 pAcc = P[P.length - 1];
        int i = P.length - 2;
        while (i >= 0) {
            pAcc = d48_fma(pAcc, zArg, P[i]);
            i -= 1;
        }
        D48 qAcc = Q[Q.length - 1];
        i = Q.length - 2;
        while (i >= 0) {
            qAcc = d48_fma(qAcc, zArg, Q[i]);
            i -= 1;
        }
        return d48_divide(pAcc, qAcc);
    }

    /// The leading decimal digit of x rounded to nearest (ties away), in [1,10];
    /// callers treat 10 as 1 with the exponent bumped.
    private static int extractKMostSigDigitRounded(D48 x) {
        int digitLen = d48_digitLen(x);
        if (digitLen == 1) {
            return (int) x.coeffDw0;
        }
        Quot320Residue qr = divPow10_checked_q320res(x.coeffDw0, x.coeffDw1, x.coeffDw2, 0L, 0L, digitLen - 1);
        int d = (int) qr.quotDw0;
        if (qr.residue == RESIDUE_HALF || qr.residue == RESIDUE_GT_HALF) {
            d += 1;   // ties away from zero
        }
        return d;
    }

    /// The 48-digit ln / log10 of a positive finite-nonzero value, before lowering
    /// to Decimal128; pow consumes it directly so y * log10(x) keeps full precision.
    /// `xd` is the sign-stripped operand.
    static D48 d48_logMagnitude(D48 xd, boolean isLog10) {
        // Argument reduction: x = k·10^e with k the rounded leading digit, so
        // c' = x / (k·10^e) ∈ [~0.75, 1.5).
        int eExp = d48_sciExp(xd);
        int k = extractKMostSigDigitRounded(xd);
        if (k == 10) {
            k = 1;
            eExp += 1;
        }

        D48 divisor = new D48(false, eExp, k, 0L, 0L);
        D48 cPrime = d48_divide(xd, divisor);

        // Square-root reduction until |c' − 1| < 0.02; ln(c') = 2^N · ln(c'^(1/2^N)).
        D48 zArg = d48_subtract(cPrime, D48_ONE);
        int sqrtCount = 0;
        while (d48_cmpMag(zArg, D48_Z_THRESHOLD) >= 0) {
            cPrime = d48_sqrt(cPrime);
            zArg = d48_subtract(cPrime, D48_ONE);
            sqrtCount += 1;
        }

        D48[] pWeights = (isLog10) ? padeLog10PWeights : padeLnPWeights;
        D48 r = d48_padeEval(zArg, pWeights, padeLogQWeights);
        r = d48_multiply(r, zArg);                     // log(c'^(1/2^N)) ≈ z·P(z)/Q(z)
        D48 twoPowN = d48_fromInt32(1 << sqrtCount);   // 2^N
        D48 eVal = d48_fromInt32(eExp);

        if (isLog10) {
            // log10(x) = 2^N·r + log10(k) + e
            r = d48_fma(r, twoPowN, D48_LOG10_TABLE[k]);
            r = d48_add(r, eVal);
        } else {
            // ln(x) = 2^N·r + ln(k) + e·ln(10)
            r = d48_fma(r, twoPowN, D48_LN_TABLE[k]);
            r = d48_fma(eVal, D48_LN10, r);
        }
        return r;
    }
}
