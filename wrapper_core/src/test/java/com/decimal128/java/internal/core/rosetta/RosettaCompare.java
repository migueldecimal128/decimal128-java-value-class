// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core.rosetta;

import static com.decimal128.java.Decimal128.d128_bitwiseEQ;
import static com.decimal128.java.Decimal128.d128_isFinite;
import static com.decimal128.java.Decimal128.d128_isNormal;
import static com.decimal128.java.internal.core.D128LogBScaleB.d128_scaleB_ctxnull;

import com.decimal128.java.internal.core.Context;
import com.decimal128.java.Decimal128;
import java.util.Set;

//
// Rosetta — result + flag reconciliation, with the source-gated quirk steps
// isolated here (Rosetta.md §8). The uniform default (dectest, intel, native):
// value by kind, flags by exact canonical string. fptest layers its trap-unwrap
// / u-strip / `#`-result rules on top.
//
final class RosettaCompare {

    private RosettaCompare() {
    }

    /// Non-null detail only on failure: a human-readable reason for diagnostics.
    record Verdict(boolean pass, String detail) {
    }

    /// The d128 trap-handler wrapping bias (3·Emax/2).
    private static final int TRAP_WRAP_BIAS = 9216;

    static Verdict reconcile(RosettaCase tc, ResultValue observed, ResultValue expected, Context ctx) {
        String observedFlags = ctx.flags.exceptionLetters();
        switch (tc.source()) {
            case DECTEST:
            case INTEL:
            case NATIVE:
                return plain(tc, observed, expected, observedFlags);
            case FPTEST:
                return fptest(tc, observed, expected, observedFlags, ctx);
            case CAIRO: {
                String quirk = cairoQuirk(tc);
                if (quirk != null) {
                    return new Verdict(false, quirk);
                }
                return plain(tc, observed, expected, observedFlags);
            }
            default:
                throw new IllegalStateException("unreachable source");
        }
    }

    /// dectest operations exercised through the legacy *Quiet* runner checked
    /// value only — never flags. Rosetta matches that: for these ops from
    /// dectest, the flag column is not compared. (The same canonical ops from
    /// Intel ARE flag-checked — the leniency is the dectest quiet path's.)
    private static final Set<CanonicalOp> DECTEST_VALUE_ONLY = Set.of(
        CanonicalOp.d128_abs, CanonicalOp.d128_copy, CanonicalOp.d128_negate, CanonicalOp.d128_copySign,
        CanonicalOp.d128_logB_ctxnull, CanonicalOp.d128_nextUp_ctxnull, CanonicalOp.d128_nextDown_ctxnull,
        CanonicalOp.d128_stripTrailingZeros, CanonicalOp.d128_sameQuantum, CanonicalOp.d128_scaleB_ctxnull,
        CanonicalOp.d128_compareTotal, CanonicalOp.d128_compareTotalMag, CanonicalOp.d128_apply_ctx);

    // ----- Plain path (value by kind, flags exact) -----

    private static Verdict plain(RosettaCase tc, ResultValue observed, ResultValue expected, String observedFlags) {
        boolean invalid = observedFlags.contains("i");
        boolean valueOK = valueMatches(observed, expected, invalid);
        boolean checkFlags = !(tc.source() == Source.DECTEST && DECTEST_VALUE_ONLY.contains(tc.canonicalOp()));
        boolean flagsOK = !checkFlags || observedFlags.equals(tc.expectedFlags());
        if (valueOK && flagsOK) {
            return new Verdict(true, null);
        }
        return new Verdict(false,
            "value obs: " + observed.describe() + "  exp: " + expected.describe() + "   ok=" + valueOK
                + "\n  flags obs: '" + observedFlags + "'  exp: '" + tc.expectedFlags() + "'   ok=" + flagsOK
                + " checked=" + checkFlags);
    }

    /// By-kind value comparison with the Intel invalid-sentinel allowance: an
    /// Int-returning op that signals invalid returns a sentinel, and Intel's
    /// corpus uses Int32.min where this library returns Int64.min — accept either
    /// when invalid is signaled.
    private static boolean valueMatches(ResultValue observed, ResultValue expected, boolean invalid) {
        if (invalid && observed instanceof ResultValue.IntVal o && expected instanceof ResultValue.IntVal e) {
            if (isSentinel(o.v()) && isSentinel(e.v())) {
                return true;
            }
        }
        return ResultValue.equalsByKind(observed, expected);
    }

    // Unsigned toUInt64 adds a third invalid sentinel: our core returns 0 while
    // Intel returns 2^63 (= Long.MIN_VALUE bit-pattern under an unsigned parse).
    private static boolean isSentinel(long v) {
        return v == Long.MIN_VALUE || v == (long) Integer.MIN_VALUE || v == 0;
    }

    // ----- cairo path (CairoVectorsWorkOrder.md C-3, C-6) -----

    /// Cairo has no trap column and no `#` result. A case that shows either is
    /// a failure, never an fptest-style un-wrap or any-value pass. null = clean.
    /// Past this guard a cairo case reconciles on the plain path: bitwise value,
    /// flags exact including `u` (D-2 (a)).
    static String cairoQuirk(RosettaCase tc) {
        if (tc.traps() != null) {
            return "cairo: unexpected trap column '" + tc.traps() + "'";
        }
        if (tc.resultStr().equals("#")) {
            return "cairo: unexpected '#' result";
        }
        return null;
    }

    // ----- fptest path (§8 trap-unwrap + u-strip + `#`-result) -----

    private static Verdict fptest(RosettaCase tc, ResultValue observed, ResultValue expected,
            String observedFlags, Context ctx) {
        if (!ResultValue.isDec(observed) || !ResultValue.isDec(expected)) {
            return new Verdict(false, "fptest non-dec result: " + observed.describe());
        }
        Decimal128 obs = ResultValue.decValue(observed);
        Decimal128 exp = ResultValue.decValue(expected);

        // Value. `#` result = "any" → no value assertion (flags still checked).
        if (!tc.resultStr().equals("#") && !d128_bitwiseEQ(obs, exp)) {
            // Trap-enabled overflow/underflow vector: un-wrap the 1985 trapped
            // result (scaleB by ∓bias) to recover our default value, assert it,
            // and skip the flag check.
            Integer delta = trapWrapDelta(tc, obs, ctx.isOverflow());
            if (delta != null) {
                int rounding = RosettaRender.round(tc.rounding());
                Decimal128 unwrapped = d128_scaleB_ctxnull(exp, delta, new Context(rounding));
                if (d128_bitwiseEQ(unwrapped, obs)) {
                    return new Verdict(true, null);
                }
                return new Verdict(false, "trap-unwrap mismatch");
            }
            return new Verdict(false, "value obs: " + obs + "  exp: " + exp);
        }

        // Flags, with the tininess `u` divergence stripped from both sides.
        String expSinU = RosettaText.removingChar(tc.expectedFlags(), 'u');
        String obsSinU = RosettaText.removingChar(observedFlags, 'u');
        if (observedFlags.contains("u") && !tc.expectedFlags().contains("u")) {
            return new Verdict(false, "reported underflow but fptest did not: obs '" + observedFlags + "'");
        }
        if (!expSinU.equals(obsSinU)) {
            return new Verdict(false,
                "flags obs: '" + observedFlags + "'  exp: '" + tc.expectedFlags() + "' (u-stripped)");
        }
        return new Verdict(true, null);
    }

    /// The fptest trap un-wrap for the public-API (wrapper) runner
    /// (WrapperSkipParityWorkOrder.md WS-2): the same delta and scaleB as the core
    /// path above. Returns the un-wrapped expected value, or null if the line is
    /// not a trapped overflow/underflow (then the value compares as written). On a
    /// non-null result the caller asserts the value only — trapped flags follow
    /// 1985 conventions. (Java's public Decimal128 is the core value, so no
    /// interchange-encoding conversion is needed.)
    static Decimal128 publicTrapUnwrap(RosettaCase tc, Decimal128 observed, Decimal128 expected, boolean overflowed) {
        Integer delta = trapWrapDelta(tc, observed, overflowed);
        if (delta == null) {
            return null;
        }
        int rounding = RosettaRender.round(tc.rounding());
        return d128_scaleB_ctxnull(expected, delta, new Context(rounding));
    }

    /// The scaleB exponent delta to un-wrap a trap-enabled fptest vector, or null
    /// if it is not one.
    private static Integer trapWrapDelta(RosettaCase tc, Decimal128 observed, boolean overflowed) {
        String traps = tc.traps() == null ? "" : tc.traps();
        if (traps.contains("o") && tc.expectedFlags().contains("o") && overflowed) {
            return TRAP_WRAP_BIAS;
        }
        if (traps.contains("u") && tc.expectedFlags().contains("u")
            && d128_isFinite(observed) && !d128_isNormal(observed)) {
            return -TRAP_WRAP_BIAS;
        }
        return null;
    }
}
