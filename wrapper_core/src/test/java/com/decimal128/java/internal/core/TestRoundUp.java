// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core;

import static com.decimal128.java.internal.core.Round.ROUND_AWAY_FROM_ZERO;
import static com.decimal128.java.internal.core.Round.ROUND_TIES_TO_AWAY;
import static com.decimal128.java.internal.core.Round.ROUND_TIES_TO_EVEN;
import static com.decimal128.java.internal.core.Round.ROUND_TOWARD_NEGATIVE;
import static com.decimal128.java.internal.core.Round.ROUND_TOWARD_POSITIVE;
import static com.decimal128.java.internal.core.Round.ROUND_TOWARD_ZERO;
import static com.decimal128.java.internal.core.Round.needsRoundUp;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_EXACT;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_GT_HALF;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_HALF;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_LT_HALF;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

// Ported from Swift Tests/Decimal128Tests/TestRoundUp.swift. Exercises
// needsRoundUp across all five rounding directions x four residues x both signs
// x odd/even least-significant digit — i.e. the packed forMagnitude/ulpBias
// lookup tables.
class TestRoundUp {

    record TC(int roundingDirection, int residue, int lsdw, boolean sign, boolean expectedRoundUp) {
        @Override
        public String toString() {
            return Round.description(roundingDirection) + " residue:" + residue
                + " sign:" + sign + " lsb:" + lsdw + " expectedBias:" + expectedRoundUp;
        }
    }

    static Stream<TC> roundingCases() {
        return Stream.of(
            // roundTiesToEven
            new TC(ROUND_TIES_TO_EVEN, RESIDUE_HALF, 0, false, false),
            new TC(ROUND_TIES_TO_EVEN, RESIDUE_HALF, 2, true, false),
            new TC(ROUND_TIES_TO_EVEN, RESIDUE_HALF, 5, false, true),
            new TC(ROUND_TIES_TO_EVEN, RESIDUE_HALF, 7, true, true),

            new TC(ROUND_TIES_TO_EVEN, RESIDUE_LT_HALF, 4, false, false),
            new TC(ROUND_TIES_TO_EVEN, RESIDUE_LT_HALF, 6, true, false),
            new TC(ROUND_TIES_TO_EVEN, RESIDUE_LT_HALF, 9, false, false),
            new TC(ROUND_TIES_TO_EVEN, RESIDUE_LT_HALF, 1, true, false),

            new TC(ROUND_TIES_TO_EVEN, RESIDUE_GT_HALF, 0, false, true),
            new TC(ROUND_TIES_TO_EVEN, RESIDUE_GT_HALF, 2, true, true),
            new TC(ROUND_TIES_TO_EVEN, RESIDUE_GT_HALF, 9, false, true),
            new TC(ROUND_TIES_TO_EVEN, RESIDUE_GT_HALF, 1, true, true),

            new TC(ROUND_TIES_TO_EVEN, RESIDUE_EXACT, 4, false, false),
            new TC(ROUND_TIES_TO_EVEN, RESIDUE_EXACT, 6, true, false),
            new TC(ROUND_TIES_TO_EVEN, RESIDUE_EXACT, 1, false, false),
            new TC(ROUND_TIES_TO_EVEN, RESIDUE_EXACT, 3, true, false),

            // roundTiesToAway
            new TC(ROUND_TIES_TO_AWAY, RESIDUE_HALF, 8, false, true),
            new TC(ROUND_TIES_TO_AWAY, RESIDUE_HALF, 0, true, true),
            new TC(ROUND_TIES_TO_AWAY, RESIDUE_HALF, 7, false, true),
            new TC(ROUND_TIES_TO_AWAY, RESIDUE_HALF, 9, true, true),

            new TC(ROUND_TIES_TO_AWAY, RESIDUE_LT_HALF, 2, false, false),
            new TC(ROUND_TIES_TO_AWAY, RESIDUE_LT_HALF, 4, true, false),
            new TC(ROUND_TIES_TO_AWAY, RESIDUE_LT_HALF, 1, false, false),
            new TC(ROUND_TIES_TO_AWAY, RESIDUE_LT_HALF, 3, true, false),

            new TC(ROUND_TIES_TO_AWAY, RESIDUE_GT_HALF, 6, false, true),
            new TC(ROUND_TIES_TO_AWAY, RESIDUE_GT_HALF, 8, true, true),
            new TC(ROUND_TIES_TO_AWAY, RESIDUE_GT_HALF, 1, false, true),
            new TC(ROUND_TIES_TO_AWAY, RESIDUE_GT_HALF, 3, true, true),

            new TC(ROUND_TIES_TO_AWAY, RESIDUE_EXACT, 2, false, false),
            new TC(ROUND_TIES_TO_AWAY, RESIDUE_EXACT, 4, true, false),
            new TC(ROUND_TIES_TO_AWAY, RESIDUE_EXACT, 3, false, false),
            new TC(ROUND_TIES_TO_AWAY, RESIDUE_EXACT, 5, true, false),

            // roundTowardZero
            new TC(ROUND_TOWARD_ZERO, RESIDUE_HALF, 6, false, false),
            new TC(ROUND_TOWARD_ZERO, RESIDUE_HALF, 8, true, false),
            new TC(ROUND_TOWARD_ZERO, RESIDUE_HALF, 9, false, false),
            new TC(ROUND_TOWARD_ZERO, RESIDUE_HALF, 1, true, false),

            new TC(ROUND_TOWARD_ZERO, RESIDUE_LT_HALF, 0, false, false),
            new TC(ROUND_TOWARD_ZERO, RESIDUE_LT_HALF, 2, true, false),
            new TC(ROUND_TOWARD_ZERO, RESIDUE_LT_HALF, 3, false, false),
            new TC(ROUND_TOWARD_ZERO, RESIDUE_LT_HALF, 5, true, false),

            new TC(ROUND_TOWARD_ZERO, RESIDUE_GT_HALF, 4, false, false),
            new TC(ROUND_TOWARD_ZERO, RESIDUE_GT_HALF, 6, true, false),
            new TC(ROUND_TOWARD_ZERO, RESIDUE_GT_HALF, 3, false, false),
            new TC(ROUND_TOWARD_ZERO, RESIDUE_GT_HALF, 5, true, false),

            new TC(ROUND_TOWARD_ZERO, RESIDUE_EXACT, 8, false, false),
            new TC(ROUND_TOWARD_ZERO, RESIDUE_EXACT, 0, true, false),
            new TC(ROUND_TOWARD_ZERO, RESIDUE_EXACT, 5, false, false),
            new TC(ROUND_TOWARD_ZERO, RESIDUE_EXACT, 7, true, false),

            // roundTowardPositive
            new TC(ROUND_TOWARD_POSITIVE, RESIDUE_HALF, 2, false, true),
            new TC(ROUND_TOWARD_POSITIVE, RESIDUE_HALF, 4, true, false),
            new TC(ROUND_TOWARD_POSITIVE, RESIDUE_HALF, 1, false, true),
            new TC(ROUND_TOWARD_POSITIVE, RESIDUE_HALF, 3, true, false),

            new TC(ROUND_TOWARD_POSITIVE, RESIDUE_LT_HALF, 6, false, true),
            new TC(ROUND_TOWARD_POSITIVE, RESIDUE_LT_HALF, 8, true, false),
            new TC(ROUND_TOWARD_POSITIVE, RESIDUE_LT_HALF, 5, false, true),
            new TC(ROUND_TOWARD_POSITIVE, RESIDUE_LT_HALF, 7, true, false),

            new TC(ROUND_TOWARD_POSITIVE, RESIDUE_GT_HALF, 0, false, true),
            new TC(ROUND_TOWARD_POSITIVE, RESIDUE_GT_HALF, 0, true, false),
            new TC(ROUND_TOWARD_POSITIVE, RESIDUE_GT_HALF, 5, false, true),
            new TC(ROUND_TOWARD_POSITIVE, RESIDUE_GT_HALF, 7, true, false),

            new TC(ROUND_TOWARD_POSITIVE, RESIDUE_EXACT, 0, false, false),
            new TC(ROUND_TOWARD_POSITIVE, RESIDUE_EXACT, 0, true, false),
            new TC(ROUND_TOWARD_POSITIVE, RESIDUE_EXACT, 7, false, false),
            new TC(ROUND_TOWARD_POSITIVE, RESIDUE_EXACT, 9, true, false),

            // roundTowardNegative
            new TC(ROUND_TOWARD_NEGATIVE, RESIDUE_HALF, 0, false, false),
            new TC(ROUND_TOWARD_NEGATIVE, RESIDUE_HALF, 0, true, true),
            new TC(ROUND_TOWARD_NEGATIVE, RESIDUE_HALF, 3, false, false),
            new TC(ROUND_TOWARD_NEGATIVE, RESIDUE_HALF, 5, true, true),

            new TC(ROUND_TOWARD_NEGATIVE, RESIDUE_LT_HALF, 0, false, false),
            new TC(ROUND_TOWARD_NEGATIVE, RESIDUE_LT_HALF, 0, true, true),
            new TC(ROUND_TOWARD_NEGATIVE, RESIDUE_LT_HALF, 7, false, false),
            new TC(ROUND_TOWARD_NEGATIVE, RESIDUE_LT_HALF, 9, true, true),

            new TC(ROUND_TOWARD_NEGATIVE, RESIDUE_GT_HALF, 0, false, false),
            new TC(ROUND_TOWARD_NEGATIVE, RESIDUE_GT_HALF, 0, true, true),
            new TC(ROUND_TOWARD_NEGATIVE, RESIDUE_GT_HALF, 7, false, false),
            new TC(ROUND_TOWARD_NEGATIVE, RESIDUE_GT_HALF, 9, true, true),

            new TC(ROUND_TOWARD_NEGATIVE, RESIDUE_EXACT, 0, false, false),
            new TC(ROUND_TOWARD_NEGATIVE, RESIDUE_EXACT, 0, true, false),
            new TC(ROUND_TOWARD_NEGATIVE, RESIDUE_EXACT, 9, false, false),
            new TC(ROUND_TOWARD_NEGATIVE, RESIDUE_EXACT, 1, true, false),

            // roundAwayFromZero (GDAS round-up): up on any nonzero residue, either sign
            new TC(ROUND_AWAY_FROM_ZERO, RESIDUE_LT_HALF, 0, false, true),
            new TC(ROUND_AWAY_FROM_ZERO, RESIDUE_LT_HALF, 3, true, true),
            new TC(ROUND_AWAY_FROM_ZERO, RESIDUE_LT_HALF, 5, false, true),
            new TC(ROUND_AWAY_FROM_ZERO, RESIDUE_LT_HALF, 8, true, true),
            new TC(ROUND_AWAY_FROM_ZERO, RESIDUE_HALF, 0, false, true),
            new TC(ROUND_AWAY_FROM_ZERO, RESIDUE_HALF, 3, true, true),
            new TC(ROUND_AWAY_FROM_ZERO, RESIDUE_HALF, 5, false, true),
            new TC(ROUND_AWAY_FROM_ZERO, RESIDUE_HALF, 8, true, true),
            new TC(ROUND_AWAY_FROM_ZERO, RESIDUE_GT_HALF, 0, false, true),
            new TC(ROUND_AWAY_FROM_ZERO, RESIDUE_GT_HALF, 3, true, true),
            new TC(ROUND_AWAY_FROM_ZERO, RESIDUE_GT_HALF, 5, false, true),
            new TC(ROUND_AWAY_FROM_ZERO, RESIDUE_GT_HALF, 8, true, true),
            new TC(ROUND_AWAY_FROM_ZERO, RESIDUE_EXACT, 0, false, false),
            new TC(ROUND_AWAY_FROM_ZERO, RESIDUE_EXACT, 3, true, false),
            new TC(ROUND_AWAY_FROM_ZERO, RESIDUE_EXACT, 5, false, false),
            new TC(ROUND_AWAY_FROM_ZERO, RESIDUE_EXACT, 8, true, false));
    }

    @ParameterizedTest
    @MethodSource("roundingCases")
    void ulpBiasCase(TC tc) {
        boolean isOdd = (tc.lsdw() & 1) != 0;
        boolean observedRoundUp = needsRoundUp(tc.roundingDirection(), tc.sign(), isOdd, tc.residue());
        assertEquals(tc.expectedRoundUp(), observedRoundUp, tc.toString());
    }
}
