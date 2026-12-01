// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core;

import static com.decimal128.java.internal.core.D48.D48_ZERO;
import static com.decimal128.java.internal.core.D48.d48_isZero;
import static com.decimal128.java.internal.core.D48.d48_qExp;
import static com.decimal128.java.internal.core.D48.d48_signFlag;
import static com.decimal128.java.internal.core.D48Finalize.d48_finalize_320;
import static com.decimal128.java.internal.core.Residue.residueSubtractionInverse;
import static com.decimal128.java.internal.primitive.DivPow10RecipMul320.divPow10_checked_q320res;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_EXACT;
import static com.decimal128.java.internal.primitive.U320.add_320_320x320;
import static com.decimal128.java.internal.primitive.U320.cmp_int_320x320;
import static com.decimal128.java.internal.primitive.U320.sub_320_320x320;
import static com.decimal128.java.internal.primitive.U320Mul.mulPow10_320;
import static com.decimal128.java.internal.primitive.U320Mul.mul_320_192x192;
import static com.decimal128.java.internal.primitive.U320Pow10.digitLen_320;
import static com.decimal128.java.internal.primitive.Verify.verify;

import com.decimal128.java.internal.primitive.Quot320Residue;
import com.decimal128.java.internal.primitive.U320;

// D48 fused multiply-add (round-half-even): x * y + c in one rounding step. The
// product is an exact U320 (<= 96 digits); d48_addWide aligns it against c and rounds
// once. Sizing (D48ZigPrototypeWorkOrder.md Section 2): the like-sign sum stays
// < 10^96, the unlike-sign shift fills U320 to 96 digits. There is no exact-alignment
// shortcut: it measured no gain.
public final class D48Fma {

    private D48Fma() {
    }

    private static D48 d48_addWideLikeSign(boolean sign, int mQ, U320 mCoeff, int nQ, U320 nCoeff) {
        int qDelta = mQ - nQ;
        verify("", () -> qDelta >= 0);
        int mDigitLen = digitLen_320(mCoeff.dw0, mCoeff.dw1, mCoeff.dw2, mCoeff.dw3, mCoeff.dw4);
        int headroom = Math.max(0, 48 - mDigitLen);
        int shiftLeft = Math.min(qDelta, headroom);

        U320 mAligned = (shiftLeft == 0)
            ? mCoeff : mulPow10_320(mCoeff.dw0, mCoeff.dw1, mCoeff.dw2, mCoeff.dw3, mCoeff.dw4, shiftLeft);
        int qAlign = mQ - shiftLeft;
        int gap = qAlign - nQ;
        verify("", () -> gap >= 0);

        Quot320Residue qr = divPow10_checked_q320res(nCoeff.dw0, nCoeff.dw1, nCoeff.dw2, nCoeff.dw3, nCoeff.dw4, gap);
        U320 coeffSum = add_320_320x320(mAligned.dw0, mAligned.dw1, mAligned.dw2, mAligned.dw3, mAligned.dw4,
            qr.quotDw0, qr.quotDw1, qr.quotDw2, qr.quotDw3, qr.quotDw4);   // < 10^96 (sizing §2)
        return d48_finalize_320(sign, qAlign, coeffSum, qr.residue);
    }

    private static D48 d48_addWideUnlikeSign(
            boolean mSign, int mQ, U320 mCoeff, boolean nSign, int nQ, U320 nCoeff) {
        int qDelta = mQ - nQ;
        verify("", () -> qDelta >= 0);
        int mDigitLen = digitLen_320(mCoeff.dw0, mCoeff.dw1, mCoeff.dw2, mCoeff.dw3, mCoeff.dw4);
        // Shift m left as far as U320 capacity (96 digits) allows: exact when
        // cancellation can matter.
        int headroom = Math.max(0, 96 - mDigitLen);
        int shiftLeft = Math.min(qDelta, headroom);

        U320 mAligned = (shiftLeft == 0)
            ? mCoeff : mulPow10_320(mCoeff.dw0, mCoeff.dw1, mCoeff.dw2, mCoeff.dw3, mCoeff.dw4, shiftLeft);
        int qAlign = mQ - shiftLeft;
        int gap = qAlign - nQ;
        verify("", () -> gap >= 0);

        Quot320Residue qr = divPow10_checked_q320res(nCoeff.dw0, nCoeff.dw1, nCoeff.dw2, nCoeff.dw3, nCoeff.dw4, gap);
        int residue = qr.residue;

        int c = cmp_int_320x320(mAligned.dw0, mAligned.dw1, mAligned.dw2, mAligned.dw3, mAligned.dw4,
            qr.quotDw0, qr.quotDw1, qr.quotDw2, qr.quotDw3, qr.quotDw4);
        if ((c == 0) && (residue == RESIDUE_EXACT)) {
            return D48_ZERO;
        }
        if (c < 0) {
            // |n| > |m|: the result takes n's sign; m was exact, no inversion.
            U320 d = sub_320_320x320(qr.quotDw0, qr.quotDw1, qr.quotDw2, qr.quotDw3, qr.quotDw4,
                mAligned.dw0, mAligned.dw1, mAligned.dw2, mAligned.dw3, mAligned.dw4);
            return d48_finalize_320(nSign, qAlign, d, residue);
        }
        U320 diff = sub_320_320x320(mAligned.dw0, mAligned.dw1, mAligned.dw2, mAligned.dw3, mAligned.dw4,
            qr.quotDw0, qr.quotDw1, qr.quotDw2, qr.quotDw3, qr.quotDw4);
        // |m| >= |n|: the result takes m's sign; a non-exact n-residue means diff
        // is one ULP too large by a sub-ULP amount -- decrement and invert the
        // residue.
        if (residue == RESIDUE_EXACT) {
            return d48_finalize_320(mSign, qAlign, diff, RESIDUE_EXACT);
        }
        U320 dec = sub_320_320x320(diff.dw0, diff.dw1, diff.dw2, diff.dw3, diff.dw4, 1L, 0L, 0L, 0L, 0L);
        return d48_finalize_320(mSign, qAlign, dec, residueSubtractionInverse(residue));
    }

    /// prod + c for an exact wide product (sign, qExp, U320 coefficient) and a
    /// value c, rounded once. Also exp's range reduction x - n*ln10.
    public static D48 d48_addWide(
            boolean prodSign, int prodQ, U320 prodCoeff, boolean cSign, int cQ, U320 cCoeff) {
        // m = the side with the larger qExp; n = the other.
        if (prodQ >= cQ) {
            if (prodSign == cSign) {
                return d48_addWideLikeSign(prodSign, prodQ, prodCoeff, cQ, cCoeff);
            }
            return d48_addWideUnlikeSign(prodSign, prodQ, prodCoeff, cSign, cQ, cCoeff);
        }
        if (prodSign == cSign) {
            return d48_addWideLikeSign(cSign, cQ, cCoeff, prodQ, prodCoeff);
        }
        return d48_addWideUnlikeSign(cSign, cQ, cCoeff, prodSign, prodQ, prodCoeff);
    }

    // D48 fused multiply-add (ties-to-even): x*y + c with one rounding.
    public static D48 d48_fma(D48 x, D48 y, D48 c) {
        U320 prod = mul_320_192x192(x.coeffDw0, x.coeffDw1, x.coeffDw2, y.coeffDw0, y.coeffDw1, y.coeffDw2);
        if (prod.isZero()) {
            return c;   // x·y == 0: the result is exactly c
        }
        boolean prodSign = d48_signFlag(x) != d48_signFlag(y);
        int prodQ = d48_qExp(x) + d48_qExp(y);
        if (d48_isZero(c)) {
            return d48_finalize_320(prodSign, prodQ, prod, RESIDUE_EXACT);
        }
        return d48_addWide(prodSign, prodQ, prod, d48_signFlag(c), d48_qExp(c),
            new U320(c.coeffDw0, c.coeffDw1, c.coeffDw2, 0L, 0L));
    }
}
