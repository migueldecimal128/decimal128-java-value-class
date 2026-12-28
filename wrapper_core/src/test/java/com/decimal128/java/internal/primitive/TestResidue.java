// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.primitive;

import static com.decimal128.java.internal.primitive.Residue.RESIDUE_EXACT;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_GT_HALF;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_HALF;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_LT_HALF;
import static com.decimal128.java.internal.primitive.Residue.residueFromDecimalDigit;
import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

// Residue conformance (D17): the (round << 1) | sticky encoding, and the
// single-discarded-digit map (0 -> EXACT, 1-4 -> LT_HALF, 5 -> HALF,
// 6-9 -> GT_HALF).
class TestResidue {

    @Test
    void encodingValuesAreFrozen() {
        assertEquals(0, RESIDUE_EXACT);
        assertEquals(1, RESIDUE_LT_HALF);
        assertEquals(2, RESIDUE_HALF);
        assertEquals(3, RESIDUE_GT_HALF);
    }

    @Test
    void fromDecimalDigit_mapsEachDigit() {
        assertEquals(RESIDUE_EXACT, residueFromDecimalDigit(0));
        assertEquals(RESIDUE_LT_HALF, residueFromDecimalDigit(1));
        assertEquals(RESIDUE_LT_HALF, residueFromDecimalDigit(4));
        assertEquals(RESIDUE_HALF, residueFromDecimalDigit(5));
        assertEquals(RESIDUE_GT_HALF, residueFromDecimalDigit(6));
        assertEquals(RESIDUE_GT_HALF, residueFromDecimalDigit(9));
    }
}
