// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core.rosetta;

import com.decimal128.java.Decimal128;
import com.decimal128.java.DecimalComparison;
import com.decimal128.java.DecimalContext;
import com.decimal128.java.DecimalFlags;
import com.decimal128.java.DecimalStyle;
import com.decimal128.java.Rounding;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.BiFunction;
import java.util.function.BinaryOperator;
import java.util.function.Predicate;
import java.util.function.ToLongFunction;
import java.util.function.UnaryOperator;

//
// Rosetta — public-wrapper variant.
//
// Drives the SAME corpora (dectest, fptest, Intel) through the public
// `Decimal128` API instead of the package-internal Core. Reuses the neutral
// `RosettaCase` + the existing corpus parsers (copied into this module's test
// set); only the dispatch + comparison differ:
//
//   - operands  -> public construction: Decimal128.fromBid128/fromDpd128 for hex,
//                  ctx.parseOrNaN for dectest decimals (round + flag on parse),
//                  Decimal128.parse elsewhere, + Q/S NaN literals.
//   - operation -> public `Decimal128` methods, flag-tracked via `DecimalContext`.
//   - result    -> compared by rendered string / cohort BID pattern / long /
//                  DecimalComparison; flags via `DecimalFlags`.
//
// This file lives in the `core.rosetta` package (not `wrapper`) so it can reach
// the package-private neutral harness types (RosettaCase, CanonicalOp, the
// parsers, the skip lists); the public wrapper types are imported.
//
// Intel expected values go through the core runner's Intel expectation-normalize
// (NaN payload, min/max Number cohort) by reference before the compare
// (WrapperIntelNormalizeWorkOrder.md WN-1/WN-2), so every Intel line is checked
// exactly. fptest trap-enabled lines are un-wrapped by the core runner's trap
// un-wrap by reference (WrapperSkipParityWorkOrder.md WS-1/WS-2), and every other
// line the core runner checks is checked here too. The only skips are the shared
// dectest/Intel skip lists and ops with no public surface (to_uint64: Java has no
// unsigned), counted, never failed.
//
final class WrapperRosetta {

    private WrapperRosetta() {
    }

    static final class Outcome {
        int passed = 0;
        int failed = 0;
        int skipped = 0;
        final List<String> failures = new ArrayList<>();
        final Map<String, Integer> skipReasons = new HashMap<>();
        /// Every failure, counted by canonical op (not capped).
        final Map<String, Integer> failedByOp = new TreeMap<>();

        void fail(RosettaCase tc) {
            failed += 1;
            failedByOp.merge(tc.canonicalOp().name(), 1, Integer::sum);
        }

        void skip(String reason) {
            skipped += 1;
            skipReasons.merge(reason, 1, Integer::sum);
        }
    }

    // ----- Run -----

    static Outcome run(List<RosettaCase> cases) {
        Outcome out = new Outcome();
        for (RosettaCase tc : cases) {
            evaluate(tc, out);
        }
        return out;
    }

    private static void evaluate(RosettaCase tc, Outcome out) {
        // The shared per-line skips (resources/rosetta/<source>.skip), the same
        // ones the Core harness applies, counted by reason tag.
        String tag = RosettaShared.skipTag(tc);
        if (tag != null) {
            out.skip(tag);
            return;
        }

        Rounding rounding = roundingByName(tc.rounding());
        if (rounding == null) {
            out.skip("rounding:" + tc.rounding());
            return;
        }

        // Operands decode through `ctx.parseOrNaN` (see `decode`): an over-precision
        // literal rounds by `rounding` and raises its parse flags into `ctx`,
        // exactly as the IEEE convertFromDecimalCharacter step would.
        DecimalContext ctx = new DecimalContext(rounding);

        Plan plan = dispatch(tc, ctx, rounding);
        switch (plan) {
            case Plan.Skip s -> out.skip(s.why());
            case Plan.Dec d -> compareDec(tc, d.v(), d.style(), ctx, d.checkFlags(), out);
            case Plan.DecRnd dr -> compareDecRnd(tc, dr.ctxResult(), dr.rndResult(), ctx, dr.checkFlags(), out);
            case Plan.BoolR b -> compareBool(tc, b.v(), ctx, b.checkFlags(), out);
            case Plan.Cmp c -> compareCmp(tc, c.v(), ctx, c.checkFlags(), out);
            case Plan.IntR i -> compareInt(tc, i.v(), ctx, i.checkFlags(), out);
            case Plan.Fail f -> {
                out.fail(tc);
                if (out.failures.size() < 25) {
                    out.failures.add(f.why());
                }
            }
            case Plan.Pass p -> out.passed += 1;
        }
    }

    // ----- Dispatch result -----

    private sealed interface Plan {
        record Dec(Decimal128 v, DecimalStyle style, boolean checkFlags) implements Plan {
        }

        // A rounding-bearing op evaluated through BOTH the `_ctx` (flag-tracking) and
        // the `_rnd` (flag-free, direction-on-`Rounding`) wrapper surfaces. The two
        // must be bit-identical (they forward to the same core body); the `_ctx` result
        // then carries the usual value/flags check against expected.
        record DecRnd(Decimal128 ctxResult, Decimal128 rndResult, boolean checkFlags) implements Plan {
        }

        record BoolR(boolean v, boolean checkFlags) implements Plan {
        }

        record Cmp(DecimalComparison v, boolean checkFlags) implements Plan {
        }

        record IntR(long v, boolean checkFlags) implements Plan {
        }

        record Skip(String why) implements Plan {
        }

        // A hard failure surfaced directly by the harness (no expected-value check):
        // used when the real wrapper predicate method disagrees with the three-way
        // reduction. Mirrors the Swift reference's `case fail(String)`.
        record Fail(String why) implements Plan {
        }

        // An unconditional pass the arm already adjudicated (e.g. parse correctly
        // rejected a malformed string — there is no value/flag column to compare).
        // Mirrors the Swift reference's `case pass`.
        record Pass() implements Plan {
        }
    }

    private record HiLo(long high, long low) {
    }

    // ----- Operand decoding -----

    /**
     * Decode an operand/value string to a `Decimal128`, or `null` to skip a form
     * this MVP cannot express. With a `ctx`, decimal literals parse the IEEE way
     * (`parseOrNaN`); without one (result/expected decoding) the parse is
     * context-free.
     */
    private static Decimal128 decode(String s, DecimalContext ctx) {
        if (s.equals("Q")) {
            return Decimal128.NAN;
        }
        if (s.equals("S")) {
            return Decimal128.SIGNALING_NAN;
        }
        if (s.startsWith("#")) {                       // dectest DPD-hex operand
            HiLo hl = hexToHiLo(s.substring(1));
            return hl == null ? null : Decimal128.fromDpd128(hl.high(), hl.low());
        }
        if (s.startsWith("[")) {                       // Intel BID-hex operand
            HiLo hl = bidHexToHiLo(s);
            return hl == null ? null : Decimal128.fromBid128(hl.high(), hl.low());
        }
        String t = stripQuotes(s);
        return ctx != null ? ctx.parseOrNaN(t) : Decimal128.parseOrNaN(t);
    }

    private static Decimal128 decode(String s) {
        return decode(s, null);
    }

    /** Parse up to 32 hex digits (no prefix) to a (hi64, lo64) `long` pair. */
    private static HiLo hexToHiLo(String hex) {
        if (hex.isEmpty() || hex.length() > 32) {
            return null;
        }
        String padded = padLeft(hex, 32);
        Long hi = parseUHex(padded.substring(0, 16));
        Long lo = parseUHex(padded.substring(16, 32));
        if (hi == null || lo == null) {
            return null;
        }
        return new HiLo(hi, lo);
    }

    /**
     * Parse Intel's bracketed BID form — `[hi,lo]` (two 16-hex words) or
     * `[hex32]` (one ≤32-hex value) — to a (hi64, lo64) `long` pair.
     */
    private static HiLo bidHexToHiLo(String s) {
        if (!(s.startsWith("[") && s.endsWith("]"))) {
            return null;
        }
        String[] parts = s.substring(1, s.length() - 1).split(",", -1);
        if (parts.length == 2) {
            Long hi = parseUHex(parts[0]);
            Long lo = parseUHex(parts[1]);
            if (hi == null || lo == null) {
                return null;
            }
            return new HiLo(hi, lo);
        }
        if (parts.length == 1) {
            return hexToHiLo(parts[0]);
        }
        return null;
    }

    private static Long parseUHex(String s) {
        if (s.isEmpty() || s.length() > 16) {
            return null;
        }
        try {
            return Long.parseUnsignedLong(s, 16);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String padLeft(String s, int width) {
        if (s.length() >= width) {
            return s;
        }
        StringBuilder sb = new StringBuilder();
        for (int i = s.length(); i < width; i++) {
            sb.append('0');
        }
        return sb.append(s).toString();
    }

    private static String stripQuotes(String s) {
        if (s.length() >= 2 && s.startsWith("'") && s.endsWith("'")) {
            return s.substring(1, s.length() - 1);
        }
        return s;
    }

    // ----- The op switch (public API only) -----

    private static Plan dispatch(RosettaCase tc, DecimalContext ctx, Rounding rnd) {
        CanonicalOp op = tc.canonicalOp();

        // Binary arithmetic (flag-tracked) — modifier-as-receiver: the context is
        // the receiver, operands are parameters (WrapperLayer.md §11).
        if (op == CanonicalOp.d128_add_ctx) {
            return bin(tc, ctx, (a, b) -> ctx.add(a, b));
        }
        if (op == CanonicalOp.d128_subtract_ctx) {
            return bin(tc, ctx, (a, b) -> ctx.subtract(a, b));
        }
        if (op == CanonicalOp.d128_multiply_ctx) {
            return bin(tc, ctx, (a, b) -> ctx.multiply(a, b));
        }
        if (op == CanonicalOp.d128_divide_ctx) {
            return bin(tc, ctx, (a, b) -> ctx.divide(a, b));
        }

        // Ternary FMA: corpus order is fma(a, b, c) = a*b + c. Cross-checked through
        // the `_rnd` surface (`Rounding.fma`) as well as `_ctx`.
        if (op == CanonicalOp.d128_fma_ctx) {
            Decimal128 a = decode(opAt(tc, 0), pctx(tc, ctx));
            Decimal128 b = decode(opAt(tc, 1), pctx(tc, ctx));
            Decimal128 c = decode(opAt(tc, 2), pctx(tc, ctx));
            if (a == null || b == null || c == null) {
                return new Plan.Skip("operand-form");
            }
            return new Plan.DecRnd(ctx.fma(a, b, c), rnd.fma(a, b, c), true);
        }
        // Cairo `*-` (a*b - c), test-only: composed from the public fma with -c,
        // except that a NaN c propagates unchanged (CairoVectorsWorkOrder.md C-4,
        // D-1 (a)). Cross-checked through `_rnd` as the fma arm is.
        if (op == CanonicalOp.d128_fms_ctx) {
            Decimal128 a = decode(opAt(tc, 0), pctx(tc, ctx));
            Decimal128 b = decode(opAt(tc, 1), pctx(tc, ctx));
            Decimal128 c = decode(opAt(tc, 2), pctx(tc, ctx));
            if (a == null || b == null || c == null) {
                return new Plan.Skip("operand-form");
            }
            Decimal128 nc = c.isNaN() ? c : c.negate();
            return new Plan.DecRnd(ctx.fma(a, b, nc), rnd.fma(a, b, nc), true);
        }

        // Unary math (flag-tracked `_ctx`, cross-checked against `_rnd`).
        if (op == CanonicalOp.d128_sqrt_ctx) {
            return unRnd(tc, ctx, x -> ctx.sqrt(x), x -> rnd.sqrt(x));
        }
        if (op == CanonicalOp.d128_exp_ctx) {
            return unRnd(tc, ctx, x -> ctx.exp(x), x -> rnd.exp(x));
        }
        if (op == CanonicalOp.d128_exp10_ctx) {
            return unRnd(tc, ctx, x -> ctx.exp10(x), x -> rnd.exp10(x));
        }
        if (op == CanonicalOp.d128_log_ctx) {
            return unRnd(tc, ctx, x -> ctx.log(x), x -> rnd.log(x));
        }
        if (op == CanonicalOp.d128_log10_ctx) {
            return unRnd(tc, ctx, x -> ctx.log10(x), x -> rnd.log10(x));
        }
        if (op == CanonicalOp.d128_logp1_ctx) {
            return unRnd(tc, ctx, x -> ctx.logp1(x), x -> rnd.logp1(x));
        }
        if (op == CanonicalOp.d128_log2p1_ctx) {
            return unRnd(tc, ctx, x -> ctx.log2p1(x), x -> rnd.log2p1(x));
        }
        if (op == CanonicalOp.d128_log10p1_ctx) {
            return unRnd(tc, ctx, x -> ctx.log10p1(x), x -> rnd.log10p1(x));
        }
        if (op == CanonicalOp.d128_expm1_ctx) {
            return unRnd(tc, ctx, x -> ctx.expm1(x), x -> rnd.expm1(x));
        }
        if (op == CanonicalOp.d128_exp10m1_ctx) {
            return unRnd(tc, ctx, x -> ctx.exp10m1(x), x -> rnd.exp10m1(x));
        }
        if (op == CanonicalOp.d128_exp2_ctx) {
            return unRnd(tc, ctx, x -> ctx.exp2(x), x -> rnd.exp2(x));
        }
        if (op == CanonicalOp.d128_exp2m1_ctx) {
            return unRnd(tc, ctx, x -> ctx.exp2m1(x), x -> rnd.exp2m1(x));
        }
        if (op == CanonicalOp.d128_log2_ctx) {
            return unRnd(tc, ctx, x -> ctx.log2(x), x -> rnd.log2(x));
        }
        if (op == CanonicalOp.d128_rSqrt_ctx) {
            return unRnd(tc, ctx, x -> ctx.rSqrt(x), x -> rnd.rSqrt(x));
        }

        // Round-to-integral (flag-tracked on the context, then the quiet directed
        // forms on the Rounding direction).
        if (op == CanonicalOp.d128_roundToIntegralSignalInexact) {
            return un(tc, ctx, x -> ctx.roundToIntegral(x));
        }
        if (op == CanonicalOp.d128_round_integral_nearest_even) {
            return un(tc, ctx, false, x -> Rounding.TIES_TO_EVEN.roundToIntegral(x));
        }
        if (op == CanonicalOp.d128_round_integral_nearest_away) {
            return un(tc, ctx, false, x -> Rounding.TIES_TO_AWAY.roundToIntegral(x));
        }
        if (op == CanonicalOp.d128_round_integral_zero) {
            return un(tc, ctx, false, x -> Rounding.TOWARD_ZERO.roundToIntegral(x));
        }
        if (op == CanonicalOp.d128_round_integral_positive) {
            return un(tc, ctx, false, x -> Rounding.TOWARD_POSITIVE.roundToIntegral(x));
        }
        if (op == CanonicalOp.d128_round_integral_negative) {
            return un(tc, ctx, false, x -> Rounding.TOWARD_NEGATIVE.roundToIntegral(x));
        }

        // Remainder / integer division (flag-tracked).
        if (op == CanonicalOp.d128_remainderNear_ctx) {
            return bin(tc, ctx, true, (a, b) -> ctx.remainderNear(a, b));
        }
        if (op == CanonicalOp.d128_remainderTrunc_ctx) {
            return bin(tc, ctx, true, (a, b) -> ctx.remainderTrunc(a, b));
        }
        if (op == CanonicalOp.d128_divideInteger_ctx) {
            return bin(tc, ctx, true, (a, b) -> ctx.divideToIntegralValue(a, b));
        }

        // min/max propagating forms (NaN-propagating, flag-tracked).
        if (op == CanonicalOp.d128_minimum_ctx) {
            return bin(tc, ctx, true, (a, b) -> ctx.minimum(a, b));
        }
        if (op == CanonicalOp.d128_maximum_ctx) {
            return bin(tc, ctx, true, (a, b) -> ctx.maximum(a, b));
        }
        if (op == CanonicalOp.d128_minimumMagnitude_ctx) {
            return bin(tc, ctx, true, (a, b) -> ctx.minimumMagnitude(a, b));
        }
        if (op == CanonicalOp.d128_maximumMagnitude_ctx) {
            return bin(tc, ctx, true, (a, b) -> ctx.maximumMagnitude(a, b));
        }

        // min/max "Number" forms (NaN-ignoring, flag-tracked).
        if (op == CanonicalOp.d128_minimumNumber_ctx) {
            return bin(tc, ctx, true, (a, b) -> ctx.minimumNumber(a, b));
        }
        if (op == CanonicalOp.d128_maximumNumber_ctx) {
            return bin(tc, ctx, true, (a, b) -> ctx.maximumNumber(a, b));
        }
        if (op == CanonicalOp.d128_minimumMagnitudeNumber_ctx) {
            return bin(tc, ctx, true, (a, b) -> ctx.minimumMagnitudeNumber(a, b));
        }
        if (op == CanonicalOp.d128_maximumMagnitudeNumber_ctx) {
            return bin(tc, ctx, true, (a, b) -> ctx.maximumMagnitudeNumber(a, b));
        }

        // stripTrailingZeros (quiet) and logB (flag-tracked).
        if (op == CanonicalOp.d128_stripTrailingZeros) {
            return un(tc, ctx, false, Decimal128::stripTrailingZeros);
        }
        if (op == CanonicalOp.d128_logB_ctxnull) {
            return un(tc, ctx, true, x -> ctx.logB(x));
        }

        // Classification (Int code) and quantum exponent (Int).
        if (op == CanonicalOp.d128_ieeeClass) {
            Decimal128 x = decode(opAt(tc, 0), pctx(tc, ctx));
            if (x == null) {
                return new Plan.Skip("operand-form");
            }
            if (tc.source() == Source.DECTEST) {
                // dectest spells the class as a name ("+Normal", "sNaN", ...).
                String got = dectestClassName(x.decimalClass().code);
                return got.equals(tc.resultStr()) ? new Plan.Pass()
                        : new Plan.Fail("class: got " + got + " want " + tc.resultStr());
            }
            return new Plan.IntR(x.decimalClass().code, false);
        }
        if (op == CanonicalOp.d128_quantexp) {
            Decimal128 x = decode(opAt(tc, 0), pctx(tc, ctx));
            if (x == null) {
                return new Plan.Skip("operand-form");
            }
            return new Plan.IntR(ctx.quantumExponent(x), true);
        }

        // Convert to Int64 — 5 directions × {quiet, signal-inexact}. Each op fixes
        // the direction; with flags wanted, that is a context whose rounding is that
        // direction (modifier-as-receiver — no rounding parameter, §11.2.3).
        if (op == CanonicalOp.d128_to_int64_rnint) {
            ctx.setRounding(Rounding.TIES_TO_EVEN);
            return intOp(tc, ctx, x -> ctx.toInt64(x));
        }
        if (op == CanonicalOp.d128_to_int64_rninta) {
            ctx.setRounding(Rounding.TIES_TO_AWAY);
            return intOp(tc, ctx, x -> ctx.toInt64(x));
        }
        if (op == CanonicalOp.d128_to_int64_ceil) {
            ctx.setRounding(Rounding.TOWARD_POSITIVE);
            return intOp(tc, ctx, x -> ctx.toInt64(x));
        }
        if (op == CanonicalOp.d128_to_int64_floor) {
            ctx.setRounding(Rounding.TOWARD_NEGATIVE);
            return intOp(tc, ctx, x -> ctx.toInt64(x));
        }
        if (op == CanonicalOp.d128_to_int64_int) {
            ctx.setRounding(Rounding.TOWARD_ZERO);
            return intOp(tc, ctx, x -> ctx.toInt64(x));
        }
        if (op == CanonicalOp.d128_to_int64_xrnint) {
            ctx.setRounding(Rounding.TIES_TO_EVEN);
            return intOp(tc, ctx, x -> ctx.toInt64SignalingInexact(x));
        }
        if (op == CanonicalOp.d128_to_int64_xrninta) {
            ctx.setRounding(Rounding.TIES_TO_AWAY);
            return intOp(tc, ctx, x -> ctx.toInt64SignalingInexact(x));
        }
        if (op == CanonicalOp.d128_to_int64_xceil) {
            ctx.setRounding(Rounding.TOWARD_POSITIVE);
            return intOp(tc, ctx, x -> ctx.toInt64SignalingInexact(x));
        }
        if (op == CanonicalOp.d128_to_int64_xfloor) {
            ctx.setRounding(Rounding.TOWARD_NEGATIVE);
            return intOp(tc, ctx, x -> ctx.toInt64SignalingInexact(x));
        }
        if (op == CanonicalOp.d128_to_int64_xint) {
            ctx.setRounding(Rounding.TOWARD_ZERO);
            return intOp(tc, ctx, x -> ctx.toInt64SignalingInexact(x));
        }

        // Quantum.
        if (op == CanonicalOp.d128_quantize_ctx) {
            return bin(tc, ctx, true, (a, b) -> ctx.quantized(a, b));
        }
        if (op == CanonicalOp.d128_sameQuantum) {
            Decimal128 x = decode(opAt(tc, 0), pctx(tc, ctx));
            Decimal128 y = decode(opAt(tc, 1), pctx(tc, ctx));
            if (x == null || y == null) {
                return new Plan.Skip("operand-form");
            }
            return new Plan.BoolR(x.hasSameQuantum(y), false);
        }
        if (op == CanonicalOp.d128_scaleB_ctxnull) {
            Decimal128 x = decode(opAt(tc, 0), pctx(tc, ctx));
            // Clamped to int: Intel's scalbln passes n up to +-2^63; every |n|
            // beyond ~12,300 already overflows/underflows, so the result is the same.
            Integer n = parseClampedInt(stripQuotes(opAt(tc, 1)));
            if (x == null || n == null) {
                return new Plan.Skip("operand-form");
            }
            return new Plan.Dec(ctx.scaleB(x, n), DecimalStyle.AUTOMATIC, true);
        }
        if (op == CanonicalOp.d128_pown_ctx) {
            Decimal128 x = decode(opAt(tc, 0), pctx(tc, ctx));
            Integer n = parseInt(stripQuotes(opAt(tc, 1)));
            if (x == null || n == null) {
                return new Plan.Skip("operand-form");
            }
            return new Plan.DecRnd(ctx.pown(x, n), rnd.pown(x, n), true);
        }
        if (op == CanonicalOp.d128_pow_ctx) {
            Decimal128 x = decode(opAt(tc, 0), pctx(tc, ctx));
            Decimal128 y = decode(opAt(tc, 1), pctx(tc, ctx));
            if (x == null || y == null) {
                return new Plan.Skip("operand-form");
            }
            return new Plan.DecRnd(ctx.pow(x, y), rnd.pow(x, y), true);
        }
        if (op == CanonicalOp.d128_powr_ctx) {
            Decimal128 x = decode(opAt(tc, 0), pctx(tc, ctx));
            Decimal128 y = decode(opAt(tc, 1), pctx(tc, ctx));
            if (x == null || y == null) {
                return new Plan.Skip("operand-form");
            }
            return new Plan.DecRnd(ctx.powr(x, y), rnd.powr(x, y), true);
        }
        if (op == CanonicalOp.d128_hypot_ctx) {
            Decimal128 x = decode(opAt(tc, 0), pctx(tc, ctx));
            Decimal128 y = decode(opAt(tc, 1), pctx(tc, ctx));
            if (x == null || y == null) {
                return new Plan.Skip("operand-form");
            }
            return new Plan.DecRnd(ctx.hypot(x, y), rnd.hypot(x, y), true);
        }
        if (op == CanonicalOp.d128_rootn_ctx) {
            Decimal128 x = decode(opAt(tc, 0), pctx(tc, ctx));
            Integer n = parseInt(stripQuotes(opAt(tc, 1)));
            if (x == null || n == null) {
                return new Plan.Skip("operand-form");
            }
            return new Plan.DecRnd(ctx.rootn(x, n), rnd.rootn(x, n), true);
        }
        if (op == CanonicalOp.d128_compound_ctx) {
            Decimal128 x = decode(opAt(tc, 0), pctx(tc, ctx));
            Integer n = parseInt(stripQuotes(opAt(tc, 1)));
            if (x == null || n == null) {
                return new Plan.Skip("operand-form");
            }
            return new Plan.DecRnd(ctx.compound(x, n), rnd.compound(x, n), true);
        }

        // Range predicate (no flags) via the public range guard. Only the signed
        // form is exposed; the unsigned range guard has no public method, so its
        // native lines are a `java:wrapper` entry in resources/rosetta/runner.exclude
        // and never reach this dispatch.
        if (op == CanonicalOp.d128_fitsInt64) {
            return pred(tc, ctx, Decimal128::fitsInLong);
        }

        // square (x*x, single rounding) — flag-tracked `_ctx` cross-checked against
        // the flag-free `_rnd` surface (`Rounding.square`), like the other math ops.
        if (op == CanonicalOp.d128_square_ctx) {
            return unRnd(tc, ctx, x -> ctx.square(x), x -> rnd.square(x));
        }

        // decimal64 → decimal128 widening decode (exact, no flags) via the public
        // static decode methods. The operand is a 16-hex bid64/dpd64 word, parsed
        // op-specifically (NOT the generic decode(), which treats `[...]` as a
        // bid128 word); the [32-hex]/integer result compares the usual way.
        if (op == CanonicalOp.d128_from_bid64) {
            return new Plan.Dec(Decimal128.fromBid64(decode64Hex(opAt(tc, 0))), DecimalStyle.AUTOMATIC, false);
        }
        if (op == CanonicalOp.d128_from_dpd64) {
            return new Plan.Dec(Decimal128.fromDpd64(decode64Hex(opAt(tc, 0))), DecimalStyle.AUTOMATIC, false);
        }

        // Strict parse (decimal character sequence → Decimal128) through the public
        // failable `Decimal128.parse` (returns null on malformed). Native-only; the
        // operand is the RAW string (NOT the generic decode). A `FAIL` result asserts
        // parse returns null — routed to an unconditional Pass (the generic bool
        // comparator maps "FAIL"→skip, so it must not go through compareBool).
        // Intel-only conversions (RosettaCoveragePartitionWorkOrder.md Phase 1).
        // Integer operands are raw decimal strings, not the generic decode.
        if (op == CanonicalOp.d128_fromInt64) {
            return new Plan.Dec(new Decimal128(Long.parseLong(opAt(tc, 0))), DecimalStyle.AUTOMATIC, false);
        }
        if (op == CanonicalOp.d128_fromUInt64) {
            // No unsigned constructor; the public static factory on Decimal128.
            return new Plan.Dec(Decimal128.d128_fromUInt64(Long.parseUnsignedLong(opAt(tc, 0))),
                    DecimalStyle.AUTOMATIC, false);
        }
        // Rounding parse: the context's direction, flags into the context.
        if (op == CanonicalOp.d128_parse_ctx) {
            return new Plan.Dec(ctx.parseOrNaN(opAt(tc, 0)), DecimalStyle.AUTOMATIC, true);
        }
        // Quiet round-to-integral in the case's direction. The public quiet form
        // lives on Rounding and is flag-free, so only the value is checked.
        if (op == CanonicalOp.d128_roundToIntegral_ctx) {
            return un(tc, ctx, false, x -> rnd.roundToIntegral(x));
        }
        // Convert to Int64, signaling inexact, in the case's direction (the
        // context already carries it).
        if (op == CanonicalOp.d128_toInt64SignalInexact_ctx) {
            return intOp(tc, ctx, x -> ctx.toInt64SignalingInexact(x));
        }

        if (op == CanonicalOp.d128_parse) {
            Decimal128 parsed = Decimal128.parse(opAt(tc, 0));
            if (tc.resultStr().equals("FAIL")) {
                return parsed == null ? new Plan.Pass()
                        : new Plan.Fail("d128_parse: '" + opAt(tc, 0) + "' should have failed to parse");
            }
            if (parsed == null) {
                return new Plan.Fail("d128_parse: '" + opAt(tc, 0) + "' unexpectedly failed to parse");
            }
            return new Plan.Dec(parsed, DecimalStyle.AUTOMATIC, false);
        }

        // Bit-level magnitude/negate — exactly the core's d128_abs/d128_negate. The
        // cases where these diverge from GDAS computational abs/minus are obsolete-
        // style and live in the shared resources/rosetta/dectest.skip, applied above.
        if (op == CanonicalOp.d128_abs) {
            return un(tc, ctx, false, Decimal128::abs);
        }
        if (op == CanonicalOp.d128_negate) {
            return un(tc, ctx, false, Decimal128::negate);
        }
        if (op == CanonicalOp.d128_copy) {
            return un(tc, ctx, false, x -> x);
        }
        // GDAS `apply` (round-to-context) is modelled as identity, as in the Core
        // harness: the rounding/flagging happens at parse time.
        if (op == CanonicalOp.d128_apply_ctx) {
            return un(tc, ctx, false, x -> x);
        }
        if (op == CanonicalOp.d128_nextUp_ctxnull) {
            return un(tc, ctx, false, Decimal128::nextUp);
        }
        if (op == CanonicalOp.d128_nextDown_ctxnull) {
            return un(tc, ctx, false, Decimal128::nextDown);
        }
        if (op == CanonicalOp.d128_copySign) {
            // copysign(x, y): magnitude of x, sign of y.
            Decimal128 x = decode(opAt(tc, 0), pctx(tc, ctx));
            Decimal128 y = decode(opAt(tc, 1), pctx(tc, ctx));
            if (x == null || y == null) {
                return new Plan.Skip("operand-form");
            }
            return new Plan.Dec(x.copySign(y), DecimalStyle.AUTOMATIC, false);
        }

        // Classification predicates (no flags).
        if (op == CanonicalOp.d128_isFinite) {
            return pred(tc, ctx, Decimal128::isFinite);
        }
        if (op == CanonicalOp.d128_isInf) {
            return pred(tc, ctx, Decimal128::isInfinite);
        }
        if (op == CanonicalOp.d128_isNaN) {
            return pred(tc, ctx, Decimal128::isNaN);
        }
        if (op == CanonicalOp.d128_isQNaN) {
            return pred(tc, ctx, x -> x.isNaN() && !x.isSignalingNaN());
        }
        if (op == CanonicalOp.d128_isSignaling) {
            return pred(tc, ctx, Decimal128::isSignalingNaN);
        }
        if (op == CanonicalOp.d128_isNormal) {
            return pred(tc, ctx, Decimal128::isNormal);
        }
        if (op == CanonicalOp.d128_isSubnormal) {
            return pred(tc, ctx, Decimal128::isSubnormal);
        }
        if (op == CanonicalOp.d128_isZero) {
            return pred(tc, ctx, Decimal128::isZero);
        }
        if (op == CanonicalOp.d128_isSigned) {
            return pred(tc, ctx, Decimal128::isNegative);
        }

        // Total order (no flags).
        if (op == CanonicalOp.d128_totalOrder) {
            Decimal128 x = decode(opAt(tc, 0), pctx(tc, ctx));
            Decimal128 y = decode(opAt(tc, 1), pctx(tc, ctx));
            if (x == null || y == null) {
                return new Plan.Skip("operand-form");
            }
            return new Plan.BoolR(x.isTotallyOrderedBelowOrEqualTo(y), false);
        }
        if (op == CanonicalOp.d128_totalOrderMag) {
            Decimal128 x = decode(opAt(tc, 0), pctx(tc, ctx));
            Decimal128 y = decode(opAt(tc, 1), pctx(tc, ctx));
            if (x == null || y == null) {
                return new Plan.Skip("operand-form");
            }
            return new Plan.BoolR(x.isTotallyOrderedByMagnitudeBelowOrEqualTo(y), false);
        }

        // IEEE comparison predicates (bool), derived from the three-way result.
        if (isQuietPredicateOp(op)) {
            return predCmp(tc, false, ctx);
        }
        if (isSignalingPredicateOp(op)) {
            return predCmp(tc, true, ctx);
        }

        // Three-way comparisons → DecimalComparison.
        if (op == CanonicalOp.d128_compare_ctx) {
            return cmp(tc, ctx, true, (a, b) -> ctx.comparePartial(a, b));
        }
        if (op == CanonicalOp.d128_compareSignaling_ctx) {
            return cmp(tc, ctx, true, (a, b) -> ctx.comparePartialSignaling(a, b));
        }
        if (op == CanonicalOp.d128_compareTotal) {
            return cmp(tc, ctx, false, Decimal128::totalOrdering);
        }
        if (op == CanonicalOp.d128_compareTotalMag) {
            return cmp(tc, ctx, false, Decimal128::totalMagnitudeOrdering);
        }

        // Formatting. The operand decode (parseOrNaN) already rounds an over-precision
        // literal and raises its flags into `ctx`, so these check flags too.
        if (op == CanonicalOp.d128_toString || op == CanonicalOp.d128_toEngString
                || op == CanonicalOp.d128_toExpString || op == CanonicalOp.d128_toRawString
                || op == CanonicalOp.d128_toIntelLibbidString) {
            DecimalStyle style = switch (op) {
                case d128_toEngString -> DecimalStyle.ENGINEERING;
                case d128_toExpString -> DecimalStyle.EXPONENTIAL;
                case d128_toRawString -> DecimalStyle.COEFFICIENT_EXPONENT;
                case d128_toIntelLibbidString -> DecimalStyle.INTEL_LIBBID;
                default -> DecimalStyle.AUTOMATIC;
            };
            return un(tc, ctx, true, style, x -> x);
        }

        return new Plan.Skip("op:" + op.name());
    }

    // ----- Dispatch helpers -----

    /**
     * The parse context for operands: only dectest follows GDAS
     * convertFromDecimalCharacter (round + flag on parse). Intel/fptest operands
     * use their source's own parse semantics, so they decode context-free.
     */
    private static DecimalContext pctx(RosettaCase tc, DecimalContext ctx) {
        return tc.source() == Source.DECTEST ? ctx : null;
    }

    private static String opAt(RosettaCase tc, int i) {
        return i < tc.operands().size() ? tc.operands().get(i) : "";
    }

    /**
     * Parse a decimal64 operand written as a 16-hex word (optionally bracketed,
     * "[XXXXXXXXXXXXXXXX]") to its raw 64-bit value — op-specific, NOT the generic
     * `decode()` (which treats `[...]` as a bid128 word).
     */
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

    /// `formatInto` writes `expected` at a non-zero offset, both with 64 bytes of room
    /// (direct core path) and into a buffer exactly the text's size (scratch-and-copy
    /// path); a buffer one byte short throws IndexOutOfBoundsException and is untouched.
    private static boolean formatIntoMatches(Decimal128 x, DecimalStyle style, String expected) {
        byte[] want = expected.getBytes(StandardCharsets.ISO_8859_1);
        int off = 5;
        byte[] roomy = new byte[off + 64];
        int end = x.formatInto(style, roomy, off);
        if (end != off + want.length || !Arrays.equals(roomy, off, end, want, 0, want.length)) {
            return false;
        }
        byte[] exact = new byte[off + want.length];
        end = x.formatInto(style, exact, off);
        if (end != exact.length || !Arrays.equals(exact, off, end, want, 0, want.length)) {
            return false;
        }
        byte[] tight = new byte[off + want.length - 1];
        try {
            x.formatInto(style, tight, off);
            return false;
        } catch (IndexOutOfBoundsException expectedThrow) {
            return Arrays.equals(tight, new byte[tight.length]);
        }
    }

    private static boolean isFormatOp(CanonicalOp op) {
        return op == CanonicalOp.d128_toString || op == CanonicalOp.d128_toEngString
                || op == CanonicalOp.d128_toExpString || op == CanonicalOp.d128_toRawString
                || op == CanonicalOp.d128_toIntelLibbidString;
    }

    /// The case's operands decoded as the dispatch decodes Intel operands
    /// (context-free), for the Intel expectation-normalize.
    private static List<Decimal128> intelOperands(RosettaCase tc) {
        List<Decimal128> out = new ArrayList<>();
        int i = 0;
        while (i < tc.operands().size()) {
            Decimal128 v = decode(opAt(tc, i));
            if (v == null) {
                return null;
            }
            out.add(v);
            i += 1;
        }
        return out;
    }

    private static Plan un(RosettaCase tc, DecimalContext ctx, UnaryOperator<Decimal128> body) {
        return un(tc, ctx, true, DecimalStyle.AUTOMATIC, body);
    }

    private static Plan un(RosettaCase tc, DecimalContext ctx, boolean checkFlags, UnaryOperator<Decimal128> body) {
        return un(tc, ctx, checkFlags, DecimalStyle.AUTOMATIC, body);
    }

    private static Plan un(RosettaCase tc, DecimalContext ctx, boolean checkFlags, DecimalStyle style,
            UnaryOperator<Decimal128> body) {
        Decimal128 x = decode(opAt(tc, 0), pctx(tc, ctx));
        if (x == null) {
            return new Plan.Skip("operand-form");
        }
        return new Plan.Dec(body.apply(x), style, checkFlags);
    }

    /**
     * A unary op evaluated through both wrapper surfaces: `_ctx` (flag-tracking) and
     * `_rnd` (flag-free, direction on `Rounding`). The two results must be
     * bit-identical; the `_ctx` result carries the value/flags check.
     */
    private static Plan unRnd(RosettaCase tc, DecimalContext ctx, UnaryOperator<Decimal128> body,
            UnaryOperator<Decimal128> rndBody) {
        Decimal128 x = decode(opAt(tc, 0), pctx(tc, ctx));
        if (x == null) {
            return new Plan.Skip("operand-form");
        }
        return new Plan.DecRnd(body.apply(x), rndBody.apply(x), true);
    }

    private static Plan bin(RosettaCase tc, DecimalContext ctx, BinaryOperator<Decimal128> body) {
        return bin(tc, ctx, true, body);
    }

    private static Plan bin(RosettaCase tc, DecimalContext ctx, boolean checkFlags, BinaryOperator<Decimal128> body) {
        Decimal128 x = decode(opAt(tc, 0), pctx(tc, ctx));
        Decimal128 y = decode(opAt(tc, 1), pctx(tc, ctx));
        if (x == null || y == null) {
            return new Plan.Skip("operand-form");
        }
        return new Plan.Dec(body.apply(x, y), DecimalStyle.AUTOMATIC, checkFlags);
    }

    private static Plan pred(RosettaCase tc, DecimalContext ctx, Predicate<Decimal128> body) {
        Decimal128 x = decode(opAt(tc, 0), pctx(tc, ctx));
        if (x == null) {
            return new Plan.Skip("operand-form");
        }
        return new Plan.BoolR(body.test(x), false);
    }

    /**
     * Evaluate an IEEE comparison predicate two ways and cross-check them:
     *
     *   1. `derived` — reduced from the three-way `comparePartial`/`comparePartialSignaling`
     *      result exactly as before. The three-way call is ALSO the flag source and
     *      must run so `ctx` accumulates the invalid/etc. flags checked downstream.
     *   2. `actual` — the REAL public wrapper predicate method for this op (quiet
     *      methods on the value type, signaling methods on the context). Signaling
     *      methods raise into `ctx` alongside the three-way call; invalid is
     *      idempotent, so double-raising is harmless.
     *
     * If they disagree, that is a hard harness failure. Otherwise the bool plan runs
     * the usual value+flags check against the REAL method's result.
     */
    private static Plan predCmp(RosettaCase tc, boolean signaling, DecimalContext ctx) {
        Decimal128 x = decode(opAt(tc, 0), pctx(tc, ctx));
        Decimal128 y = decode(opAt(tc, 1), pctx(tc, ctx));
        if (x == null || y == null) {
            return new Plan.Skip("operand-form");
        }
        CanonicalOp op = tc.canonicalOp();
        DecimalComparison c = signaling ? ctx.comparePartialSignaling(x, y) : ctx.comparePartial(x, y);
        boolean derived = predicateBool(c, op);
        boolean actual = signaling ? signalingPredicate(op, ctx, x, y) : quietPredicate(op, x, y);
        if (actual != derived) {
            return new Plan.Fail("[" + tc.source().label() + "] " + op.name() + ": wrapper method = " + actual
                    + " but three-way reduction = " + derived + ": " + tc.text());
        }
        return new Plan.BoolR(actual, true);
    }

    /** The actual quiet wrapper predicate methods on the value type (flag-free). */
    private static boolean quietPredicate(CanonicalOp op, Decimal128 x, Decimal128 y) {
        return switch (op) {
            case d128_isEqual_ctx -> x.isEqual(y);
            case d128_isNotEqual_ctx -> x.isNotEqual(y);
            case d128_isLess_ctx -> x.isLess(y);
            case d128_isLessEqual_ctx -> x.isLessThanOrEqualTo(y);
            case d128_isGreater_ctx -> x.isGreater(y);
            case d128_isGreaterEqual_ctx -> x.isGreaterThanOrEqualTo(y);
            case d128_isUnordered_ctx -> x.isUnordered(y);
            case d128_isNotGreater_ctx -> x.isNotGreater(y);
            case d128_isNotLess_ctx -> x.isNotLess(y);
            case d128_isOrdered_ctx -> x.isOrdered(y);
            case d128_isGreaterUnordered_ctx -> x.isGreaterUnordered(y);
            case d128_isLessUnordered_ctx -> x.isLessUnordered(y);
            default -> false;
        };
    }

    /**
     * The actual signaling wrapper predicate methods on the context receiver (they
     * raise `invalidOperation` into `ctx` on any NaN operand).
     */
    private static boolean signalingPredicate(CanonicalOp op, DecimalContext ctx, Decimal128 x, Decimal128 y) {
        return switch (op) {
            case d128_isLessSignaling_ctx -> ctx.isLessSignaling(x, y);
            case d128_isLessEqualSignaling_ctx -> ctx.isLessThanOrEqualToSignaling(x, y);
            case d128_isGreaterSignaling_ctx -> ctx.isGreaterSignaling(x, y);
            case d128_isGreaterEqualSignaling_ctx -> ctx.isGreaterThanOrEqualToSignaling(x, y);
            case d128_isNotGreaterSignaling_ctx -> ctx.isNotGreaterSignaling(x, y);
            case d128_isNotLessSignaling_ctx -> ctx.isNotLessSignaling(x, y);
            case d128_isGreaterUnorderedSignaling_ctx -> ctx.isGreaterUnorderedSignaling(x, y);
            case d128_isLessUnorderedSignaling_ctx -> ctx.isLessUnorderedSignaling(x, y);
            default -> false;
        };
    }

    private static boolean predicateBool(DecimalComparison c, CanonicalOp op) {
        return switch (op) {
            case d128_isEqual_ctx -> c == DecimalComparison.EQUAL;
            case d128_isNotEqual_ctx -> c != DecimalComparison.EQUAL;
            case d128_isLess_ctx, d128_isLessSignaling_ctx -> c == DecimalComparison.ASCENDING;
            case d128_isLessEqual_ctx, d128_isLessEqualSignaling_ctx ->
                    c == DecimalComparison.ASCENDING || c == DecimalComparison.EQUAL;
            case d128_isGreater_ctx, d128_isGreaterSignaling_ctx -> c == DecimalComparison.DESCENDING;
            case d128_isGreaterEqual_ctx, d128_isGreaterEqualSignaling_ctx ->
                    c == DecimalComparison.DESCENDING || c == DecimalComparison.EQUAL;
            case d128_isNotGreater_ctx, d128_isNotGreaterSignaling_ctx -> c != DecimalComparison.DESCENDING;
            case d128_isNotLess_ctx, d128_isNotLessSignaling_ctx -> c != DecimalComparison.ASCENDING;
            case d128_isOrdered_ctx -> c != DecimalComparison.UNORDERED;
            case d128_isUnordered_ctx -> c == DecimalComparison.UNORDERED;
            case d128_isLessUnordered_ctx, d128_isLessUnorderedSignaling_ctx ->
                    c == DecimalComparison.ASCENDING || c == DecimalComparison.UNORDERED;
            case d128_isGreaterUnordered_ctx, d128_isGreaterUnorderedSignaling_ctx ->
                    c == DecimalComparison.DESCENDING || c == DecimalComparison.UNORDERED;
            default -> false;
        };
    }

    private static boolean isQuietPredicateOp(CanonicalOp op) {
        return switch (op) {
            case d128_isEqual_ctx, d128_isNotEqual_ctx, d128_isGreater_ctx, d128_isGreaterEqual_ctx,
                    d128_isGreaterUnordered_ctx, d128_isLess_ctx, d128_isLessEqual_ctx, d128_isLessUnordered_ctx,
                    d128_isNotGreater_ctx, d128_isNotLess_ctx, d128_isOrdered_ctx, d128_isUnordered_ctx -> true;
            default -> false;
        };
    }

    private static boolean isSignalingPredicateOp(CanonicalOp op) {
        return switch (op) {
            case d128_isGreaterSignaling_ctx, d128_isGreaterEqualSignaling_ctx, d128_isGreaterUnorderedSignaling_ctx,
                    d128_isLessSignaling_ctx, d128_isLessEqualSignaling_ctx, d128_isLessUnorderedSignaling_ctx,
                    d128_isNotGreaterSignaling_ctx, d128_isNotLessSignaling_ctx -> true;
            default -> false;
        };
    }

    private static Plan cmp(RosettaCase tc, DecimalContext ctx, boolean checkFlags,
            BiFunction<Decimal128, Decimal128, DecimalComparison> body) {
        Decimal128 x = decode(opAt(tc, 0), pctx(tc, ctx));
        Decimal128 y = decode(opAt(tc, 1), pctx(tc, ctx));
        if (x == null || y == null) {
            return new Plan.Skip("operand-form");
        }
        return new Plan.Cmp(body.apply(x, y), checkFlags);
    }

    private static Plan intOp(RosettaCase tc, DecimalContext ctx, ToLongFunction<Decimal128> body) {
        Decimal128 x = decode(opAt(tc, 0), pctx(tc, ctx));
        if (x == null) {
            return new Plan.Skip("operand-form");
        }
        return new Plan.IntR(body.applyAsLong(x), true);
    }

    // ----- Comparison -----

    /**
     * Verify the `_rnd` wrapper matches the `_ctx` wrapper bit-for-bit (they forward to
     * the same core `_rnd_ctxnull` body, so the flag-free result must equal the
     * flag-tracking one), then run the usual value/flags check on the `_ctx` result.
     * This is how the flag-free math surface is validated across every port from the
     * shared corpus — no new vectors required.
     */
    private static void compareDecRnd(RosettaCase tc, Decimal128 ctxResult, Decimal128 rndResult,
            DecimalContext ctx, boolean checkFlags, Outcome out) {
        if (!sameBid(ctxResult, rndResult)) {
            record(false, true, tc, ctx, out, "_rnd vs _ctx",
                    rndResult.toString() + " (wrapper _rnd/_ctx diverge)", ctxResult.toString());
            return;
        }
        compareDec(tc, ctxResult, DecimalStyle.AUTOMATIC, ctx, checkFlags, out);
    }

    private static void compareDec(RosettaCase tc, Decimal128 actual, DecimalStyle style, DecimalContext ctx,
            boolean checkFlags, Outcome out) {
        // fptest encodes results in a raw cohort form (`+coeff e exp`), not GDAS.
        if (tc.source() == Source.FPTEST) {
            compareFptest(tc, actual, ctx, checkFlags, out);
            return;
        }
        if (tc.source() == Source.CAIRO) {
            compareCairo(tc, actual, ctx, out);
            return;
        }

        String expected = stripQuotes(tc.resultStr());

        boolean valueOK;
        if (expected.startsWith("#") || expected.startsWith("[")) {
            // Hex-encoded result (dectest DPD / Intel BID). Compare by canonical
            // *value* (the canonical BID pattern), not raw bits.
            Decimal128 want = decode(expected);
            if (want == null) {
                out.skip("result-form");
                return;
            }
            if (tc.source() == Source.INTEL) {
                // Intel's first-NaN-wins payload and min/max Number cohort picks
                // → the library's, exactly as the core runner rewrites them.
                List<Decimal128> operands = intelOperands(tc);
                if (operands == null) {
                    out.skip("operand-form");
                    return;
                }
                want = RosettaIntelNormalize.publicExpected(tc.canonicalOp(), operands, want);
            }
            valueOK = sameBid(actual, want);
        } else if (expected.equals("Q")) {
            valueOK = actual.isNaN() && !actual.isSignalingNaN();
        } else if (expected.equals("S")) {
            valueOK = actual.isSignalingNaN();
        } else if (actual.string(style).equals(expected)) {
            valueOK = !isFormatOp(tc.canonicalOp()) || formatIntoMatches(actual, style, expected);
        } else if (isFormatOp(tc.canonicalOp())) {
            valueOK = false;
        } else {
            Decimal128 parsed = Decimal128.parse(expected);
            // Cohort fallback: some vectors echo the operand spelling rather than
            // canonical toString. Compare by cohort — value-exact, spelling-agnostic.
            valueOK = parsed != null
                    && parsed.string(DecimalStyle.COEFFICIENT_EXPONENT)
                            .equals(actual.string(DecimalStyle.COEFFICIENT_EXPONENT));
        }

        boolean flagsOK = !checkFlags || flagsMatch(tc, ctx);
        record(valueOK, flagsOK, tc, ctx, out, "value", actual.string(style), expected);
    }

    private static void compareCmp(RosettaCase tc, DecimalComparison actual, DecimalContext ctx, boolean checkFlags,
            Outcome out) {
        String exp = stripQuotes(tc.resultStr());
        DecimalComparison want;
        if (exp.equals("-1")) {
            want = DecimalComparison.ASCENDING;
        } else if (exp.equals("0")) {
            want = DecimalComparison.EQUAL;
        } else if (exp.equals("1")) {
            want = DecimalComparison.DESCENDING;
        } else if (exp.toUpperCase(Locale.ROOT).contains("NAN") || exp.startsWith("Q")) {
            // GDAS `compare` returns "that NaN" for a NaN operand; the wrapper
            // reports `.unordered`. Match any NaN spelling, incl. DPD-hex NaN.
            want = DecimalComparison.UNORDERED;
        } else if (exp.startsWith("#")) {
            // dqCanonical spells the result as a DPD bit pattern (-1, 0, 1, or a
            // NaN): decode and classify by NaN / zero / sign, as the core does.
            HiLo hl = hexToHiLo(exp.substring(1));
            if (hl == null) {
                want = null;
            } else {
                Decimal128 d = Decimal128.fromDpd128(hl.high(), hl.low());
                if (d.isNaN()) {
                    want = DecimalComparison.UNORDERED;
                } else if (d.isZero()) {
                    want = DecimalComparison.EQUAL;
                } else {
                    want = d.isNegative() ? DecimalComparison.ASCENDING : DecimalComparison.DESCENDING;
                }
            }
        } else {
            want = null;
        }
        if (want == null) {
            out.skip("cmp-result:" + exp);
            return;
        }

        boolean valueOK = actual == want;
        boolean flagsOK = !checkFlags || flagsMatch(tc, ctx);
        record(valueOK, flagsOK, tc, ctx, out, "cmp", actual.toString(), exp + "→" + want);
    }

    // ----- cairo comparison (bitwise, every flag) -----

    /// Cairo results are cohort-exact: compare the BID128 pattern against the
    /// core runner's decode of the expected, and every flag including `u`
    /// (CairoVectorsWorkOrder.md C-6, D-2 (a)). A trap column or `#` result is a
    /// failure (C-3), as in the core runner.
    private static void compareCairo(RosettaCase tc, Decimal128 actual, DecimalContext ctx, Outcome out) {
        String quirk = RosettaCompare.cairoQuirk(tc);
        Decimal128 want = RosettaDialect.decodeExpectedDec(tc.resultStr(), Source.CAIRO);
        boolean valueOK = (quirk == null) && sameBid(actual, want);
        boolean flagsOK = flagsMatch(tc, ctx);
        record(valueOK, flagsOK, tc, ctx, out, "value",
                actual.string(DecimalStyle.COEFFICIENT_EXPONENT) + (quirk != null ? " [" + quirk + "]" : ""),
                tc.resultStr());
    }

    // ----- fptest comparison (raw cohort form) -----

    private static void compareFptest(RosettaCase tc, Decimal128 actual, DecimalContext ctx, boolean checkFlags,
            Outcome out) {
        String exp = stripQuotes(tc.resultStr());

        boolean valueOK;
        if (exp.equals("#")) {
            valueOK = true;  // `#` = any value; flags still checked
        } else if (exp.startsWith("Q")) {
            valueOK = actual.isNaN() && !actual.isSignalingNaN();
        } else if (exp.startsWith("S")) {
            valueOK = actual.isSignalingNaN();
        } else if (exp.equals("+inf")) {
            valueOK = actual.isInfinite() && !actual.isNegative();
        } else if (exp.equals("-inf")) {
            valueOK = actual.isInfinite() && actual.isNegative();
        } else {
            valueOK = fptestToCoefExp(exp).equals(actual.string(DecimalStyle.COEFFICIENT_EXPONENT));
        }

        boolean flagsOK = !checkFlags || flagsMatch(tc, ctx);  // flagsMatch u-strips for fptest

        // Trap-enabled overflow/underflow line: the expected value is the 1985
        // trap handler's (exponent offset by ±9216). Un-wrap it with the core
        // runner's un-wrap, assert the value, and skip the flag check (trapped
        // flags follow 1985 conventions) — exactly as the core runner does.
        if (!valueOK && !exp.equals("#") && tc.traps() != null && !tc.traps().isEmpty()) {
            Decimal128 want = Decimal128.parseOrNaN(fptestToCoefExp(exp));
            Decimal128 unwrapped = RosettaCompare.publicTrapUnwrap(tc, actual, want,
                    ctx.raisedFlags().contains(DecimalFlags.OVERFLOW));
            if (unwrapped != null) {
                valueOK = sameBid(unwrapped, actual);
                flagsOK = true;
            }
        }
        record(valueOK, flagsOK, tc, ctx, out, "value",
                actual.string(DecimalStyle.COEFFICIENT_EXPONENT), exp + "→" + fptestToCoefExp(exp));
    }

    /**
     * Convert an fptest finite result (`+coeff e exp`) to our `.coefficientExponent`
     * spelling: drop the coefficient `+`, uppercase `e`→`E`, and sign a non-negative
     * exponent with `+` (which our format always emits; fptest omits).
     */
    private static String fptestToCoefExp(String s) {
        String t = s.toUpperCase(Locale.ROOT);
        if (t.startsWith("+")) {
            t = t.substring(1);
        }
        int eIdx = t.indexOf('E');
        if (eIdx >= 0) {
            int after = eIdx + 1;
            if (after < t.length() && t.charAt(after) != '-' && t.charAt(after) != '+') {
                t = t.substring(0, after) + "+" + t.substring(after);
            }
        }
        return t;
    }

    private static void compareInt(RosettaCase tc, long actual, DecimalContext ctx, boolean checkFlags, Outcome out) {
        String exp = stripQuotes(tc.resultStr());
        Long want = parseLong(exp);
        if (want == null) {
            out.skip("int-result:" + exp);
            return;
        }

        // An invalid conversion (NaN/∞/out-of-range) returns an unspecified
        // sentinel, so only the flag matters there; otherwise the value is exact.
        boolean valueOK = tc.expectedFlags().contains("i") || actual == want;
        boolean flagsOK = !checkFlags || flagsMatch(tc, ctx);
        record(valueOK, flagsOK, tc, ctx, out, "int", Long.toString(actual), want.toString());
    }

    private static void compareBool(RosettaCase tc, boolean actual, DecimalContext ctx, boolean checkFlags,
            Outcome out) {
        String expected = stripQuotes(tc.resultStr());
        Boolean want = expected.equals("1") ? Boolean.TRUE : expected.equals("0") ? Boolean.FALSE : null;
        if (want == null) {
            out.skip("bool-result:" + expected);
            return;
        }
        boolean valueOK = actual == want;
        boolean flagsOK = !checkFlags || flagsMatch(tc, ctx);
        record(valueOK, flagsOK, tc, ctx, out, "bool", Boolean.toString(actual), want.toString());
    }

    private static void record(boolean valueOK, boolean flagsOK, RosettaCase tc, DecimalContext ctx, Outcome out,
            String kind, String got, String want) {
        if (valueOK && flagsOK) {
            out.passed += 1;
        } else {
            out.fail(tc);
            if (out.failures.size() < 25) {
                out.failures.add(
                        "[" + tc.source().label() + "] " + tc.canonicalOp().name() + ": " + tc.text() + "\n"
                                + "    " + kind + ": got " + got + " want " + want + " "
                                + (valueOK ? "(ok)" : "(MISMATCH)") + "\n"
                                + "    flags: got " + letters(ctx.raisedFlags()) + " want " + tc.expectedFlags() + " "
                                + (flagsOK ? "(ok)" : "(MISMATCH)"));
            }
        }
    }

    private static boolean sameBid(Decimal128 a, Decimal128 b) {
        long[] ab = new long[2], bb = new long[2];
        a.toBid128(ab);
        b.toBid128(bb);
        return ab[0] == bb[0] && ab[1] == bb[1];
    }

    // ----- Flags -----

    private static boolean flagsMatch(RosettaCase tc, DecimalContext ctx) {
        DecimalFlags expected = expectedFlags(tc.expectedFlags());
        DecimalFlags got = ctx.raisedFlags();
        // fptest accommodates a tininess (underflow) divergence: strip `u` both
        // sides — but, as the core runner does, a `u` we raise that fptest
        // doesn't expect is a mismatch.
        if (tc.source() == Source.FPTEST) {
            if (got.contains(DecimalFlags.UNDERFLOW) && !expected.contains(DecimalFlags.UNDERFLOW)) {
                return false;
            }
            expected = expected.subtracting(DecimalFlags.UNDERFLOW);
            got = got.subtracting(DecimalFlags.UNDERFLOW);
        }
        return got.equals(expected);
    }

    private static DecimalFlags expectedFlags(String letters) {
        DecimalFlags f = DecimalFlags.NONE;
        for (int i = 0; i < letters.length(); i++) {
            f = f.union(switch (letters.charAt(i)) {
                case 'x' -> DecimalFlags.INEXACT;
                case 'u' -> DecimalFlags.UNDERFLOW;
                case 'o' -> DecimalFlags.OVERFLOW;
                case 'z' -> DecimalFlags.DIVISION_BY_ZERO;
                case 'i' -> DecimalFlags.INVALID_OPERATION;
                default -> DecimalFlags.NONE;
            });
        }
        return f;
    }

    private static String letters(DecimalFlags f) {
        StringBuilder sb = new StringBuilder();
        if (f.contains(DecimalFlags.INEXACT)) {
            sb.append("x");
        }
        if (f.contains(DecimalFlags.UNDERFLOW)) {
            sb.append("u");
        }
        if (f.contains(DecimalFlags.OVERFLOW)) {
            sb.append("o");
        }
        if (f.contains(DecimalFlags.DIVISION_BY_ZERO)) {
            sb.append("z");
        }
        if (f.contains(DecimalFlags.INVALID_OPERATION)) {
            sb.append("i");
        }
        return sb.toString();
    }

    // ----- Rounding names -----

    private static Rounding roundingByName(String name) {
        return switch (name) {
            case "TIES_TO_EVEN" -> Rounding.TIES_TO_EVEN;
            case "TIES_TO_AWAY" -> Rounding.TIES_TO_AWAY;
            case "TOWARD_ZERO" -> Rounding.TOWARD_ZERO;
            case "TOWARD_POSITIVE" -> Rounding.TOWARD_POSITIVE;
            case "TOWARD_NEGATIVE" -> Rounding.TOWARD_NEGATIVE;
            case "AWAY_FROM_ZERO" -> Rounding.AWAY_FROM_ZERO;
            case "05_UP" -> Rounding.ROUND_05_UP;
            default -> null;
        };
    }

    private static Integer parseInt(String s) {
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static Long parseLong(String s) {
        try {
            return Long.parseLong(s);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /// dectest's class names, indexed by the IEEE class code.
    private static String dectestClassName(int code) {
        return switch (code) {
            case 0 -> "sNaN";
            case 1 -> "NaN";
            case 2 -> "-Infinity";
            case 3 -> "-Normal";
            case 4 -> "-Subnormal";
            case 5 -> "-Zero";
            case 6 -> "+Zero";
            case 7 -> "+Subnormal";
            case 8 -> "+Normal";
            default -> "+Infinity";
        };
    }

    /// A decimal integer clamped to the int range, or null if not an integer.
    private static Integer parseClampedInt(String s) {
        try {
            long n = Long.parseLong(s);
            return (int) Math.max(Integer.MIN_VALUE, Math.min(Integer.MAX_VALUE, n));
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
