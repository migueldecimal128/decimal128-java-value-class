// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core.rosetta;

import com.decimal128.java.Decimal128;

import com.decimal128.java.internal.core.Context;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

//
// Rosetta — the runner loop (Rosetta.md §7).
//
// The uniform core: for each RosettaCase, build the operation context from the
// canonical rounding name, dispatch to the right arm, compare the result by kind
// and the flags by canonical string. Source-specific quirks (Intel expectation-
// normalize, fptest trap-unwrap, vector filters) are layered in as needed.
//
final class RosettaRunner {

    private RosettaRunner() {
    }

    static final class Outcome {
        int passed = 0;
        int failed = 0;
        /// Cases dropped by a per-line vector filter (§8).
        int skipped = 0;
        /// Skipped cases by reason tag (the <source>.skip tag).
        final Map<String, Integer> skipReasons = new TreeMap<>();
        /// Up to `failureCap` human-readable failure diagnostics.
        final List<String> failures = new ArrayList<>();
        /// Every failure, counted by canonical op (not capped).
        final Map<String, Integer> failedByOp = new TreeMap<>();
    }

    private static final int FAILURE_CAP = 40;

    /// Run every case, returning pass/fail/skip counts and capped diagnostics.
    static Outcome run(List<RosettaCase> cases) {
        Outcome out = new Outcome();
        for (RosettaCase tc : cases) {
            // if/else rather than skip-and-continue, so the loop body is uniform.
            String tag = RosettaShared.skipTag(tc);
            if (tag != null) {
                out.skipped += 1;
                out.skipReasons.merge(tag, 1, Integer::sum);
            } else if (!operandCountOK(tc)) {
                // R-7: a malformed line is a failure naming it, never a crash or
                // a silent drop. Skip-list it (with a reason) to accept it.
                out.failed += 1;
                out.failedByOp.merge(tc.canonicalOp().name(), 1, Integer::sum);
                if (out.failures.size() < FAILURE_CAP) {
                    out.failures.add("[" + tc.source().label() + "] " + tc.canonicalOp().name() + ": "
                        + tc.text() + "\n  operand count " + tc.operands().size()
                        + " does not fit arity " + tc.canonicalOp().arity());
                }
            } else {
                Context ctx = new Context(RosettaRender.round(tc.rounding()));
                DispatchResult result = RosettaDispatch.run(tc, ctx);
                ResultValue observed = result.observed();
                RosettaCompare.Verdict verdict =
                    RosettaCompare.reconcile(tc, observed, result.expected(), ctx);

                // Ladder-sibling consistency (§8): for Decimal128-returning ops, the
                // no-flag-sink siblings must be bit-identical to the `_ctx` result.
                List<String> siblingFails = List.of();
                if (observed instanceof ResultValue.Dec d) {
                    siblingFails = RosettaSiblings.check(tc, d.v());
                }

                if (verdict.pass() && siblingFails.isEmpty()) {
                    out.passed += 1;
                } else {
                    out.failed += 1;
                    out.failedByOp.merge(tc.canonicalOp().name(), 1, Integer::sum);
                    if (out.failures.size() < FAILURE_CAP) {
                        String detail = verdict.pass()
                            ? String.join("\n  ", siblingFails)
                            : (verdict.detail() != null ? verdict.detail() : "(no detail)");
                        out.failures.add(
                            "[" + tc.source().label() + "] " + tc.canonicalOp().name() + ": " + tc.text()
                                + "\n  " + detail);
                    }
                }
            }
        }
        return out;
    }

    /// R-7 operand-count rule. Too few operands is always an error. Intel's own
    /// runner (readtest.c) splits a line by token count and passes each function
    /// only the operands it takes, so an Intel line may carry extra operands the
    /// op ignores (18 nextup/nextdown lines do). Every other source must match.
    static boolean operandCountOK(RosettaCase tc) {
        int n = tc.operands().size();
        int arity = tc.canonicalOp().arity();
        if (tc.source() == Source.INTEL) {
            return n >= arity;
        }
        return n == arity;
    }
}
