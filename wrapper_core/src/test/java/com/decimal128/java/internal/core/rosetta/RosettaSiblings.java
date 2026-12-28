// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core.rosetta;

import static com.decimal128.java.Decimal128.d128_bitwiseEQ;
import static com.decimal128.java.internal.core.D128ArithAdd.d128_add_rnd;
import static com.decimal128.java.internal.core.D128ArithAdd.d128_add_tte;
import static com.decimal128.java.internal.core.D128ArithSub.d128_subtract_rnd;
import static com.decimal128.java.internal.core.D128ArithSub.d128_subtract_tte;
import static com.decimal128.java.internal.core.D128ArithDiv.d128_divideInteger;
import static com.decimal128.java.internal.core.D128ArithDiv.d128_divide_rnd;
import static com.decimal128.java.internal.core.D128ArithDiv.d128_divide_tte;
import static com.decimal128.java.internal.core.D128ArithDiv.d128_remainderNear;
import static com.decimal128.java.internal.core.D128ArithDiv.d128_remainderTrunc;
import static com.decimal128.java.internal.core.D128ArithFma.d128_fma_rnd;
import static com.decimal128.java.internal.core.D128ArithFma.d128_fma_tte;
import static com.decimal128.java.internal.core.D128ArithMul.d128_multiply_rnd;
import static com.decimal128.java.internal.core.D128ArithMul.d128_multiply_tte;
import static com.decimal128.java.internal.core.D128MinMax.d128_maximum;
import static com.decimal128.java.internal.core.D128MinMax.d128_maximumMagnitude;
import static com.decimal128.java.internal.core.D128MinMax.d128_maximumMagnitudeNumber;
import static com.decimal128.java.internal.core.D128MinMax.d128_maximumNumber;
import static com.decimal128.java.internal.core.D128MinMax.d128_minimum;
import static com.decimal128.java.internal.core.D128MinMax.d128_minimumMagnitude;
import static com.decimal128.java.internal.core.D128MinMax.d128_minimumMagnitudeNumber;
import static com.decimal128.java.internal.core.D128MinMax.d128_minimumNumber;
import static com.decimal128.java.internal.core.Round.ROUND_TIES_TO_EVEN;

import com.decimal128.java.internal.core.Context;
import com.decimal128.java.Decimal128;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

//
// Rosetta — ladder-sibling consistency (Rosetta.md §8, orthogonal).
//
// Several Decimal128-returning ops have no-flag-sink siblings that share the `_ctx`
// op's body and differ only in whether flags are raised: the `_rnd` form, the
// `_tte` form, and the bare `quiet` form. Each, when applicable, must be
// bit-identical to the `_ctx` result; any divergence is a forwarding/rounding
// bug — caught regardless of whether the corpus value/flags matched. Runs for
// every source (internal consistency is source-independent).
//
final class RosettaSiblings {

    private RosettaSiblings() {
    }

    /// One sibling to check: its label (diagnostics) and the value it produced.
    private record Sibling(String label, Decimal128 value) {
    }

    /// The `_rnd` sibling always, plus the `_tte` sibling under ties-to-even.
    /// `tte` is computed by the caller unconditionally (the no-flag-sink functions
    /// are pure), so the discarded value when !includeTte is harmless.
    private static List<Sibling> rndTte(Decimal128 rnd, boolean includeTte, Decimal128 tte) {
        List<Sibling> out = new ArrayList<>();
        out.add(new Sibling("_rnd", rnd));
        if (includeTte) {
            out.add(new Sibling("_tte", tte));
        }
        return out;
    }

    /// The applicable siblings for a canonical op, or empty if it has none.
    private static List<Sibling> siblings(CanonicalOp op, Decimal128 x, Decimal128 y, Decimal128 z, int r) {
        boolean tte = (r == ROUND_TIES_TO_EVEN);
        switch (op) {
            case d128_add_ctx:
                return rndTte(d128_add_rnd(x, y, r), tte, d128_add_tte(x, y));
            case d128_subtract_ctx:
                return rndTte(d128_subtract_rnd(x, y, r), tte, d128_subtract_tte(x, y));
            case d128_multiply_ctx:
                return rndTte(d128_multiply_rnd(x, y, r), tte, d128_multiply_tte(x, y));
            case d128_divide_ctx:
                return rndTte(d128_divide_rnd(x, y, r), tte, d128_divide_tte(x, y));
            case d128_fma_ctx:
                return rndTte(d128_fma_rnd(x, y, z, r), tte, d128_fma_tte(x, y, z));
            case d128_fms_ctx: {
                Decimal128 c = RosettaDispatch.fmsAddend(z);
                return rndTte(d128_fma_rnd(x, y, c, r), tte, d128_fma_tte(x, y, c));
            }
            case d128_divideInteger_ctx:
                return List.of(new Sibling("quiet", d128_divideInteger(x, y)));
            case d128_remainderNear_ctx:
                return List.of(new Sibling("quiet", d128_remainderNear(x, y)));
            case d128_remainderTrunc_ctx:
                return List.of(new Sibling("quiet", d128_remainderTrunc(x, y)));
            case d128_maximumNumber_ctx:
                return List.of(new Sibling("quiet", d128_maximumNumber(x, y)));
            case d128_minimumNumber_ctx:
                return List.of(new Sibling("quiet", d128_minimumNumber(x, y)));
            case d128_maximumMagnitudeNumber_ctx:
                return List.of(new Sibling("quiet", d128_maximumMagnitudeNumber(x, y)));
            case d128_minimumMagnitudeNumber_ctx:
                return List.of(new Sibling("quiet", d128_minimumMagnitudeNumber(x, y)));
            case d128_minimum_ctx:
                return List.of(new Sibling("quiet", d128_minimum(x, y)));
            case d128_maximum_ctx:
                return List.of(new Sibling("quiet", d128_maximum(x, y)));
            case d128_minimumMagnitude_ctx:
                return List.of(new Sibling("quiet", d128_minimumMagnitude(x, y)));
            case d128_maximumMagnitude_ctx:
                return List.of(new Sibling("quiet", d128_maximumMagnitude(x, y)));
            default:
                return List.of();
        }
    }

    private static final Set<CanonicalOp> SIBLING_OPS = Set.of(
        CanonicalOp.d128_add_ctx, CanonicalOp.d128_subtract_ctx, CanonicalOp.d128_multiply_ctx,
        CanonicalOp.d128_divide_ctx, CanonicalOp.d128_fma_ctx, CanonicalOp.d128_fms_ctx, CanonicalOp.d128_divideInteger_ctx,
        CanonicalOp.d128_remainderNear_ctx, CanonicalOp.d128_remainderTrunc_ctx,
        CanonicalOp.d128_maximumNumber_ctx, CanonicalOp.d128_minimumNumber_ctx,
        CanonicalOp.d128_maximumMagnitudeNumber_ctx, CanonicalOp.d128_minimumMagnitudeNumber_ctx,
        CanonicalOp.d128_minimum_ctx, CanonicalOp.d128_maximum_ctx,
        CanonicalOp.d128_minimumMagnitude_ctx, CanonicalOp.d128_maximumMagnitude_ctx);

    /// Returns sibling-mismatch diagnostics (empty = all siblings bit-identical to
    /// `observed`, or the op has no siblings). Operands are re-decoded on a
    /// throwaway context — siblings have no flag sink and decode is value-
    /// deterministic, so this reproduces the operands the `_ctx` op saw.
    static List<String> check(RosettaCase tc, Decimal128 observed) {
        // Decode-only ops (from_bid64/from_dpd64) carry a 16-hex decimal64 operand
        // the generic decoder would misparse; d128_parse's raw operand may be a
        // deliberately un-decodable string. None have a sibling — skip before any
        // operand decode (mirrors the Swift/C guard).
        if (tc.canonicalOp() == CanonicalOp.d128_from_bid64
                || tc.canonicalOp() == CanonicalOp.d128_from_dpd64
                || tc.canonicalOp() == CanonicalOp.d128_parse) {
            return List.of();
        }
        if (!SIBLING_OPS.contains(tc.canonicalOp())) {
            return List.of();
        }
        Context ctx = new Context();
        Decimal128 x = RosettaDialect.decodeOperand(tc.operands().get(0), tc.source(), ctx);
        Decimal128 y = x;
        if (tc.operands().size() > 1) {
            y = RosettaDialect.decodeOperand(tc.operands().get(1), tc.source(), ctx);
        }
        Decimal128 z = x;
        if (tc.operands().size() > 2) {
            z = RosettaDialect.decodeOperand(tc.operands().get(2), tc.source(), ctx);
        }
        int r = RosettaRender.round(tc.rounding());

        List<Sibling> sibs = siblings(tc.canonicalOp(), x, y, z, r);
        List<String> fails = new ArrayList<>();
        for (Sibling s : sibs) {
            if (!d128_bitwiseEQ(s.value(), observed)) {
                fails.add(s.label() + " != _ctx (" + tc.canonicalOp().name() + "): " + tc.text()
                    + "\n    " + s.label() + ": " + s.value() + "  _ctx: " + observed);
            }
        }
        return fails;
    }
}
