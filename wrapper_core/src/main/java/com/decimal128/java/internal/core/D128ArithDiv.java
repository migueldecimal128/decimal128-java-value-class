// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core;

import static com.decimal128.java.Decimal128.d128_ubdLo64;
import com.decimal128.java.Decimal128;
import static com.decimal128.java.Decimal128.d128_ubdHi64;

import static com.decimal128.java.internal.core.Context.ctxNanOperand2_ctxnull;
import static com.decimal128.java.internal.core.Context.ctxSignalDivByZero_ctxnull;
import static com.decimal128.java.internal.core.Context.ctxSignalInvalidOperation_ctxnull;
import static com.decimal128.java.Decimal128.d128_bothFinite;
import static com.decimal128.java.Decimal128.d128_digitLen;
import static com.decimal128.java.Decimal128.d128_hi49;
import static com.decimal128.java.Decimal128.d128_infinity;
import static com.decimal128.java.Decimal128.d128_isFinite;
import static com.decimal128.java.Decimal128.d128_isInfinite;
import static com.decimal128.java.Decimal128.d128_isNaN;
import static com.decimal128.java.Decimal128.d128_isNotZero;
import static com.decimal128.java.Decimal128.d128_isZero;
import static com.decimal128.java.Decimal128.d128_qExp;
import static com.decimal128.java.Decimal128.d128_signFlag;
import static com.decimal128.java.Decimal128.d128_u128;
import static com.decimal128.java.Decimal128.d128_zero;
import static com.decimal128.java.Decimal128.decimalFNZ_128;
import static com.decimal128.java.internal.core.D128ToIntegral.d128_roundToIntegralTowardZeroSignalInexact_ctxnull;
import static com.decimal128.java.internal.core.Finalize.finalize_128_ctxnull;
import static com.decimal128.java.internal.core.InvalidCause.DIV_BY_ZERO_IN_REMAINDER_OP;
import static com.decimal128.java.internal.core.InvalidCause.DIV_INF_BY_INF;
import static com.decimal128.java.internal.core.InvalidCause.DIV_INT_OVERFLOWS_COEFFICIENT;
import static com.decimal128.java.internal.core.InvalidCause.DIV_ZERO_BY_ZERO;
import static com.decimal128.java.internal.core.InvalidCause.INF_NUMERATOR_IN_REMAINDER_OP;
import static com.decimal128.java.internal.core.Round.ROUND_TIES_TO_EVEN;
import static com.decimal128.java.internal.core.Round.ROUND_TOWARD_ZERO;
import static com.decimal128.java.internal.primitive.U256Div.u256DivResidue_128;
import static com.decimal128.java.internal.primitive.U256Div.u256DivRem_128;
import static com.decimal128.java.internal.primitive.U256Mul.mul_256_128x128;
import static com.decimal128.java.internal.primitive.PrimitiveTables.pow10U128;
import static com.decimal128.java.internal.primitive.MulPow10.mulPow10_128_128;
import static com.decimal128.java.internal.primitive.MulPow10.mulPow10_256_128;
import static com.decimal128.java.internal.primitive.PrimitiveTables.inv5pow_128;
import static com.decimal128.java.internal.primitive.PrimitiveTables.pow10_128_dw0;
import static com.decimal128.java.internal.primitive.PrimitiveTables.pow10_128_dw1;
import static com.decimal128.java.internal.core.FinalizeTte.bitLen_u64;
import static com.decimal128.java.internal.core.FinalizeTte.borrow;
import static com.decimal128.java.internal.core.FinalizeTte.borrow128;
import static com.decimal128.java.internal.core.FinalizeTte.carry;
import static com.decimal128.java.internal.core.FinalizeTte.digitLen_u128;
import static com.decimal128.java.internal.core.FinalizeTte.shl64;
import static com.decimal128.java.internal.core.FinalizeTte.shr64;
import static com.decimal128.java.internal.primitive.ReciprocalDivMG.vReciprocal_64_64_mgNewton;
import static com.decimal128.java.internal.primitive.ReciprocalDivMG.vReciprocal_64_128_mgNewton;
import static com.decimal128.java.internal.primitive.ReciprocalDivMG.divRem_q64r64_128x64x64_v_mg;
import static com.decimal128.java.internal.primitive.ReciprocalDivMG.divRem_q64r128_192x128x64_v_mg;
import static com.decimal128.java.internal.primitive.U128Strip.strip_s128sc_128;
import static com.decimal128.java.internal.primitive.CalcBitLenDigitLen.digitLen_int_128;
import com.decimal128.java.internal.primitive.Quot128Rem64;
import com.decimal128.java.internal.primitive.Quot64Rem128;
import com.decimal128.java.internal.primitive.Stripped128StripCount;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_EXACT;
import static com.decimal128.java.internal.primitive.Residue.residueFromRemainderDivisor_64;
import static com.decimal128.java.internal.primitive.U128Arith.cmp_int_128x128;
import static com.decimal128.java.internal.primitive.U128Arith.shl_128_128;
import static com.decimal128.java.internal.primitive.U128Arith.sub_128_128x128;
import static com.decimal128.java.internal.primitive.U128Arith.fromLoHi_128_64x64;
import static com.decimal128.java.internal.primitive.U128Arith.isZero_bool_128;
import static com.decimal128.java.internal.primitive.U128DivRem.divRem_q128r64_128x64;
import static com.decimal128.java.internal.primitive.Verify.verify;

import com.decimal128.java.internal.primitive.Quot128Rem128;
import com.decimal128.java.internal.primitive.Quot128Residue;
import com.decimal128.java.internal.primitive.U128;
import com.decimal128.java.internal.primitive.U256;
import static com.decimal128.java.internal.core.Round.ROUND_05_UP;
import static com.decimal128.java.internal.core.Round05Up.round05Up_finish_ctxnull;

// IEEE 754 divide, divideInteger, and remainderTrunc / remainderNear.
// `d128_divide_rnd_ctxnull` is the general divide body; the `_tte`, `_rnd` and `_ctx`
// forms fold in rounding/context. divideInteger and the remainders never round: the
// result is exact or NaN.
public final class D128ArithDiv {

    private D128ArithDiv() {
    }

    // d128_divide_tte is the ties-to-even divide without a context, in one frame for a
    // one-word divisor (GoUbdKernelGapWorkOrder.md L2, L3); everything else goes to
    // divideSlow_tte, which takes a two-word divisor in one more frame. Every other case (a
    // special or zero operand, an exponent that leaves the format, a quotient that rounds
    // up to 10^34) goes to d128_divide_rnd_ctxnull, which gives the same value there.
    //
    //   - A power-of-ten divisor moves the point: the dividend, stripped of up to
    //     digits(y) - 1 trailing zeros toward the preferred exponent.
    //   - Otherwise the dividend is scaled by 10^k so that the quotient has exactly 34
    //     digits (k from the digit counts and one branch-free compare), half of the
    //     divisor is added, and the division is two steps of two words by one. The rounded
    //     quotient is then the truncated one; a remainder equal to the half means the
    //     division was exact (the quotient is stripped back toward the preferred exponent),
    //     and a zero remainder with an even divisor is a tie (made even).
    //   - The two steps divide by 32-bit halves on the hardware divider for a divisor below
    //     2^32, and otherwise by the Moller-Granlund reciprocal (vReciprocal_64_64_mgNewton,
    //     no divide): a 128/64 divide is a software routine on arm64.
    public static Decimal128 d128_divide_tte(Decimal128 x, Decimal128 y) {
        long a = d128_ubdLo64(x), xhi = d128_hi49(x), b = d128_ubdLo64(y);
        if (!d128_bothFinite(x, y) || d128_hi49(y) != 0 || b == 0 || (a | xhi) == 0) {
            return divideSlow_tte(x, y);
        }
        long signBit = (d128_ubdHi64(x) ^ d128_ubdHi64(y)) & (1L << 49); // the quotient's sign, at bit 49
        int exp = d128_qExp(x) - d128_qExp(y);                          // the preferred exponent
        int db = digitLen_word(b);

        if (b == pow10_128_dw0(db - 1)) {
            // A power of ten.
            long q0 = a, q1 = xhi;
            int e = exp - (db - 1);
            if (db > 1) {
                Stripped128StripCount ss = strip_s128sc_128(a, xhi, db - 1);
                q0 = ss.strippedDw0;
                q1 = ss.strippedDw1;
                e = e + ss.stripCount;
            }
            if (e < -6176 || e > 6111) {
                return d128_divide_rnd_ctxnull(x, y, ROUND_TIES_TO_EVEN, null);
            }
            return new Decimal128(q0, ((long) e << 50) | signBit | q1);
        }

        // An exact quotient of one-word operands, without the long division
        // (GoUbdKernelGapWorkOrder.md L3). With b = 2^tb * 5^fb * g, b divides a * 10^j for
        // some j exactly when g divides a; the least such j is then
        // max(tb - twos(a), fb - fives(a), 0), and a * 10^j / b is the result at j places
        // below the preferred exponent, already stripped. An inexact division leaves at the
        // test of g.
        if (xhi == 0) {
            int tb = Long.numberOfTrailingZeros(b);
            // factorsOf5_64, written in: the count fb and g, b without its twos and fives.
            long g = b >>> tb;
            int fb = 0;
            while (true) {
                long m = g * 0xCCCCCCCCCCCCCCCDL;
                if (Long.compareUnsigned(m, 0x3333333333333333L) > 0) {
                    break;
                }
                g = m;
                fb = fb + 1;
            }
            if (Long.remainderUnsigned(a, g) == 0) {
                int fa = factorsOf5UpTo_128(a, 0, fb);
                int j = Math.max(Math.max(tb - Long.numberOfTrailingZeros(a), fb - fa), 0);
                if (j <= 19) {
                    long p10 = pow10_128_dw0(j);
                    if (Math.unsignedMultiplyHigh(a, p10) == 0) {
                        int e = exp - j;
                        if (e >= -6176 && e <= 6111) {
                            return new Decimal128(Long.divideUnsigned(a * p10, b), ((long) e << 50) | signBit);
                        }
                    }
                }
            }
        }

        // The dividend scaled by 10^k, three words, with k such that the quotient has 34
        // digits: lt is 1 when the dividend's leading digits are below the divisor's once
        // both are aligned.
        long n0, n1, n2;
        int k;
        if (xhi == 0) {
            // One-word dividend: whichever coefficient is shorter is scaled by the
            // difference in digits, the other by 10^0.
            int e = db - digitLen_word(a);
            int ea = Math.max(e, 0), eb = Math.max(-e, 0);
            long pa = pow10_128_dw0(ea), pb = pow10_128_dw0(eb);
            long lt = borrow128(a * pa, Math.unsignedMultiplyHigh(a, pa), b * pb, Math.unsignedMultiplyHigh(b, pb));
            k = 33 + e + (int) lt;
            long m = a;
            int p = k;
            if (k > 38) {
                // Past the last 128-bit power: a has at most digits(b) - 4 digits then, and
                // a * 10^(k - 38) fits one word.
                m = a * pow10_128_dw0(k - 38);
                p = 38;
            }
            long t0 = pow10_128_dw0(p), t1 = pow10_128_dw1(p);
            n0 = m * t0;
            long h0 = Math.unsignedMultiplyHigh(m, t0);
            long l1 = m * t1;
            n2 = Math.unsignedMultiplyHigh(m, t1);
            n1 = h0 + l1;
            n2 += carry(n1, h0);
        } else {
            // Two-word dividend: it is the longer by e >= 0 digits, and the divisor scaled
            // by 10^e still fits two words.
            int e = digitLen_int_128(a, xhi) - db;
            long t0 = pow10_128_dw0(e), t1 = pow10_128_dw1(e);
            long bl = b * t0;
            long bh = Math.unsignedMultiplyHigh(b, t0) + b * t1;
            long lt = borrow128(a, xhi, bl, bh);
            k = 33 - e + (int) lt;
            t0 = pow10_128_dw0(k);
            t1 = pow10_128_dw1(k);
            long l00 = a * t0, h00 = Math.unsignedMultiplyHigh(a, t0);
            long l01 = a * t1, h01 = Math.unsignedMultiplyHigh(a, t1);
            long l10 = xhi * t0, h10 = Math.unsignedMultiplyHigh(xhi, t0);
            n0 = l00;
            long t = h00 + l01;
            long c1 = carry(t, h00);
            n1 = t + l10;
            long c2 = carry(n1, t);
            n2 = h01 + h10 + xhi * t1 + c1 + c2;
        }
        long half = b >>> 1;
        long t = n0 + half;
        long c = carry(t, n0);
        n0 = t;
        t = n1 + c;
        c = carry(t, n1);
        n1 = t;
        n2 += c;

        // The quotient is below 2^113, so n2 < b: each step's quotient is one word.
        long q1, q0, rem;
        if ((b >>> 32) == 0) {
            // 32 bits at a time: each partial dividend is below b * 2^32.
            long w = (n2 << 32) | (n1 >>> 32);
            long qa = Long.divideUnsigned(w, b);
            w = ((w - qa * b) << 32) | (n1 & 0xFFFFFFFFL);
            long qb = Long.divideUnsigned(w, b);
            w = ((w - qb * b) << 32) | (n0 >>> 32);
            q1 = (qa << 32) | qb;
            qa = Long.divideUnsigned(w, b);
            w = ((w - qa * b) << 32) | (n0 & 0xFFFFFFFFL);
            qb = Long.divideUnsigned(w, b);
            q0 = (qa << 32) | qb;
            rem = w - qb * b;
        } else {
            int s = Long.numberOfLeadingZeros(b);
            long dn = b << s;
            long v = vReciprocal_64_64_mgNewton(dn);
            Quot128Rem64 st = new Quot128Rem64();
            divRem_q64r64_128x64x64_v_mg(st, (n2 << s) | shr64(n1, 64 - s), (n1 << s) | shr64(n0, 64 - s), dn, v);
            q1 = st.quotDw0;
            long r = st.remDw0;
            st.quotDw0 = 0;
            divRem_q64r64_128x64x64_v_mg(st, r, n0 << s, dn, v);
            q0 = st.quotDw0;
            rem = st.remDw0 >>> s;
        }

        int e = exp - k;
        if (rem == half) {
            // Exact: the zeros the scale put in go, as far as the preferred exponent.
            // q * b = x * 10^k, so q has k - j trailing zeros to strip, with j the least
            // power for which b divides x * 10^j (see the one-word test above): one exact
            // division by 10^(k - j).
            int tb = Long.numberOfTrailingZeros(b);
            int fb = factorsOf5_64(b >>> tb);
            int tx = Long.numberOfTrailingZeros(a);
            if (a == 0) {
                tx = 64 + Long.numberOfTrailingZeros(xhi);
            }
            int j = Math.max(Math.max(tb - tx, fb - factorsOf5UpTo_128(a, xhi, fb)), 0);
            // divExactPow10_128, written in: the factor 2^(k-j) a shift, the factor 5^(k-j)
            // a multiply by its inverse modulo 2^128.
            int sd = k - j;
            long lo = shr64(q0, sd) | shl64(q1, 64 - sd);
            long hi = shr64(q1, sd);
            long i0 = inv5pow_128((sd << 1) & 127), i1 = inv5pow_128(((sd << 1) | 1) & 127);
            q0 = lo * i0;
            q1 = Math.unsignedMultiplyHigh(lo, i0) + lo * i1 + hi * i0;
            e = exp - j;
        } else if (rem == 0 && (b & 1) == 0) {
            q0 &= ~1L; // a tie: the even neighbour
        }
        if ((q1 == pow10_128_dw1(34) && q0 == pow10_128_dw0(34)) || e < -6176 || e > 6111) {
            return d128_divide_rnd_ctxnull(x, y, ROUND_TIES_TO_EVEN, null);
        }
        return new Decimal128(q0, ((long) e << 50) | signBit | q1);
    }

    // divideSlow_tte is what d128_divide_tte's one-word path does not take. A two-word
    // divisor (20 to 34 digits) with finite nonzero operands has the same scale, bias and
    // reading of the remainder as the one-word path, with the division as two
    // Moller-Granlund 3-by-2 steps (Alg. 5). Everything else goes to
    // d128_divide_rnd_ctxnull. It is a method of its own, reached from the one-word path's
    // fallback, as in every port (in Go the other placements slowed the one-word bands).
    static Decimal128 divideSlow_tte(Decimal128 x, Decimal128 y) {
        long a = d128_ubdLo64(x), xhi = d128_hi49(x);
        long b = d128_ubdLo64(y), yhi = d128_hi49(y);
        if (!d128_bothFinite(x, y) || yhi == 0 || (a | xhi) == 0) {
            return d128_divide_rnd_ctxnull(x, y, ROUND_TIES_TO_EVEN, null);
        }
        long signBit = (d128_ubdHi64(x) ^ d128_ubdHi64(y)) & (1L << 49);
        int exp = d128_qExp(x) - d128_qExp(y);
        int dx = digitLen_u128(a, xhi), dy = digitLen_u128(b, yhi);
        // lt is 1 when x's leading digits are below y's once aligned: the shorter
        // coefficient is scaled by the difference, the other by 10^0.
        int e = dy - dx;
        int ex = Math.max(e, 0), ey = Math.max(-e, 0);
        long p0 = pow10_128_dw0(ex), p1 = pow10_128_dw1(ex);
        long xl = a * p0;
        long xh = Math.unsignedMultiplyHigh(a, p0) + a * p1 + xhi * p0;
        p0 = pow10_128_dw0(ey);
        p1 = pow10_128_dw1(ey);
        long yl = b * p0;
        long yh = Math.unsignedMultiplyHigh(b, p0) + b * p1 + yhi * p0;
        long lt = borrow128(xl, xh, yl, yh);
        int k = 33 + e + (int) lt;

        // n = x * 10^k, four words. Past the last 128-bit power, x takes the excess first: it
        // has at most dy - 4 digits then, so the product still fits two words.
        long ml = a, mh = xhi;
        int kt = k;
        if (k > 38) {
            p0 = pow10_128_dw0(k - 38);
            p1 = pow10_128_dw1(k - 38);
            ml = a * p0;
            mh = Math.unsignedMultiplyHigh(a, p0) + a * p1 + xhi * p0;
            kt = 38;
        }
        long t0 = pow10_128_dw0(kt), t1 = pow10_128_dw1(kt);
        long n0 = ml * t0, h00 = Math.unsignedMultiplyHigh(ml, t0);
        long l01 = ml * t1, h01 = Math.unsignedMultiplyHigh(ml, t1);
        long l10 = mh * t0, h10 = Math.unsignedMultiplyHigh(mh, t0);
        long l11 = mh * t1, h11 = Math.unsignedMultiplyHigh(mh, t1);
        long t = h00 + l01;
        long c1 = carry(t, h00);
        long n1 = t + l10;
        long c2 = carry(n1, t);
        t = h01 + h10;
        long c1b = carry(t, h01);
        long n2 = t + c1;
        c1 = c1b | carry(n2, t);
        t = n2 + l11;
        long c2b = carry(t, n2);
        n2 = t + c2;
        c2 = c2b | carry(n2, t);
        long n3 = h11 + c1 + c2;

        // Biased by half the divisor.
        long hl = (b >>> 1) | (yhi << 63), hh = yhi >>> 1;
        t = n0 + hl;
        long c = carry(t, n0);
        n0 = t;
        t = n1 + hh;
        long cb = carry(t, n1);
        n1 = t + c;
        c = cb | carry(n1, t);
        t = n2 + c;
        c = carry(t, n2);
        n2 = t;
        n3 += c;

        // Normalized: the divisor's top bit set (s >= 15, since yhi < 2^49), the dividend
        // shifted with it. The quotient is below 2^113, so the first step's quotient word is
        // below 2^49 and its precondition (n2:n1) < (v1:v0) holds.
        int s = Long.numberOfLeadingZeros(yhi);
        int rs = 64 - s;
        long v1 = (yhi << s) | (b >>> rs), v0 = b << s;
        long vv = vReciprocal_64_128_mgNewton(v1, v0);
        Quot64Rem128 st = new Quot64Rem128();
        divRem_q64r128_192x128x64_v_mg(st, (n3 << s) | (n2 >>> rs), (n2 << s) | (n1 >>> rs),
                                       (n1 << s) | (n0 >>> rs), v1, v0, vv);
        long q1 = st.quotDw0;
        divRem_q64r128_192x128x64_v_mg(st, st.remDw1, st.remDw0, n0 << s, v1, v0, vv);
        long q0 = st.quotDw0;
        long r0 = st.remDw0, r1 = st.remDw1;
        long remLo = (r0 >>> s) | (r1 << rs), remHi = r1 >>> s;
        int e2 = exp - k;
        if (remLo == hl && remHi == hh) {
            // Exact: q * y = x * 10^k, so q has k - j trailing zeros to strip, j the least
            // power for which y divides x * 10^j.
            int ty = Long.numberOfTrailingZeros(b);
            if (b == 0) {
                ty = 64 + Long.numberOfTrailingZeros(yhi);
            }
            int tx = Long.numberOfTrailingZeros(a);
            if (a == 0) {
                tx = 64 + Long.numberOfTrailingZeros(xhi);
            }
            long yol = (b >>> (ty & 63)) | shl64(yhi, 64 - (ty & 63));
            long yoh = yhi >>> (ty & 63);
            if (ty >= 64) {
                yol = yhi >>> (ty - 64);
                yoh = 0;
            }
            int fy = factorsOf5UpTo_128(yol, yoh, 64);
            int j = Math.max(Math.max(ty - tx, fy - factorsOf5UpTo_128(a, xhi, fy)), 0);
            // divExactPow10_128, written in.
            int sd = k - j;
            long lo = shr64(q0, sd) | shl64(q1, 64 - sd);
            long hi = shr64(q1, sd);
            long i0 = inv5pow_128((sd << 1) & 127), i1 = inv5pow_128(((sd << 1) | 1) & 127);
            q0 = lo * i0;
            q1 = Math.unsignedMultiplyHigh(lo, i0) + lo * i1 + hi * i0;
            e2 = exp - j;
        } else if ((remLo | remHi) == 0 && (b & 1) == 0) {
            q0 &= ~1L; // a tie: the even neighbour
        }
        if ((q1 == pow10_128_dw1(34) && q0 == pow10_128_dw0(34)) || e2 < -6176 || e2 > 6111) {
            return d128_divide_rnd_ctxnull(x, y, ROUND_TIES_TO_EVEN, null);
        }
        return new Decimal128(q0, ((long) e2 << 50) | signBit | q1);
    }

    // digitLen_word is the number of decimal digits of c (0 for 0): the estimate from the
    // bit length is the count or one short, and it is short exactly when c - 10^t does not
    // borrow.
    static int digitLen_word(long c) {
        int t = (bitLen_u64(c) * 1233) >> 12;
        return t + 1 - (int) borrow(c, pow10_128_dw0(t));
    }

    // factorsOf5_64 returns how many times 5 divides n (n != 0). n is a multiple of 5 exactly
    // when n times the inverse of 5 modulo 2^64 is at most floor((2^64 - 1) / 5), and that
    // product is then n / 5. (Java returns one value: d128_divide_tte writes the loop in
    // where it also needs n without its fives.)
    static int factorsOf5_64(long n) {
        int c = 0;
        while (true) {
            long m = n * 0xCCCCCCCCCCCCCCCDL;
            if (Long.compareUnsigned(m, 0x3333333333333333L) > 0) {
                return c;
            }
            n = m;
            c = c + 1;
        }
    }

    // factorsOf5UpTo_128 returns how many times 5 divides (hi:lo), which is not zero, up to
    // limit: the 128-bit form of factorsOf5_64's test.
    static int factorsOf5UpTo_128(long lo, long hi, int limit) {
        int c = 0;
        while (c < limit) {
            // m = (hi:lo) * (2^128 inverse of 5), modulo 2^128.
            long ml = lo * 0xCCCCCCCCCCCCCCCDL;
            long mh = Math.unsignedMultiplyHigh(lo, 0xCCCCCCCCCCCCCCCDL) + lo * 0xCCCCCCCCCCCCCCCCL + hi * 0xCCCCCCCCCCCCCCCDL;
            if (Long.compareUnsigned(mh, 0x3333333333333333L) > 0
                    || (mh == 0x3333333333333333L && Long.compareUnsigned(ml, 0x3333333333333333L) > 0)) {
                return c;
            }
            lo = ml;
            hi = mh;
            c = c + 1;
        }
        return c;
    }

    // A caller whose rounding direction is a variable: ties to even takes
    // d128_divide_tte's word paths, every other direction the general body.
    public static Decimal128 d128_divide_rnd(Decimal128 x, Decimal128 y, int rnd) {
        if (rnd == ROUND_TIES_TO_EVEN) {
            return d128_divide_tte(x, y);
        }
        return d128_divide_rnd_ctxnull(x, y, rnd, null);
    }

    public static Decimal128 d128_divide_ctx(Decimal128 x, Decimal128 y, Context ctx) {
        return d128_divide_rnd_ctxnull(x, y, ctx.round, ctx);
    }

    // ----- divideInteger (never rounds: trunc(x/y) is exact or NaN/Inf) -----

    // divideInteger never rounds -- `trunc(x/y)` is exact (or NaN/Inf), so there
    // is no `_rnd`/`_tte` rung. `_ctxnull` is the general body; `_ctx` forwards
    // with a flag sink, and the bare form forwards with none. Mirrors remainder.
    public static Decimal128 d128_divideInteger(Decimal128 x, Decimal128 y) {
        return d128_divideInteger_ctxnull(x, y, null);
    }

    public static Decimal128 d128_divideInteger_ctx(Decimal128 x, Decimal128 y, Context ctx) {
        return d128_divideInteger_ctxnull(x, y, ctx);
    }

    public static Decimal128 d128_divide_rnd_ctxnull(Decimal128 x, Decimal128 y, int rounding, Context ctxnull) {
        if (rounding == ROUND_05_UP) {
            // Cold route: toward zero, then fix the last digit (Round05Up.java).
            Context tz = new Context(ROUND_TOWARD_ZERO);
            Decimal128 t = d128_divide_rnd_ctxnull(x, y, ROUND_TOWARD_ZERO, tz);
            return round05Up_finish_ctxnull(t, tz.flags, ctxnull);
        }
        boolean resultSign = d128_signFlag(x) != d128_signFlag(y);
        if (d128_bothFinite(x, y)) {
            if (d128_isNotZero(x) && d128_isNotZero(y)) {
                return divFnzFnz_rnd_ctx(x, y, resultSign, rounding, ctxnull);
            }
            if (d128_isZero(x) && d128_isZero(y)) {
                return ctxSignalInvalidOperation_ctxnull(ctxnull, DIV_ZERO_BY_ZERO);
            }
            if (d128_isZero(x)) {
                return d128_zero(resultSign, d128_qExp(x) - d128_qExp(y));
            }
            return ctxSignalDivByZero_ctxnull(ctxnull, resultSign);
        }
        if (d128_isNaN(x) || d128_isNaN(y)) {
            return ctxNanOperand2_ctxnull(ctxnull, x, y);
        }
        verify("", () -> d128_isInfinite(x) || d128_isInfinite(y));
        if (d128_isInfinite(x) && d128_isInfinite(y)) {
            return ctxSignalInvalidOperation_ctxnull(ctxnull, DIV_INF_BY_INF);
        }
        if (d128_isInfinite(y)) {
            return d128_zero(resultSign, -6176);
        }
        return d128_infinity(resultSign);
    }

    // ----- remainderTrunc / remainderNear -----

    public static Decimal128 d128_remainderTrunc(Decimal128 x, Decimal128 y) {
        return d128_remainderTrunc_ctxnull(x, y, null);
    }

    public static Decimal128 d128_remainderTrunc_ctx(Decimal128 x, Decimal128 y, Context ctx) {
        return d128_remainderTrunc_ctxnull(x, y, ctx);
    }

    public static Decimal128 d128_remainderTrunc_ctxnull(Decimal128 x, Decimal128 y, Context ctxnull) {
        if (d128_bothFinite(x, y)) {
            if (d128_isNotZero(x) && d128_isNotZero(y)) {
                return remainderTruncFnzFnz(x, y);
            }
            if (d128_isZero(x) && d128_isNotZero(y)) {
                return d128_zero(d128_signFlag(x), Math.min(d128_qExp(x), d128_qExp(y)));
            }
            return ctxSignalInvalidOperation_ctxnull(ctxnull, DIV_BY_ZERO_IN_REMAINDER_OP);
        }
        if (d128_isNaN(x) || d128_isNaN(y)) {
            return ctxNanOperand2_ctxnull(ctxnull, x, y);
        }
        if (d128_isInfinite(x)) {
            return ctxSignalInvalidOperation_ctxnull(ctxnull, INF_NUMERATOR_IN_REMAINDER_OP);
        }
        return x; // x finite, y INF -> remainder is x
    }

    public static Decimal128 d128_remainderNear(Decimal128 x, Decimal128 y) {
        return d128_remainderNear_ctxnull(x, y, null);
    }

    public static Decimal128 d128_remainderNear_ctx(Decimal128 x, Decimal128 y, Context ctx) {
        return d128_remainderNear_ctxnull(x, y, ctx);
    }

    public static Decimal128 d128_remainderNear_ctxnull(Decimal128 x, Decimal128 y, Context ctxnull) {
        if (d128_bothFinite(x, y)) {
            if (d128_isNotZero(x) && d128_isNotZero(y)) {
                return remainderNearFnzFnz(x, y);
            }
            if (d128_isZero(x) && d128_isNotZero(y)) {
                return d128_zero(d128_signFlag(x), Math.min(d128_qExp(x), d128_qExp(y)));
            }
            return ctxSignalInvalidOperation_ctxnull(ctxnull, DIV_BY_ZERO_IN_REMAINDER_OP);
        }
        if (d128_isNaN(x) || d128_isNaN(y)) {
            return ctxNanOperand2_ctxnull(ctxnull, x, y);
        }
        if (d128_isInfinite(x)) {
            return ctxSignalInvalidOperation_ctxnull(ctxnull, INF_NUMERATOR_IN_REMAINDER_OP);
        }
        return x;
    }

    public static Decimal128 d128_divideInteger_ctxnull(Decimal128 x, Decimal128 y, Context ctxnull) {
        if (d128_bothFinite(x, y)) {
            if (d128_isNotZero(x) && d128_isNotZero(y)) {
                return divIntFnzFnz_rnd_ctx(x, y, ctxnull);
            }
            boolean resultSign = d128_signFlag(x) != d128_signFlag(y);
            if (d128_isZero(x) && d128_isZero(y)) {
                return ctxSignalInvalidOperation_ctxnull(ctxnull, DIV_ZERO_BY_ZERO);
            }
            if (d128_isZero(x)) {
                return d128_zero(resultSign, 0); // 0 / y -> 0 (canonical integer)
            }
            return ctxSignalDivByZero_ctxnull(ctxnull, resultSign);
        }
        if (d128_isNaN(x) || d128_isNaN(y)) {
            return ctxNanOperand2_ctxnull(ctxnull, x, y);
        }
        boolean resultSign = d128_signFlag(x) != d128_signFlag(y);
        verify("", () -> d128_isInfinite(x) || d128_isInfinite(y));
        if (d128_isInfinite(x) && d128_isInfinite(y)) {
            return ctxSignalInvalidOperation_ctxnull(ctxnull, DIV_INF_BY_INF);
        }
        if (d128_isInfinite(x)) {
            return d128_infinity(resultSign);
        }
        return d128_zero(resultSign, 0); // finite / INF -> 0
    }

    private static Decimal128 divFnzFnz_rnd_ctx(Decimal128 x, Decimal128 y, boolean resultSign, int rounding, Context ctxnull) {
        // Power-of-ten divisor fast path (PT). When y is a power of ten,
        // x / y = Cx * 10^(qExp(x) - qExp(y) - m) is exact and coefficient-preserving
        // (m = digitLen(y) - 1), so skip the dividend scale + 256/128 divide and reuse
        // the exact trailing-zero strip + finalize. "Divisor coefficient is a power of ten"
        // is cohort-invariant, so one dword compare detects every representation of y.
        int m = d128_digitLen(y) - 1;
        U128 yCoeff = d128_u128(y);
        int qPreferred = d128_qExp(x) - d128_qExp(y);
        if (yCoeff.dw0 == pow10_128_dw0(m) && yCoeff.dw1 == pow10_128_dw1(m)) {
            return divPow10Divisor_rnd_ctx(x, resultSign, qPreferred, m, rounding, ctxnull);
        }

        // CD-width divisor (digitLen(y) <= 4, so m <= 3). Two sub-paths:
        //   (a) integer-exact: xCoeff / yCoeff has remainder 0, so qI already sits at the preferred
        //       exponent as the canonical cohort member -- return it directly, no scale and
        //       no trailing-zero strip. This is the ET band: one 128/64 divide.
        //   (b) inexact: the scaled dividend is exactly 34 + digitLen(y) <= 38 digits, so it
        //       fits 128 bits, and the divisor fits 64 bits -- the whole correctly-rounded
        //       result is a single 128/64 on the scaled numerator. This is the WD/XD
        //       scaled-numerator path (below) narrowed to 128-bit width; it stays 128 bits
        //       throughout rather than widening the dividend to 256 for a full-width divide.
        if (m <= 3) {
            U128 xCoeff = d128_u128(x);
            Quot128Rem64 qint = divRem_q128r64_128x64(xCoeff.dw0, xCoeff.dw1, yCoeff.dw0);
            if (qint.remDw0 == 0 && !isZero_bool_128(qint.quotDw0, qint.quotDw1)) {
                return finalize_128_ctxnull(
                    resultSign, qPreferred,
                    fromLoHi_128_64x64(qint.quotDw0, qint.quotDw1),
                    RESIDUE_EXACT, rounding, ctxnull);
            }
            int digitLenDeltaCD = d128_digitLen(x) - (m + 1);
            int numeratorScaleCD = 34 - digitLenDeltaCD;
            verify("", () -> numeratorScaleCD > 0);
            U128 scaledNumCD = mulPow10_128_128(d128_ubdLo64(x), d128_hi49(x), numeratorScaleCD);
            Quot128Rem64 qr = divRem_q128r64_128x64(scaledNumCD.dw0, scaledNumCD.dw1, yCoeff.dw0);
            int residueCD = residueFromRemainderDivisor_64(qr.remDw0, yCoeff.dw0);
            int qZcd = qPreferred - numeratorScaleCD;
            U128 coefficientCD = fromLoHi_128_64x64(qr.quotDw0, qr.quotDw1);
            if (residueCD == RESIDUE_EXACT && qZcd < qPreferred) {
                Stripped128StripCount ss = strip_s128sc_128(coefficientCD.dw0, coefficientCD.dw1, qPreferred - qZcd);
                coefficientCD = new U128(ss.strippedDw0, ss.strippedDw1);
                qZcd += ss.stripCount;
            }
            return finalize_128_ctxnull(
                resultSign, qZcd, coefficientCD, residueCD, rounding, ctxnull);
        }

        int digitLenDelta = d128_digitLen(x) - (m + 1);
        int numeratorScale = 34 - digitLenDelta;
        verify("", () -> numeratorScale > 0);

        U256 scaledNumerator = mulPow10_256_128(d128_ubdLo64(x), d128_hi49(x), numeratorScale);
        Quot128Residue qr = u256DivResidue_128(scaledNumerator, yCoeff);
        U128 quot = fromLoHi_128_64x64(qr.quotDw0, qr.quotDw1);
        int residue = qr.residue;

        int qZ = qPreferred - numeratorScale;
        U128 coefficient = quot;

        if (residue == RESIDUE_EXACT && qZ < qPreferred) {
            Stripped128StripCount ss = strip_s128sc_128(coefficient.dw0, coefficient.dw1, qPreferred - qZ);
            coefficient = new U128(ss.strippedDw0, ss.strippedDw1);
            qZ += ss.stripCount;
        }

        return finalize_128_ctxnull(resultSign, qZ, coefficient, residue, rounding, ctxnull);
    }

    // PT fast path: divide by a power of ten (value 10^(m + qExp(y))).
    // The result is exact and keeps the dividend's coefficient: `Cx * 10^(qPreferred - m)`,
    // where `qPreferred = qExp(x) - qExp(y)`. As in the general exact case, the natural
    // exponent sits `m` below the preferred exponent, so strip up to `m` trailing zeros
    // from `Cx` back toward it (no-op when `Cx` has none), then let `finalize` apply the
    // usual range/clamp/subnormal handling. Never rounds.
    private static Decimal128 divPow10Divisor_rnd_ctx(Decimal128 x, boolean resultSign, int qPreferred, int m, int rounding, Context ctxnull) {
        int qZ = qPreferred - m;
        U128 coefficient = d128_u128(x);
        if (m > 0) {
            Stripped128StripCount ss = strip_s128sc_128(coefficient.dw0, coefficient.dw1, m);
            coefficient = new U128(ss.strippedDw0, ss.strippedDw1);
            qZ += ss.stripCount;
        }
        return finalize_128_ctxnull(resultSign, qZ, coefficient, RESIDUE_EXACT, rounding, ctxnull);
    }

    private static Decimal128 divIntFnzFnz_rnd_ctx(Decimal128 x, Decimal128 y, Context ctxnull) {
        Decimal128 q1 = d128_divide_rnd_ctxnull(x, y, ROUND_TOWARD_ZERO, null); // quiet
        verify("", () -> d128_isFinite(q1));
        // Round to integral toward zero (drop the fractional part).
        Decimal128 q2 = d128_roundToIntegralTowardZeroSignalInexact_ctxnull(q1, null);
        verify("", () -> d128_isFinite(q2));
        int q2Q = d128_qExp(q2);
        verify("", () -> q2Q >= 0);
        if (q2Q == 0) {
            return q2;
        }
        if (d128_isZero(q2)) {
            return d128_zero(d128_signFlag(q2), 0);
        }
        int zQ = q2Q;
        int digitLen = d128_digitLen(q2);
        int headroom = 34 - digitLen;
        if (headroom < zQ) {
            return ctxSignalInvalidOperation_ctxnull(ctxnull, DIV_INT_OVERFLOWS_COEFFICIENT);
        }
        return decimalFNZ_128(d128_signFlag(q2), 0, mulPow10_128_128(d128_ubdLo64(q2), d128_hi49(q2), zQ));
    }

    // RemainderExactWorkOrder.md §2. Both remainders are exact for every finite
    // non-zero x and y, however large the quotient x/y (IEEE 754-2019 §5.3.1).
    // Everything happens on coefficients at the common exponent
    // e = min(qExp(x), qExp(y)):
    //
    //   X = |x|'s coefficient at e,  h = |y|'s coefficient at e,  r2 = X mod 2h
    //
    // r2 gives both the truncated remainder (r2 or r2 - h) and the parity of the
    // truncated quotient (odd iff r2 >= h), which remainderNear needs for ties.
    // When qExp(x) > qExp(y), X = xCoeff * 10^k is never formed: r2 = xCoeff * (10^k mod 2h)
    // mod 2h. No quotient is ever formed, and the result's coefficient is below h
    // (or below xCoeff when qExp(x) < qExp(y)), so it always fits 34 digits at e.
    // Signs are applied last: the result takes the sign of x, or its negation
    // when remainderNear rounds the quotient away from zero.

    // Whether qExp(x) < qExp(y) and the digit lengths alone show |y| > 2|x|:
    // both quotients are 0 and both remainders are x itself.
    private static boolean remQuotientIsZero(Decimal128 x, Decimal128 y) {
        int d = d128_qExp(y) - d128_qExp(x);
        return (d > 0) && (d128_digitLen(y) + d > d128_digitLen(x) + 1);
    }

    // h: |y|'s coefficient at e = min(qExp(x), qExp(y)). Below 10^35 once
    // remQuotientIsZero has been ruled out.
    private static U128 remDivisorAtMinExp(Decimal128 x, Decimal128 y) {
        int d = d128_qExp(y) - d128_qExp(x);
        if (d <= 0) {
            return d128_u128(y);
        }
        verify("", () -> d <= 34);
        return mulPow10_128_128(d128_ubdLo64(y), d128_hi49(y), d);
    }

    // a mod m.
    private static U128 remMod(U128 a, U128 m) {
        Quot128Rem128 qr = u256DivRem_128(new U256(a.dw0, a.dw1, 0, 0), m);
        return fromLoHi_128_64x64(qr.remDw0, qr.remDw1);
    }

    // (a * b) mod m. The caller guarantees a * b / m < 2^128 (the u256DivRem_128
    // contract): here always a < 2^128 and b < m, or a, b < m.
    private static U128 remMulMod(U128 a, U128 b, U128 m) {
        U256 p = mul_256_128x128(a.dw0, a.dw1, b.dw0, b.dw1);
        Quot128Rem128 qr = u256DivRem_128(p, m);
        return fromLoHi_128_64x64(qr.remDw0, qr.remDw1);
    }

    // 10^k mod m, k in 1...12287, m >= 2. k <= 38 reads the table; larger k
    // runs left-to-right over 5-bit windows of k: acc <- acc^32 * 10^w mod m.
    // Each squaring has acc < m, and each window multiply has 10^w < 2^103, so
    // every quotient stays below 2^128.
    private static U128 remPow10Mod(int k, U128 m) {
        if (k <= 38) {
            return remMod(pow10U128(k), m);
        }
        int shift = 0;
        while ((k >> shift) > 31) {
            shift += 5;
        }
        U128 acc = remMod(pow10U128(k >> shift), m);
        while (shift > 0) {
            shift -= 5;
            int i = 0;
            while (i < 5) {
                acc = remMulMod(acc, acc, m);
                i += 1;
            }
            int w = (k >> shift) & 31;
            if (w != 0) {
                acc = remMulMod(pow10U128(w), acc, m);
            }
        }
        return acc;
    }

    // r2 = X mod 2h, X = |x|'s coefficient at e = min(qExp(x), qExp(y)).
    private static U128 remCoeffMod2H(Decimal128 x, Decimal128 y, U128 h) {
        U128 m = shl_128_128(h.dw0, h.dw1, 1);
        int k = d128_qExp(x) - d128_qExp(y);
        if (k <= 0) {
            return remMod(d128_u128(x), m);
        }
        return remMulMod(d128_u128(x), remPow10Mod(k, m), m);
    }

    // The finite result sign * r * 10^e; a zero r gives a zero of that sign.
    private static Decimal128 remResult(boolean sign, int e, U128 r) {
        if (isZero_bool_128(r.dw0, r.dw1)) {
            return d128_zero(sign, e);
        }
        return decimalFNZ_128(sign, e, r);
    }

    // x - trunc(x/y) * y, exact.
    private static Decimal128 remainderTruncFnzFnz(Decimal128 x, Decimal128 y) {
        if (remQuotientIsZero(x, y)) {
            return x;
        }
        U128 h = remDivisorAtMinExp(x, y);
        U128 r2 = remCoeffMod2H(x, y, h);
        int e = Math.min(d128_qExp(x), d128_qExp(y));
        if (cmp_int_128x128(r2.dw0, r2.dw1, h.dw0, h.dw1) >= 0) {
            return remResult(d128_signFlag(x), e, sub_128_128x128(r2.dw0, r2.dw1, h.dw0, h.dw1));
        }
        return remResult(d128_signFlag(x), e, r2);
    }

    // x - n * y, n = x/y rounded to the nearest integer, ties to even; exact.
    private static Decimal128 remainderNearFnzFnz(Decimal128 x, Decimal128 y) {
        if (remQuotientIsZero(x, y)) {
            return x;
        }
        U128 h = remDivisorAtMinExp(x, y);
        U128 r2 = remCoeffMod2H(x, y, h);
        int e = Math.min(d128_qExp(x), d128_qExp(y));
        boolean truncIsOdd = (cmp_int_128x128(r2.dw0, r2.dw1, h.dw0, h.dw1) >= 0);
        U128 r = (truncIsOdd) ? sub_128_128x128(r2.dw0, r2.dw1, h.dw0, h.dw1) : r2;
        // Round the quotient away from zero when r > h/2, or r == h/2 and the
        // truncated quotient is odd: the remainder becomes -(h - r), 0 < h - r < h.
        U128 twoR = shl_128_128(r.dw0, r.dw1, 1);
        int cmp = cmp_int_128x128(twoR.dw0, twoR.dw1, h.dw0, h.dw1);
        if ((cmp > 0) || ((cmp == 0) && truncIsOdd)) {
            return decimalFNZ_128(!d128_signFlag(x), e, sub_128_128x128(h.dw0, h.dw1, r.dw0, r.dw1));
        }
        return remResult(d128_signFlag(x), e, r);
    }
}
