// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core;

import static com.decimal128.java.Decimal128.d128_ubdLo64;
import static com.decimal128.java.Decimal128.d128_ubdHi64;
import com.decimal128.java.Decimal128;

import static com.decimal128.java.internal.core.Context.ctxNanOperand2_ctxnull;
import static com.decimal128.java.Decimal128.d128_hi49;
import static com.decimal128.java.Decimal128.d128_isFiniteNonzero;
import static com.decimal128.java.Decimal128.d128_isNaN;
import static com.decimal128.java.Decimal128.d128_isNotFinite;
import static com.decimal128.java.Decimal128.d128_isZero;
import static com.decimal128.java.Decimal128.d128_qExp;
import static com.decimal128.java.Decimal128.d128_qExpAndSignBit;
import static com.decimal128.java.Decimal128.d128_signFlag;
import static com.decimal128.java.Decimal128.d128_u128;
import static com.decimal128.java.internal.core.D128ArithAdd.addFnzFnz_rnd_ctxnull;
import static com.decimal128.java.internal.core.D128ArithAdd.d128_add_slow_rnd_ctxnull;
import static com.decimal128.java.internal.core.D128ArithCompare.cmpMagFnzFnz;
import static com.decimal128.java.internal.core.Finalize.finalize_128_ctxnull;
import static com.decimal128.java.internal.core.Finalize.finalizeAddSubFnz_128_ctxnull;
import static com.decimal128.java.internal.core.Finalize.finalizeSwampedFnz_128_ctxnull;
import static com.decimal128.java.internal.core.DivPow10.div_128_pow10_checked_q128res;
import static com.decimal128.java.internal.core.Residue.residueFromDecadeWithDigitLen_128;
import static com.decimal128.java.internal.core.Residue.residueSubtractionInverse;
import static com.decimal128.java.internal.core.Round.ROUND_TIES_TO_EVEN;
import static com.decimal128.java.internal.primitive.CalcBitLenDigitLen.digitLen_int_128;
import static com.decimal128.java.internal.primitive.MulPow10.mulPow10_128_128;
import static com.decimal128.java.internal.primitive.PrimitiveTables.cmp_int_128x128_pow10;
import static com.decimal128.java.internal.primitive.PrimitiveTables.isLt_pow10_34_bool_128;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_EXACT;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_LT_HALF;
import static com.decimal128.java.internal.primitive.Tier0.ushr_64_64;
import static com.decimal128.java.internal.primitive.U128Arith.add_128_128x128;
import static com.decimal128.java.internal.primitive.U128Arith.fromLoHi_128_64x64;
import static com.decimal128.java.internal.primitive.U128Arith.isZero_bool_128;
import static com.decimal128.java.internal.primitive.U256AddSub.subAbs_d128swap_128x128;
import static com.decimal128.java.internal.primitive.U128Arith.sub_128_128x128;
import static com.decimal128.java.internal.primitive.Verify.verify;
import static com.decimal128.java.internal.core.Round.ROUND_05_UP;
import static com.decimal128.java.internal.core.Round.ROUND_TOWARD_ZERO;
import static com.decimal128.java.internal.core.Round05Up.round05Up_finish_ctxnull;

import com.decimal128.java.internal.primitive.Diff128Swap;
import com.decimal128.java.internal.primitive.Quot128Residue;
import com.decimal128.java.internal.primitive.U128;

// IEEE 754 subtract. Subtraction is add-with-negated-y after its own aligned fast
// path: `d128_subtract_rnd_ctxnull` is the general body under the `_tte`, `_rnd` and
// `_ctx` forms. The aligned magnitude-add subcase delegates to add's
// `addFnzFnz_rnd_ctxnull`; the unaligned magnitude-subtract kernel
// `subMagUnalignedFnzFnz_rnd_ctxnull` lives here, and add's unlike-sign path reaches it
// too.
public final class D128ArithSub {

    private D128ArithSub() {
    }

    // The ties-to-even subtract without a context: d128_add_tte with y's sign flipped
    // (x - y = x + (-y)). One exponent, opposite signs, coefficients of one word: the sum of
    // the magnitudes and its carry into x's high word, inline in the caller. Everything else
    // goes to d128_subtract_slow_tte (GoUbdKernelGapWorkOrder.md L4, L5).
    public static Decimal128 d128_subtract_tte(Decimal128 x, Decimal128 y) {
        long xHi = d128_ubdHi64(x);
        if (((xHi ^ d128_ubdHi64(y) ^ (1L << 49)) | (xHi << 15)) == 0) {
            long xLo = d128_ubdLo64(x);
            long lo = xLo + d128_ubdLo64(y);
            return new Decimal128(lo, xHi + ((Long.compareUnsigned(lo, xLo) < 0) ? 1L : 0L));
        }
        return d128_subtract_slow_tte(x, y);
    }

    // The ties-to-even subtract past its first path: add's shared body addSub_slow_tte with
    // y's sign flipped.
    public static Decimal128 d128_subtract_slow_tte(Decimal128 x, Decimal128 y) {
        return D128ArithAdd.addSub_slow_tte(x, y, true);
    }

    public static Decimal128 d128_subtract_rnd(Decimal128 x, Decimal128 y, int rnd) {
        return d128_subtract_rnd_ctxnull(x, y, rnd, null);
    }

    public static Decimal128 d128_subtract_ctx(Decimal128 x, Decimal128 y, Context ctx) {
        return d128_subtract_rnd_ctxnull(x, y, ctx.round, ctx);
    }

    // Fast entry: same sign and exponent, and both coefficients below 2^64 (an
    // effective subtraction), returns directly unless the difference is zero. A
    // zero difference, and every other case, tail-calls the out-of-line
    // d128_subtract_slow_rnd_ctxnull.
    public static Decimal128 d128_subtract_rnd_ctxnull(Decimal128 x, Decimal128 y, int rounding, Context ctxnull) {
        // Add's one-test guard: same qExp, same sign, no coefficient bits in
        // either high word.
        long xHi = d128_ubdHi64(x);
        if (((xHi ^ d128_ubdHi64(y)) | (xHi << 15)) == 0) {
            // One-word arithmetic on longs. The low words borrow exactly when xLo
            // is unsigned-below yLo (Long.compareUnsigned is a C2 intrinsic), that
            // is, when |y| > |x|: the all-ones mask then negates the difference and
            // flips the sign. A zero difference goes to the slow entry, since its
            // sign depends on the rounding direction.
            long xLo = d128_ubdLo64(x);
            long yLo = d128_ubdLo64(y);
            long diff = xLo - yLo;
            if (diff != 0) {
                long borrowMask = (Long.compareUnsigned(xLo, yLo) < 0) ? -1L : 0L;
                return new Decimal128((diff ^ borrowMask) - borrowMask, xHi ^ (borrowMask & (1L << 49)));
            }
        }
        if (rounding == ROUND_TIES_TO_EVEN && ctxnull == null) {
            // A caller whose rounding direction is a variable: ties to even without a
            // context takes d128_subtract_tte. Its inline test (one exponent, opposite
            // signs) is not the one above, and its word paths assume that test missed.
            return d128_subtract_tte(x, y);
        }
        if (rounding == ROUND_05_UP) {
            // Checked here, not in the slow entry, so that entry stays as it was.
            return d128_subtract05Up_ctxnull(x, y, ctxnull);
        }
        return d128_subtract_slow_rnd_ctxnull(x, y, rounding, ctxnull);
    }

    // Slow entry: NaN operands, then everything else the fast entry did not
    // resolve, through add's non-finite, zero and finite-nonzero paths with y
    // negated (subtract(x, y) = add(x, negate(y))).
    static Decimal128 d128_subtract_slow_rnd_ctxnull(Decimal128 x, Decimal128 y, int rounding, Context ctxnull) {
        // Subtract is add-with-negated-y; yNegSign threads the negation without
        // allocating.
        // Aligned operands whose coefficients sum below 2^112, ahead of the cold
        // ladder. hi49Sum < 2^48 proves both operands finite (non-finite
        // coefficients are >= 10^34, whose bit 48 is set). Opposite signs add the
        // magnitudes; same signs subtract them unless the difference is zero.
        long xHi49 = d128_hi49(x);
        long yHi49 = d128_hi49(y);
        long hi49Sum = xHi49 + yHi49;
        if (ushr_64_64(hi49Sum, 48) == 0 && d128_qExp(x) == d128_qExp(y)) {
            if (d128_qExpAndSignBit(x) != d128_qExpAndSignBit(y)) {
                // Opposite signs: magnitude addition; x's qExp and sign carry through.
                U128 sum = add_128_128x128(d128_ubdLo64(x), d128_ubdHi64(x), d128_ubdLo64(y), yHi49);
                return new Decimal128(sum.dw0, sum.dw1);
            }
            Diff128Swap ds = subAbs_d128swap_128x128(d128_ubdLo64(x), xHi49, d128_ubdLo64(y), yHi49);
            if (!isZero_bool_128(ds.diffDw0, ds.diffDw1)) {
                long resultQExpAndSignBit = d128_qExpAndSignBit(x) ^ ((ds.swap) ? 1 : 0);
                return new Decimal128(resultQExpAndSignBit, new U128(ds.diffDw0, ds.diffDw1));
            }
        }
        // The NaN, non-finite, zero and general cases.
        if (d128_isNaN(x) || d128_isNaN(y)) {
            return ctxNanOperand2_ctxnull(ctxnull, x, y);
        }
        boolean yNegSign = !d128_signFlag(y);
        if (d128_isNotFinite(x) || d128_isNotFinite(y) || d128_isZero(x) || d128_isZero(y)) {
            return d128_add_slow_rnd_ctxnull(x, yNegSign, y, rounding, ctxnull);
        }
        return addFnzFnz_rnd_ctxnull(x, yNegSign, y, rounding, ctxnull);
    }

    static Decimal128 subMagUnalignedFnzFnz_rnd_ctxnull(boolean zSign, Decimal128 m, Decimal128 s, int rounding, Context ctxnull) {
        verify("", () -> d128_isFiniteNonzero(m) && d128_isFiniteNonzero(s));
        verify("", () -> d128_qExp(m) != d128_qExp(s));
        verify("", () -> cmpMagFnzFnz(m, s) > 0);
        int mQ = d128_qExp(m);
        U128 mCoeff = d128_u128(m);
        int mDigitLen = digitLen_int_128(mCoeff.dw0, mCoeff.dw1);
        int sQ = d128_qExp(s);
        U128 sCoeff = d128_u128(s);
        int sDigitLen = -1;
        int gap = mQ - sQ;
        if (gap < 0) {
            // |x| > |y| but qExp(x) < qExp(y): scale y up and subtract.
            U128 prod = mulPow10_128_128(sCoeff.dw0, sCoeff.dw1, -gap);
            U128 diff = sub_128_128x128(mCoeff.dw0, mCoeff.dw1, prod.dw0, prod.dw1);
            return finalize_128_ctxnull(zSign, mQ, diff, RESIDUE_EXACT, rounding, ctxnull);
        }
        verify("", () -> mDigitLen <= 34);

        int headroom = 34 - mDigitLen;
        // MQ FAST TAIL (magnitude subtraction): gap fully absorbed into m's headroom
        // (gap <= headroom), so s already sits at the result scale and m*10^gap - s is
        // EXACT — no guard digit, no divide, no residue. diff < 10^34 because |m| > |s|
        // and m*10^gap has <= 34 digits; result exponent sQ is the preferred (minimum)
        // exponent for an exact subtraction.
        if (gap <= headroom) {
            U128 mScaled = mulPow10_128_128(mCoeff.dw0, mCoeff.dw1, gap);
            U128 diff = sub_128_128x128(mScaled.dw0, mScaled.dw1, sCoeff.dw0, sCoeff.dw1);
            if (isLt_pow10_34_bool_128(diff.dw0, diff.dw1)) {
                return new Decimal128(zSign, sQ, diff);
            }
            return finalize_128_ctxnull(zSign, sQ, diff, RESIDUE_EXACT, rounding, ctxnull);
        }

        // Fully + Borderline Swamped fast path, at 34-digit (headroom) scale. s lies at
        // or below the result's least-significant digit, contributing only a sub-ULP
        // residue (quot = 0): the result is m filled to 34 digits, minus a borrow for
        // the subtracted residue. No guard, no divide, no trim.
        //   - Fully Swamped (shiftS34 > sDigitLen): residue strictly LT_HALF.
        //   - Borderline    (shiftS34 == sDigitLen): residue is leading-digit-derived.
        // EXCEPTION: when m filled to 34 digits is exactly 10^33, the borrow drops a
        // digit and the exact result needs a finer exponent the 34-digit alignment
        // cannot represent (e.g. 1 - 77e-36 -> 34 nines one decade finer). That case
        // alone routes to the guard path below.
        int shiftM34 = Math.min(gap, headroom);
        int qAlign34 = mQ - shiftM34;
        int shiftS34 = qAlign34 - sQ;
        boolean isSwamped = shiftS34 >= 35;
        if (!isSwamped) {
            sDigitLen = digitLen_int_128(sCoeff.dw0, sCoeff.dw1);
            isSwamped = shiftS34 >= sDigitLen;
        }
        if (isSwamped) {
            U128 mScaled = shiftM34 == (0) ? mCoeff : mulPow10_128_128(mCoeff.dw0, mCoeff.dw1, shiftM34);
            if (cmp_int_128x128_pow10(mScaled.dw0, mScaled.dw1, 33) != 0) { // not 10^33
                int raw;
                if (shiftS34 >= 35 || shiftS34 > sDigitLen) {
                    raw = RESIDUE_LT_HALF;
                } else {
                    raw = residueFromDecadeWithDigitLen_128(sCoeff.dw0, sCoeff.dw1, sDigitLen);
                }
                U128 z = sub_128_128x128(mScaled.dw0, mScaled.dw1, 1, 0);
                return finalizeSwampedFnz_128_ctxnull(zSign, qAlign34, z, residueSubtractionInverse(raw), rounding, ctxnull);
            }
            // mScaled == 10^33: fall through to the guard path.
        }

        // Power-of-ten swamped (the 10^33 exception) and partial overlap: keep the
        // guard digit. Partial can cancel leading digits; the 10^33 case needs the
        // finer exponent the guard provides.
        int headroomWithGuard = 1 + headroom; // Standard with guard
        int shiftMLeft = Math.min(gap, headroomWithGuard);

        int qAlign = mQ - shiftMLeft;
        int shiftSRight = qAlign - sQ;
        verify("", () -> shiftSRight >= 0);

        U128 zCoeff = mulPow10_128_128(mCoeff.dw0, mCoeff.dw1, shiftMLeft);
        // Fully Swamped fast path (at guard scale): s lies strictly below the result's
        // least-significant digit (shiftSRight > sDigitLen), so quot = 0 and the whole
        // of s is a strictly-less-than-half residue. The subtraction borrow inverts it
        // to strictly-greater-than-half with a -1 on the coefficient; finalizeAddSubFnz
        // trims the guard digit. (Borderline Swamped, ==, falls through to the divide.)
        if (sDigitLen == -1) {
            sDigitLen = digitLen_int_128(sCoeff.dw0, sCoeff.dw1);
        }
        if (shiftSRight > sDigitLen) {
            U128 z = sub_128_128x128(zCoeff.dw0, zCoeff.dw1, 1, 0);
            return finalizeAddSubFnz_128_ctxnull(zSign, qAlign, z, residueSubtractionInverse(RESIDUE_LT_HALF), rounding, ctxnull);
        }
        Quot128Residue qr = div_128_pow10_checked_q128res(sCoeff, shiftSRight);
        U128 t = fromLoHi_128_64x64(qr.quotDw0, qr.quotDw1);
        int rawResidue = qr.residue;
        zCoeff = sub_128_128x128(zCoeff.dw0, zCoeff.dw1, t.dw0, t.dw1);
        int residue;
        if (rawResidue == RESIDUE_EXACT) {
            residue = RESIDUE_EXACT;
        } else {
            residue = residueSubtractionInverse(rawResidue);
            zCoeff = sub_128_128x128(zCoeff.dw0, zCoeff.dw1, 1, 0);
        }
        return finalizeAddSubFnz_128_ctxnull(zSign, qAlign, zCoeff, residue, rounding, ctxnull);
    }

    // The round-05up route for subtract (Round05Up.java): toward zero, then fix the last
    // digit.
    static Decimal128 d128_subtract05Up_ctxnull(Decimal128 x, Decimal128 y, Context ctxnull) {
        Context tz = new Context(ROUND_TOWARD_ZERO);
        Decimal128 t = d128_subtract_slow_rnd_ctxnull(x, y, ROUND_TOWARD_ZERO, tz);
        return round05Up_finish_ctxnull(t, tz.flags, ctxnull);
    }
}
