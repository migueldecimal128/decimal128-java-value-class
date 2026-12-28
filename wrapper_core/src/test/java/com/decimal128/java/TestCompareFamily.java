// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

// Exercises the composite quiet predicates on Decimal128 and the signaling
// predicate family on DecimalContext (which raise invalidOperation on any
// NaN operand). See DecimalComparison.java.
class TestCompareFamily {

    private static Decimal128 d(String s) {
        return Decimal128.parse(s);
    }

    @Test
    void quietComposites() {
        Decimal128 two = d("2");
        Decimal128 three = d("3");
        Decimal128 nan = Decimal128.NAN;

        // isNotGreater == NOT(self > other): true when <= or unordered.
        assertTrue(two.isNotGreater(three));
        assertFalse(three.isNotGreater(two));
        assertTrue(two.isNotGreater(nan));

        // isNotLess == NOT(self < other): mirror.
        assertTrue(three.isNotLess(two));
        assertFalse(two.isNotLess(three));
        assertTrue(two.isNotLess(nan));

        // isOrdered: true iff neither operand is NaN.
        assertTrue(two.isOrdered(three));
        assertFalse(two.isOrdered(nan));

        // isGreaterUnordered: self > other OR unordered.
        assertTrue(three.isGreaterUnordered(two));
        assertFalse(two.isGreaterUnordered(three));
        assertTrue(two.isGreaterUnordered(nan));

        // isLessUnordered: self < other OR unordered (mirror).
        assertTrue(two.isLessUnordered(three));
        assertFalse(three.isLessUnordered(two));
        assertTrue(two.isLessUnordered(nan));
    }

    @Test
    void signalingPredicates() {
        Decimal128 two = d("2");
        Decimal128 three = d("3");

        DecimalContext ctx = new DecimalContext(Rounding.TIES_TO_EVEN);

        // Boolean results agree with the ordering; no NaN, so no flag raised.
        assertTrue(ctx.isGreaterSignaling(three, two));
        assertFalse(ctx.isGreaterSignaling(two, three));
        assertTrue(ctx.isLessSignaling(two, three));
        assertTrue(ctx.isEqualSignaling(two, d("2.0")));
        assertTrue(ctx.isNotEqualSignaling(two, three));
        assertTrue(ctx.isLessThanOrEqualToSignaling(two, d("2.0")));
        assertTrue(ctx.isGreaterThanOrEqualToSignaling(three, two));
        assertTrue(ctx.isNotGreaterSignaling(two, three));
        assertTrue(ctx.isNotLessSignaling(three, two));
        assertTrue(ctx.isOrderedSignaling(two, three));
        assertFalse(ctx.isUnorderedSignaling(two, three));
        assertFalse(ctx.raisedFlags().contains(DecimalFlags.INVALID_OPERATION));
    }

    @Test
    void signalingRaisesOnNaN() {
        Decimal128 two = d("2");
        Decimal128 nan = Decimal128.NAN;

        DecimalContext ctx = new DecimalContext(Rounding.TIES_TO_EVEN);
        assertFalse(ctx.raisedFlags().contains(DecimalFlags.INVALID_OPERATION));

        // Any NaN operand raises invalidOperation into the context.
        ctx.isGreaterSignaling(two, nan);
        assertTrue(ctx.raisedFlags().contains(DecimalFlags.INVALID_OPERATION));

        // A fresh context: unordered-signaling also signals on NaN.
        DecimalContext ctx2 = new DecimalContext(Rounding.TIES_TO_EVEN);
        ctx2.isUnorderedSignaling(two, nan);
        assertTrue(ctx2.raisedFlags().contains(DecimalFlags.INVALID_OPERATION));
    }
}
