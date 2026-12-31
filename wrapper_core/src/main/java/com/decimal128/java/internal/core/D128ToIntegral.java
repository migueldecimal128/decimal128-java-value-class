// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core;

import static com.decimal128.java.Decimal128.d128_ubdLo64;
import com.decimal128.java.Decimal128;

import static com.decimal128.java.internal.core.Context.ctxNanOperand1_ctxnull;
import static com.decimal128.java.internal.core.Context.ctxSignalInexact_ctxnull;
import static com.decimal128.java.internal.core.Context.ctxSignalInvalidOperation_ctxnull;
import static com.decimal128.java.Decimal128.d128_digitLen;
import static com.decimal128.java.Decimal128.d128_fromInt64;
import static com.decimal128.java.Decimal128.d128_fromUInt64;
import static com.decimal128.java.Decimal128.d128_isFinite;
import static com.decimal128.java.Decimal128.d128_isFinite;
import static com.decimal128.java.Decimal128.d128_isNaN;
import static com.decimal128.java.Decimal128.d128_isSignMinus;
import static com.decimal128.java.Decimal128.d128_isZero;
import static com.decimal128.java.internal.core.D128ArithCompare.d128_isEqual;
import static com.decimal128.java.internal.core.D128ArithCompare.d128_isLessEqual;
import static com.decimal128.java.Decimal128.d128_qExp;
import static com.decimal128.java.Decimal128.d128_signFlag;
import static com.decimal128.java.Decimal128.d128_signMask;
import static com.decimal128.java.Decimal128.d128_u128;
import static com.decimal128.java.Decimal128.d128_zero;
import static com.decimal128.java.Decimal128.decimalFNZ_64x64;
import static com.decimal128.java.internal.core.DivPow10.div_128_pow10_q128res;
import static com.decimal128.java.internal.core.Finalize.finalize_128_ctxnull;
import static com.decimal128.java.internal.core.InvalidCause.CONVERT_NON_FINITE_TO_INTEGER;
import static com.decimal128.java.internal.core.Residue.residueFromDecadeWithDigitLen_128;
import static com.decimal128.java.internal.core.Round.ROUND_TIES_TO_AWAY;
import static com.decimal128.java.internal.core.Round.ROUND_TIES_TO_EVEN;
import static com.decimal128.java.internal.core.Round.ROUND_TOWARD_NEGATIVE;
import static com.decimal128.java.internal.core.Round.ROUND_TOWARD_POSITIVE;
import static com.decimal128.java.internal.core.Round.ROUND_TOWARD_ZERO;
import static com.decimal128.java.internal.core.Round.needsRoundUp;
import static com.decimal128.java.internal.core.Round.ROUND_AWAY_FROM_ZERO;
import static com.decimal128.java.internal.core.FinalizeTte.borrow;
import static com.decimal128.java.internal.core.FinalizeTte.borrow128;
import static com.decimal128.java.internal.core.FinalizeTte.carry;
import static com.decimal128.java.internal.core.FinalizeTte.divRemPow10_recip128;
import static com.decimal128.java.internal.core.FinalizeTte.p10hi;
import static com.decimal128.java.internal.core.FinalizeTte.p10lo;
import static com.decimal128.java.Decimal128.d128_hi49;
import static com.decimal128.java.internal.primitive.PrimitiveTables.recip5_64_m;
import static com.decimal128.java.internal.primitive.PrimitiveTables.recip5_64_s;
import static com.decimal128.java.internal.primitive.PrimitiveTables.pow10_128_dw0;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_EXACT;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_LT_HALF;
import static com.decimal128.java.internal.primitive.U128Arith.cmp_int_128x128;
import static com.decimal128.java.internal.primitive.U128Arith.fromLoHi_128_64x64;
import static com.decimal128.java.internal.primitive.Verify.verify;

import com.decimal128.java.internal.primitive.Quot128Residue;
import com.decimal128.java.internal.primitive.U128;
import static com.decimal128.java.internal.core.Round.ROUND_05_UP;
import static com.decimal128.java.internal.core.Round05Up.round05Up_fromTowardZero;
import static com.decimal128.java.internal.core.Round05Up.round05Up_mergeFlags_ctxnull;
import static com.decimal128.java.internal.core.Exception754.EXC754_INEXACT;
import static com.decimal128.java.internal.core.Exception754.EXC754_INVALID_OPERATION;

// IEEE 754-2019 Section 5.3.1 roundToIntegral{*} and Section 5.4.1 convertToInteger{*}
// for long and UInt64, plus the range predicates fitsInt64 / fitsUInt64.
// roundToIntegral comes in all five directions, each as a quiet form (no flags), a
// _ctx form, and a SignalInexact form that raises inexact when the result differs from
// the operand; in the shared body, suppressInexact tells them apart. The long
// out-of-range / non-finite sentinel is Long.MIN_VALUE (the Intel bid128_to_int64_*
// convention).
public final class D128ToIntegral {

    private D128ToIntegral() {
    }

    // ----- roundToIntegral (Quiet, non-Exact: no inexact signal) -----

    // Returns the integral value with the same sign as `x`, rounded
    // using `tiesToEven`. Equivalent to `roundToIntegral_rnd(.ROUND_TIES_TO_EVEN)`.
    //
    // IEEE 754-2019 Section 5.3.1 `roundToIntegralTiesToEven`.
    public static Decimal128 d128_roundToIntegral(Decimal128 x) {
        return roundToIntegral128_ctxnull(x, ROUND_TIES_TO_EVEN, null, true);
    }

    // Returns the integral value with the same sign as `x`, rounded
    // in the given direction. No exception flags are raised.
    //
    // This is the "value" form of IEEE 754-2019 Section 5.3.1
    // `roundToIntegralTiesToEven` etc.; the "exact" form (which signals
    // `inexact`) is available on `Context`.
    public static Decimal128 d128_roundToIntegral_rnd(Decimal128 x, int rounding) {
        return roundToIntegral128_ctxnull(x, rounding, null, true);
    }

    // IEEE 754-2019 Section 5.3.1 `roundToIntegralTiesToEven`.
    public static Decimal128 d128_roundToIntegralTiesToEven(Decimal128 x) {
        return d128_roundToIntegral_rnd(x, ROUND_TIES_TO_EVEN);
    }

    // IEEE 754-2019 Section 5.3.1 `roundToIntegralTiesToAway`.
    public static Decimal128 d128_roundToIntegralTiesToAway(Decimal128 x) {
        return d128_roundToIntegral_rnd(x, ROUND_TIES_TO_AWAY);
    }

    // IEEE 754-2019 Section 5.3.1 `roundToIntegralTowardZero`.
    public static Decimal128 d128_roundToIntegralTowardZero(Decimal128 x) {
        return d128_roundToIntegral_rnd(x, ROUND_TOWARD_ZERO);
    }

    // IEEE 754-2019 Section 5.3.1 `roundToIntegralTowardPositive`.
    public static Decimal128 d128_roundToIntegralTowardPositive(Decimal128 x) {
        return d128_roundToIntegral_rnd(x, ROUND_TOWARD_POSITIVE);
    }

    // IEEE 754-2019 Section 5.3.1 `roundToIntegralTowardNegative`.
    public static Decimal128 d128_roundToIntegralTowardNegative(Decimal128 x) {
        return d128_roundToIntegral_rnd(x, ROUND_TOWARD_NEGATIVE);
    }

    // ----- Context-aware (non-Exact) -----

    public static Decimal128 d128_roundToIntegralTiesToEven_ctx(Decimal128 x, Context ctx) {
        return roundToIntegral128_ctxnull(x, ROUND_TIES_TO_EVEN, ctx, true);
    }

    public static Decimal128 d128_roundToIntegralTiesToAway_ctx(Decimal128 x, Context ctx) {
        return roundToIntegral128_ctxnull(x, ROUND_TIES_TO_AWAY, ctx, true);
    }

    public static Decimal128 d128_roundToIntegralTowardZero_ctx(Decimal128 x, Context ctx) {
        return roundToIntegral128_ctxnull(x, ROUND_TOWARD_ZERO, ctx, true);
    }

    public static Decimal128 d128_roundToIntegralTowardPositive_ctx(Decimal128 x, Context ctx) {
        return roundToIntegral128_ctxnull(x, ROUND_TOWARD_POSITIVE, ctx, true);
    }

    public static Decimal128 d128_roundToIntegralTowardNegative_ctx(Decimal128 x, Context ctx) {
        return roundToIntegral128_ctxnull(x, ROUND_TOWARD_NEGATIVE, ctx, true);
    }

    // ----- SignalInexact (Exact) variants -----

    // IEEE 754-2019 Section 5.3.1 `roundToIntegralExact` under `tiesToEven`,
    // exposed here as `roundToIntegralTiesToEvenSignalInexact`.
    public static Decimal128 d128_roundToIntegralTiesToEvenSignalInexact_ctxnull(Decimal128 x, Context ctxnull) {
        return roundToIntegral128_ctxnull(x, ROUND_TIES_TO_EVEN, ctxnull, false);
    }

    // IEEE 754-2019 Section 5.3.1 `roundToIntegralExact` under `tiesToAway`,
    // exposed here as `roundToIntegralTiesToAwaySignalInexact`.
    public static Decimal128 d128_roundToIntegralTiesToAwaySignalInexact_ctxnull(Decimal128 x, Context ctxnull) {
        return roundToIntegral128_ctxnull(x, ROUND_TIES_TO_AWAY, ctxnull, false);
    }

    // IEEE 754-2019 Section 5.3.1 `roundToIntegralExact` under `towardZero`,
    // exposed here as `roundToIntegralTowardZeroSignalInexact`.
    public static Decimal128 d128_roundToIntegralTowardZeroSignalInexact_ctxnull(Decimal128 x, Context ctxnull) {
        return roundToIntegral128_ctxnull(x, ROUND_TOWARD_ZERO, ctxnull, false);
    }

    // IEEE 754-2019 Section 5.3.1 `roundToIntegralExact` under `towardPositive`,
    // exposed here as `roundToIntegralTowardPositiveSignalInexact`.
    public static Decimal128 d128_roundToIntegralTowardPositiveSignalInexact_ctxnull(Decimal128 x, Context ctxnull) {
        return roundToIntegral128_ctxnull(x, ROUND_TOWARD_POSITIVE, ctxnull, false);
    }

    // IEEE 754-2019 Section 5.3.1 `roundToIntegralExact` under `towardNegative`,
    // exposed here as `roundToIntegralTowardNegativeSignalInexact`.
    public static Decimal128 d128_roundToIntegralTowardNegativeSignalInexact_ctxnull(Decimal128 x, Context ctxnull) {
        return roundToIntegral128_ctxnull(x, ROUND_TOWARD_NEGATIVE, ctxnull, false);
    }

    // IEEE 754-2019 Section 5.3.1 `roundToIntegralExact`, exposed here as
    // `roundToIntegralSignalInexact`. Rounds to integral using the
    // supplied context's ambient rounding direction and signals
    // `inexact` when the result differs from `x`.
    public static Decimal128 d128_roundToIntegralSignalInexact(Decimal128 x, Context ctx) {
        return roundToIntegral128_ctxnull(x, ctx.round, ctx, false);
    }

    // ----- roundToIntegral core -----

    // Round `x` to an integral value in the given direction.
    //
    // - Parameters:
    //   - x: The operand. May be any `Decimal128` (finite, zero, infinity, NaN).
    //   - rounding: The rounding direction to apply.
    //   - ctx: If non-nil, flags are signaled into `ctx.flags`.
    //     If nil, no flags are signaled (Quiet).
    //   - suppressInexact: If `true`, the `inexact` flag is not raised even
    //     when rounding discards non-zero fractional digits. Matches the
    //     IEEE 754-2019 Section 5.3.1 distinction between `roundToIntegral{Rule}`
    //     (no inexact signal) and the `Exact` variants (signals inexact).
    // - Returns: The rounded integral value, preserving the sign of `x`.
    //
    // NaN propagation honors signaling NaNs: when `ctx` is provided, an sNaN
    // operand raises `invalidOperation` and the quieted NaN is returned;
    // under Quiet, the same quieting happens but no flag is set.
    //
    // Non-finite inputs and inputs that are already integral (`qExp >= 0`)
    // are returned unchanged.
    static Decimal128 roundToIntegral128_ctxnull(Decimal128 x, int rounding, Context ctxnull, boolean suppressInexact) {
        Decimal128 z = roundToIntegralDirect(x, rounding, ctxnull, suppressInexact);
        return (z != null) ? z : roundToIntegralGeneral(x, rounding, ctxnull, suppressInexact);
    }

    // floor(2^128 / 10^k) for k in [20, 34]: one word. The padding (zero) is unused.
    private static final long[] RTI_RECIP10_WIDE = {
        0x2f394219248446baL, 0x04b8ed0283a6d3dfL, 0x0078e480405d7b96L, 0x000c16d9a0095928L,
        0x0001357c299a88eaL, 0x00001ef2d0f5da7dL, 0x00000318481895d9L, 0x0000004f3a68dbc8L,
        0x00000007ec3daf94L, 0x00000000cad2f7f5L, 0x0000000014484bfeL, 0x0000000002073accL,
        0x000000000033ec47L, 0x000000000005313aL, 0x00000000000084ecL, 0L,
    };

    // The direct path: a finite x with k = -qExp fraction digits is divided by 10^k once,
    // and the quotient rounded by comparing the remainder with half of 10^k. No digit
    // count and no general finalize: the result is at exponent 0 and below 10^33 + 1, so
    // it never overflows or needs a second rounding. A one-word coefficient with k <= 19
    // divides by the reciprocal multiply of the inline quantize (recip5_64); a two-word
    // one with k <= 34 by one word of floor(2^128 / 10^k) (k >= 20) or by
    // divRemPow10_recip128. Past those, the coefficient (below 2^64 or 10^34) is under
    // half of 10^k, so the quotient is 0 and only the directed roundings can make it 1.
    // An integral finite x is returned unchanged. Round05Up and the specials are not
    // taken here: roundToIntegralGeneral takes them.
    private static Decimal128 roundToIntegralDirect(Decimal128 x, int rounding, Context ctxnull,
                                                    boolean suppressInexact) {
        if (!d128_isFinite(x)) {
            return null;
        }
        int qExp = d128_qExp(x);
        if (qExp >= 0) {
            return x;
        }
        int k = -qExp;
        boolean sign = d128_signFlag(x);
        long c0 = d128_ubdLo64(x), c1 = d128_hi49(x);
        long q0 = 0, q1 = 0;
        boolean above = false, half = false; // the remainder against half of 10^k
        boolean nz = (c0 | c1) != 0;         // the remainder is nonzero
        if (c1 == 0 && k <= 19) {
            long d = p10lo(k);
            q0 = Math.unsignedMultiplyHigh(c0 >>> k, recip5_64_m(k)) >>> recip5_64_s(k);
            long r = c0 - q0 * d;
            above = Long.compareUnsigned(r, d >>> 1) > 0;
            half = r == (d >>> 1);
            nz = r != 0;
        } else if (c1 != 0 && k <= 34) {
            long d0 = p10lo(k), d1 = p10hi(k);
            long r0, r1;
            if (k >= 20) {
                // m = floor(2^128 / 10^k) is one word, the quotient below 2^128 / 10^20 <
                // 2^62, and the estimate floor(c * m / 2^128) is the quotient or one less
                // (c < 2^113, so c * (2^128 / 10^k - m) < 2^128): one correction.
                long m = RTI_RECIP10_WIDE[(k - 20) & 15];
                long h00 = Math.unsignedMultiplyHigh(c0, m);
                long l10 = c1 * m, h10 = Math.unsignedMultiplyHigh(c1, m);
                q0 = h10 + carry(l10 + h00, l10);
                long pl = q0 * d0;
                long ph = Math.unsignedMultiplyHigh(q0, d0) + q0 * d1;
                r0 = c0 - pl;
                r1 = c1 - ph - borrow(c0, pl);
                long ge = 1L ^ borrow128(r0, r1, d0, d1); // 1 when the remainder reaches 10^k
                q0 += ge;
                long s0 = d0 & -ge;
                r1 = r1 - (d1 & -ge) - borrow(r0, s0);
                r0 = r0 - s0;
            } else {
                FinalizeTte.TteWords w = new FinalizeTte.TteWords();
                divRemPow10_recip128(w, c0, c1, k);
                q0 = w.q0;
                q1 = w.q1;
                r0 = w.r0;
                r1 = w.r1;
            }
            long h0 = (d0 >>> 1) | (d1 << 63), h1 = d1 >>> 1;
            int cmpHi = Long.compareUnsigned(r1, h1);
            above = cmpHi > 0 || (cmpHi == 0 && Long.compareUnsigned(r0, h0) > 0);
            half = r1 == h1 && r0 == h0;
            nz = (r0 | r1) != 0;
        }
        boolean up;
        switch (rounding) {
            case ROUND_TIES_TO_EVEN:    up = above || (half && (q0 & 1) != 0); break;
            case ROUND_TIES_TO_AWAY:    up = above || half; break;
            case ROUND_TOWARD_ZERO:     up = false; break;
            case ROUND_TOWARD_POSITIVE: up = nz && !sign; break;
            case ROUND_TOWARD_NEGATIVE: up = nz && sign; break;
            case ROUND_AWAY_FROM_ZERO:  up = nz; break;
            default: return null;
        }
        long t = q0 + (up ? 1L : 0L);
        q1 += carry(t, q0);
        q0 = t;
        if (nz && !suppressInexact && ctxnull != null) {
            ctxnull.flags.set(EXC754_INEXACT);
        }
        return new Decimal128(q0, (sign ? RTI_SIGN : 0L) | q1);
    }

    private static final long RTI_SIGN = 1L << 49;

    // The rest: Round05Up and the specials (the direct path takes every finite x in the
    // other directions).
    private static Decimal128 roundToIntegralGeneral(Decimal128 x, int rounding, Context ctxnull,
                                                     boolean suppressInexact) {
        if (rounding == ROUND_05_UP) {
            // Cold route: toward zero, then fix the last digit (Round05Up.java). The
            // fix needs the inexact flag even when the caller suppresses it.
            Context tz = new Context(ROUND_TOWARD_ZERO);
            Decimal128 t = roundToIntegral128_ctxnull(x, ROUND_TOWARD_ZERO, tz, false);
            Decimal128 r = round05Up_fromTowardZero(t, tz.flags.isSet(EXC754_INEXACT));
            if (suppressInexact) {
                tz.flags.clear(EXC754_INEXACT);
            }
            round05Up_mergeFlags_ctxnull(tz.flags, ctxnull);
            return r;
        }
        if (d128_isNaN(x)) {
            return ctxNanOperand1_ctxnull(ctxnull, x);
        }
        // Infinities and already-integral finites (qExp >= 0) unchanged.
        if (!d128_isFinite(x) || d128_qExp(x) >= 0) {
            return x;
        }
        boolean xSign = d128_signFlag(x);
        if (d128_isZero(x)) {
            return d128_zero(xSign, 0);
        }

        // x is FNZ with qExp < 0.
        int xDigitLen = d128_digitLen(x);
        int fracDigitLen = -d128_qExp(x);

        // Case A: all digits fractional (|x| < 1) -> 0 or +/-1 per rounding.
        if (fracDigitLen >= xDigitLen) {
            int residue;
            if (fracDigitLen > xDigitLen) {
                residue = RESIDUE_LT_HALF;
            } else {
                U128 xU128 = d128_u128(x);
                residue = residueFromDecadeWithDigitLen_128(xU128.dw0, xU128.dw1, xDigitLen);
                final int rf = residue;
                verify("", () -> rf != RESIDUE_EXACT);
            }
            boolean isOdd = false;
            boolean roundUp = needsRoundUp(rounding, xSign, isOdd, residue);
            Decimal128 z = (roundUp) ? decimalFNZ_64x64(xSign, 0, 1, 0) : d128_zero(xSign, 0);
            if (!suppressInexact && ctxnull != null) {
                return ctxSignalInexact_ctxnull(ctxnull, z);
            }
            return z;
        }

        // Case B: mixed integral/fractional. Scale down to qExp=0, finalize.
        Quot128Residue qr = div_128_pow10_q128res(d128_u128(x), fracDigitLen);
        U128 coeff = fromLoHi_128_64x64(qr.quotDw0, qr.quotDw1);
        int residue = qr.residue;
        Context ctxForFinalize = (suppressInexact) ? null : ctxnull;
        return finalize_128_ctxnull(xSign, 0, coeff, residue, rounding, ctxForFinalize);
    }

    // ----- convertToInteger64 -----

    // IEEE 754-2019 Section 5.4.1 `convertToIntegerTiesToEven`.
    public static long d128_toInt64TiesToEven_ctxnull(Decimal128 x, Context ctxnull) {
        return d128ConvertToInt64_ctxnull(x, ROUND_TIES_TO_EVEN, true, ctxnull);
    }

    // IEEE 754-2019 Section 5.4.1 `convertToIntegerTiesToAway`.
    public static long d128_toInt64TiesToAway_ctxnull(Decimal128 x, Context ctxnull) {
        return d128ConvertToInt64_ctxnull(x, ROUND_TIES_TO_AWAY, true, ctxnull);
    }

    // IEEE 754-2019 Section 5.4.1 `convertToIntegerTowardZero`.
    public static long d128_toInt64TowardZero_ctxnull(Decimal128 x, Context ctxnull) {
        return d128ConvertToInt64_ctxnull(x, ROUND_TOWARD_ZERO, true, ctxnull);
    }

    // IEEE 754-2019 Section 5.4.1 `convertToIntegerTowardPositive`.
    public static long d128_toInt64TowardPositive_ctxnull(Decimal128 x, Context ctxnull) {
        return d128ConvertToInt64_ctxnull(x, ROUND_TOWARD_POSITIVE, true, ctxnull);
    }

    // IEEE 754-2019 Section 5.4.1 `convertToIntegerTowardNegative`.
    public static long d128_toInt64TowardNegative_ctxnull(Decimal128 x, Context ctxnull) {
        return d128ConvertToInt64_ctxnull(x, ROUND_TOWARD_NEGATIVE, true, ctxnull);
    }

    // IEEE 754-2019 Section 5.4.1 `convertToIntegerExactTiesToEven`.
    public static long d128_toInt64TiesToEvenSignalInexact_ctxnull(Decimal128 x, Context ctxnull) {
        return d128ConvertToInt64_ctxnull(x, ROUND_TIES_TO_EVEN, false, ctxnull);
    }

    // IEEE 754-2019 Section 5.4.1 `convertToIntegerExactTiesToAway`.
    public static long d128_toInt64TiesToAwaySignalInexact_ctxnull(Decimal128 x, Context ctxnull) {
        return d128ConvertToInt64_ctxnull(x, ROUND_TIES_TO_AWAY, false, ctxnull);
    }

    // IEEE 754-2019 Section 5.4.1 `convertToIntegerExactTowardZero`.
    public static long d128_toInt64TowardZeroSignalInexact_ctxnull(Decimal128 x, Context ctxnull) {
        return d128ConvertToInt64_ctxnull(x, ROUND_TOWARD_ZERO, false, ctxnull);
    }

    // IEEE 754-2019 Section 5.4.1 `convertToIntegerExactTowardPositive`.
    public static long d128_toInt64TowardPositiveSignalInexact_ctxnull(Decimal128 x, Context ctxnull) {
        return d128ConvertToInt64_ctxnull(x, ROUND_TOWARD_POSITIVE, false, ctxnull);
    }

    // IEEE 754-2019 Section 5.4.1 `convertToIntegerExactTowardNegative`.
    public static long d128_toInt64TowardNegativeSignalInexact_ctxnull(Decimal128 x, Context ctxnull) {
        return d128ConvertToInt64_ctxnull(x, ROUND_TOWARD_NEGATIVE, false, ctxnull);
    }

    // `convertToInteger` (signed) in any rounding direction, including the GDAS
    // extensions that have no IEEE 754 named operation (round-up, round-05up).
    public static long d128_toInt64_rnd_ctxnull(Decimal128 x, int rounding, Context ctxnull) {
        return d128ConvertToInt64_ctxnull(x, rounding, true, ctxnull);
    }

    // `convertToIntegerExact` (signed) in any rounding direction.
    public static long d128_toInt64SignalInexact_rnd_ctxnull(Decimal128 x, int rounding, Context ctxnull) {
        return d128ConvertToInt64_ctxnull(x, rounding, false, ctxnull);
    }

    // Core implementation for all decimal-to-long conversions.
    //
    // Implements the IEEE 754-2019 `convertToInteger` family for signed
    // 64-bit integers. The invalid sentinel `Long.MIN_VALUE` matches Intel's
    // `bid128_to_int64_*` convention.
    //
    // - Parameters:
    //   - x: The operand.
    //   - rounding: Round mode applied when `x` has a fractional part.
    //   - suppressInexact: If `true`, the `inexact` flag is not raised even
    //     when rounding discards non-zero fractional digits (used by the
    //     non-`Exact` IEEE 754 variants). `invalidOperation` is always
    //     raised regardless of this flag.
    //   - ctx: If non-nil, flags are accumulated into `ctx.flags`. If nil,
    //     no flags are signaled (Quiet).
    // - Returns: The converted `long`, or `Long.MIN_VALUE` if `x` is NaN,
    //   infinite, or out of range.
    static long d128ConvertToInt64_ctxnull(Decimal128 x, int rounding, boolean suppressInexact, Context ctxnull) {
        if (rounding == ROUND_05_UP) {
            // Cold route: round to an integral value in round-05up, then convert
            // that value, which is exact. A value that rounds out of range is
            // invalid only, so the rounding step's inexact is dropped then.
            Context c05 = new Context(ROUND_05_UP);
            Decimal128 t = roundToIntegral128_ctxnull(x, ROUND_05_UP, c05, false);
            Context tz = new Context(ROUND_TOWARD_ZERO);
            long r = d128ConvertToInt64_ctxnull(t, ROUND_TOWARD_ZERO, true, tz);
            if (tz.flags.isSet(EXC754_INVALID_OPERATION)) {
                round05Up_mergeFlags_ctxnull(tz.flags, ctxnull);
                return r;
            }
            if (suppressInexact) {
                c05.flags.clear(EXC754_INEXACT);
            }
            round05Up_mergeFlags_ctxnull(c05.flags, ctxnull);
            return r;
        }
        if (d128_isFinite(x)) {
            // signMask is 0 (positive) or -1 (negative): (u ^ signMask) - signMask
            // negates u iff sign was set.
            long signMask = d128_signMask(x);
            boolean sign = d128_signFlag(x);
            int qExp = d128_qExp(x);
            long dw0 = d128_ubdLo64(x);

            if (d128_isZero(x)) {
                return 0;
            }

            if (qExp == 0) {
                // Pure integer; fits low 64 bits if u128 < 2^64.
                U128 coeff = d128_u128(x);
                if (cmp_int_128x128(coeff.dw0, coeff.dw1, 0, 1) < 0) {
                    long w0 = coeff.dw0;
                    if (w0 >= 0) {
                        return (w0 ^ signMask) - signMask;
                    }
                    if (w0 == Long.MIN_VALUE && sign) {
                        return Long.MIN_VALUE;
                    }
                }
                // falls through to signalInvalid
            } else if (qExp > 0) {
                // Integer with trailing zeros: coefficient * 10^qExp.
                int digitLen = d128_digitLen(x);
                if (digitLen + qExp <= 19) {
                    long scaled = dw0 * pow10_128_dw0(qExp);
                    if (scaled >= 0) {
                        return (scaled ^ signMask) - signMask;
                    }
                }
                // falls through to signalInvalid
            } else {
                // qExp < 0: at least one fractional digit.
                int xDigitLen = d128_digitLen(x);
                int fracDigitLen = -qExp;

                if (fracDigitLen >= xDigitLen) {
                    int residue;
                    if (fracDigitLen > xDigitLen) {
                        residue = RESIDUE_LT_HALF;
                    } else {
                        U128 xU128 = d128_u128(x);
                        residue = residueFromDecadeWithDigitLen_128(xU128.dw0, xU128.dw1, xDigitLen);
                        final int rf = residue;
                        verify("", () -> rf != RESIDUE_EXACT);
                    }
                    boolean isOdd = false;
                    boolean roundUp = needsRoundUp(rounding, sign, isOdd, residue);
                    long ret;
                    if (!roundUp) {
                        ret = 0;
                    } else {
                        ret = (signMask << 1) | 1; // +1 if positive, -1 if negative
                    }
                    if (!suppressInexact && ctxnull != null) {
                        ctxSignalInexact_ctxnull(ctxnull, x);
                    }
                    return ret;
                }

                int intDigitLen = xDigitLen - fracDigitLen;
                if (intDigitLen <= 19) {
                    Quot128Residue qr = div_128_pow10_q128res(d128_u128(x), fracDigitLen);
                    int residue = qr.residue;
                    verify("", () -> qr.quotDw1 == 0);
                    long r0Initial = qr.quotDw0;
                    boolean isOdd = (r0Initial & 1) != 0;
                    boolean roundUp = needsRoundUp(rounding, sign, isOdd, residue);
                    long r0 = (roundUp) ? r0Initial + 1 : r0Initial;

                    if (r0 >= 0 || (r0 == Long.MIN_VALUE && sign)) {
                        long ret = (r0 ^ signMask) - signMask;
                        if (!suppressInexact && residue != RESIDUE_EXACT && ctxnull != null) {
                            ctxSignalInexact_ctxnull(ctxnull, x);
                        }
                        return ret;
                    }
                }
                // falls through to signalInvalid
            }
        }

        // signalInvalid: NaN, Infinity, or out-of-range finite.
        ctxSignalInvalidOperation_ctxnull(ctxnull, CONVERT_NON_FINITE_TO_INTEGER);
        return Long.MIN_VALUE;
    }

    /** {@code true} iff {@code x} is finite and {@code Long.MIN_VALUE <= x <= Long.MAX_VALUE}. */
    public static boolean d128_fitsInt64(Decimal128 x) {
        if (!d128_isFinite(x)) {
            return false;
        }
        Decimal128 lo = d128_fromInt64(Long.MIN_VALUE);
        Decimal128 hi = d128_fromInt64(Long.MAX_VALUE);
        return (d128_isLessEqual(lo, x) && d128_isLessEqual(x, hi));
    }

    /**
     * `true` iff `x` is finite, non-negative in value, and `x <= UInt64.max`.
     * Non-negativity is `isZero || !isNegative` (cheap bit tests -- no compare
     * against a constructed zero), so negative zero (`-0`) fits (it converts to
     * `0`); only a negative *nonzero* value is rejected.
     */
    public static boolean d128_fitsUInt64(Decimal128 x) {
        if (!d128_isFinite(x)) {
            return false;
        }
        boolean nonNegative = (d128_isZero(x) || !d128_isSignMinus(x));
        // 0xFFFFFFFFFFFFFFFFL == -1L: all bits set, treated as unsigned UINT64_MAX.
        Decimal128 hi = d128_fromUInt64(-1L);
        return (nonNegative && d128_isLessEqual(x, hi));
    }

    // IEEE 754-2019 Section 5.4.1 `convertToInteger` for unsigned 64-bit integers.
    //
    // Rounds `x` to an integral value in `rounding`'s direction, then requires the
    // result to lie in `[0, UInt64.max]`. Rounding first makes the range test
    // exact and *direction-dependent*: e.g. a value in `(-1, 0]` rounds to `0`
    // (valid) while `-0.7` toward-negative rounds to `-1` (invalid), and
    // `2^64 - 0.5` fits toward-zero but overflows toward-positive.
    //
    // - Parameters:
    //   - x: The operand.
    //   - rounding: Round mode applied when `x` has a fractional part.
    //   - suppressInexact: If `true`, `inexact` is not raised even when rounding
    //     discards a non-zero fraction (the non-`Exact` IEEE 754 variants).
    //     `invalidOperation` is always raised on the out-of-range/non-finite path,
    //     and -- matching IEEE's mutual exclusion -- `inexact` is never raised there.
    //   - ctxnull: If non-nil, flags accumulate into `ctxnull.flags`; if nil, no
    //     flags are signaled (Quiet).
    // - Returns: The converted `UInt64`, or `0` if `x` is NaN, infinite, or out of
    //   range.
    static long d128ConvertToUInt64_ctxnull(Decimal128 x, int rounding, boolean suppressInexact, Context ctxnull) {
        // Rounds QUIETLY (no flags yet), then range-checks the rounded result.
        // NaN/infinity survive rounding as non-finite and are rejected by fitsUInt64, so
        // the out-of-range branch is the single INVALID signal (an sNaN is quieted here
        // without a separate signal -- the invalid it deserves is raised below).
        // Round-05up needs no route of its own here: d128_roundToIntegral_rnd routes
        // it, and every later step is exact.
        Decimal128 t = d128_roundToIntegral_rnd(x, rounding);
        if (!d128_fitsUInt64(t)) {
            ctxSignalInvalidOperation_ctxnull(ctxnull, CONVERT_NON_FINITE_TO_INTEGER);
            return 0;
        }
        // In range. For the Exact variants, signal inexact iff a fraction was
        // discarded -- i.e. the integral result differs in value from the operand.
        // isEqual compares values (not cohorts), so 5.00 -> 5 is exact.
        if (!suppressInexact && ctxnull != null && !d128_isEqual(t, x)) {
            ctxSignalInexact_ctxnull(ctxnull, x);
        }
        U128 cu = d128_u128(t);
        int qExp = d128_qExp(t);
        // A zero coefficient is zero at any exponent, and a zero can carry a large
        // qExp (e.g. 0E+100) that fitsUInt64 still accepts -- short-circuit before
        // scaling, since pow10_128_dw0 is only defined over the coefficient's digit
        // range. A NONZERO value that fitsUInt64 has qExp <= 19, always in range.
        if (cu.dw0 == 0 && cu.dw1 == 0) {
            return 0;
        }
        // Wrapping long multiply; exact since the magnitude is < 2^64.
        long mag = (qExp == 0) ? cu.dw0 : (cu.dw0 * pow10_128_dw0(qExp));
        return mag;
    }

    // ----- convertToUnsignedInteger64 -----

    // The unsigned counterpart of the signed convertToInteger family, mirroring it
    // one-to-one: a directed form per rounding direction plus a SignalInexact (IEEE
    // 754-2019 §5.4.1 "Exact") twin for each. Naming follows the Intel libbid op
    // surface:
    //   bid128_to_uint64_rnint   -> toUInt64TiesToEven
    //   bid128_to_uint64_rninta  -> toUInt64TiesToAway
    //   bid128_to_uint64_int     -> toUInt64TowardZero
    //   bid128_to_uint64_ceil    -> toUInt64TowardPositive
    //   bid128_to_uint64_floor   -> toUInt64TowardNegative
    //   bid128_to_uint64_xrnint  -> toUInt64TiesToEvenSignalInexact
    //   ... and similarly for the other four "x"-prefixed (exact) variants.
    //
    // Because Java has no unsigned 64-bit type, the result is a long carrying the
    // UNSIGNED bit pattern (same convention as d128_fromUInt64): a magnitude above
    // Long.MAX_VALUE comes back as a negative long (e.g. UInt64.max -> -1L). On
    // invalid range (NaN, infinity, a negative value whose rounded magnitude is
    // >= 1, or a magnitude >= 2^64) the result is 0 and invalidOperation is raised
    // (matching Intel's bid128_to_uint64_* sentinel convention).

    // IEEE 754-2019 Section 5.4.1 `convertToIntegerTiesToEven` (unsigned).
    public static long d128_toUInt64TiesToEven_ctxnull(Decimal128 x, Context ctxnull) {
        return d128ConvertToUInt64_ctxnull(x, ROUND_TIES_TO_EVEN, true, ctxnull);
    }

    // IEEE 754-2019 Section 5.4.1 `convertToIntegerTiesToAway` (unsigned).
    public static long d128_toUInt64TiesToAway_ctxnull(Decimal128 x, Context ctxnull) {
        return d128ConvertToUInt64_ctxnull(x, ROUND_TIES_TO_AWAY, true, ctxnull);
    }

    // IEEE 754-2019 Section 5.4.1 `convertToIntegerTowardZero` (unsigned).
    //
    // Truncate `x` toward zero to a `UInt64`; `0` + `invalidOperation` when NaN,
    // infinite, negative (magnitude >= 1), or `>= 2^64`.
    public static long d128_toUInt64TowardZero_ctxnull(Decimal128 x, Context ctxnull) {
        return d128ConvertToUInt64_ctxnull(x, ROUND_TOWARD_ZERO, true, ctxnull);
    }

    // IEEE 754-2019 Section 5.4.1 `convertToIntegerTowardPositive` (unsigned).
    public static long d128_toUInt64TowardPositive_ctxnull(Decimal128 x, Context ctxnull) {
        return d128ConvertToUInt64_ctxnull(x, ROUND_TOWARD_POSITIVE, true, ctxnull);
    }

    // IEEE 754-2019 Section 5.4.1 `convertToIntegerTowardNegative` (unsigned).
    public static long d128_toUInt64TowardNegative_ctxnull(Decimal128 x, Context ctxnull) {
        return d128ConvertToUInt64_ctxnull(x, ROUND_TOWARD_NEGATIVE, true, ctxnull);
    }

    // IEEE 754-2019 Section 5.4.1 `convertToIntegerExactTiesToEven` (unsigned).
    public static long d128_toUInt64TiesToEvenSignalInexact_ctxnull(Decimal128 x, Context ctxnull) {
        return d128ConvertToUInt64_ctxnull(x, ROUND_TIES_TO_EVEN, false, ctxnull);
    }

    // IEEE 754-2019 Section 5.4.1 `convertToIntegerExactTiesToAway` (unsigned).
    public static long d128_toUInt64TiesToAwaySignalInexact_ctxnull(Decimal128 x, Context ctxnull) {
        return d128ConvertToUInt64_ctxnull(x, ROUND_TIES_TO_AWAY, false, ctxnull);
    }

    // IEEE 754-2019 Section 5.4.1 `convertToIntegerExactTowardZero` (unsigned).
    public static long d128_toUInt64TowardZeroSignalInexact_ctxnull(Decimal128 x, Context ctxnull) {
        return d128ConvertToUInt64_ctxnull(x, ROUND_TOWARD_ZERO, false, ctxnull);
    }

    // IEEE 754-2019 Section 5.4.1 `convertToIntegerExactTowardPositive` (unsigned).
    public static long d128_toUInt64TowardPositiveSignalInexact_ctxnull(Decimal128 x, Context ctxnull) {
        return d128ConvertToUInt64_ctxnull(x, ROUND_TOWARD_POSITIVE, false, ctxnull);
    }

    // IEEE 754-2019 Section 5.4.1 `convertToIntegerExactTowardNegative` (unsigned).
    public static long d128_toUInt64TowardNegativeSignalInexact_ctxnull(Decimal128 x, Context ctxnull) {
        return d128ConvertToUInt64_ctxnull(x, ROUND_TOWARD_NEGATIVE, false, ctxnull);
    }

    // `convertToInteger` (unsigned) in any rounding direction, including the GDAS
    // extensions that have no IEEE 754 named operation (round-up, round-05up).
    public static long d128_toUInt64_rnd_ctxnull(Decimal128 x, int rounding, Context ctxnull) {
        return d128ConvertToUInt64_ctxnull(x, rounding, true, ctxnull);
    }

    // `convertToIntegerExact` (unsigned) in any rounding direction.
    public static long d128_toUInt64SignalInexact_rnd_ctxnull(Decimal128 x, int rounding, Context ctxnull) {
        return d128ConvertToUInt64_ctxnull(x, rounding, false, ctxnull);
    }

    // ----- Range predicates -----

    // d128_fitsInt64 / d128_fitsUInt64 report whether x is finite and lies within
    // the target integer type's range, so a convertToInt64 / UInt64 cannot
    // overflow. The comparison is on the real value against the closed interval
    // [MIN, MAX]. Because MIN and MAX are integers, MIN <= x <= MAX implies both
    // floor(x) and ceil(x) are in range, so the converted result stays in range
    // under every rounding direction -- no rounding parameter is needed. A value
    // strictly between MAX and MAX+1 therefore reports false even though truncation
    // alone would fit: the conservative, rounding-independent guarantee. NaN /
    // infinity report false; d128_fitsUInt64 also rejects negatives.
}
