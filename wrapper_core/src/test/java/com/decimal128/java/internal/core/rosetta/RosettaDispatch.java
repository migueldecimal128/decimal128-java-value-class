// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core.rosetta;

import static com.decimal128.java.internal.core.Comparison754.CMP754_EQ;
import static com.decimal128.java.internal.core.Comparison754.CMP754_GT;
import static com.decimal128.java.internal.core.Comparison754.CMP754_LT;
import static com.decimal128.java.internal.core.Comparison754.CMP754_UNORDERED;
import static com.decimal128.java.Decimal128.d128_ieeeClass;
import static com.decimal128.java.Decimal128.d128_isFinite;
import static com.decimal128.java.Decimal128.d128_isInfinite;
import static com.decimal128.java.Decimal128.d128_isNaN;
import static com.decimal128.java.Decimal128.d128_isSignMinus;
import static com.decimal128.java.Decimal128.d128_isNormal;
import static com.decimal128.java.Decimal128.d128_isQuietNaN;
import static com.decimal128.java.Decimal128.d128_isSignaling;
import static com.decimal128.java.Decimal128.d128_isSubnormal;
import static com.decimal128.java.Decimal128.d128_isZero;
import static com.decimal128.java.internal.core.D128ArithAdd.d128_add_ctx;
import static com.decimal128.java.internal.core.D128ArithSub.d128_subtract_ctx;
import static com.decimal128.java.internal.core.D128ArithCompare.d128_cmp754Signaling_ctx;
import static com.decimal128.java.internal.core.D128ArithCompare.d128_cmp754Quiet_ctx;
import static com.decimal128.java.internal.core.D128ArithCompare.d128_isEqual_ctx;
import static com.decimal128.java.internal.core.D128ArithCompare.d128_isGreaterEqualSignaling_ctx;
import static com.decimal128.java.internal.core.D128ArithCompare.d128_isGreaterEqual_ctx;
import static com.decimal128.java.internal.core.D128ArithCompare.d128_isGreaterSignaling_ctx;
import static com.decimal128.java.internal.core.D128ArithCompare.d128_isGreaterUnorderedSignaling_ctx;
import static com.decimal128.java.internal.core.D128ArithCompare.d128_isGreaterUnordered_ctx;
import static com.decimal128.java.internal.core.D128ArithCompare.d128_isGreater_ctx;
import static com.decimal128.java.internal.core.D128ArithCompare.d128_isLessEqualSignaling_ctx;
import static com.decimal128.java.internal.core.D128ArithCompare.d128_isLessEqual_ctx;
import static com.decimal128.java.internal.core.D128ArithCompare.d128_isLessSignaling_ctx;
import static com.decimal128.java.internal.core.D128ArithCompare.d128_isLessUnorderedSignaling_ctx;
import static com.decimal128.java.internal.core.D128ArithCompare.d128_isLessUnordered_ctx;
import static com.decimal128.java.internal.core.D128ArithCompare.d128_isLess_ctx;
import static com.decimal128.java.internal.core.D128ArithCompare.d128_isNotEqual_ctx;
import static com.decimal128.java.internal.core.D128ArithCompare.d128_isNotGreaterSignaling_ctx;
import static com.decimal128.java.internal.core.D128ArithCompare.d128_isNotGreater_ctx;
import static com.decimal128.java.internal.core.D128ArithCompare.d128_isNotLessSignaling_ctx;
import static com.decimal128.java.internal.core.D128ArithCompare.d128_isNotLess_ctx;
import static com.decimal128.java.internal.core.D128ArithCompare.d128_isOrdered_ctx;
import static com.decimal128.java.internal.core.D128ArithCompare.d128_isUnordered_ctx;
import static com.decimal128.java.internal.core.D128ArithDiv.d128_divideInteger_ctx;
import static com.decimal128.java.internal.core.D128ArithDiv.d128_remainderNear_ctx;
import static com.decimal128.java.internal.core.D128ArithDiv.d128_remainderTrunc_ctx;
import static com.decimal128.java.internal.core.D128ArithDiv.d128_divide_ctx;
import static com.decimal128.java.internal.core.D128ArithFma.d128_fma_ctx;
import static com.decimal128.java.internal.core.D128ArithMul.d128_multiply_ctx;
import static com.decimal128.java.internal.core.D128ArithMul.d128_square_ctx;
import static com.decimal128.java.internal.core.D128CtxMinMax.d128_maximumMagnitudeNumber_ctx;
import static com.decimal128.java.internal.core.D128CtxMinMax.d128_maximumMagnitude_ctx;
import static com.decimal128.java.internal.core.D128CtxMinMax.d128_maximumNumber_ctx;
import static com.decimal128.java.internal.core.D128CtxMinMax.d128_maximum_ctx;
import static com.decimal128.java.internal.core.D128CtxMinMax.d128_minimumMagnitudeNumber_ctx;
import static com.decimal128.java.internal.core.D128CtxMinMax.d128_minimumMagnitude_ctx;
import static com.decimal128.java.internal.core.D128CtxMinMax.d128_minimumNumber_ctx;
import static com.decimal128.java.internal.core.D128CtxMinMax.d128_minimum_ctx;
import static com.decimal128.java.internal.math.D128Exp.d128_exp10_ctx;
import static com.decimal128.java.internal.math.D128Exp.d128_exp2_ctx;
import static com.decimal128.java.internal.math.D128Hypot.d128_hypot_ctx;
import static com.decimal128.java.internal.math.D128Log.d128_log2_ctx;
import static com.decimal128.java.internal.math.D128Powr.d128_powr_ctx;
import static com.decimal128.java.internal.math.D128RSqrt.d128_rSqrt_ctx;
import static com.decimal128.java.internal.math.D128Exp.d128_exp_ctx;
import static com.decimal128.java.internal.math.D128Log.d128_log_ctx;
import static com.decimal128.java.internal.math.D128Log.d128_log10_ctx;
import static com.decimal128.java.internal.math.D128LogP1ExpM1.d128_logp1_ctx;
import static com.decimal128.java.internal.math.D128LogP1ExpM1.d128_log2p1_ctx;
import static com.decimal128.java.internal.math.D128LogP1ExpM1.d128_log10p1_ctx;
import static com.decimal128.java.internal.math.D128LogP1ExpM1.d128_expm1_ctx;
import static com.decimal128.java.internal.math.D128LogP1ExpM1.d128_exp10m1_ctx;
import static com.decimal128.java.internal.math.D128LogP1ExpM1.d128_exp2m1_ctx;
import static com.decimal128.java.internal.core.D128LogBScaleB.d128_isSameQuantum;
import static com.decimal128.java.internal.core.D128LogBScaleB.d128_logB_ctxnull;
import static com.decimal128.java.internal.core.D128LogBScaleB.d128_quantize_ctx;
import static com.decimal128.java.internal.core.D128LogBScaleB.d128_quantumInt_ctxnull;
import static com.decimal128.java.internal.core.D128LogBScaleB.d128_scaleB_ctxnull;
import static com.decimal128.java.internal.core.D128NextUpDown.d128_nextDown_ctxnull;
import static com.decimal128.java.internal.math.D128Compound.d128_compound_ctx;
import static com.decimal128.java.internal.math.D128Pow.d128_pow_ctx;
import static com.decimal128.java.internal.math.D128Rootn.d128_rootn_ctx;
import static com.decimal128.java.internal.math.D128Pown.d128_pown_ctx;
import static com.decimal128.java.internal.core.D128NextUpDown.d128_nextUp_ctxnull;
import static com.decimal128.java.internal.core.D128NonComputational.d128_abs;
import static com.decimal128.java.internal.core.D128NonComputational.d128_copy;
import static com.decimal128.java.internal.core.D128NonComputational.d128_copySign;
import static com.decimal128.java.internal.core.D128NonComputational.d128_negate;
import static com.decimal128.java.internal.print.D128Print.FORMAT_AUTO;
import static com.decimal128.java.internal.print.D128Print.FORMAT_COEFFICIENT_QEXP;
import static com.decimal128.java.internal.print.D128Print.FORMAT_INTEL_LIBBID;
import static com.decimal128.java.internal.print.D128Print.FORMAT_ENGINEERING;
import static com.decimal128.java.internal.print.D128Print.FORMAT_EXPONENTIAL;
import static com.decimal128.java.internal.print.D128Print.d128_format;
import static com.decimal128.java.internal.print.D128Print.d128_formatInto;
import static com.decimal128.java.internal.core.D128Sqrt.d128_sqrt_ctx;
import static com.decimal128.java.internal.core.D128StripTrailingZeros.d128_stripTrailingZeros;
import static com.decimal128.java.internal.core.D128ToIntegral.d128_roundToIntegralSignalInexact;
import static com.decimal128.java.internal.core.D128ToIntegral.d128_roundToIntegralTiesToAway_ctx;
import static com.decimal128.java.internal.core.D128ToIntegral.d128_roundToIntegralTiesToEven_ctx;
import static com.decimal128.java.internal.core.D128ToIntegral.d128_roundToIntegralTowardNegative_ctx;
import static com.decimal128.java.internal.core.D128ToIntegral.d128_roundToIntegralTowardPositive_ctx;
import static com.decimal128.java.internal.core.D128ToIntegral.d128_roundToIntegralTowardZero_ctx;
import static com.decimal128.java.internal.core.D128ToIntegral.d128_toInt64TiesToAway_ctxnull;
import static com.decimal128.java.internal.core.D128ToIntegral.d128_toInt64TiesToAwaySignalInexact_ctxnull;
import static com.decimal128.java.internal.core.D128ToIntegral.d128_toInt64TiesToEven_ctxnull;
import static com.decimal128.java.internal.core.D128ToIntegral.d128_toInt64TiesToEvenSignalInexact_ctxnull;
import static com.decimal128.java.internal.core.D128ToIntegral.d128_toInt64TowardNegative_ctxnull;
import static com.decimal128.java.internal.core.D128ToIntegral.d128_toInt64TowardNegativeSignalInexact_ctxnull;
import static com.decimal128.java.internal.core.D128ToIntegral.d128_toInt64TowardPositive_ctxnull;
import static com.decimal128.java.internal.core.D128ToIntegral.d128_toInt64TowardPositiveSignalInexact_ctxnull;
import static com.decimal128.java.internal.core.D128ToIntegral.d128_toInt64TowardZero_ctxnull;
import static com.decimal128.java.internal.core.D128ToIntegral.d128_toInt64TowardZeroSignalInexact_ctxnull;
import static com.decimal128.java.internal.core.D128ToIntegral.d128_toUInt64TiesToEven_ctxnull;
import static com.decimal128.java.internal.core.D128ToIntegral.d128_toUInt64TiesToEvenSignalInexact_ctxnull;
import static com.decimal128.java.internal.core.D128ToIntegral.d128_toUInt64TiesToAway_ctxnull;
import static com.decimal128.java.internal.core.D128ToIntegral.d128_toUInt64TiesToAwaySignalInexact_ctxnull;
import static com.decimal128.java.internal.core.D128ToIntegral.d128_toUInt64TowardZero_ctxnull;
import static com.decimal128.java.internal.core.D128ToIntegral.d128_toUInt64TowardZeroSignalInexact_ctxnull;
import static com.decimal128.java.internal.core.D128ToIntegral.d128_toUInt64TowardPositive_ctxnull;
import static com.decimal128.java.internal.core.D128ToIntegral.d128_toUInt64TowardPositiveSignalInexact_ctxnull;
import static com.decimal128.java.internal.core.D128ToIntegral.d128_toUInt64TowardNegative_ctxnull;
import static com.decimal128.java.internal.core.D128ToIntegral.d128_toUInt64TowardNegativeSignalInexact_ctxnull;
import static com.decimal128.java.internal.core.D128ToIntegral.d128_fitsInt64;
import static com.decimal128.java.internal.core.D128ToIntegral.d128_fitsUInt64;
import static com.decimal128.java.internal.core.D128TotalOrder.d128_cmpTotal;
import static com.decimal128.java.internal.core.D128TotalOrder.d128_cmpTotalMag;
import static com.decimal128.java.internal.core.D128TotalOrder.d128_isTotallyOrdered;
import static com.decimal128.java.internal.core.D128TotalOrder.d128_isTotallyOrderedMag;
import static com.decimal128.java.internal.interchange.D128CodecBid.d128_from_bid64;
import static com.decimal128.java.internal.interchange.D128CodecDpd.d128_from_dpd64;
import static com.decimal128.java.internal.core.D128Parse.d128_parse;
import static com.decimal128.java.Decimal128.D128_SNAN0;
import static com.decimal128.java.Decimal128.D128_QNAN0;
import static com.decimal128.java.Decimal128.d128_fromInt64;
import static com.decimal128.java.Decimal128.d128_fromUInt64;
import static com.decimal128.java.internal.core.D128Parse.d128_parse_ctx;
import static com.decimal128.java.internal.core.Round.ROUND_TIES_TO_AWAY;
import static com.decimal128.java.internal.core.Round.ROUND_TOWARD_NEGATIVE;
import static com.decimal128.java.internal.core.Round.ROUND_TOWARD_POSITIVE;
import static com.decimal128.java.internal.core.Round.ROUND_TOWARD_ZERO;
import static com.decimal128.java.internal.core.D128ToIntegral.d128_toInt64SignalInexact_rnd_ctxnull;
import static com.decimal128.java.internal.core.Round.ROUND_TIES_TO_EVEN;

import com.decimal128.java.internal.core.Context;
import com.decimal128.java.Decimal128;
import java.nio.charset.StandardCharsets;

//
// Rosetta — stage-2 dispatch (Rosetta.md §6, §7).
//
// One shared switch whose entire vocabulary is CanonicalOp. By the time a case
// reaches it the source format is fully behind us. Each arm decodes the operands
// it needs through the dialect, runs the library call, and builds a
// DispatchResult carrying BOTH observed and expected as a same-kind ResultValue.
//
// This is the one per-language artifact (§11): the keys are the shared
// CanonicalOp cases, the bodies hold the library's symbols. It is a switch
// EXPRESSION over the enum, so it is checked for exhaustiveness — a new canonical
// op without an arm is a compile error, restoring Swift's "missing arm = compile
// error" guarantee with no `default`.
//
final class RosettaDispatch {

    private RosettaDispatch() {
    }

    // ----- Operand decode (live ctx, left-to-right) -----

    /// Decode operand `i` to Decimal128 on the LIVE ctx (dectest accumulates parse-time
    /// flags in operand order, so arms call this left-to-right).
    private static Decimal128 op(RosettaCase tc, Context ctx, int i) {
        return RosettaDialect.decodeOperand(tc.operands().get(i), tc.source(), ctx);
    }

    /// Decode operand `i` as an int (scaleB's second operand is a shift count).
    /// Clamped to int: Intel's scalbln passes n up to +-2^63, and every |n|
    /// beyond ~12,300 already overflows or underflows, so clamping never changes
    /// a result.
    private static int opInt(RosettaCase tc, int i) {
        try {
            long n = Long.parseLong(tc.operands().get(i));
            return (int) Math.max(Integer.MIN_VALUE, Math.min(Integer.MAX_VALUE, n));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /// Parse a decimal64 operand written as a 16-hex word (optionally bracketed,
    /// "[XXXXXXXXXXXXXXXX]") to its raw 64-bit value; op-specific, NOT the generic
    /// dialect decode (which expects a 32-hex bid128 / #dpd128 / decimal literal).
    private static long decode64Hex(String s) {
        String hex = s;
        if (hex.startsWith("[")) {
            hex = hex.substring(1);
        }
        if (hex.endsWith("]")) {
            hex = hex.substring(0, hex.length() - 1);
        }
        return Long.parseUnsignedLong(hex, 16);
    }

    // ----- Result builders (wrap observed + parse expected, by kind) -----

    private static DispatchResult decUnary(RosettaCase tc, Decimal128 observed) {
        return new DispatchResult(
            new ResultValue.Dec(observed),
            new ResultValue.Dec(RosettaDialect.decodeExpectedDec(tc.resultStr(), tc.source())));
    }

    private static DispatchResult decBinary(RosettaCase tc, Decimal128 observed, Decimal128 x, Decimal128 y) {
        Decimal128 exp = RosettaDialect.decodeExpectedDec(tc.resultStr(), tc.source());
        if (tc.source() == Source.INTEL) {
            exp = RosettaIntelNormalize.nanBinary(x, y, exp);
        }
        return new DispatchResult(new ResultValue.Dec(observed), new ResultValue.Dec(exp));
    }

    /// The addend that makes fma compute the cairo `*-` (a*b - c): -c, except
    /// that a NaN c propagates unchanged (CairoVectorsWorkOrder.md D-1 (a);
    /// 754-2019 §6.3 leaves a NaN result's sign unspecified, and the corpus
    /// expects the operand's).
    static Decimal128 fmsAddend(Decimal128 c) {
        return d128_isNaN(c) ? c : d128_negate(c);
    }

    private static DispatchResult decTernary(RosettaCase tc, Decimal128 observed, Decimal128 x, Decimal128 y, Decimal128 z) {
        Decimal128 exp = RosettaDialect.decodeExpectedDec(tc.resultStr(), tc.source());
        if (tc.source() == Source.INTEL) {
            exp = RosettaIntelNormalize.nanTernary(x, y, z, exp);
        }
        return new DispatchResult(new ResultValue.Dec(observed), new ResultValue.Dec(exp));
    }

    private static DispatchResult decNumber(RosettaCase tc, Decimal128 observed, Decimal128 x, Decimal128 y, boolean isMax) {
        Decimal128 exp = RosettaDialect.decodeExpectedDec(tc.resultStr(), tc.source());
        if (tc.source() == Source.INTEL) {
            exp = RosettaIntelNormalize.nanBinary(x, y, exp);
            exp = RosettaIntelNormalize.number(x, y, exp, isMax);
        }
        return new DispatchResult(new ResultValue.Dec(observed), new ResultValue.Dec(exp));
    }

    private static DispatchResult boolResult(RosettaCase tc, boolean observed) {
        return new DispatchResult(
            new ResultValue.BoolVal(observed),
            new ResultValue.BoolVal(tc.resultStr().equals("1")));
    }

    private static DispatchResult intResult(RosettaCase tc, long observed) {
        return new DispatchResult(
            new ResultValue.IntVal(observed),
            new ResultValue.IntVal(parseLongOrMin(tc.resultStr())));
    }

    private static long parseLongOrMin(String s) {
        try {
            return Long.parseLong(s);
        } catch (NumberFormatException e) {
            return Long.MIN_VALUE;
        }
    }

    /// A UInt64-returning arm. Expected values can exceed Long.MAX_VALUE (e.g.
    /// Intel's 2^63 invalid sentinel), so parse UNSIGNED and carry the bit pattern
    /// in the IntVal payload; equality is bit-exact. On an out-of-range/invalid
    /// input our core returns 0 while Intel returns 2^63 -- the sentinel is
    /// implementation-defined, so RosettaCompare's invalid allowance treats the
    /// value as don't-care once the 'i' flag is set.
    private static DispatchResult uintResult(RosettaCase tc, long observed) {
        return new DispatchResult(
            new ResultValue.IntVal(observed),
            new ResultValue.IntVal(parseUnsignedLongOrMin(tc.resultStr())));
    }

    private static long parseUnsignedLongOrMin(String s) {
        try {
            return Long.parseUnsignedLong(RosettaText.trim(s));
        } catch (NumberFormatException e) {
            return Long.MIN_VALUE;
        }
    }

    private static DispatchResult cmpResult(RosettaCase tc, int observed) {
        return new DispatchResult(
            new ResultValue.Cmp(observed),
            new ResultValue.Cmp(parseCmp(tc.resultStr())));
    }

    /// Format ops: `d128_format`'s string, checked against `d128_formatInto`'s bytes
    /// (written at a non-zero offset); a mismatch prefixes "INTO-MISMATCH:" and fails.
    private static DispatchResult formatResult(RosettaCase tc, Decimal128 x, int formatStyle) {
        String text = d128_format(x, formatStyle);
        int off = 3;
        byte[] buf = new byte[off + 64];
        int end = d128_formatInto(buf, off, x, formatStyle);
        String into = new String(buf, off, end - off, StandardCharsets.ISO_8859_1);
        return strResult(tc, into.equals(text) ? text : "INTO-MISMATCH:" + text);
    }

    private static DispatchResult strResult(RosettaCase tc, String observed) {
        return new DispatchResult(
            new ResultValue.Str(observed),
            new ResultValue.Str(tc.resultStr()));
    }

    /// Parse a compare-op result column to a Comparison754 code. dectest spells
    /// it "-1"/"0"/"1" or a NaN form (→ unordered); the dqCanonical file encodes
    /// the result as a #DPD bit pattern, which we decode and classify.
    private static int parseCmp(String s) {
        String t = RosettaText.trim(s);
        if (RosettaText.hasPrefix(t, "#")) {
            Decimal128 d = RosettaDialect.decodeExpectedDec(t, Source.DECTEST);
            if (d128_isNaN(d)) {
                return CMP754_UNORDERED;
            }
            if (d128_isZero(d)) {
                return CMP754_EQ;
            }
            return d128_isSignMinus(d) ? CMP754_LT : CMP754_GT;
        }
        switch (t) {
            case "-1":
                return CMP754_LT;
            case "0":
                return CMP754_EQ;
            case "1":
                return CMP754_GT;
            default:
                return CMP754_UNORDERED;  // any NaN form
        }
    }

    // ----- Dispatch -----

    static DispatchResult run(RosettaCase tc, Context ctx) {
        return switch (tc.canonicalOp()) {

            // Decimal128-returning arithmetic
            case d128_add_ctx -> {
                Decimal128 x = op(tc, ctx, 0);
                Decimal128 y = op(tc, ctx, 1);
                yield decBinary(tc, d128_add_ctx(x, y, ctx), x, y);
            }
            case d128_subtract_ctx -> {
                Decimal128 x = op(tc, ctx, 0);
                Decimal128 y = op(tc, ctx, 1);
                yield decBinary(tc, d128_subtract_ctx(x, y, ctx), x, y);
            }
            case d128_multiply_ctx -> {
                Decimal128 x = op(tc, ctx, 0);
                Decimal128 y = op(tc, ctx, 1);
                yield decBinary(tc, d128_multiply_ctx(x, y, ctx), x, y);
            }
            case d128_divide_ctx -> {
                Decimal128 x = op(tc, ctx, 0);
                Decimal128 y = op(tc, ctx, 1);
                yield decBinary(tc, d128_divide_ctx(x, y, ctx), x, y);
            }
            case d128_fma_ctx -> {
                Decimal128 x = op(tc, ctx, 0);
                Decimal128 y = op(tc, ctx, 1);
                Decimal128 z = op(tc, ctx, 2);
                yield decTernary(tc, d128_fma_ctx(x, y, z, ctx), x, y, z);
            }
            case d128_fms_ctx -> {
                Decimal128 x = op(tc, ctx, 0);
                Decimal128 y = op(tc, ctx, 1);
                Decimal128 z = fmsAddend(op(tc, ctx, 2));
                yield decTernary(tc, d128_fma_ctx(x, y, z, ctx), x, y, z);
            }
            case d128_sqrt_ctx -> decUnary(tc, d128_sqrt_ctx(op(tc, ctx, 0), ctx));

            // Unary predicates → Bool (no ctx; quiet)
            case d128_isFinite -> boolResult(tc, d128_isFinite(op(tc, ctx, 0)));
            case d128_isInf -> boolResult(tc, d128_isInfinite(op(tc, ctx, 0)));
            case d128_isNaN -> boolResult(tc, d128_isNaN(op(tc, ctx, 0)));
            case d128_isQNaN -> boolResult(tc, d128_isQuietNaN(op(tc, ctx, 0)));
            case d128_isNormal -> boolResult(tc, d128_isNormal(op(tc, ctx, 0)));
            case d128_isSignaling -> boolResult(tc, d128_isSignaling(op(tc, ctx, 0)));
            case d128_isSigned -> boolResult(tc, d128_isSignMinus(op(tc, ctx, 0)));
            case d128_isSubnormal -> boolResult(tc, d128_isSubnormal(op(tc, ctx, 0)));
            case d128_isZero -> boolResult(tc, d128_isZero(op(tc, ctx, 0)));

            // Binary compare predicates → Bool (ctx; quiet + signaling)
            case d128_isEqual_ctx -> boolResult(tc, d128_isEqual_ctx(op(tc, ctx, 0), op(tc, ctx, 1), ctx));
            case d128_isNotEqual_ctx -> boolResult(tc, d128_isNotEqual_ctx(op(tc, ctx, 0), op(tc, ctx, 1), ctx));
            case d128_isGreater_ctx -> boolResult(tc, d128_isGreater_ctx(op(tc, ctx, 0), op(tc, ctx, 1), ctx));
            case d128_isGreaterEqual_ctx -> boolResult(tc, d128_isGreaterEqual_ctx(op(tc, ctx, 0), op(tc, ctx, 1), ctx));
            case d128_isGreaterUnordered_ctx ->
                boolResult(tc, d128_isGreaterUnordered_ctx(op(tc, ctx, 0), op(tc, ctx, 1), ctx));
            case d128_isLess_ctx -> boolResult(tc, d128_isLess_ctx(op(tc, ctx, 0), op(tc, ctx, 1), ctx));
            case d128_isLessEqual_ctx -> boolResult(tc, d128_isLessEqual_ctx(op(tc, ctx, 0), op(tc, ctx, 1), ctx));
            case d128_isLessUnordered_ctx ->
                boolResult(tc, d128_isLessUnordered_ctx(op(tc, ctx, 0), op(tc, ctx, 1), ctx));
            case d128_isNotGreater_ctx -> boolResult(tc, d128_isNotGreater_ctx(op(tc, ctx, 0), op(tc, ctx, 1), ctx));
            case d128_isNotLess_ctx -> boolResult(tc, d128_isNotLess_ctx(op(tc, ctx, 0), op(tc, ctx, 1), ctx));
            case d128_isOrdered_ctx -> boolResult(tc, d128_isOrdered_ctx(op(tc, ctx, 0), op(tc, ctx, 1), ctx));
            case d128_isUnordered_ctx -> boolResult(tc, d128_isUnordered_ctx(op(tc, ctx, 0), op(tc, ctx, 1), ctx));
            case d128_isGreaterSignaling_ctx ->
                boolResult(tc, d128_isGreaterSignaling_ctx(op(tc, ctx, 0), op(tc, ctx, 1), ctx));
            case d128_isGreaterEqualSignaling_ctx ->
                boolResult(tc, d128_isGreaterEqualSignaling_ctx(op(tc, ctx, 0), op(tc, ctx, 1), ctx));
            case d128_isGreaterUnorderedSignaling_ctx ->
                boolResult(tc, d128_isGreaterUnorderedSignaling_ctx(op(tc, ctx, 0), op(tc, ctx, 1), ctx));
            case d128_isLessSignaling_ctx ->
                boolResult(tc, d128_isLessSignaling_ctx(op(tc, ctx, 0), op(tc, ctx, 1), ctx));
            case d128_isLessEqualSignaling_ctx ->
                boolResult(tc, d128_isLessEqualSignaling_ctx(op(tc, ctx, 0), op(tc, ctx, 1), ctx));
            case d128_isLessUnorderedSignaling_ctx ->
                boolResult(tc, d128_isLessUnorderedSignaling_ctx(op(tc, ctx, 0), op(tc, ctx, 1), ctx));
            case d128_isNotGreaterSignaling_ctx ->
                boolResult(tc, d128_isNotGreaterSignaling_ctx(op(tc, ctx, 0), op(tc, ctx, 1), ctx));
            case d128_isNotLessSignaling_ctx ->
                boolResult(tc, d128_isNotLessSignaling_ctx(op(tc, ctx, 0), op(tc, ctx, 1), ctx));

            // Total order → Bool (no ctx)
            case d128_totalOrder -> boolResult(tc, d128_isTotallyOrdered(op(tc, ctx, 0), op(tc, ctx, 1)));
            case d128_totalOrderMag -> boolResult(tc, d128_isTotallyOrderedMag(op(tc, ctx, 0), op(tc, ctx, 1)));

            // Compare → Comparison754
            case d128_compare_ctx -> cmpResult(tc, d128_cmp754Quiet_ctx(op(tc, ctx, 0), op(tc, ctx, 1), ctx));
            case d128_compareSignaling_ctx ->
                cmpResult(tc, d128_cmp754Signaling_ctx(op(tc, ctx, 0), op(tc, ctx, 1), ctx));

            // Total-order compare → Int -1/0/1
            case d128_compareTotal -> intResult(tc, (long) d128_cmpTotal(op(tc, ctx, 0), op(tc, ctx, 1)));
            case d128_compareTotalMag -> intResult(tc, (long) d128_cmpTotalMag(op(tc, ctx, 0), op(tc, ctx, 1)));

            // Decimal128-returning unary (no ctx)
            case d128_abs -> decUnary(tc, d128_abs(op(tc, ctx, 0)));
            case d128_copy -> decUnary(tc, d128_copy(op(tc, ctx, 0)));
            case d128_negate -> decUnary(tc, d128_negate(op(tc, ctx, 0)));
            case d128_stripTrailingZeros -> decUnary(tc, d128_stripTrailingZeros(op(tc, ctx, 0), 99));
            case d128_apply_ctx -> decUnary(tc, op(tc, ctx, 0));  // identity round-trip (parse re-encodes)

            // Decimal128-returning binary (no ctx)
            case d128_copySign -> {
                Decimal128 x = op(tc, ctx, 0);
                Decimal128 y = op(tc, ctx, 1);
                yield decBinary(tc, d128_copySign(x, y), x, y);
            }

            // Decimal128-returning unary (ctx / ctxnull)
            case d128_exp_ctx -> decUnary(tc, d128_exp_ctx(op(tc, ctx, 0), ctx));
            case d128_exp10_ctx -> decUnary(tc, d128_exp10_ctx(op(tc, ctx, 0), ctx));
            case d128_log_ctx -> decUnary(tc, d128_log_ctx(op(tc, ctx, 0), ctx));
            case d128_log10_ctx -> decUnary(tc, d128_log10_ctx(op(tc, ctx, 0), ctx));
            case d128_logp1_ctx -> decUnary(tc, d128_logp1_ctx(op(tc, ctx, 0), ctx));
            case d128_log2p1_ctx -> decUnary(tc, d128_log2p1_ctx(op(tc, ctx, 0), ctx));
            case d128_log10p1_ctx -> decUnary(tc, d128_log10p1_ctx(op(tc, ctx, 0), ctx));
            case d128_expm1_ctx -> decUnary(tc, d128_expm1_ctx(op(tc, ctx, 0), ctx));
            case d128_exp10m1_ctx -> decUnary(tc, d128_exp10m1_ctx(op(tc, ctx, 0), ctx));
            case d128_exp2_ctx -> decUnary(tc, d128_exp2_ctx(op(tc, ctx, 0), ctx));
            case d128_exp2m1_ctx -> decUnary(tc, d128_exp2m1_ctx(op(tc, ctx, 0), ctx));
            case d128_log2_ctx -> decUnary(tc, d128_log2_ctx(op(tc, ctx, 0), ctx));
            case d128_rSqrt_ctx -> decUnary(tc, d128_rSqrt_ctx(op(tc, ctx, 0), ctx));
            case d128_logB_ctxnull -> decUnary(tc, d128_logB_ctxnull(op(tc, ctx, 0), ctx));
            case d128_nextUp_ctxnull -> decUnary(tc, d128_nextUp_ctxnull(op(tc, ctx, 0), ctx));
            case d128_nextDown_ctxnull -> decUnary(tc, d128_nextDown_ctxnull(op(tc, ctx, 0), ctx));

            // Round-to-integral → Decimal128 (ctx)
            case d128_roundToIntegralSignalInexact ->
                decUnary(tc, d128_roundToIntegralSignalInexact(op(tc, ctx, 0), ctx));
            case d128_round_integral_nearest_even ->
                decUnary(tc, d128_roundToIntegralTiesToEven_ctx(op(tc, ctx, 0), ctx));
            case d128_round_integral_nearest_away ->
                decUnary(tc, d128_roundToIntegralTiesToAway_ctx(op(tc, ctx, 0), ctx));
            case d128_round_integral_zero ->
                decUnary(tc, d128_roundToIntegralTowardZero_ctx(op(tc, ctx, 0), ctx));
            case d128_round_integral_positive ->
                decUnary(tc, d128_roundToIntegralTowardPositive_ctx(op(tc, ctx, 0), ctx));
            case d128_round_integral_negative ->
                decUnary(tc, d128_roundToIntegralTowardNegative_ctx(op(tc, ctx, 0), ctx));

            // Decimal128-returning binary (ctx)
            case d128_quantize_ctx -> {
                Decimal128 x = op(tc, ctx, 0);
                Decimal128 y = op(tc, ctx, 1);
                yield decBinary(tc, d128_quantize_ctx(x, y, ctx), x, y);
            }
            case d128_remainderNear_ctx -> {
                Decimal128 x = op(tc, ctx, 0);
                Decimal128 y = op(tc, ctx, 1);
                yield decBinary(tc, d128_remainderNear_ctx(x, y, ctx), x, y);
            }
            case d128_remainderTrunc_ctx -> {
                Decimal128 x = op(tc, ctx, 0);
                Decimal128 y = op(tc, ctx, 1);
                yield decBinary(tc, d128_remainderTrunc_ctx(x, y, ctx), x, y);
            }
            case d128_divideInteger_ctx -> {
                Decimal128 x = op(tc, ctx, 0);
                Decimal128 y = op(tc, ctx, 1);
                yield decBinary(tc, d128_divideInteger_ctx(x, y, ctx), x, y);
            }
            case d128_scaleB_ctxnull -> decUnary(tc, d128_scaleB_ctxnull(op(tc, ctx, 0), opInt(tc, 1), ctx));
            case d128_pown_ctx -> decUnary(tc, d128_pown_ctx(op(tc, ctx, 0), opInt(tc, 1), ctx));
            case d128_pow_ctx -> {
                Decimal128 x = op(tc, ctx, 0);
                Decimal128 y = op(tc, ctx, 1);
                yield decBinary(tc, d128_pow_ctx(x, y, ctx), x, y);
            }
            case d128_rootn_ctx -> decUnary(tc, d128_rootn_ctx(op(tc, ctx, 0), opInt(tc, 1), ctx));
            case d128_compound_ctx -> decUnary(tc, d128_compound_ctx(op(tc, ctx, 0), opInt(tc, 1), ctx));
            case d128_hypot_ctx -> {
                Decimal128 x = op(tc, ctx, 0);
                Decimal128 y = op(tc, ctx, 1);
                yield decBinary(tc, d128_hypot_ctx(x, y, ctx), x, y);
            }
            case d128_powr_ctx -> {
                Decimal128 x = op(tc, ctx, 0);
                Decimal128 y = op(tc, ctx, 1);
                yield decBinary(tc, d128_powr_ctx(x, y, ctx), x, y);
            }

            // min/max — *Number forms (number-cohort normalize for Intel)
            case d128_maximumNumber_ctx -> {
                Decimal128 x = op(tc, ctx, 0);
                Decimal128 y = op(tc, ctx, 1);
                yield decNumber(tc, d128_maximumNumber_ctx(x, y, ctx), x, y, true);
            }
            case d128_minimumNumber_ctx -> {
                Decimal128 x = op(tc, ctx, 0);
                Decimal128 y = op(tc, ctx, 1);
                yield decNumber(tc, d128_minimumNumber_ctx(x, y, ctx), x, y, false);
            }
            case d128_maximumMagnitudeNumber_ctx -> {
                Decimal128 x = op(tc, ctx, 0);
                Decimal128 y = op(tc, ctx, 1);
                yield decNumber(tc, d128_maximumMagnitudeNumber_ctx(x, y, ctx), x, y, true);
            }
            case d128_minimumMagnitudeNumber_ctx -> {
                Decimal128 x = op(tc, ctx, 0);
                Decimal128 y = op(tc, ctx, 1);
                yield decNumber(tc, d128_minimumMagnitudeNumber_ctx(x, y, ctx), x, y, false);
            }

            // min/max — propagate (NaN-propagating) forms (native-only coverage)
            case d128_minimum_ctx -> {
                Decimal128 x = op(tc, ctx, 0);
                Decimal128 y = op(tc, ctx, 1);
                yield decBinary(tc, d128_minimum_ctx(x, y, ctx), x, y);
            }
            case d128_maximum_ctx -> {
                Decimal128 x = op(tc, ctx, 0);
                Decimal128 y = op(tc, ctx, 1);
                yield decBinary(tc, d128_maximum_ctx(x, y, ctx), x, y);
            }
            case d128_minimumMagnitude_ctx -> {
                Decimal128 x = op(tc, ctx, 0);
                Decimal128 y = op(tc, ctx, 1);
                yield decBinary(tc, d128_minimumMagnitude_ctx(x, y, ctx), x, y);
            }
            case d128_maximumMagnitude_ctx -> {
                Decimal128 x = op(tc, ctx, 0);
                Decimal128 y = op(tc, ctx, 1);
                yield decBinary(tc, d128_maximumMagnitude_ctx(x, y, ctx), x, y);
            }

            // → Int64 conversions (ctx)
            case d128_to_int64_rnint -> intResult(tc, d128_toInt64TiesToEven_ctxnull(op(tc, ctx, 0), ctx));
            case d128_to_int64_rninta -> intResult(tc, d128_toInt64TiesToAway_ctxnull(op(tc, ctx, 0), ctx));
            case d128_to_int64_ceil -> intResult(tc, d128_toInt64TowardPositive_ctxnull(op(tc, ctx, 0), ctx));
            case d128_to_int64_floor -> intResult(tc, d128_toInt64TowardNegative_ctxnull(op(tc, ctx, 0), ctx));
            case d128_to_int64_int -> intResult(tc, d128_toInt64TowardZero_ctxnull(op(tc, ctx, 0), ctx));
            case d128_to_int64_xrnint -> intResult(tc, d128_toInt64TiesToEvenSignalInexact_ctxnull(op(tc, ctx, 0), ctx));
            case d128_to_int64_xrninta -> intResult(tc, d128_toInt64TiesToAwaySignalInexact_ctxnull(op(tc, ctx, 0), ctx));
            case d128_to_int64_xceil -> intResult(tc, d128_toInt64TowardPositiveSignalInexact_ctxnull(op(tc, ctx, 0), ctx));
            case d128_to_int64_xfloor -> intResult(tc, d128_toInt64TowardNegativeSignalInexact_ctxnull(op(tc, ctx, 0), ctx));
            case d128_to_int64_xint -> intResult(tc, d128_toInt64TowardZeroSignalInexact_ctxnull(op(tc, ctx, 0), ctx));

            // → Int (quantum exponent / class)
            case d128_quantexp -> intResult(tc, (long) d128_quantumInt_ctxnull(op(tc, ctx, 0), ctx));
            case d128_ieeeClass -> {
                // Intel spells the class as its 0..9 code; dectest as a name.
                int cls = d128_ieeeClass(op(tc, ctx, 0));
                yield (tc.source() == Source.DECTEST)
                    ? strResult(tc, dectestClassName(cls))
                    : intResult(tc, (long) cls);
            }

            // → String formatting
            case d128_toString -> formatResult(tc, op(tc, ctx, 0), FORMAT_AUTO);
            case d128_toEngString -> formatResult(tc, op(tc, ctx, 0), FORMAT_ENGINEERING);
            case d128_toExpString -> formatResult(tc, op(tc, ctx, 0), FORMAT_EXPONENTIAL);
            case d128_toRawString -> formatResult(tc, op(tc, ctx, 0), FORMAT_COEFFICIENT_QEXP);
            case d128_toIntelLibbidString -> formatResult(tc, op(tc, ctx, 0), FORMAT_INTEL_LIBBID);

            // sameQuantum → Bool
            case d128_sameQuantum -> boolResult(tc, d128_isSameQuantum(op(tc, ctx, 0), op(tc, ctx, 1)));

            // decimal → unsigned int64: the full directed family, mirroring int64.
            case d128_to_uint64_rnint -> uintResult(tc, d128_toUInt64TiesToEven_ctxnull(op(tc, ctx, 0), ctx));
            case d128_to_uint64_rninta -> uintResult(tc, d128_toUInt64TiesToAway_ctxnull(op(tc, ctx, 0), ctx));
            case d128_to_uint64_ceil -> uintResult(tc, d128_toUInt64TowardPositive_ctxnull(op(tc, ctx, 0), ctx));
            case d128_to_uint64_floor -> uintResult(tc, d128_toUInt64TowardNegative_ctxnull(op(tc, ctx, 0), ctx));
            case d128_to_uint64_int -> uintResult(tc, d128_toUInt64TowardZero_ctxnull(op(tc, ctx, 0), ctx));
            case d128_to_uint64_xrnint -> uintResult(tc, d128_toUInt64TiesToEvenSignalInexact_ctxnull(op(tc, ctx, 0), ctx));
            case d128_to_uint64_xrninta -> uintResult(tc, d128_toUInt64TiesToAwaySignalInexact_ctxnull(op(tc, ctx, 0), ctx));
            case d128_to_uint64_xceil -> uintResult(tc, d128_toUInt64TowardPositiveSignalInexact_ctxnull(op(tc, ctx, 0), ctx));
            case d128_to_uint64_xfloor -> uintResult(tc, d128_toUInt64TowardNegativeSignalInexact_ctxnull(op(tc, ctx, 0), ctx));
            case d128_to_uint64_xint -> uintResult(tc, d128_toUInt64TowardZeroSignalInexact_ctxnull(op(tc, ctx, 0), ctx));

            // Range predicates → Bool (quiet, no flags) + square (unary ctx).
            case d128_fitsInt64 -> boolResult(tc, d128_fitsInt64(op(tc, ctx, 0)));
            case d128_fitsUInt64 -> boolResult(tc, d128_fitsUInt64(op(tc, ctx, 0)));
            case d128_square_ctx -> decUnary(tc, d128_square_ctx(op(tc, ctx, 0), ctx));

            // decimal64 → decimal128 widening decode (exact). The operand is a
            // 16-hex bid64/dpd64 word in brackets, parsed op-specifically (not the
            // generic decimal decode); the result decodes normally.
            case d128_from_bid64 -> decUnary(tc, d128_from_bid64(decode64Hex(tc.operands().get(0))));
            case d128_from_dpd64 -> decUnary(tc, d128_from_dpd64(decode64Hex(tc.operands().get(0))));

            // decimal character sequence → decimal128 (strict parse). The operand is
            // the RAW string — taken verbatim, NOT through the dialect decoder (a
            // failure case is deliberately un-decodable). A `FAIL` result asserts
            // d128_parse rejects it (observed "did it parse" must be false, i.e.
            // expected resultStr != "1"); otherwise the parsed value is compared
            // bitwise against the decoded expected. A null on a success line is an
            // impl error mismatching the expected value; the sNaN0 poison never
            // collides with an authored expected except a literal sNaN (acceptable).
            case d128_parse -> {
                Decimal128 parsed = d128_parse(tc.operands().get(0));
                if (tc.resultStr().equals("FAIL")) {
                    yield boolResult(tc, parsed != null);
                }
                yield decUnary(tc, parsed != null ? parsed : D128_SNAN0);
            }

            // Intel-only conversions (RosettaCoveragePartitionWorkOrder.md Phase 1).
            case d128_fromInt64 -> decUnary(tc, d128_fromInt64(Long.parseLong(tc.operands().get(0))));
            case d128_fromUInt64 -> decUnary(tc, d128_fromUInt64(Long.parseUnsignedLong(tc.operands().get(0))));
            case d128_parse_ctx -> {
                // Rounding parse: rounds to 34 digits in the case's mode, raises
                // flags. A rejected string yields NaN (+ invalid).
                Decimal128 parsed = d128_parse_ctx(tc.operands().get(0), ctx);
                yield decUnary(tc, parsed != null ? parsed : D128_QNAN0);
            }
            case d128_roundToIntegral_ctx -> {
                Decimal128 x = op(tc, ctx, 0);
                yield switch (RosettaRender.round(tc.rounding())) {
                    case ROUND_TOWARD_NEGATIVE -> decUnary(tc, d128_roundToIntegralTowardNegative_ctx(x, ctx));
                    case ROUND_TOWARD_POSITIVE -> decUnary(tc, d128_roundToIntegralTowardPositive_ctx(x, ctx));
                    case ROUND_TOWARD_ZERO -> decUnary(tc, d128_roundToIntegralTowardZero_ctx(x, ctx));
                    case ROUND_TIES_TO_AWAY -> decUnary(tc, d128_roundToIntegralTiesToAway_ctx(x, ctx));
                    case ROUND_TIES_TO_EVEN -> decUnary(tc, d128_roundToIntegralTiesToEven_ctx(x, ctx));
                    default -> decUnary(tc, d128_roundToIntegralSignalInexact(x, ctx));
                };
            }
            case d128_toInt64SignalInexact_ctx -> {
                Decimal128 x = op(tc, ctx, 0);
                yield switch (RosettaRender.round(tc.rounding())) {
                    case ROUND_TOWARD_NEGATIVE -> intResult(tc, d128_toInt64TowardNegativeSignalInexact_ctxnull(x, ctx));
                    case ROUND_TOWARD_POSITIVE -> intResult(tc, d128_toInt64TowardPositiveSignalInexact_ctxnull(x, ctx));
                    case ROUND_TOWARD_ZERO -> intResult(tc, d128_toInt64TowardZeroSignalInexact_ctxnull(x, ctx));
                    case ROUND_TIES_TO_AWAY -> intResult(tc, d128_toInt64TiesToAwaySignalInexact_ctxnull(x, ctx));
                    case ROUND_TIES_TO_EVEN -> intResult(tc, d128_toInt64TiesToEvenSignalInexact_ctxnull(x, ctx));
                    default -> intResult(tc, d128_toInt64SignalInexact_rnd_ctxnull(x, ctx.round, ctx));
                };
            }
        };
    }

    /// dectest's class names, indexed by the IEEE class code (Intel's
    /// bid128_class numbering: 0 sNaN ... 9 +Infinity).
    private static String dectestClassName(int cls) {
        return switch (cls) {
            case 0 -> "sNaN";
            case 1 -> "NaN";
            case 2 -> "-Infinity";
            case 3 -> "-Normal";
            case 4 -> "-Subnormal";
            case 5 -> "-Zero";
            case 6 -> "+Zero";
            case 7 -> "+Subnormal";
            case 8 -> "+Normal";
            case 9 -> "+Infinity";
            default -> "?class " + cls;
        };
    }
}
