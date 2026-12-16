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
import static com.decimal128.java.Decimal128.d128_isFIN;
import static com.decimal128.java.Decimal128.d128_isFNZ;
import static com.decimal128.java.Decimal128.d128_isINF;
import static com.decimal128.java.Decimal128.d128_isNAN;
import static com.decimal128.java.Decimal128.d128_isZER;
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
import static com.decimal128.java.internal.core.Round.ROUND_TIES_TO_EVEN;
import static com.decimal128.java.internal.primitive.CalcBitLenDigitLen.digitLen_int_128;
import static com.decimal128.java.internal.primitive.MulPow10.mulPow10_128_128;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_EXACT;
import static com.decimal128.java.internal.primitive.U128Arith.fromLoHi_128_64x64;
import static com.decimal128.java.internal.primitive.U128Arith.isZero_bool_128;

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
        if (d128_isZER(x)) {
            return ctxSignalDivByZero_ctxnull(ctxnull, true);
        }
        if (d128_isFNZ(x)) {
            return d128_fromInt64(d128_sciExp(x));
        }
        if (d128_isINF(x)) {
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
        if (d128_isFIN(x)) {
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
        if (d128_isINF(x)) {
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
        if (d128_isFIN(x)) {
            return d128_isFIN(other) && d128_qExp(x) == d128_qExp(other);
        }
        if (d128_isINF(x)) {
            return d128_isINF(other);
        }
        return d128_isNAN(other);
    }

    // The quantum (encoded exponent) of a finite x. A non-finite x signals
    // invalidOperation and returns the minimum integer as a sentinel.
    public static int d128_quantumInt_ctxnull(Decimal128 x, Context ctxnull) {
        if (d128_isFIN(x)) {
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
    // `_rnd_ctxnull` is the canonical body (rounding as a value, sink optional);
    // the `_tte` / `_rnd` / `_ctx` rungs below forward into it -- the same factoring
    // as `d128_divide_*` (D128ArithDiv). `quantize` is the sole rounding op with a
    // `_rnd` form; the non-rounding neighbours (scaleB/logB/...) keep bare `_ctxnull`.
    public static Decimal128 d128_quantize_tte(Decimal128 x, Decimal128 y) {
        return d128_quantize_rnd_ctxnull(x, y, ROUND_TIES_TO_EVEN, null);
    }

    public static Decimal128 d128_quantize_rnd(Decimal128 x, Decimal128 y, int rnd) {
        return d128_quantize_rnd_ctxnull(x, y, rnd, null);
    }

    public static Decimal128 d128_quantize_ctx(Decimal128 x, Decimal128 y, Context ctx) {
        return d128_quantize_rnd_ctxnull(x, y, ctx.round, ctx);
    }

    // quantize(x, y): x rescaled to the quantum (encoded exponent) of y, keeping
    // x's sign (IEEE 754-2019 Section 5.3.2). The general body.
    public static Decimal128 d128_quantize_rnd_ctxnull(Decimal128 x, Decimal128 y, int rounding, Context ctxnull) {
        if (rounding == ROUND_05_UP) {
            // Cold route: toward zero, then fix the last digit (Round05Up.java).
            Context tz = new Context(ROUND_TOWARD_ZERO);
            Decimal128 t = d128_quantize_rnd_ctxnull(x, y, ROUND_TOWARD_ZERO, tz);
            return round05Up_finish_ctxnull(t, tz.flags, ctxnull);
        }
        if (d128_isNAN(x) || d128_isNAN(y)) {
            return ctxNanOperand2_ctxnull(ctxnull, x, y);
        }
        boolean xInf = d128_isINF(x);
        boolean yInf = d128_isINF(y);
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
}
