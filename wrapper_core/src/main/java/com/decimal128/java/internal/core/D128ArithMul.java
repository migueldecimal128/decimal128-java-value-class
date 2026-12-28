// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core;

import static com.decimal128.java.Decimal128.d128_ubdLo64;
import static com.decimal128.java.Decimal128.d128_ubdHi64;
import com.decimal128.java.Decimal128;

import static com.decimal128.java.internal.core.Context.ctxNanOperand2_ctxnull;
import static com.decimal128.java.internal.core.Context.ctxSignalInvalidOperation_ctxnull;
import static com.decimal128.java.Decimal128.d128_bothFinite;
import static com.decimal128.java.Decimal128.d128_hi49;
import static com.decimal128.java.Decimal128.d128_infinity;
import static com.decimal128.java.Decimal128.d128_isInfinite;
import static com.decimal128.java.Decimal128.d128_isNaN;
import static com.decimal128.java.Decimal128.d128_isZero;
import static com.decimal128.java.Decimal128.d128_qExp;
import static com.decimal128.java.Decimal128.d128_signFlag;
import static com.decimal128.java.internal.core.Finalize.finalize_256_ctxnull;
import static com.decimal128.java.internal.core.InvalidCause.MUL_ZERO_BY_INFINITY;
import static com.decimal128.java.internal.core.Round.ROUND_TIES_TO_EVEN;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_EXACT;
import static com.decimal128.java.internal.primitive.Tier0.ushr_64_64;
import static com.decimal128.java.internal.primitive.U128Arith.mul_128_64x64;
import static com.decimal128.java.internal.primitive.U256Mul.mul_256_128x128;
import static com.decimal128.java.internal.primitive.Verify.verify;
import static com.decimal128.java.internal.core.FinalizeTte.borrow;
import static com.decimal128.java.internal.core.FinalizeTte.borrow128;
import static com.decimal128.java.internal.core.FinalizeTte.carry;
import static com.decimal128.java.internal.core.FinalizeTte.digitLen_u256;
import static com.decimal128.java.internal.core.FinalizeTte.shl64;
import static com.decimal128.java.internal.primitive.PrimitiveTables.pow10_128_dw0;
import static com.decimal128.java.internal.primitive.PrimitiveTables.pow10_128_dw1;
import static com.decimal128.java.internal.primitive.PrimitiveTables.recip10_128_m;
import static com.decimal128.java.internal.primitive.PrimitiveTables.recip10_128_s;
import static com.decimal128.java.internal.core.Round.ROUND_05_UP;
import static com.decimal128.java.internal.core.Round.ROUND_TOWARD_ZERO;
import static com.decimal128.java.internal.core.Round05Up.round05Up_finish_ctxnull;

import com.decimal128.java.internal.primitive.U128;
import com.decimal128.java.internal.primitive.U256;

// IEEE 754 multiply and square. `d128_multiply_rnd_ctxnull` is the general body; the
// `_rnd` and `_ctx` forms are thin specializations of it (rounding/ctx folded in). The
// bare `_tte` multiply has its own compact entry and one-frame wide path
// (d128_multiply_slow_tte); `d128_square_tte` is the general body at ties to even. Fast/slow split (as in add): the fast entry carries the cheap 64x64
// compact-product guard inline and tail-calls the slow entry
// `d128_multiply_slow_rnd_ctxnull` for every other case. The slow entry does the full
// 128x128->256 product (with its own fits-in-112 early-out before finalize), plus the
// FNZ and non-finite cases. Square's fast entry carries an x^2-specialized guard and
// tail-calls the same slow entry.
//
// In Java: the fast entry is small, so HotSpot inlines it into the caller.
public final class D128ArithMul {

    private D128ArithMul() {
    }

    // The ties-to-even multiply without a context. The compact product (both coefficients
    // one word, the 64x64 product below 2^112, the exponent sum in [-4096, 4095]) is three
    // tests folded into one, without a branch, with the sign XORed in place; everything
    // else goes to d128_multiply_slow_tte. Go writes both into one frame; Java keeps the
    // compact product small enough for HotSpot to inline into the caller, as its other
    // fast entries are (GoUbdKernelGapWorkOrder.md L1, C's measurement).
    public static Decimal128 d128_multiply_tte(Decimal128 x, Decimal128 y) {
        long xh = d128_ubdHi64(x), yh = d128_ubdHi64(y);
        long xl = d128_ubdLo64(x), yl = d128_ubdLo64(y);
        long ph = Math.unsignedMultiplyHigh(xl, yl);
        int prodQExp = (int) (xh >> 50) + (int) (yh >> 50);
        if ((((xh | yh) << 15) | (ph >>> 48) | ((long) (prodQExp + 4096) >>> 13)) == 0) {
            // The sign is the XOR of the operands' sign bits (bit 49), taken in place.
            return new Decimal128(xl * yl, ((long) prodQExp << 50) | ((xh ^ yh) & (1L << 49)) | ph);
        }
        return d128_multiply_slow_tte(x, y);
    }

    // d128_multiply_slow_tte is the ties-to-even multiply without a context past the
    // compact product (d128_multiply_tte), in one frame: the 128x128 product and its
    // rounding. The general rounding (finalize_256_ctxnull: a digit count, a reciprocal
    // division that classifies the discarded digits as a residue, then roundAndPack)
    // serves every rounding mode and the context flags; ties to even without a context
    // needs neither. Half of the divisor is added first, so the rounded quotient is the
    // truncated one, and a tie is exactly a zero remainder, whose quotient is made even.
    // Anything that is not a plain finite result in range (a special operand, an exponent
    // that overflows or reaches the subnormal range) goes to
    // d128_multiply_slow_rnd_ctxnull, which gives the same value there and handles those.
    // GoUbdKernelGapWorkOrder.md L1.
    public static Decimal128 d128_multiply_slow_tte(Decimal128 x, Decimal128 y) {
        if (!d128_bothFinite(x, y)) {
            return d128_multiply_slow_rnd_ctxnull(x, y, ROUND_TIES_TO_EVEN, null);
        }
        long signBit = (d128_ubdHi64(x) ^ d128_ubdHi64(y)) & (1L << 49); // the product's sign, at bit 49
        int qExp = d128_qExp(x) + d128_qExp(y);                         // the product's exponent

        // The product, four words.
        long x0 = d128_ubdLo64(x), x1 = d128_hi49(x);
        long y0 = d128_ubdLo64(y), y1 = d128_hi49(y);
        long p0 = x0 * y0, g00 = Math.unsignedMultiplyHigh(x0, y0);
        long f01 = x0 * y1, g01 = Math.unsignedMultiplyHigh(x0, y1);
        long f10 = x1 * y0, g10 = Math.unsignedMultiplyHigh(x1, y0);
        long f11 = x1 * y1, g11 = Math.unsignedMultiplyHigh(x1, y1);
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

        // The digits of p, by the bit length and a borrow compare.
        int j = digitLen_u256(p0, p1, p2, p3) - 34;
        if (j <= 0) {
            // Fewer than 35 digits: exact.
            if (qExp < -6176 || qExp > 6111) {
                return d128_multiply_slow_rnd_ctxnull(x, y, ROUND_TIES_TO_EVEN, null);
            }
            return new Decimal128(p0, ((long) qExp << 50) | signBit | p1);
        }
        if (qExp + j < -6176) {
            // The subnormal range removes more digits than the precision does.
            return d128_multiply_slow_rnd_ctxnull(x, y, ROUND_TIES_TO_EVEN, null);
        }

        // Biased by half of d = 10^j.
        long d0 = pow10_128_dw0(j), d1 = pow10_128_dw1(j);
        long h = (d0 >>> 1) | (d1 << 63);
        t = p0 + h;
        long c = carry(t, p0);
        p0 = t;
        t = p1 + (d1 >>> 1);
        long cb = carry(t, p1);
        p1 = t + c;
        c = cb | carry(p1, t);
        t = p2 + c;
        c = carry(t, p2);
        p2 = t;
        p3 += c;

        // a = floor(p / 2^s), below 2^127.
        int s = recip10_128_s(j & 63);
        long w0 = (s >= 64) ? p1 : p0;
        long w1 = (s >= 64) ? p2 : p1;
        long w2 = (s >= 64) ? p3 : p2;
        int sh = s & 63;
        long a0 = (w0 >>> sh) | shl64(w1, 64 - sh);
        long a1 = (w1 >>> sh) | shl64(w2, 64 - sh);

        // qe = floor(a * m / 2^128).
        long m0 = recip10_128_m((j << 1) & 127);
        long m1 = recip10_128_m(((j << 1) | 1) & 127);
        long h00 = Math.unsignedMultiplyHigh(a0, m0);
        long l01 = a0 * m1, h01 = Math.unsignedMultiplyHigh(a0, m1);
        long l10 = a1 * m0, h10 = Math.unsignedMultiplyHigh(a1, m0);
        long l11 = a1 * m1, h11 = Math.unsignedMultiplyHigh(a1, m1);
        long mid = h00 + l01;
        long c1 = carry(mid, h00);
        long c2 = carry(mid + l10, mid);
        t = h01 + h10;
        long q1c = carry(t, h01);
        long q0 = t + c1;
        q1c |= carry(q0, t);
        t = q0 + l11;
        long q1d = carry(t, q0);
        q0 = t + c2;
        q1d |= carry(q0, t);
        long q1 = h11 + q1c + q1d;

        // r = p - qe * d, exact in 128 bits; one correction when r >= d.
        long rl = q0 * d0;
        long rh = Math.unsignedMultiplyHigh(q0, d0) + q0 * d1 + q1 * d0;
        long r0 = p0 - rl;
        long r1 = p1 - rh - borrow(p0, rl);
        long ge = 1L ^ borrow128(r0, r1, d0, d1); // 1 when r >= d
        t = q0 + ge;
        q1 += carry(t, q0);
        q0 = t;
        long s0 = d0 & -ge, s1 = d1 & -ge;
        long n0 = r0 - s0;
        long n1 = r1 - s1 - borrow(r0, s0);
        if ((n0 | n1) == 0) {
            q0 &= ~1L; // a tie: the even neighbour
        }

        int exp = qExp + j;
        if (q0 == pow10_128_dw0(34) && q1 == pow10_128_dw1(34)) {
            // Rounded up to 10^34: one digit too many.
            q0 = pow10_128_dw0(33);
            q1 = pow10_128_dw1(33);
            exp = exp + 1;
        }
        if (exp > 6111) {
            return d128_multiply_slow_rnd_ctxnull(x, y, ROUND_TIES_TO_EVEN, null);
        }
        return new Decimal128(q0, ((long) exp << 50) | signBit | q1);
    }

    public static Decimal128 d128_multiply_rnd(Decimal128 x, Decimal128 y, int rnd) {
        return d128_multiply_rnd_ctxnull(x, y, rnd, null);
    }

    public static Decimal128 d128_multiply_ctx(Decimal128 x, Decimal128 y, Context ctx) {
        return d128_multiply_rnd_ctxnull(x, y, ctx.round, ctx);
    }

    // Fast entry: both coefficients fit in 64 bits, the exponent sum is in range,
    // and the 64*64 product fits in 112 bits (a canonical coefficient): returns
    // directly, no rounding, no flags. Every other case tail-calls the out-of-line
    // d128_multiply_slow_rnd_ctxnull.
    public static Decimal128 d128_multiply_rnd_ctxnull(Decimal128 x, Decimal128 y, int rounding, Context ctxnull) {
        // ubdHi64 is [ qExp:14 | sign:1 | coeffHi:49 ]; a 15-bit left shift drops
        // sign+qExp, so the OR is zero iff both coeffHi49 fields are zero (both
        // coefficients fit in 64 bits) -- no per-operand mask needed.
        long allHiBits = (d128_ubdHi64(x) | d128_ubdHi64(y)) << 15;
        int prodQExp = d128_qExp(x) + d128_qExp(y);
        if (allHiBits == 0 && prodQExp >= -6176 && prodQExp <= 6111) {
            boolean prodSignFlag = d128_signFlag(x) != d128_signFlag(y);
            U128 prod = mul_128_64x64(d128_ubdLo64(x), d128_ubdLo64(y));
            if (ushr_64_64(prod.dw1, 48) == 0) {
                return new Decimal128(prodSignFlag, prodQExp, prod);
            }
        }
        if (rounding == ROUND_TIES_TO_EVEN && ctxnull == null) {
            // A caller whose rounding direction is a variable: ties to even without a
            // context takes d128_multiply_tte's wide product. The test above takes every
            // product d128_multiply_tte's own test does, so it need not be repeated.
            return d128_multiply_slow_tte(x, y);
        }
        if (rounding == ROUND_05_UP) {
            // Checked here, not in the slow entry, so that entry stays as it was.
            return d128_multiply05Up_ctxnull(x, y, ctxnull);
        }
        return d128_multiply_slow_rnd_ctxnull(x, y, rounding, ctxnull);
    }

    // Slow entry: the wide 128*128->256 product (with its own fits-in-112
    // early-out before finalize), plus the zero and non-finite cases. Kept out of
    // line so the fast entry stays small; square's fast entry also tail-calls
    // it.
    static Decimal128 d128_multiply_slow_rnd_ctxnull(Decimal128 x, Decimal128 y, int rounding, Context ctxnull) {
        long xHi49 = d128_hi49(x);
        long yHi49 = d128_hi49(y);
        U256 prod = mul_256_128x128(d128_ubdLo64(x), xHi49, d128_ubdLo64(y), yHi49);
        long hi49Sum = xHi49 + yHi49;
        int prodQExp = d128_qExp(x) + d128_qExp(y);
        boolean prodSignFlag = d128_signFlag(x) != d128_signFlag(y);
        if (ushr_64_64(hi49Sum, 48) == 0 && prodQExp >= -6176 && prodQExp <= 6111
            && ((prod.dw3 | prod.dw2) == 0 && ushr_64_64(prod.dw1, 48) == 0)) {
            // Secondary fast return: coefficients too wide for the 64x64 guard, but
            // the full product still fits in 112 bits canonical -> skip finalize.
            return new Decimal128(prodSignFlag, prodQExp, new U128(prod.dw0, prod.dw1));
        }
        if (d128_bothFinite(x, y)) {
            // Reuse the product computed above (no recompute) and round.
            return finalize_256_ctxnull(prodSignFlag, prodQExp, prod, RESIDUE_EXACT, rounding, ctxnull);
        }
        if (d128_isNaN(x) || d128_isNaN(y)) {
            return ctxNanOperand2_ctxnull(ctxnull, x, y);
        }
        verify("", () -> d128_isInfinite(x) || d128_isInfinite(y));
        if ((d128_isInfinite(x) && d128_isZero(y)) || (d128_isInfinite(y) && d128_isZero(x))) {
            return ctxSignalInvalidOperation_ctxnull(ctxnull, MUL_ZERO_BY_INFINITY);
        }
        return d128_infinity(prodSignFlag);
    }

    // Square: x*x. The fast entry carries an x²-specialized compact guard (single
    // operand check, sign always non-negative) and tail-calls the shared multiply
    // cold body for everything else.

    public static Decimal128 d128_square_tte(Decimal128 x) {
        return d128_square_rnd_ctxnull(x, ROUND_TIES_TO_EVEN, null);
    }

    public static Decimal128 d128_square_rnd(Decimal128 x, int rnd) {
        return d128_square_rnd_ctxnull(x, rnd, null);
    }

    public static Decimal128 d128_square_ctx(Decimal128 x, Context ctx) {
        return d128_square_rnd_ctxnull(x, ctx.round, ctx);
    }

    // Square: x*x. The fast entry carries a square-specialized compact guard (one
    // operand to check; the sign is always non-negative) and tail-calls the
    // multiply slow entry for everything else.
    public static Decimal128 d128_square_rnd_ctxnull(Decimal128 x, int rounding, Context ctxnull) {
        // See d128_multiply_rnd_ctxnull: the 15-bit left shift drops sign+qExp, so
        // this is zero iff x's coeffHi49 is zero (x fits in 64 bits).
        long allHiBits = d128_ubdHi64(x) << 15;
        int xQ = d128_qExp(x);
        int prodQExp = xQ + xQ;
        if (allHiBits == 0 && prodQExp >= -6176 && prodQExp <= 6111) {
            U128 prod = mul_128_64x64(d128_ubdLo64(x), d128_ubdLo64(x));
            if (ushr_64_64(prod.dw1, 48) == 0) {
                return new Decimal128(false, prodQExp, prod); // a square is always non-negative
            }
        }
        if (rounding == ROUND_05_UP) {
            // Checked here, not in the slow entry, so that entry stays as it was.
            return d128_multiply05Up_ctxnull(x, x, ctxnull);
        }
        return d128_multiply_slow_rnd_ctxnull(x, x, rounding, ctxnull);
    }

    // The round-05up route for multiply (Round05Up.java): toward zero, then fix the last
    // digit.
    static Decimal128 d128_multiply05Up_ctxnull(Decimal128 x, Decimal128 y, Context ctxnull) {
        Context tz = new Context(ROUND_TOWARD_ZERO);
        Decimal128 t = d128_multiply_slow_rnd_ctxnull(x, y, ROUND_TOWARD_ZERO, tz);
        return round05Up_finish_ctxnull(t, tz.flags, ctxnull);
    }
}
