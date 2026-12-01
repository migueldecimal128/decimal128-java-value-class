// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core;

import static com.decimal128.java.internal.core.Context.ctxSignalInexact_ctxnull;
import static com.decimal128.java.internal.core.D48.d48_qExp;
import static com.decimal128.java.internal.core.D48.d48_signFlag;
import static com.decimal128.java.internal.core.Finalize.finalize_128_ctxnull;
import static com.decimal128.java.internal.core.Finalize.finalize_256_ctxnull;
import static com.decimal128.java.internal.primitive.CalcBitLenDigitLen.digitLen_int_128;
import static com.decimal128.java.internal.primitive.DivPow10RecipMul320.divPow10_q320res_320_recipmul;
import static com.decimal128.java.internal.primitive.MulPow10.mulPow10_128_128;
import static com.decimal128.java.internal.primitive.PrimitiveTables.pow10_128_dw0;
import static com.decimal128.java.internal.primitive.PrimitiveTables.pow10_128_dw1;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_EXACT;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_GT_HALF;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_LT_HALF;
import static com.decimal128.java.internal.primitive.U128Arith.sub_128_128x128;
import static com.decimal128.java.internal.primitive.U320.add_320_320x320;
import static com.decimal128.java.internal.primitive.U320.cmp_int_320x320;
import static com.decimal128.java.internal.primitive.U320.sub_320_320x320;
import static com.decimal128.java.internal.primitive.U320Mul.mulPow10_320;
import static com.decimal128.java.internal.primitive.U320Pow10.cmp_int_320_pow10;
import static com.decimal128.java.internal.primitive.U320Pow10.digitLen_320;

import com.decimal128.java.Decimal128;
import com.decimal128.java.internal.primitive.Quot320Residue;
import com.decimal128.java.internal.primitive.U128;
import com.decimal128.java.internal.primitive.U256;
import com.decimal128.java.internal.primitive.U320;

// D48 decision helpers: the rounding-boundary test that gates the exact rules, the
// exact-result emitter, the tiny-argument rule, the Inexact signal, and the one
// rounding of a D48 result into decimal128 (finalizeD48_ctxnull). There is no slow
// path: an ambiguous D48 result that no exact rule decides is rounded as is -- the
// documented 1-ulp gap (CrossPlatformArchitecture.md Section 12, "Transcendental
// Accuracy").
public final class D48Decide {

    private D48Decide() {
    }

    /// True if a value R = coeff*10^qExp, known only to within +/-e units of its last
    /// digit, could round differently into decimal128 than R itself: the digits that
    /// rounding drops (to 34 digits, or further in the subnormal range) lie within e
    /// of 0, of half a unit, or of a whole unit. e == 0 means R is exact.
    ///
    /// The unit 10^drop is never built as a value (D-4): each comparison against it
    /// is cmp_int_320_pow10. tail >= unit - e <=> tail + e >= 10^drop, and (the unit is
    /// even) |tail - unit/2| <= e <=> 2*tail - 2e <= 10^drop <= 2*tail + 2e.
    public static boolean d48_ambiguous(U320 coeff, int qExp, U320 e) {
        if (coeff.isZero() || e.isZero()) {
            return false;
        }
        int len = digitLen_320(coeff.dw0, coeff.dw1, coeff.dw2, coeff.dw3, coeff.dw4);
        int drop = len - 34;
        if (qExp + drop < -6176) {
            drop = -6176 - qExp;
        }
        if (drop <= 0) {
            return true;                                   // R is representable, the true value is not
        }
        if (drop > 96) {
            return cmp_int_320x320(coeff.dw0, coeff.dw1, coeff.dw2, coeff.dw3, coeff.dw4, e.dw0, e.dw1, e.dw2, e.dw3, e.dw4) <= 0; // far below half a unit unless ~0
        }
        Quot320Residue qr = divPow10_q320res_320_recipmul(coeff.dw0, coeff.dw1, coeff.dw2, coeff.dw3, coeff.dw4,
            drop);
        U320 qd = mulPow10_320(qr.quotDw0, qr.quotDw1, qr.quotDw2, qr.quotDw3, qr.quotDw4, drop);
        U320 tail = sub_320_320x320(coeff.dw0, coeff.dw1, coeff.dw2, coeff.dw3, coeff.dw4, qd.dw0, qd.dw1, qd.dw2, qd.dw3, qd.dw4);
        if (cmp_int_320x320(tail.dw0, tail.dw1, tail.dw2, tail.dw3, tail.dw4, e.dw0, e.dw1, e.dw2, e.dw3, e.dw4) <= 0) {
            return true;
        }
        U320 tailPlusE = add_320_320x320(tail.dw0, tail.dw1, tail.dw2, tail.dw3, tail.dw4, e.dw0, e.dw1, e.dw2, e.dw3, e.dw4);
        if (cmp_int_320_pow10(tailPlusE.dw0, tailPlusE.dw1, tailPlusE.dw2, tailPlusE.dw3, tailPlusE.dw4, drop) >= 0) {
            return true;
        }
        U320 twoTail = add_320_320x320(tail.dw0, tail.dw1, tail.dw2, tail.dw3, tail.dw4, tail.dw0, tail.dw1, tail.dw2, tail.dw3, tail.dw4);
        U320 twoE = add_320_320x320(e.dw0, e.dw1, e.dw2, e.dw3, e.dw4, e.dw0, e.dw1, e.dw2, e.dw3, e.dw4);
        U320 twoSum = add_320_320x320(twoTail.dw0, twoTail.dw1, twoTail.dw2, twoTail.dw3, twoTail.dw4, twoE.dw0, twoE.dw1, twoE.dw2, twoE.dw3, twoE.dw4);
        if (cmp_int_320_pow10(twoSum.dw0, twoSum.dw1, twoSum.dw2, twoSum.dw3, twoSum.dw4, drop) < 0) {
            return false;
        }
        if (cmp_int_320x320(twoTail.dw0, twoTail.dw1, twoTail.dw2, twoTail.dw3, twoTail.dw4, twoE.dw0, twoE.dw1, twoE.dw2, twoE.dw3, twoE.dw4) <= 0) {
            return true;
        }
        U320 twoDiff = sub_320_320x320(twoTail.dw0, twoTail.dw1, twoTail.dw2, twoTail.dw3, twoTail.dw4, twoE.dw0, twoE.dw1, twoE.dw2, twoE.dw3, twoE.dw4);
        return cmp_int_320_pow10(twoDiff.dw0, twoDiff.dw1, twoDiff.dw2, twoDiff.dw3, twoDiff.dw4, drop) <= 0;
    }

    /// Emit an exact result c*10^q (c with trailing zeros stripped) at the exponent
    /// closest to `preferred`: pad zeros toward it, at most to 34 digits and not
    /// below Etiny (IEEE 754-2019 Section 5.2 / the Decimal128 ops' preferred-exponent rule).
    public static Decimal128 d48_exactWithPreferred(
            boolean sign, U128 cIn, int qIn, int preferred, int rounding, Context ctxnull) {
        U128 c = cIn;
        int q = qIn;
        if (preferred < q) {
            int len = digitLen_int_128(c.dw0, c.dw1);
            int pad = Math.min(q - preferred, 34 - len);
            if (q > -6176) {
                pad = Math.min(pad, q + 6176);
            } else {
                pad = 0;
            }
            if (pad > 0) {
                c = mulPow10_128_128(c.dw0, c.dw1, pad);
                q -= pad;
            }
        }
        return finalize_128_ctxnull(sign, q, c, RESIDUE_EXACT, rounding, ctxnull);
    }

    /// Signal Inexact on a result whose D48 value happened to land on a
    /// decimal128 point although the true value is not exact (its tail fell
    /// below 48 digits).
    public static Decimal128 d48_forceInexact(Decimal128 d, Context ctxnull) {
        if (ctxnull != null) {
            return ctxSignalInexact_ctxnull(ctxnull, d);
        }
        return d;
    }

    /// The tiny-argument rule: e^u for sciExp(u) < TINY_SCI_EXP is decided by
    /// u's sign (d48_onePlusTiny). exp10 and pow test their base-10 argument
    /// against TINY_SCI_EXP − 1 (u·ln10, ln10 < 10).
    ///
    /// onePlusTiny is the correct rounding of e^u = 1 + u + u²/2 + … exactly when
    /// −5·10^−35 < u < 5·10^−34 (below one the grid step is 10^−34, above it
    /// 10^−33), so |u| < 10^−35 is the widest decade that holds for both signs
    /// (measured in D48SwiftWorkOrder.md Phase 0).
    public static final int TINY_SCI_EXP = -35;

    /// e^u for a tiny u (see TINY_SCI_EXP): 1 + u, decided by u's sign alone.
    /// Rounds 1+ (just above one) or 1- (just below) into decimal128.
    public static Decimal128 d48_onePlusTiny(boolean positive, int rounding, Context ctxnull) {
        return d48_nudge_320(false, 0, new U320(1L), positive, rounding, ctxnull);
    }

    /**
     * round(v +/- tiny) for an exact value v = +/-coeff*10^qExp (coeff != 0, below
     * 10^77): v moved toward +inf (`up`) or -inf by less than any ulp, rounded once into
     * decimal128, Inexact (LogP1ExpM1WorkOrder.md Section 3, the nudge helper;
     * d48_onePlusTiny is v = 1). v may be a decimal128 point, a midpoint, or any
     * other value. coeff is first scaled to at least 35 digits, so the final round
     * always drops a digit; the tiny is then a residue below coeff's last digit:
     * magnitude up is coeff + (0, 1/2), magnitude down (coeff - 1) + (1/2, 1).
     */
    public static Decimal128 d48_nudge_320(boolean sign, int qExp, U320 coeffIn, boolean up,
                                           int rounding, Context ctxnull) {
        U320 c = coeffIn;
        int q = qExp;
        int len = digitLen_320(c.dw0, c.dw1, c.dw2, c.dw3, c.dw4);
        if (len < 35) {
            c = mulPow10_320(c.dw0, c.dw1, c.dw2, c.dw3, c.dw4, 35 - len);
            q -= 35 - len;
        }
        boolean magnitudeUp = (up != sign);
        if (!magnitudeUp) {
            c = sub_320_320x320(c.dw0, c.dw1, c.dw2, c.dw3, c.dw4, 1L, 0L, 0L, 0L, 0L);
        }
        return finalize_256_ctxnull(sign, q, new U256(c.dw0, c.dw1, c.dw2, c.dw3),
            (magnitudeUp) ? RESIDUE_LT_HALF : RESIDUE_GT_HALF, rounding, ctxnull);
    }

    /**
     * d48_ambiguous on a D48 result with e in units of its 48th significant digit:
     * the coefficient is padded to 48 digits first, so the test does not depend on
     * how many trailing zeros the D48 operation left.
     */
    public static boolean d48_ambiguous48(D48 r, U320 e) {
        if (D48.d48_isZero(r)) {
            return false;
        }
        U320 c = D48.d48_u320(r);
        int q = d48_qExp(r);
        int len = digitLen_320(c.dw0, c.dw1, c.dw2, c.dw3, c.dw4);
        if (len < D48.D48_DIGITS) {
            c = mulPow10_320(c.dw0, c.dw1, c.dw2, c.dw3, c.dw4, D48.D48_DIGITS - len);
            q -= D48.D48_DIGITS - len;
        }
        return d48_ambiguous(c, q, e);
    }

    /// Round a D48 result once into decimal128.
    public static Decimal128 finalizeD48_ctxnull(D48 r, int rounding, Context ctxnull) {
        return finalize_256_ctxnull(d48_signFlag(r), d48_qExp(r),
            new U256(r.coeffDw0, r.coeffDw1, r.coeffDw2, 0L), RESIDUE_EXACT, rounding, ctxnull);
    }
}
