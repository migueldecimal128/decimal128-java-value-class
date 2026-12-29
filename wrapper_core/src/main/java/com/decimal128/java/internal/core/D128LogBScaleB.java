// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core;

import com.decimal128.java.Decimal128;

import static com.decimal128.java.Decimal128.d128_fromInt64;
import static com.decimal128.java.internal.core.Context.ctxNanOperand1_ctxnull;
import static com.decimal128.java.internal.core.Context.ctxNanOperand2_ctxnull;
import static com.decimal128.java.internal.core.Context.ctxSignalDivByZero_ctxnull;
import static com.decimal128.java.internal.core.Context.ctxSignalInvalidOperation_ctxnull;
import static com.decimal128.java.Decimal128.D128_POS_INFINITY;
import static com.decimal128.java.Decimal128.d128_infinity;
import static com.decimal128.java.Decimal128.d128_isFinite;
import static com.decimal128.java.Decimal128.d128_isFiniteNonzero;
import static com.decimal128.java.Decimal128.d128_isInfinite;
import static com.decimal128.java.Decimal128.d128_isNaN;
import static com.decimal128.java.Decimal128.d128_isZero;
import static com.decimal128.java.Decimal128.d128_qExp;
import static com.decimal128.java.Decimal128.d128_sciExp;
import static com.decimal128.java.Decimal128.d128_signFlag;
import static com.decimal128.java.Decimal128.d128_u128;
import static com.decimal128.java.Decimal128.d128_zero;
import static com.decimal128.java.internal.core.DivPow10.div_128_pow10_checked_q128res;
import static com.decimal128.java.internal.core.Finalize.finalize_128_ctxnull;
import static com.decimal128.java.internal.core.InvalidCause.QUANTIZE_EXACTLY_ONE_OPERAND_IS_INFINITE;
import static com.decimal128.java.internal.core.InvalidCause.QUANTIZE_RESULT_WOULD_EXCEED_PRECISION;
import static com.decimal128.java.internal.core.InvalidCause.QUANTUM_OF_NON_FINITE;
import static com.decimal128.java.internal.core.Context.ctxSignalInexact_ctxnull;
import static com.decimal128.java.Decimal128.d128_hi49;
import static com.decimal128.java.Decimal128.d128_isFinite;
import static com.decimal128.java.Decimal128.d128_ubdHi64;
import static com.decimal128.java.Decimal128.d128_ubdLo64;
import static com.decimal128.java.internal.core.Exception754.EXC754_INEXACT;
import static com.decimal128.java.internal.core.Round.ROUND_AWAY_FROM_ZERO;
import static com.decimal128.java.internal.core.Round.ROUND_TIES_TO_AWAY;
import static com.decimal128.java.internal.core.Round.ROUND_TIES_TO_EVEN;
import static com.decimal128.java.internal.core.Round.ROUND_TOWARD_NEGATIVE;
import static com.decimal128.java.internal.core.Round.ROUND_TOWARD_POSITIVE;
import static com.decimal128.java.internal.primitive.PrimitiveTables.pow10_128_dw0;
import static com.decimal128.java.internal.primitive.PrimitiveTables.pow10_128_dw1;
import static com.decimal128.java.internal.primitive.PrimitiveTables.recip5_64_m;
import static com.decimal128.java.internal.primitive.PrimitiveTables.recip5_64_s;
import static com.decimal128.java.internal.primitive.CalcBitLenDigitLen.digitLen_int_128;
import static com.decimal128.java.internal.primitive.MulPow10.mulPow10_128_128;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_EXACT;
import static com.decimal128.java.internal.primitive.U128Arith.fromLoHi_128_64x64;
import static com.decimal128.java.internal.primitive.U128Arith.isZero_bool_128;

import com.decimal128.java.internal.primitive.Quot128Rem128;
import com.decimal128.java.internal.primitive.Quot128Residue;
import com.decimal128.java.internal.primitive.U128;
import static com.decimal128.java.internal.core.Round.ROUND_05_UP;
import static com.decimal128.java.internal.core.Round.ROUND_TOWARD_ZERO;
import static com.decimal128.java.internal.core.Round05Up.round05Up_finish_ctxnull;

// IEEE 754-2019 Section 5.3.3 logB and scaleB, Section 5.7.3 sameQuantum, the
// quantum-exponent query, and Section 5.3.2 quantize. logB(x) returns the adjusted
// (scientific) exponent of x as a D128 and signals divisionByZero on a zero; scaleB(x,
// n) returns x * 10^n. quantize is the one operation here with the _tte / _rnd / _ctx
// / _rnd_ctxnull ladder.
public final class D128LogBScaleB {

    private D128LogBScaleB() {
    }

    // Returns `logB(x)` -- the adjusted (scientific) exponent as a `Decimal128`,
    // following IEEE 754-2019 Section 5.3.3.
    //
    // | Input           | Result                                    |
    // |-----------------|-------------------------------------------|
    // | finite non-zero | `Decimal128.from(sciExp)`                 |
    // | +/-0              | -inf, signals `divisionByZero`              |
    // | +/-inf              | +inf                                        |
    // | qNaN            | NaN (propagates, no flag)                 |
    // | sNaN            | NaN, signals `invalidOperation`           |
    public static Decimal128 d128_logB_ctxnull(Decimal128 x, Context ctxnull) {
        if (d128_isZero(x)) {
            return ctxSignalDivByZero_ctxnull(ctxnull, true);
        }
        if (d128_isFiniteNonzero(x)) {
            return d128_fromInt64(d128_sciExp(x));
        }
        if (d128_isInfinite(x)) {
            return D128_POS_INFINITY;
        }
        // NaN: qNaN propagates, sNaN signals invalid_operation
        return ctxNanOperand1_ctxnull(ctxnull, x);
    }

    // Returns `n * 10^qExp`: n is the signed coefficient and qExp the quantum
    // exponent, as a Parquet or SQL DECIMAL(p, s) value gives them with qExp = -s.
    // Every long fits in the 34-digit coefficient, so a qExp in -6176..6111 packs
    // the two fields exactly, keeping qExp as the quantum, and signals nothing. A
    // qExp outside that range gives `scaleB(n, qExp)`: the value rounded in ctx's
    // rounding direction (ties to even when ctxnull is null), with overflow,
    // underflow and inexact signaled as scaleB signals them. A zero n gives +0,
    // never -0.
    public static Decimal128 d128_fromInt64QExp_ctxnull(long n, int qExp, Context ctxnull) {
        // Two's-complement arithmetic read as unsigned, so Long.MIN_VALUE gives the
        // magnitude 2^63.
        long mask = n >> 63;
        long magnitude = (n ^ mask) - mask;
        long signBit = mask & (1L << 49);
        if (qExp >= -6176 && qExp <= 6111) {
            return new Decimal128(magnitude, ((long) qExp << 50) | signBit);
        }
        return d128_scaleB_ctxnull(new Decimal128(magnitude, signBit), qExp, ctxnull);
    }

    // Returns `x * 10^pow10Delta`, rounded as needed within `ctx`.
    //
    // Equivalent to IEEE 754-2019 Section 5.3.3 `scaleB`.
    //
    // Infinities pass through unchanged; sNaNs signal `invalid_operation`.
    public static Decimal128 d128_scaleB_ctxnull(Decimal128 x, int pow10Delta, Context ctxnull) {
        if (d128_isFinite(x)) {
            int pow10DeltaCapped = Math.max(Math.min(pow10Delta, 100_000), -100_000);
            int qNew = d128_qExp(x) + pow10DeltaCapped;
            int rounding = ctxnull != (null) ? ctxnull.round : ROUND_TIES_TO_EVEN;
            U128 coeff = d128_u128(x);
            if (rounding == ROUND_05_UP) {
                // Cold route: toward zero, then fix the last digit (Round05Up.java).
                Context tz = new Context(ROUND_TOWARD_ZERO);
                Decimal128 t = finalize_128_ctxnull(d128_signFlag(x), qNew, coeff, RESIDUE_EXACT,
                        ROUND_TOWARD_ZERO, tz);
                return round05Up_finish_ctxnull(t, tz.flags, ctxnull);
            }
            return finalize_128_ctxnull(d128_signFlag(x), qNew, coeff, RESIDUE_EXACT, rounding, ctxnull);
        }
        if (d128_isInfinite(x)) {
            return x;
        }
        return ctxNanOperand1_ctxnull(ctxnull, x);
    }

    // Returns `true` if `x` and `other` share the same *quantum* (same
    // encoded exponent `qExp`), per IEEE 754-2019 Section 5.7.3.
    //
    // Two values have the same quantum when their exponents are identical
    // after encoding, regardless of whether their numerical values are
    // equal. For non-finite values: two infinities share a quantum; a NaN
    // shares a quantum only with another NaN.
    public static boolean d128_isSameQuantum(Decimal128 x, Decimal128 other) {
        if (d128_isFinite(x)) {
            return d128_isFinite(other) && d128_qExp(x) == d128_qExp(other);
        }
        if (d128_isInfinite(x)) {
            return d128_isInfinite(other);
        }
        return d128_isNaN(other);
    }

    // The quantum (encoded exponent) of a finite x. A non-finite x signals
    // invalidOperation and returns the minimum integer as a sentinel.
    public static int d128_quantumInt_ctxnull(Decimal128 x, Context ctxnull) {
        if (d128_isFinite(x)) {
            return d128_qExp(x);
        }
        ctxSignalInvalidOperation_ctxnull(ctxnull, QUANTUM_OF_NON_FINITE, x);
        return Integer.MIN_VALUE;
    }

    // Returns `x` rescaled to the quantum (encoded exponent) of `y`, per
    // IEEE 754-2019 Section 5.3.2 `quantize`.
    //
    // The numerical value of `x` is rounded -- under `ctx`'s rounding -- to the
    // exponent of `y`, keeping the sign of `x`. Moving to a *finer* quantum
    // (`qExp(y) < qExp(x)`) appends zeros and is always exact; moving to
    // a *coarser* quantum rounds and may signal `inexact`.
    //
    // | Inputs                          | Result                              |
    // |---------------------------------|-------------------------------------|
    // | both finite, fits in 34 digits  | value of `x` at `qExp(y)`           |
    // | both finite, needs > 34 digits  | NaN, signals `invalidOperation`     |
    // | both +/-inf                         | +/-inf with the sign of `x`             |
    // | exactly one +/-inf                  | NaN, signals `invalidOperation`     |
    // | any NaN                         | propagated NaN (sNaN => invalid)     |
    //
    // `quantize` never signals `overflow` or `underflow`: the target exponent
    // comes from a valid operand, and the coefficient either shrinks (coarser)
    // or is checked against precision up front (finer).
    //
    // `_rnd_ctxnull` is the one-word entry (rounding as a value, sink optional),
    // small enough for the JIT to inline as the add and multiply entries are; the
    // `_tte` / `_rnd` / `_ctx` rungs below forward into it, and every case it does
    // not take goes to the out-of-line `d128_quantize_slow_rnd_ctxnull`. `quantize`
    // is the sole rounding op with a `_rnd` form; the non-rounding neighbours
    // (scaleB/logB/...) keep bare `_ctxnull`.
    public static Decimal128 d128_quantize_tte(Decimal128 x, Decimal128 y) {
        return d128_quantize_rnd_ctxnull(x, y, ROUND_TIES_TO_EVEN, null);
    }

    public static Decimal128 d128_quantize_rnd(Decimal128 x, Decimal128 y, int rnd) {
        return d128_quantize_rnd_ctxnull(x, y, rnd, null);
    }

    public static Decimal128 d128_quantize_ctx(Decimal128 x, Decimal128 y, Context ctx) {
        return d128_quantize_rnd_ctxnull(x, y, ctx.round, ctx);
    }

    // quantize(x, y), its one-word entry. It takes x finite with a coefficient
    // below 2^64 (which excludes the non-finite values, whose coefficient bits are
    // set), y finite at a quantum of -6143 or more (so the result cannot be
    // subnormal), and a change of quantum of at most 19 digits. To a coarser
    // quantum the coefficient is divided by 10^k with one reciprocal multiply
    // (c >> k times the reciprocal of 5^k, RECIP5_64_M / RECIP5_64_S) and rounded
    // in the direction given, inexact signaled when digits are dropped; to a finer
    // one it is multiplied by 10^k when the product stays below 2^112, so below
    // 10^34. Round05Up and every other case go to d128_quantize_slow_rnd_ctxnull.
    // Ported from decimal128-c a227576.
    public static Decimal128 d128_quantize_rnd_ctxnull(Decimal128 x, Decimal128 y, int rounding, Context ctxnull) {
        int qTarget = d128_qExp(y);
        int delta = d128_qExp(x) - qTarget;
        if (d128_hi49(x) == 0 && qTarget >= -6143 && Integer.compareUnsigned(delta + 19, 38) <= 0) {
            long c = d128_ubdLo64(x);
            long hi = ((long) qTarget << 50) | (d128_ubdHi64(x) & (1L << 49));
            if (delta < 0) {
                return quantizeWordCoarser_ctxnull(x, y, c, hi, -delta, rounding, ctxnull);
            }
            long d = pow10_128_dw0(delta);
            long ph = Math.unsignedMultiplyHigh(c, d);
            if ((ph >>> 48) == 0) {
                return new Decimal128(c * d, hi | ph);
            }
        }
        return d128_quantize_slow_rnd_ctxnull(x, y, rounding, ctxnull);
    }

    // The one-word entry's coarser quantum, out of the entry's body so that both
    // stay under C2's inlining limit (325 bytecode bytes): c divided by 10^k,
    // 1 <= k <= 19, with c >> k times the reciprocal of 5^k, rounded in the
    // direction, packed over hi (y's exponent and x's sign), inexact set when digits
    // are dropped. Round05Up goes to the slow function.
    private static Decimal128 quantizeWordCoarser_ctxnull(Decimal128 x, Decimal128 y, long c, long hi, int k,
            int rounding, Context ctxnull) {
        long d = pow10_128_dw0(k);
        long q = Math.unsignedMultiplyHigh(c >>> k, recip5_64_m(k)) >>> recip5_64_s(k);
        long r = c - q * d;
        int vsHalf = Long.compareUnsigned(r, d >>> 1);
        boolean up;
        switch (rounding) {
            case ROUND_TIES_TO_EVEN -> up = vsHalf > 0 || (vsHalf == 0 && (q & 1) != 0);
            case ROUND_TIES_TO_AWAY -> up = vsHalf >= 0;
            case ROUND_TOWARD_ZERO -> up = false;
            case ROUND_TOWARD_POSITIVE -> up = r != 0 && (hi & (1L << 49)) == 0;
            case ROUND_TOWARD_NEGATIVE -> up = r != 0 && (hi & (1L << 49)) != 0;
            case ROUND_AWAY_FROM_ZERO -> up = r != 0;
            default -> {
                return d128_quantize_slow_rnd_ctxnull(x, y, rounding, ctxnull);
            }
        }
        if (up) {
            q++; // q <= (2^64 - 1) / 10 + 1: no carry out of the word
        }
        if (r != 0 && ctxnull != null) {
            ctxnull.flags.set(EXC754_INEXACT);
        }
        return new Decimal128(q, hi);
    }

    // quantize(x, y), out of line: every case the one-word entry above does not
    // take. Both operands finite and y's exponent 1 to 34 places above x's -- a
    // computed value rounded to its unit -- is quantizeCoarser_ctxnull's; the rest
    // is the general body's.
    public static Decimal128 d128_quantize_slow_rnd_ctxnull(Decimal128 x, Decimal128 y, int rounding, Context ctxnull) {
        if (rounding != ROUND_05_UP && d128_isFinite(x) && d128_isFinite(y)) {
            int qTarget = d128_qExp(y);
            int d = qTarget - d128_qExp(x);
            if (Integer.compareUnsigned(d - 1, 34) < 0) {
                return quantizeCoarser_ctxnull(x, qTarget, d, rounding, ctxnull);
            }
        }
        return d128_quantize_general_rnd_ctxnull(x, y, rounding, ctxnull);
    }

    // The general body of quantize, with no coarser-quantum path: what
    // d128_quantize_slow_rnd_ctxnull falls back on, and what tests compare it with.
    public static Decimal128 d128_quantize_general_rnd_ctxnull(Decimal128 x, Decimal128 y, int rounding, Context ctxnull) {
        if (rounding == ROUND_05_UP) {
            // Cold route: toward zero, then fix the last digit (Round05Up.java).
            Context tz = new Context(ROUND_TOWARD_ZERO);
            Decimal128 t = d128_quantize_general_rnd_ctxnull(x, y, ROUND_TOWARD_ZERO, tz);
            return round05Up_finish_ctxnull(t, tz.flags, ctxnull);
        }
        if (d128_isNaN(x) || d128_isNaN(y)) {
            return ctxNanOperand2_ctxnull(ctxnull, x, y);
        }
        boolean xInf = d128_isInfinite(x);
        boolean yInf = d128_isInfinite(y);
        if (xInf || yInf) {
            if (xInf && yInf) {
                return d128_infinity(d128_signFlag(x));
            }
            return ctxSignalInvalidOperation_ctxnull(ctxnull, QUANTIZE_EXACTLY_ONE_OPERAND_IS_INFINITE);
        }

        // Both finite. Result takes its sign from x, exponent from y.
        boolean sign = d128_signFlag(x);
        int qTarget = d128_qExp(y);
        U128 coeff = d128_u128(x);

        if (isZero_bool_128(coeff.dw0, coeff.dw1)) {
            return d128_zero(sign, qTarget);
        }

        int delta = d128_qExp(x) - qTarget;
        if (delta == 0) {
            return x;
        }
        if (delta > 0) {
            // Finer quantum: append delta zeros; invalid if it would exceed 34 digits.
            if (digitLen_int_128(coeff.dw0, coeff.dw1) + delta > 34) {
                return ctxSignalInvalidOperation_ctxnull(ctxnull, QUANTIZE_RESULT_WOULD_EXCEED_PRECISION);
            }
            U128 scaled = mulPow10_128_128(coeff.dw0, coeff.dw1, delta);
            return finalize_128_ctxnull(sign, qTarget, scaled, RESIDUE_EXACT, rounding, ctxnull);
        }
        // Coarser quantum: drop -delta low digits, rounding via finalize.
        Quot128Residue qr = div_128_pow10_checked_q128res(coeff, -delta);
        U128 reduced = fromLoHi_128_64x64(qr.quotDw0, qr.quotDw1);
        return finalize_128_ctxnull(sign, qTarget, reduced, qr.residue, rounding, ctxnull);
    }

    // q = floor(c / 10^k) and r = c mod 10^k, exactly, for a 128-bit c (words c0
    // low, c1 high, both unsigned) and 0 <= k <= 38.
    //
    // With the reciprocal m_k = floor((2^128 - 1) / 10^k) (RECIP10_128), the
    // estimate floor(c * m_k / 2^128) is q or q - 1, so one comparison of the
    // candidate remainder with 10^k corrects it. For k >= 20, m_k fits one word and
    // the quotient does too (below 2^128/10^20 < 2^62); for k <= 19, 10^k fits one
    // word and so does the remainder.
    //
    // In Java the two cases are two methods, each small enough for C2 to inline
    // (a 552-byte single body is not), and quantizeCoarser_ctxnull calls them
    // directly, one allocation site per branch, so that escape analysis
    // scalar-replaces the Quot128Rem128 (JDK 21 does not replace a merge of two).
    static Quot128Rem128 divPow10Recip_128(long c0, long c1, int k) {
        return k >= 20 ? divPow10Recip_128_kAbove19(c0, c1, k) : divPow10Recip_128_kBelow20(c0, c1, k);
    }

    // quantize(x, y) for a finite x and a finite y whose exponent qTarget is d
    // places above x's, 1 <= d <= 34, in any direction but Round05Up: the
    // coefficient loses its d lowest digits, rounded in the direction, and the
    // result takes y's exponent and x's sign. The quotient is below 10^33, so the
    // rounded coefficient is below 10^34, and qTarget is a valid operand's
    // exponent, so nothing overflows or underflows: no digit count and no
    // finalize. A zero x gives the zero of x's sign at qTarget, as the general
    // body does. The remainder is exact, so half of 10^d (10^d is even) decides
    // the nearest directions with one comparison. Inexact is signaled on ctxnull
    // when the discarded digits are not zero.
    private static Decimal128 quantizeCoarser_ctxnull(Decimal128 x, int qTarget, int d, int rounding,
            Context ctxnull) {
        boolean sign = d128_signFlag(x);
        long c0 = d128_ubdLo64(x), c1 = d128_hi49(x);
        long q0, q1, r0, r1, h0, h1;
        if (c1 == 0 && d <= 19) {
            // One word: the one-word entry's division, c >> d times the
            // reciprocal of 5^d (RECIP5_64_M / RECIP5_64_S), for any coefficient
            // below 2^64.
            long p = pow10_128_dw0(d);
            q0 = Math.unsignedMultiplyHigh(c0 >>> d, recip5_64_m(d)) >>> recip5_64_s(d);
            q1 = 0;
            r0 = c0 - q0 * p;
            r1 = 0;
            h0 = p >>> 1;
            h1 = 0;
        } else {
            if (d >= 20) {
                Quot128Rem128 qr = divPow10Recip_128_kAbove19(c0, c1, d);
                q0 = qr.quotDw0;
                q1 = 0;
                r0 = qr.remDw0;
                r1 = qr.remDw1;
            } else {
                Quot128Rem128 qr = divPow10Recip_128_kBelow20(c0, c1, d);
                q0 = qr.quotDw0;
                q1 = qr.quotDw1;
                r0 = qr.remDw0;
                r1 = 0;
            }
            long p0 = pow10_128_dw0(d), p1 = pow10_128_dw1(d);
            h0 = (p0 >>> 1) | (p1 << 63);
            h1 = p1 >>> 1;
        }
        boolean nonzero = (r0 | r1) != 0;
        boolean above = Long.compareUnsigned(r1, h1) > 0 || (r1 == h1 && Long.compareUnsigned(r0, h0) > 0);
        boolean half = r1 == h1 && r0 == h0;
        boolean up;
        switch (rounding) {
            case ROUND_TIES_TO_EVEN -> up = above || (half && (q0 & 1) != 0);
            case ROUND_TIES_TO_AWAY -> up = above || half;
            case ROUND_TOWARD_ZERO -> up = false;
            case ROUND_TOWARD_POSITIVE -> up = nonzero && !sign;
            case ROUND_TOWARD_NEGATIVE -> up = nonzero && sign;
            default -> up = nonzero; // ROUND_AWAY_FROM_ZERO
        }
        if (up) {
            q0++;
            if (q0 == 0) {
                q1++;
            }
        }
        Decimal128 z = new Decimal128(q0, ((long) qTarget << 50) | (sign ? 1L << 49 : 0L) | q1);
        if (nonzero && ctxnull != null) {
            return ctxSignalInexact_ctxnull(ctxnull, z);
        }
        return z;
    }

    // divPow10Recip_128 for 20 <= k <= 38: m_k and the quotient fit one word.
    static Quot128Rem128 divPow10Recip_128_kAbove19(long c0, long c1, int k) {
        long m0 = RECIP10_128[2 * k];
        long d0 = pow10_128_dw0(k), d1 = pow10_128_dw1(k);
        long h0 = Math.unsignedMultiplyHigh(c0, m0);
        long l1 = c1 * m0 + h0;
        long q = Math.unsignedMultiplyHigh(c1, m0) + ltu(l1, h0);
        long pl = q * d0;
        long ph = Math.unsignedMultiplyHigh(q, d0) + q * d1;
        long rl = c0 - pl;
        long rh = c1 - ph - ltu(c0, pl);
        if (Long.compareUnsigned(rh, d1) > 0 || (rh == d1 && Long.compareUnsigned(rl, d0) >= 0)) {
            q++;
            long b = ltu(rl, d0);
            rl -= d0;
            rh -= d1 + b;
        }
        return new Quot128Rem128(q, 0, rl, rh);
    }

    // divPow10Recip_128 for 0 <= k <= 19: 10^k and the remainder fit one word.
    static Quot128Rem128 divPow10Recip_128_kBelow20(long c0, long c1, int k) {
        long m0 = RECIP10_128[2 * k], m1 = RECIP10_128[2 * k + 1];
        long d0 = pow10_128_dw0(k);
        long p00h = Math.unsignedMultiplyHigh(c0, m0);
        long p01l = c0 * m1, p01h = Math.unsignedMultiplyHigh(c0, m1);
        long p10l = c1 * m0, p10h = Math.unsignedMultiplyHigh(c1, m0);
        long p11l = c1 * m1, p11h = Math.unsignedMultiplyHigh(c1, m1);
        // The middle column only for its carries, then the upper two.
        long t = p00h + p01l;
        long k1 = ltu(t, p00h);
        long t2 = t + p10l;
        long k2 = ltu(t2, t);
        long lo = p11l + p01h;
        long hi = p11h + ltu(lo, p01h);
        long lo2 = lo + k1;
        hi += ltu(lo2, lo);
        long lo3 = lo2 + p10h;
        hi += ltu(lo3, lo2);
        long lo4 = lo3 + k2;
        hi += ltu(lo4, lo3);
        long pl = lo4 * d0;
        long ph = Math.unsignedMultiplyHigh(lo4, d0) + hi * d0;
        long rl = c0 - pl;
        long rh = c1 - ph - ltu(c0, pl);
        if (rh != 0 || Long.compareUnsigned(rl, d0) >= 0) {
            lo4++;
            if (lo4 == 0) {
                hi++;
            }
            rl -= d0;
        }
        return new Quot128Rem128(lo4, hi, rl, 0);
    }

    // 1 if a < b unsigned, else 0: a carry or borrow. A call rather than the
    // expression keeps the two division methods under C2's inlining limit.
    private static long ltu(long a, long b) {
        return Long.compareUnsigned(a, b) < 0 ? 1 : 0;
    }

    // floor((2^128 - 1) / 10^k), 0 <= k <= 38, low word then high word, generated
    // by a script; TestQuantizeCoarser.recip10Table recomputes them.
    static final long[] RECIP10_128 = {
        0xFFFFFFFFFFFFFFFFL, 0xFFFFFFFFFFFFFFFFL, // k = 0
        0x9999999999999999L, 0x1999999999999999L, // k = 1
        0x28F5C28F5C28F5C2L, 0x028F5C28F5C28F5CL, // k = 2
        0x9DB22D0E56041893L, 0x004189374BC6A7EFL, // k = 3
        0x295E9E1B089A0275L, 0x00068DB8BAC710CBL, // k = 4
        0x84230FCF80DC3372L, 0x0000A7C5AC471B47L, // k = 5
        0x8D36B4C7F3493858L, 0x000010C6F7A0B5EDL, // k = 6
        0xF485787A6520EC08L, 0x000001AD7F29ABCAL, // k = 7
        0x1873BF3F70834ACDL, 0x0000002AF31DC461L, // k = 8
        0xB5A52CB98B405447L, 0x000000044B82FA09L, // k = 9
        0x5EF6EADF5AB9A207L, 0x000000006DF37F67L, // k = 10
        0xBCB24AAFEF78F69AL, 0x000000000AFEBFF0L, // k = 11
        0x12DEA11197F27F0FL, 0x0000000001197998L, // k = 12
        0x68497681C2650CB4L, 0x00000000001C25C2L, // k = 13
        0x70D42573603D4E12L, 0x000000000002D093L, // k = 14
        0xBE7B9D58566C87CEL, 0x000000000000480EL, // k = 15
        0xACA5F6226F0ADA61L, 0x0000000000000734L, // k = 16
        0x77AA3236A4B44909L, 0x00000000000000B8L, // k = 17
        0x725DD1D243ABA0E7L, 0x0000000000000012L, // k = 18
        0xD83C94FB6D2AC34AL, 0x0000000000000001L, // k = 19
        0x2F394219248446BAL, 0x0000000000000000L, // k = 20
        0x04B8ED0283A6D3DFL, 0x0000000000000000L, // k = 21
        0x0078E480405D7B96L, 0x0000000000000000L, // k = 22
        0x000C16D9A0095928L, 0x0000000000000000L, // k = 23
        0x0001357C299A88EAL, 0x0000000000000000L, // k = 24
        0x00001EF2D0F5DA7DL, 0x0000000000000000L, // k = 25
        0x00000318481895D9L, 0x0000000000000000L, // k = 26
        0x0000004F3A68DBC8L, 0x0000000000000000L, // k = 27
        0x00000007EC3DAF94L, 0x0000000000000000L, // k = 28
        0x00000000CAD2F7F5L, 0x0000000000000000L, // k = 29
        0x0000000014484BFEL, 0x0000000000000000L, // k = 30
        0x0000000002073ACCL, 0x0000000000000000L, // k = 31
        0x000000000033EC47L, 0x0000000000000000L, // k = 32
        0x000000000005313AL, 0x0000000000000000L, // k = 33
        0x00000000000084ECL, 0x0000000000000000L, // k = 34
        0x0000000000000D4AL, 0x0000000000000000L, // k = 35
        0x0000000000000154L, 0x0000000000000000L, // k = 36
        0x0000000000000022L, 0x0000000000000000L, // k = 37
        0x0000000000000003L, 0x0000000000000000L, // k = 38
    };
}
