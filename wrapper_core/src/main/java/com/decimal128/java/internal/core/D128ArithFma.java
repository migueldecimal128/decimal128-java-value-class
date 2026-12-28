// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core;

import static com.decimal128.java.Decimal128.d128_ubdLo64;
import com.decimal128.java.Decimal128;
import static com.decimal128.java.Decimal128.d128_ubdHi64;
import static com.decimal128.java.internal.core.D128ArithAdd.d128_add_tte;
import static com.decimal128.java.Decimal128.d128_bothFinite;

import static com.decimal128.java.internal.core.Context.ctxSignalInvalidOperation_ctxnull;
import static com.decimal128.java.Decimal128.d128_hi49;
import static com.decimal128.java.Decimal128.d128_infinity;
import static com.decimal128.java.Decimal128.d128_isFinite;
import static com.decimal128.java.Decimal128.d128_isInfinite;
import static com.decimal128.java.Decimal128.d128_isNaN;
import static com.decimal128.java.Decimal128.d128_isSignaling;
import static com.decimal128.java.Decimal128.d128_isZero;
import static com.decimal128.java.Decimal128.d128_qExp;
import static com.decimal128.java.Decimal128.d128_quieted;
import static com.decimal128.java.Decimal128.d128_signFlag;
import static com.decimal128.java.Decimal128.d128_u128;
import static com.decimal128.java.Decimal128.d128_zero;
import static com.decimal128.java.internal.core.D128ArithAdd.d128_add_rnd_ctxnull;
import static com.decimal128.java.internal.core.D128ArithAdd.preferMinimumQExp_exact;
import static com.decimal128.java.internal.core.Finalize.finalize_256_ctxnull;
import static com.decimal128.java.internal.core.InvalidCause.MAGNITUDE_SUBTRACTION_OF_INFINITIES;
import static com.decimal128.java.internal.core.InvalidCause.MUL_ZERO_BY_INFINITY;
import static com.decimal128.java.internal.core.InvalidCause.SNAN_OPERAND;
import static com.decimal128.java.internal.core.DivPow10.div_256_pow10_checked_q256res;
import static com.decimal128.java.internal.core.Residue.residueSubtractionInverse;
import static com.decimal128.java.internal.core.Round.ROUND_TIES_TO_EVEN;
import static com.decimal128.java.internal.core.Round.ROUND_TOWARD_NEGATIVE;
import static com.decimal128.java.internal.primitive.CalcBitLenDigitLen.digitLen_int_256;
import static com.decimal128.java.internal.primitive.MulPow10.mulPow10_256_256;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_EXACT;
import static com.decimal128.java.internal.primitive.Tier0.ushr_64_64;
import static com.decimal128.java.internal.primitive.U256AddSub.add_256_256x256;
import static com.decimal128.java.internal.primitive.U256AddSub.subAbs_d256swap_256x256;
import static com.decimal128.java.internal.primitive.U256AddSub.sub_256_256x256;
import static com.decimal128.java.internal.primitive.U256Mul.mul_256_128x128;
import static com.decimal128.java.internal.primitive.Verify.verify;
import static com.decimal128.java.internal.primitive.PrimitiveTables.pow10_128_dw1;
import static com.decimal128.java.internal.primitive.PrimitiveTables.pow10_128_dw0;
import static com.decimal128.java.internal.core.FinalizeTte.borrow;
import static com.decimal128.java.internal.core.FinalizeTte.borrow128;
import static com.decimal128.java.internal.core.FinalizeTte.carry;
import static com.decimal128.java.internal.core.FinalizeTte.digitLen_u128;
import static com.decimal128.java.internal.core.FinalizeTte.digitLen_u256;
import static com.decimal128.java.internal.core.FinalizeTte.divRemPow10_256;
import static com.decimal128.java.internal.core.FinalizeTte.divRemPow10_recip128;
import static com.decimal128.java.internal.core.FinalizeTte.pow10w;

import com.decimal128.java.internal.primitive.Diff256Swap;
import com.decimal128.java.internal.primitive.Quot256Residue;
import com.decimal128.java.internal.primitive.U128;
import com.decimal128.java.internal.primitive.U256;
import static com.decimal128.java.internal.core.Round.ROUND_05_UP;
import static com.decimal128.java.internal.core.Round.ROUND_TOWARD_ZERO;
import static com.decimal128.java.internal.core.Round05Up.round05Up_finish_ctxnull;

// Fused multiply-add: x * y + a with a single rounding (IEEE 754-2019).
// `d128_fma_rnd_ctxnull` is the general body; the `_tte`, `_rnd` and `_ctx` forms are
// thin specializations. The fast path (product fits in 128 bits, exponent in range, a
// finite) makes the product an exact D128 and reuses add. The slow path keeps the
// product as a wide U256, widens a to U256, aligns, adds and finalizes once, so the
// whole fma rounds exactly once.
public final class D128ArithFma {

    private D128ArithFma() {
    }

    // `d128_fma_rnd_ctxnull` is the general body; the `_tte` (bare), `_rnd`,
    // and `_ctx` forms are thin specializations.
    public static Decimal128 d128_fma_rnd_ctxnull(Decimal128 x, Decimal128 y, Decimal128 a, int rounding, Context ctxnull) {
        if (rounding == ROUND_05_UP) {
            // Cold route: toward zero, then fix the last digit (Round05Up.java).
            Context tz = new Context(ROUND_TOWARD_ZERO);
            Decimal128 t = d128_fma_rnd_ctxnull(x, y, a, ROUND_TOWARD_ZERO, tz);
            return round05Up_finish_ctxnull(t, tz.flags, ctxnull);
        }
        // Fast path: product fits in 128 bits, exponent in range, all finite.
        // x and y must be checked too: a special's qExp is an encoding code, and a
        // zero coefficient makes the product "fit", so the range test alone lets
        // Inf/NaN times a low-exponent zero through (CairoVectorsWorkOrder.md §3.2).
        U256 prod = mul_256_128x128(d128_ubdLo64(x), d128_hi49(x), d128_ubdLo64(y), d128_hi49(y));
        int prodQExp = d128_qExp(x) + d128_qExp(y);
        boolean prodSignFlag = d128_signFlag(x) != d128_signFlag(y);
        if (((prod.dw3 | prod.dw2) == 0 && ushr_64_64(prod.dw1, 48) == 0)
            && prodQExp >= -6176 && prodQExp <= 6111
            && d128_isFinite(x) && d128_isFinite(y) && d128_isFinite(a)) {
            Decimal128 product = new Decimal128(prodSignFlag, prodQExp, new U128(prod.dw0, prod.dw1));
            return d128_add_rnd_ctxnull(product, a, rounding, ctxnull);
        }
        return fmaSlow_rnd_ctxnull(x, y, a, new U128(prod.dw2, prod.dw3), new U128(prod.dw0, prod.dw1), rounding, ctxnull);
    }

    // d128_fma_tte is the ties-to-even x * y + a without a context, in one frame for finite
    // nonzero operands (GoUbdKernelGapWorkOrder.md, FMA). The product p is formed exactly
    // (up to 68 digits); m is the operand with the larger exponent and n the other, G apart.
    //
    //   - Exact alignment (digits(m) + G <= 76): m * 10^G +- n is exact in four words at n's
    //     exponent, and is rounded once to 34 digits: half of 10^j is added and one
    //     reciprocal division by 10^j (divRemPow10_256) gives the quotient; a zero remainder
    //     is a tie (made even). An exact cancellation is +0.
    //   - The addend far above the product (m = a, past exact alignment): a is scaled to 34
    //     digits and p / 10^d, rounded half up the same way, is added or subtracted, as in
    //     d128_add_tte's rounding path; a sum of 35 digits is rounded once more from the
    //     truncated sum and whether anything below is nonzero.
    //
    // A product of at most 112 bits is packed and added by d128_add_tte. Everything else
    // (specials, zeros, a product far above the addend, results that leave the format or
    // lose a digit) goes to d128_fma_rnd_ctxnull, which gives the same value there.
    public static Decimal128 d128_fma_tte(Decimal128 x, Decimal128 y, Decimal128 a) {
        long xl = d128_ubdLo64(x), xh = d128_hi49(x);
        long yl = d128_ubdLo64(y), yh = d128_hi49(y);
        long al = d128_ubdLo64(a), ah = d128_hi49(a);
        if (!d128_bothFinite(x, y) || !d128_isFinite(a) || (xl | xh) == 0 || (yl | yh) == 0 || (al | ah) == 0) {
            return d128_fma_rnd_ctxnull(x, y, a, ROUND_TIES_TO_EVEN, null);
        }
        // The product, four words.
        long p0 = xl * yl, g00 = Math.unsignedMultiplyHigh(xl, yl);
        long f01 = xl * yh, g01 = Math.unsignedMultiplyHigh(xl, yh);
        long f10 = xh * yl, g10 = Math.unsignedMultiplyHigh(xh, yl);
        long f11 = xh * yh, g11 = Math.unsignedMultiplyHigh(xh, yh);
        long t = g00 + f01;
        long k1 = carry(t, g00);
        long p1 = t + f10;
        long k2 = carry(p1, t);
        t = g01 + g10;
        long k1b = carry(t, g01);
        long p2 = t + k1;
        k1 = k1b | carry(p2, t);
        t = p2 + f11;
        long k2b = carry(t, p2);
        p2 = t + k2;
        k2 = k2b | carry(p2, t);
        long p3 = g11 + k1 + k2;
        int ep = d128_qExp(x) + d128_qExp(y);
        int ea = d128_qExp(a);
        long pSign = (d128_ubdHi64(x) ^ d128_ubdHi64(y)) & (1L << 49);
        long aSign = d128_ubdHi64(a) & (1L << 49);
        if ((p3 | p2) == 0 && (p1 >>> 48) == 0 && ep >= -6176 && ep <= 6111) {
            return d128_add_tte(new Decimal128(p0, ((long) ep << 50) | pSign | p1), a);
        }
        int dp = digitLen_u256(p0, p1, p2, p3);
        int da = digitLen_u128(al, ah);

        // The exact sum, or a scaled to 34 digits.
        long s0, s1, s2 = 0, s3 = 0;
        int exp;
        long sign;
        FinalizeTte.TteWords w = new FinalizeTte.TteWords();
        if ((ep >= ea && dp + ep - ea <= 76) || (ea > ep && da + ea - ep <= 76)) {
            // Exact alignment: m * 10^G at n's exponent, then +- n.
            boolean pFirst = ep >= ea;
            long m0 = pFirst ? p0 : al, m1 = pFirst ? p1 : ah, m2 = pFirst ? p2 : 0, m3 = pFirst ? p3 : 0;
            long n0 = pFirst ? al : p0, n1 = pFirst ? ah : p1, n2 = pFirst ? 0 : p2, n3 = pFirst ? 0 : p3;
            long mSign = pFirst ? pSign : aSign;
            int g = pFirst ? ep - ea : ea - ep;
            exp = pFirst ? ea : ep;
            long nSign = (pSign ^ aSign) ^ mSign;
            if (g > 0) {
                U256 sc = mulPow10_256_256(m0, m1, m2, m3, g);
                m0 = sc.dw0;
                m1 = sc.dw1;
                m2 = sc.dw2;
                m3 = sc.dw3;
            }
            sign = mSign;
            if (pSign == aSign) {
                s0 = m0 + n0;
                long c = carry(s0, m0);
                t = m1 + n1;
                long cb = carry(t, m1);
                s1 = t + c;
                c = cb | carry(s1, t);
                t = m2 + n2;
                cb = carry(t, m2);
                s2 = t + c;
                c = cb | carry(s2, t);
                s3 = m3 + n3 + c;
            } else {
                s0 = m0 - n0;
                long b = borrow(m0, n0);
                t = m1 - n1;
                s1 = t - b;
                b = borrow(m1, n1) | borrow(t, b);
                t = m2 - n2;
                s2 = t - b;
                b = borrow(m2, n2) | borrow(t, b);
                t = m3 - n3;
                s3 = t - b;
                b = borrow(m3, n3) | borrow(t, b);
                if (b != 0) {
                    // n was the larger: negate, take its sign.
                    long nb = (s0 != 0) ? 1L : 0L;
                    s0 = -s0;
                    t = -s1;
                    long nb2 = (s1 != 0) ? 1L : 0L;
                    s1 = t - nb;
                    nb = nb2 | borrow(t, nb);
                    t = -s2;
                    nb2 = (s2 != 0) ? 1L : 0L;
                    s2 = t - nb;
                    nb = nb2 | borrow(t, nb);
                    s3 = -s3 - nb;
                    sign = nSign;
                }
                if ((s0 | s1 | s2 | s3) == 0 && exp >= -6176 && exp <= 6111) {
                    return new Decimal128(0L, (long) exp << 50); // an exact cancellation: +0
                }
            }
            // Rounded once to 34 digits.
            int j = digitLen_u256(s0, s1, s2, s3) - 34;
            if (j > 0) {
                if (exp + j < -6176) {
                    // The subnormal range removes more digits than the precision does.
                    return d128_fma_rnd_ctxnull(x, y, a, ROUND_TIES_TO_EVEN, null);
                }
                long w0 = pow10w(j, 0), w1 = pow10w(j, 1), w2 = pow10w(j, 2), w3 = pow10w(j, 3);
                long h0 = (w0 >>> 1) | (w1 << 63), h1 = (w1 >>> 1) | (w2 << 63);
                long h2 = (w2 >>> 1) | (w3 << 63), h3 = w3 >>> 1;
                t = s0 + h0;
                long c = carry(t, s0);
                s0 = t;
                t = s1 + h1;
                long cb = carry(t, s1);
                s1 = t + c;
                c = cb | carry(s1, t);
                t = s2 + h2;
                cb = carry(t, s2);
                s2 = t + c;
                c = cb | carry(s2, t);
                s3 = s3 + h3 + c;
                divRemPow10_256(w, s0, s1, s2, s3, j);
                s0 = w.q0;
                s1 = w.q1;
                s2 = 0; // the quotient is below 10^34 + 1
                s3 = 0;
                if ((w.r0 | w.r1 | w.r2 | w.r3) == 0) {
                    s0 &= ~1L; // a tie: the even neighbour
                }
                exp = exp + j;
                if (s1 == pow10_128_dw1(34) && s0 == pow10_128_dw0(34)) {
                    s0 = pow10_128_dw0(33);
                    s1 = pow10_128_dw1(33);
                    exp = exp + 1;
                }
            }
        } else if (ea > ep) {
            // The addend far above the product: a scaled to 34 digits, p / 10^d rounded half
            // up beside it (d > 42 here, so the quotient is small; past 76, p is below half a
            // unit and only says the result is inexact).
            int m = 34 - da;
            long t0 = pow10_128_dw0(m), t1 = pow10_128_dw1(m);
            s0 = al * t0;
            s1 = Math.unsignedMultiplyHigh(al, t0) + al * t1 + ah * t0;
            exp = ea - m;
            int dd = exp - ep;
            long q0 = 0, q1 = 0;
            boolean rbZero = false, rbBelowHalf = false, rbHalf = false;
            if (dd <= 76) {
                long w0 = pow10w(dd, 0), w1 = pow10w(dd, 1), w2 = pow10w(dd, 2), w3 = pow10w(dd, 3);
                long h0 = (w0 >>> 1) | (w1 << 63), h1 = (w1 >>> 1) | (w2 << 63);
                long h2 = (w2 >>> 1) | (w3 << 63), h3 = w3 >>> 1;
                long u0 = p0 + h0;
                long c = carry(u0, p0);
                t = p1 + h1;
                long cb = carry(t, p1);
                long u1 = t + c;
                c = cb | carry(u1, t);
                t = p2 + h2;
                cb = carry(t, p2);
                long u2 = t + c;
                c = cb | carry(u2, t);
                long u3 = p3 + h3 + c;
                divRemPow10_256(w, u0, u1, u2, u3, dd);
                q0 = w.q0;
                q1 = w.q1;
                rbZero = (w.r0 | w.r1 | w.r2 | w.r3) == 0;
                long lt = borrow(w.r0, h0);
                lt = borrow(w.r1, h1) | borrow(w.r1 - h1, lt);
                lt = borrow(w.r2, h2) | borrow(w.r2 - h2, lt);
                lt = borrow(w.r3, h3) | borrow(w.r3 - h3, lt);
                rbBelowHalf = lt != 0;
                rbHalf = w.r0 == h0 && w.r1 == h1 && w.r2 == h2 && w.r3 == h3;
            }
            sign = aSign; // a scaled is the larger magnitude
            if (pSign == aSign) {
                t = s0 + q0;
                s1 = s1 + q1 + carry(t, s0);
                s0 = t;
                if (borrow128(s0, s1, pow10_128_dw0(34), pow10_128_dw1(34)) == 0) {
                    // 35 digits: rounded once more, at exp + 1, from the truncated sum and
                    // whether anything below it is nonzero.
                    if (dd <= 76 && rbBelowHalf) {
                        s1 -= borrow(s0, 1);
                        s0 = s0 - 1;
                    }
                    boolean sticky = dd > 76 || !rbHalf;
                    divRemPow10_recip128(w, s0, s1, 1);
                    s0 = w.q0;
                    s1 = w.q1;
                    long u = w.r0;
                    if (u > 5 || (u == 5 && (sticky || (s0 & 1) != 0))) {
                        t = s0 + 1;
                        s1 += carry(t, s0);
                        s0 = t;
                    }
                    exp = exp + 1;
                } else if (rbZero) {
                    s0 &= ~1L; // a tie: the even neighbour
                }
            } else {
                t = s0 - q0;
                s1 = s1 - q1 - borrow(s0, q0);
                s0 = t;
                if (rbZero) {
                    t = s0 + (s0 & 1); // halfway: the even one
                    s1 += carry(t, s0);
                    s0 = t;
                }
                if (borrow128(pow10_128_dw0(33), pow10_128_dw1(33), s0, s1) == 0) {
                    // At most 10^33: a digit was lost to the scale.
                    return d128_fma_rnd_ctxnull(x, y, a, ROUND_TIES_TO_EVEN, null);
                }
            }
        } else {
            return d128_fma_rnd_ctxnull(x, y, a, ROUND_TIES_TO_EVEN, null);
        }
        if ((s3 | s2) != 0 || exp < -6176 || exp > 6111) {
            return d128_fma_rnd_ctxnull(x, y, a, ROUND_TIES_TO_EVEN, null);
        }
        if (borrow128(s0, s1, pow10_128_dw0(34), pow10_128_dw1(34)) == 0) {
            return d128_fma_rnd_ctxnull(x, y, a, ROUND_TIES_TO_EVEN, null);
        }
        return new Decimal128(s0, ((long) exp << 50) | sign | s1);
    }

    public static Decimal128 d128_fma_rnd(Decimal128 x, Decimal128 y, Decimal128 a, int rnd) {
        return d128_fma_rnd_ctxnull(x, y, a, rnd, null);
    }

    public static Decimal128 d128_fma_ctx(Decimal128 x, Decimal128 y, Decimal128 a, Context ctx) {
        return d128_fma_rnd_ctxnull(x, y, a, ctx.round, ctx);
    }

    static Decimal128 fmaSlow_rnd_ctxnull(Decimal128 x, Decimal128 y, Decimal128 a, U128 prodHi, U128 prodLo, int rounding, Context ctxnull) {
        // NaN dispatch first (sNaN priority across all three).
        if (d128_isNaN(x) || d128_isNaN(y) || d128_isNaN(a)) {
            return fmaNanOperand_ctxnull(x, y, a, ctxnull);
        }

        // a is INF (and not NaN).
        if (d128_isInfinite(a)) {
            if ((d128_isZero(x) && d128_isInfinite(y)) || (d128_isInfinite(x) && d128_isZero(y))) {
                return ctxSignalInvalidOperation_ctxnull(ctxnull, MUL_ZERO_BY_INFINITY);
            }
            if (d128_isInfinite(x) || d128_isInfinite(y)) {
                boolean prodSign = d128_signFlag(x) != d128_signFlag(y);
                if (prodSign != d128_signFlag(a)) {
                    return ctxSignalInvalidOperation_ctxnull(ctxnull, MAGNITUDE_SUBTRACTION_OF_INFINITIES);
                }
            }
            return a;
        }

        // a is FIN past this point. Product is 0*INF or INF*0: invalid-op NaN.
        if ((d128_isZero(x) && d128_isInfinite(y)) || (d128_isInfinite(x) && d128_isZero(y))) {
            return ctxSignalInvalidOperation_ctxnull(ctxnull, MUL_ZERO_BY_INFINITY);
        }

        // Product is zero.
        if (d128_isZero(x) || d128_isZero(y)) {
            return fmaZeroProd_ctxnull(x, y, a, rounding, ctxnull);
        }

        // Product is infinite.
        if (d128_isInfinite(x) || d128_isInfinite(y)) {
            boolean prodSign = d128_signFlag(x) != d128_signFlag(y);
            return fmaInfProdCtx(prodSign, a);
        }

        // x, y both FNZ. a is FIN.
        boolean prodSign = d128_signFlag(x) != d128_signFlag(y);
        int prodQ = d128_qExp(x) + d128_qExp(y);

        if (d128_isZero(a)) {
            return fmaFnzFnzZer_ctxnull(prodSign, prodQ, prodHi, prodLo, a, rounding, ctxnull);
        }

        // Main path: FNZ * FNZ + FNZ.
        U256 prodU256 = new U256(prodLo.dw0, prodLo.dw1, prodHi.dw0, prodHi.dw1);
        U128 a128 = d128_u128(a);
        boolean zeroSign = rounding == ROUND_TOWARD_NEGATIVE;
        return addWideAndFinalize_rnd_ctxnull(
            prodSign, prodQ, prodU256,
            d128_signFlag(a), d128_qExp(a), new U256(a128.dw0, a128.dw1, 0, 0),
            zeroSign, rounding, ctxnull);
    }

    // NaN propagation across three operands. sNaN priority: if any operand is
    // sNaN, signal invalid-op and pick an sNaN to quiet; otherwise pick the
    // first qNaN in (x, y, a) order. IEEE 754 also requires invalid-op to be
    // raised if the product would have been 0*INF, even when a NaN is being
    // propagated.
    private static Decimal128 fmaNanOperand_ctxnull(Decimal128 x, Decimal128 y, Decimal128 a, Context ctxnull) {
        boolean hasSNAN = d128_isSignaling(x) || d128_isSignaling(y) || d128_isSignaling(a);

        Decimal128 pickedNaN;
        if (hasSNAN) {
            pickedNaN = (d128_isSignaling(x)) ? x : ((d128_isSignaling(y)) ? y : a);
        } else {
            pickedNaN = (d128_isNaN(x)) ? x : ((d128_isNaN(y)) ? y : a);
        }

        Decimal128 quieted = d128_quieted(pickedNaN);

        if (hasSNAN) {
            return ctxSignalInvalidOperation_ctxnull(ctxnull, SNAN_OPERAND, quieted);
        }

        // No sNaN, but if the NaN came from `a` AND product is 0*INF, signal.
        boolean aIsTheOnlyNaN = !d128_isNaN(x) && !d128_isNaN(y) && d128_isNaN(a);
        if (aIsTheOnlyNaN) {
            if ((d128_isZero(x) && d128_isInfinite(y)) || (d128_isInfinite(x) && d128_isZero(y))) {
                return ctxSignalInvalidOperation_ctxnull(ctxnull, MUL_ZERO_BY_INFINITY, quieted);
            }
        }
        return quieted;
    }

    // Product is zero (x or y is ZER, both finite). a is FIN. Determine the
    // signed-zero or scaled-FNZ result per IEEE 754.
    private static Decimal128 fmaZeroProd_ctxnull(Decimal128 x, Decimal128 y, Decimal128 a, int rounding, Context ctxnull) {
        boolean prodSign = d128_signFlag(x) != d128_signFlag(y);
        int prodQ = d128_qExp(x) + d128_qExp(y);

        if (d128_isZero(a)) {
            boolean fmaSign;
            if (prodSign == d128_signFlag(a)) {
                fmaSign = prodSign;
            } else {
                fmaSign = rounding == ROUND_TOWARD_NEGATIVE;
            }
            return d128_zero(fmaSign, Math.min(prodQ, d128_qExp(a)));
        }

        // a is FNZ. Result numerically equal to a, qExp lowered to prodQ if smaller.
        if (prodQ < d128_qExp(a)) {
            return preferMinimumQExp_exact(a, prodQ);
        }
        return a;
    }

    // Product is infinite. a is FIN. The product dominates; result is the
    // signed infinity.
    private static Decimal128 fmaInfProdCtx(boolean infSign, Decimal128 a) {
        verify("", () -> !d128_isNaN(a) && d128_isFinite(a));
        return d128_infinity(infSign);
    }

    // FNZ * FNZ + (signed zero). Result equals the product with preferred-
    // exponent rule: result qExp = min(prodQ, aQ) when achievable.
    private static Decimal128 fmaFnzFnzZer_ctxnull(boolean prodSign, int prodQ, U128 prodHi, U128 prodLo, Decimal128 a, int rounding, Context ctxnull) {
        U256 prodU256 = new U256(prodLo.dw0, prodLo.dw1, prodHi.dw0, prodHi.dw1);
        // Round the product first (handles out-of-range qExp and >34 digits).
        Decimal128 productD128 = finalize_256_ctxnull(prodSign, prodQ, prodU256, RESIDUE_EXACT, rounding, ctxnull);
        if (d128_isFinite(productD128) && !d128_isZero(productD128)) {
            return preferMinimumQExp_exact(productD128, d128_qExp(a));
        }
        return productD128;
    }

    private static Decimal128 addWideAndFinalize_rnd_ctxnull(
        boolean prodSign, int prodQ, U256 prodCoeff,
        boolean aSign, int aQ, U256 aCoeff,
        boolean zeroSign, int rounding, Context ctxnull) {
        boolean mSign;
        int mQ;
        U256 mCoeff;
        boolean nSign;
        int nQ;
        U256 nCoeff;
        if (prodQ >= aQ) {
            mSign = prodSign;
            mQ = prodQ;
            mCoeff = prodCoeff;
            nSign = aSign;
            nQ = aQ;
            nCoeff = aCoeff;
        } else {
            mSign = aSign;
            mQ = aQ;
            mCoeff = aCoeff;
            nSign = prodSign;
            nQ = prodQ;
            nCoeff = prodCoeff;
        }

        if (mSign == nSign) {
            return addWideAndFinalizeLikeSign_rnd_ctxnull(mSign, mQ, mCoeff, nQ, nCoeff, rounding, ctxnull);
        } else {
            return addWideAndFinalizeUnlikeSign_rnd_ctxnull(mSign, mQ, mCoeff, nSign, nQ, nCoeff, zeroSign, rounding, ctxnull);
        }
    }

    // FMA_EXACT_ALIGN_DIGITS is how far the larger-exponent operand may be scaled up so
    // that alignment is exact. If scaling m by the whole exponent gap keeps it within
    // this many digits, m is scaled all the way, nothing is shifted off n, and
    // finalize_256 does the one and only divide. Any bound up to 76 is correct (both
    // aligned operands are then below 10^76, so their sum is below 2*10^76 < 2^256);
    // 69 covers the product's 68 digits plus one, and measured the same as 71.
    // Past it, m is scaled only toward the 34-digit result precision and n is shifted
    // right with a residue, which keeps the far-addend case on finalize's 128-bit path.
    private static final int FMA_EXACT_ALIGN_DIGITS = 69;

    // Like-sign path. Result magnitude is |m| + |n| >= |m|.
    // shiftLeft cap = max(0, targetDigits - m.digitLen()). Truncated bits of n
    // are at most half an ULP at qAlign, absorbed by residue.
    private static Decimal128 addWideAndFinalizeLikeSign_rnd_ctxnull(
        boolean sign, int mQ, U256 mCoeff, int nQ, U256 nCoeff, int rounding, Context ctxnull) {
        int qDelta = mQ - nQ;
        verify("", () -> qDelta >= 0);

        int mDigitLen = digitLen_int_256(mCoeff.dw0, mCoeff.dw1, mCoeff.dw2, mCoeff.dw3);
        int shiftLeft = qDelta;
        if (qDelta > FMA_EXACT_ALIGN_DIGITS - mDigitLen) {
            shiftLeft = Math.min(qDelta, Math.max(0, 34 - mDigitLen));
        }

        U256 mAligned = shiftLeft == (0) ? mCoeff
            : mulPow10_256_256(mCoeff.dw0, mCoeff.dw1, mCoeff.dw2, mCoeff.dw3, shiftLeft);
        int qAlign = mQ - shiftLeft;
        int gap = qAlign - nQ;
        verify("", () -> gap >= 0);

        Quot256Residue qr = div_256_pow10_checked_q256res(nCoeff, gap);
        U256 coeffSum = add_256_256x256(
            mAligned.dw0, mAligned.dw1, mAligned.dw2, mAligned.dw3,
            qr.quotDw0, qr.quotDw1, qr.quotDw2, qr.quotDw3);
        return finalize_256_ctxnull(sign, qAlign, coeffSum, qr.residue, rounding, ctxnull);
    }

    private static Decimal128 addWideAndFinalizeUnlikeSign_rnd_ctxnull(
        boolean mSign, int mQ, U256 mCoeff,
        boolean nSign, int nQ, U256 nCoeff,
        boolean zeroSign, int rounding, Context ctxnull) {
        int qDelta = mQ - nQ;
        verify("", () -> qDelta >= 0);

        int mDigitLen = digitLen_int_256(mCoeff.dw0, mCoeff.dw1, mCoeff.dw2, mCoeff.dw3);
        int shiftLeft = qDelta;
        if (qDelta > FMA_EXACT_ALIGN_DIGITS - mDigitLen) {
            int nDigitLen = digitLen_int_256(nCoeff.dw0, nCoeff.dw1, nCoeff.dw2, nCoeff.dw3);
            int maxCancellation = Math.min(mDigitLen, nDigitLen);
            int guardDigit = 1;
            shiftLeft = Math.min(qDelta, Math.max(0, 34 + maxCancellation + guardDigit - mDigitLen));
        }

        U256 mAligned = shiftLeft == (0) ? mCoeff
            : mulPow10_256_256(mCoeff.dw0, mCoeff.dw1, mCoeff.dw2, mCoeff.dw3, shiftLeft);
        int qAlign = mQ - shiftLeft;
        int gap = qAlign - nQ;
        verify("", () -> gap >= 0);

        Quot256Residue qr = div_256_pow10_checked_q256res(nCoeff, gap);
        int residue = qr.residue;

        Diff256Swap ds = subAbs_d256swap_256x256(
            mAligned.dw0, mAligned.dw1, mAligned.dw2, mAligned.dw3,
            qr.quotDw0, qr.quotDw1, qr.quotDw2, qr.quotDw3);
        U256 diff = new U256(ds.diffDw0, ds.diffDw1, ds.diffDw2, ds.diffDw3);
        boolean diffIsZero = (ds.diffDw0 | ds.diffDw1 | ds.diffDw2 | ds.diffDw3) == 0;
        if (diffIsZero && residue == RESIDUE_EXACT) {
            return d128_zero(zeroSign, qAlign);
        }
        if (ds.swap) {
            // |n| > |m|. Result takes n's sign; m is exact, no inversion.
            return finalize_256_ctxnull(nSign, qAlign, diff, residue, rounding, ctxnull);
        }
        // |m| >= |n|. Result takes m's sign; non-exact n-residue inverts.
        if (residue == RESIDUE_EXACT) {
            return finalize_256_ctxnull(mSign, qAlign, diff, RESIDUE_EXACT, rounding, ctxnull);
        }
        U256 dec = sub_256_256x256(diff.dw0, diff.dw1, diff.dw2, diff.dw3, 1, 0, 0, 0);
        return finalize_256_ctxnull(mSign, qAlign, dec, residueSubtractionInverse(residue), rounding, ctxnull);
    }
}
