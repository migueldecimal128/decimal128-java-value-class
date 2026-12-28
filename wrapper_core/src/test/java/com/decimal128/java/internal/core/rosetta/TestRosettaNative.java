// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core.rosetta;

import java.util.List;
import org.junit.jupiter.api.Test;

//
// Rosetta — proof that the native dialect (Source.NATIVE) runs through the same
// dispatch + reconcile core as the three corpora. A handful of arithmetic and
// predicate lines, exercising the single-case (assertOne) and inline-bulk
// (nativeLines) paths.
//
class TestRosettaNative {

    @Test
    void assertOneArithmetic() {
        RosettaShim.assertOne("d128_add_ctx TIES_TO_EVEN 1.5 2.5 -> 4.0");
        RosettaShim.assertOne("d128_divide_ctx TIES_TO_EVEN 1 3 -> 0.3333333333333333333333333333333333 x");
    }

    @Test
    void assertOnePredicate() {
        RosettaShim.assertOne("d128_isLess_ctx TIES_TO_EVEN -Inf 0 -> 1");
    }

    @Test
    void inlineArithmetic() {
        RosettaShim.nativeLines(List.of(
            "d128_add_ctx TIES_TO_EVEN 1 2 -> 3",
            "d128_subtract_ctx TIES_TO_EVEN 5 2 -> 3",
            "d128_multiply_ctx TIES_TO_EVEN 1.5 2 -> 3.0",
            "d128_divide_ctx TIES_TO_EVEN 1 4 -> 0.25",
            "d128_fma_ctx TIES_TO_EVEN 2 3 4 -> 10",
            "d128_sqrt_ctx TIES_TO_EVEN 4 -> 2"));
    }

    @Test
    void inlinePredicates() {
        RosettaShim.nativeLines(List.of(
            "d128_isNaN TIES_TO_EVEN NaN -> 1",
            "d128_isNaN TIES_TO_EVEN 1 -> 0",
            "d128_isInf TIES_TO_EVEN Inf -> 1",
            "d128_isZero TIES_TO_EVEN 0 -> 1",
            "d128_isSigned TIES_TO_EVEN -1 -> 1",
            "d128_isLess_ctx TIES_TO_EVEN 1 2 -> 1",
            "d128_isGreater_ctx TIES_TO_EVEN 1 2 -> 0",
            "d128_isEqual_ctx TIES_TO_EVEN 1.0 1 -> 1",
            "d128_compare_ctx TIES_TO_EVEN 1 2 -> -1",
            "d128_compare_ctx TIES_TO_EVEN 2 2 -> 0",
            "d128_compareTotal TIES_TO_EVEN 1 2 -> -1"));
    }
}
