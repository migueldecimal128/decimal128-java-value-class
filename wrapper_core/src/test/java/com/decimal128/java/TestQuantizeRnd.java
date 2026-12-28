// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

// The quantize _rnd rung, through the public wrapper: Rounding.quantized
// carries a rounding direction with NO flag sink, and agrees with the
// DecimalContext.quantized (flag-bearing) rung fed the same direction.
class TestQuantizeRnd {

    private static Decimal128 d(String s) {
        return Decimal128.parse(s);
    }

    @Test
    void roundingQuantizeHonorsDirection() {
        Decimal128 x = d("2.175");
        Decimal128 q = d("0.01");

        // toward-zero truncates, ties-even rounds — direction is load-bearing.
        assertTrue(Rounding.TOWARD_ZERO.quantized(x, q).isEqual(d("2.17")));
        assertTrue(Rounding.TIES_TO_EVEN.quantized(x, q).isEqual(d("2.18")));

        // bare instance method is the ties-even form.
        assertTrue(x.quantized(q).isEqual(d("2.18")));
    }

    @Test
    void rndAgreesWithCtx() {
        Decimal128 x = d("2.175");
        Decimal128 q = d("0.01");
        for (Rounding r : new Rounding[] {Rounding.TOWARD_ZERO, Rounding.TIES_TO_EVEN, Rounding.TOWARD_POSITIVE,
                Rounding.TOWARD_NEGATIVE, Rounding.TIES_TO_AWAY}) {
            DecimalContext ctx = new DecimalContext(r);
            assertTrue(r.quantized(x, q).isEqual(ctx.quantized(x, q)), "quantize _rnd vs _ctx disagree for " + r);
        }
    }
}
