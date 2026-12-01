// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core;

import static com.decimal128.java.internal.core.D48.D48_ZERO;
import static com.decimal128.java.internal.core.D48.d48_digitLen;
import static com.decimal128.java.internal.core.D48.d48_isZero;
import static com.decimal128.java.internal.core.D48.d48_negated;
import static com.decimal128.java.internal.core.D48.d48_qExp;
import static com.decimal128.java.internal.core.D48.d48_signFlag;
import static com.decimal128.java.internal.core.D48Compare.d48_cmpMag;
import static com.decimal128.java.internal.core.D48Finalize.d48_finalize_320;
import static com.decimal128.java.internal.core.Residue.residueSubtractionInverse;
import static com.decimal128.java.internal.primitive.DivPow10RecipMul320.divPow10_q320res;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_EXACT;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_GT_HALF;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_LT_HALF;
import static com.decimal128.java.internal.primitive.U320.add_320_320x320;
import static com.decimal128.java.internal.primitive.U320.cmp_int_320x320;
import static com.decimal128.java.internal.primitive.U320.sub_320_320x320;
import static com.decimal128.java.internal.primitive.U320Mul.mulPow10_320;
import static com.decimal128.java.internal.primitive.U320Pow10.cmp_int_320_pow10;
import static com.decimal128.java.internal.primitive.U320Pow10.residueFromRemainderPow10_320;
import static com.decimal128.java.internal.primitive.Verify.verify;

import com.decimal128.java.internal.primitive.Quot320Residue;
import com.decimal128.java.internal.primitive.U320;

// D48 add/subtract (round-half-even, no flags): aligns the operands by exponent,
// folding the smaller operand's shifted-out digits into a residue, then routes through
// d48_finalize_320. Intermediates are U320.
public final class D48AddSub {

    private D48AddSub() {
    }

    // D48 add/subtract (ties-to-even, no flags). Mirrors D38AddSub: aligns
    // operands by exponent, folding the smaller operand's shifted-out digits into a
    // residue, then routes through d48_finalize_320. Intermediates are U320.
    public static D48 d48_add(D48 x, D48 y) {
        // A zero operand must short-circuit: the alignment paths would shift the
        // non-zero operand down and shred its precision.
        if (d48_isZero(y)) {
            return x;
        }
        if (d48_isZero(x)) {
            return y;
        }
        if (x.qExpAndSignBit == y.qExpAndSignBit) {
            return d48_addAlignedLikeSign(x, y);
        }
        if (d48_qExp(x) == d48_qExp(y)) {
            return d48_addAlignedUnlikeSign(x, y);
        }
        if (d48_signFlag(x) == d48_signFlag(y)) {
            return d48_addUnalignedLikeSign(x, y);
        }
        return d48_addUnalignedUnlikeSign(x, y);
    }

    public static D48 d48_subtract(D48 x, D48 y) {
        return d48_add(x, d48_negated(y));
    }

    private static D48 d48_addAlignedLikeSign(D48 x, D48 y) {
        U320 sum = add_320_320x320(x.coeffDw0, x.coeffDw1, x.coeffDw2, 0L, 0L, y.coeffDw0, y.coeffDw1, y.coeffDw2,
            0L, 0L);
        if (cmp_int_320_pow10(sum.dw0, sum.dw1, sum.dw2, sum.dw3, sum.dw4, 48) < 0) {
            return new D48(x.qExpAndSignBit, sum.dw0, sum.dw1, sum.dw2);
        }
        return d48_finalize_320(d48_signFlag(x), d48_qExp(x), sum, RESIDUE_EXACT);
    }

    private static D48 d48_addAlignedUnlikeSign(D48 x, D48 y) {
        verify("", () -> d48_qExp(x) == d48_qExp(y));
        verify("", () -> d48_signFlag(x) != d48_signFlag(y));
        int c = cmp_int_320x320(x.coeffDw0, x.coeffDw1, x.coeffDw2, 0L, 0L, y.coeffDw0, y.coeffDw1, y.coeffDw2, 0L, 0L);
        if (c == 0) {
            return D48_ZERO;
        }
        boolean swap = c < 0;   // |x| < |y|: flip the sign
        U320 diff = (swap)
            ? sub_320_320x320(y.coeffDw0, y.coeffDw1, y.coeffDw2, 0L, 0L, x.coeffDw0, x.coeffDw1, x.coeffDw2, 0L, 0L)
            : sub_320_320x320(x.coeffDw0, x.coeffDw1, x.coeffDw2, 0L, 0L, y.coeffDw0, y.coeffDw1, y.coeffDw2, 0L, 0L);
        return new D48(x.qExpAndSignBit ^ ((swap) ? 1 : 0), diff.dw0, diff.dw1, diff.dw2);
    }

    private static D48 d48_addUnalignedLikeSign(D48 x, D48 y) {
        verify("", () -> d48_digitLen(x) <= 48 && d48_digitLen(y) <= 48);
        verify("", () -> d48_qExp(x) != d48_qExp(y));
        verify("", () -> d48_signFlag(x) == d48_signFlag(y));

        D48 m;
        D48 n;
        if (d48_qExp(x) > d48_qExp(y)) {
            m = x;
            n = y;
        } else {
            m = y;
            n = x;
        }
        int mQ = d48_qExp(m);
        int nQ = d48_qExp(n);
        int mDigitLen = d48_digitLen(m);
        int nDigitLen = d48_digitLen(n);
        int qDelta = mQ - nQ;
        verify("", () -> qDelta > 0);
        int headroom = 48 - mDigitLen;
        int shiftLeft = Math.min(headroom, qDelta);
        U320 z = mulPow10_320(m.coeffDw0, m.coeffDw1, m.coeffDw2, 0L, 0L, shiftLeft);
        int qAlign = mQ - shiftLeft;
        int shiftRight = qAlign - nQ;
        int residue;
        if (shiftRight == 0) {
            verify("", () -> shiftLeft > 0);
            z = add_320_320x320(z.dw0, z.dw1, z.dw2, z.dw3, z.dw4, n.coeffDw0, n.coeffDw1, n.coeffDw2, 0L, 0L);
            residue = RESIDUE_EXACT;
        } else if (shiftRight > nDigitLen) {
            residue = (d48_isZero(n)) ? RESIDUE_EXACT : RESIDUE_LT_HALF;
        } else if (shiftRight == nDigitLen) {
            // n drops entirely: its residue against 10^nDigitLen (<= 10^48).
            residue = residueFromRemainderPow10_320(n.coeffDw0, n.coeffDw1, n.coeffDw2, 0L, 0L, nDigitLen);
        } else {
            Quot320Residue qr = divPow10_q320res(n.coeffDw0, n.coeffDw1, n.coeffDw2, 0L, 0L, shiftRight);
            residue = qr.residue;
            z = add_320_320x320(z.dw0, z.dw1, z.dw2, z.dw3, z.dw4, qr.quotDw0, qr.quotDw1, qr.quotDw2, qr.quotDw3,
                qr.quotDw4);
        }
        return d48_finalize_320(d48_signFlag(m), qAlign, z, residue);
    }

    private static D48 d48_addUnalignedUnlikeSign(D48 x, D48 y) {
        verify("", () -> d48_qExp(x) != d48_qExp(y));
        verify("", () -> d48_signFlag(x) != d48_signFlag(y));
        int cmp = d48_cmpMag(x, y);
        if (cmp > 0) {
            return d48_subMagUnalignedFnzFnz(d48_signFlag(x), x, y);
        } else if (cmp < 0) {
            return d48_subMagUnalignedFnzFnz(d48_signFlag(y), y, x);
        }
        return D48_ZERO;
    }

    // |m| - |s| with sign zSign, for qExp(m) != qExp(s) and |m| > |s|.
    public static D48 d48_subMagUnalignedFnzFnz(boolean zSign, D48 m, D48 s) {
        verify("", () -> d48_qExp(m) != d48_qExp(s));
        verify("", () -> d48_cmpMag(m, s) > 0);
        int mQ = d48_qExp(m);
        int mDigitLen = d48_digitLen(m);
        int sQ = d48_qExp(s);
        int sDigitLen = d48_digitLen(s);
        int gap = mQ - sQ;

        if (gap < 0) {
            // |m| > |s| but qExp(m) < qExp(s): scale s up to m's qExp (exact, fits).
            U320 sUp = mulPow10_320(s.coeffDw0, s.coeffDw1, s.coeffDw2, 0L, 0L, -gap);
            U320 diff = sub_320_320x320(m.coeffDw0, m.coeffDw1, m.coeffDw2, 0L, 0L, sUp.dw0, sUp.dw1, sUp.dw2,
                sUp.dw3, sUp.dw4);
            verify("", () -> cmp_int_320_pow10(diff.dw0, diff.dw1, diff.dw2, diff.dw3, diff.dw4, 48) < 0);
            return new D48(zSign, mQ, diff.dw0, diff.dw1, diff.dw2);
        }

        verify("", () -> mDigitLen <= 48);
        verify("", () -> sDigitLen <= 48);
        int headroomWithGuard = 1 + 48 - mDigitLen;
        int shiftMLeft = Math.min(gap, headroomWithGuard);
        U320 z = mulPow10_320(m.coeffDw0, m.coeffDw1, m.coeffDw2, 0L, 0L, shiftMLeft);

        int qAlign = mQ - shiftMLeft;
        int shiftSRight = qAlign - sQ;
        verify("", () -> shiftSRight >= 0);

        int residue;
        if (shiftSRight == 0) {
            z = sub_320_320x320(z.dw0, z.dw1, z.dw2, z.dw3, z.dw4, s.coeffDw0, s.coeffDw1, s.coeffDw2, 0L, 0L);
            residue = RESIDUE_EXACT;
        } else if (shiftSRight >= sDigitLen) {
            if (shiftSRight > sDigitLen) {
                residue = RESIDUE_GT_HALF;
            } else {
                // s drops entirely: its residue against 10^sDigitLen (<= 10^48).
                residue = residueSubtractionInverse(
                    residueFromRemainderPow10_320(s.coeffDw0, s.coeffDw1, s.coeffDw2, 0L, 0L, sDigitLen));
            }
            int r = residue;
            verify("", () -> r != RESIDUE_EXACT);
            z = sub_320_320x320(z.dw0, z.dw1, z.dw2, z.dw3, z.dw4, 1L, 0L, 0L, 0L, 0L);
        } else {
            Quot320Residue qr = divPow10_q320res(s.coeffDw0, s.coeffDw1, s.coeffDw2, 0L, 0L, shiftSRight);
            z = sub_320_320x320(z.dw0, z.dw1, z.dw2, z.dw3, z.dw4, qr.quotDw0, qr.quotDw1, qr.quotDw2, qr.quotDw3,
                qr.quotDw4);
            residue = residueSubtractionInverse(qr.residue);
            if (qr.residue != RESIDUE_EXACT) {
                z = sub_320_320x320(z.dw0, z.dw1, z.dw2, z.dw3, z.dw4, 1L, 0L, 0L, 0L, 0L);
            }
        }
        return d48_finalize_320(zSign, qAlign, z, residue);
    }
}
