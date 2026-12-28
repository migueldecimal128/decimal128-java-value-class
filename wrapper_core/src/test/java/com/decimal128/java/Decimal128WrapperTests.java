// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

// Exercises the public wrapper surface end-to-end, through the `…wrapper` API a
// real consumer sees, sitting on top of the validated Core.
//
// Ported from the Swift/Kotlin WrapperTests. Java-specific adaptations:
//
//  1. Value equality is asserted with `isEqual` (IEEE), not `==`/`equals`: the
//     wrapper deliberately leaves `equals` at its identity default (deferred —
//     WrapperLayer.md §4.2).
//  2. No operator overloading: `+ - * /` and unary `-` are spelled `add`,
//     `subtract`, `multiply`, `divide`, `negate`. Compound assignment is a plain
//     reassignment. No `Comparable`/`sorted()`; sorting uses an `isLess` comparator.
class Decimal128WrapperTests {

    /** Parse a string known to be valid (the Swift `Decimal128("…")`). */
    private static Decimal128 d(String s) {
        Decimal128 v = Decimal128.parse(s);
        if (v == null) {
            throw new AssertionError("unparseable: " + s);
        }
        return v;
    }

    @Test
    void constructFromInt() {
        assertEquals("42", new Decimal128(42).toString());
        assertEquals("-7", new Decimal128(-7).toString());
        assertTrue(new Decimal128(0).isZero());
    }

    @Test
    void parseValidAndInvalid() {
        assertEquals("3.14", Decimal128.parse("3.14").toString());
        assertNotNull(Decimal128.parse("-1E+10"));
        assertNull(Decimal128.parse("not a number"));
    }

    @Test
    void constructionFromValueAndString() {
        Decimal128 a = new Decimal128(100);
        Decimal128 b = d("2.5");
        assertTrue(a.isEqual(new Decimal128(100)));
        assertEquals("2.5", b.toString());
    }

    @Test
    void arithmetic() {
        Decimal128 x = d("0.1");
        Decimal128 y = d("0.2");
        // The headline decimal property: 0.1 + 0.2 is exactly 0.3.
        assertEquals("0.3", x.add(y).toString());
        assertTrue(new Decimal128(6).multiply(new Decimal128(7)).isEqual(new Decimal128(42)));
        assertTrue(new Decimal128(10).subtract(new Decimal128(3)).isEqual(new Decimal128(7)));
        assertTrue(new Decimal128(1).divide(new Decimal128(4)).isEqual(d("0.25")));
    }

    @Test
    void accumulation() {
        // No compound operators in Java; reassign through the named methods.
        Decimal128 acc = new Decimal128(0);
        acc = acc.add(new Decimal128(5));
        acc = acc.subtract(new Decimal128(2));
        acc = acc.multiply(new Decimal128(4));
        assertTrue(acc.isEqual(new Decimal128(12)));
    }

    @Test
    void comparingAndSorting() {
        int[] raw = {3, 1, 2, -5, 10};
        List<Decimal128> unsorted = new ArrayList<>();
        for (int n : raw) {
            unsorted.add(new Decimal128(n));
        }
        unsorted.sort((p, q) -> {
            if (p.isLess(q)) {
                return -1;
            }
            if (q.isLess(p)) {
                return 1;
            }
            return 0;
        });
        int[] order = {-5, 1, 2, 3, 10};
        for (int i = 0; i < order.length; i++) {
            assertTrue(unsorted.get(i).isEqual(new Decimal128(order[i])));
        }
        assertTrue(new Decimal128(1).isLess(new Decimal128(2)));
        assertTrue(Decimal128.ZERO.isEqual(new Decimal128(0)));
    }

    @Test
    void ieeeEqualitySemantics() {
        // +0 == -0, and NaN != NaN, matching Double.
        assertTrue(new Decimal128(0).isEqual(new Decimal128(0).negate()));
        assertFalse(Decimal128.NAN.isEqual(Decimal128.NAN));
        assertFalse(Decimal128.NAN.isLess(new Decimal128(1)));
    }

    @Test
    void signAndMagnitude() {
        assertEquals("-3", new Decimal128(3).negate().toString());
        assertTrue(new Decimal128(-9).abs().isEqual(new Decimal128(9)));
        Decimal128 v = new Decimal128(4);
        v = v.negate();
        assertTrue(v.isEqual(new Decimal128(-4)));
    }

    @Test
    void classification() {
        assertTrue(Decimal128.POSITIVE_INFINITY.isInfinite());
        assertTrue(Decimal128.POSITIVE_INFINITY.negate().isInfinite());
        assertTrue(Decimal128.NAN.isNaN());
        assertTrue(Decimal128.SIGNALING_NAN.isSignalingNaN());
        assertTrue(new Decimal128(0).isFinite());
        assertTrue(new Decimal128(-1).isNegative());
        assertFalse(new Decimal128(1).isNegative());
    }

    @Test
    void roundingModeBridge() {
        Decimal128 third = Rounding.TOWARD_ZERO.divide(new Decimal128(1), new Decimal128(3));
        // Toward-zero keeps the last digit a 3, never rounding the tail up.
        assertTrue(third.string().endsWith("3"));

        Decimal128 up = Rounding.TOWARD_POSITIVE.divide(new Decimal128(1), new Decimal128(3));
        assertTrue(up.string().endsWith("4"));
    }

    @Test
    void formatStyles() {
        Decimal128 v = d("1500");
        assertEquals("1500", v.string(DecimalStyle.AUTOMATIC));
        assertEquals("1.500E+3", v.string(DecimalStyle.EXPONENTIAL));
        assertEquals("1500E+0", v.string(DecimalStyle.COEFFICIENT_EXPONENT));
        assertEquals("+1500E+0", v.string(DecimalStyle.INTEL_LIBBID));
        assertEquals("-50E-3", d("-0.050").string(DecimalStyle.INTEL_LIBBID));
        assertEquals("-Inf", d("-Infinity").string(DecimalStyle.INTEL_LIBBID));
        // No NaN payload in this style.
        assertEquals("+NaN", d("NaN12").string(DecimalStyle.INTEL_LIBBID));
        assertEquals("-SNaN", d("-sNaN").string(DecimalStyle.INTEL_LIBBID));
        // Engineering keeps a value within plain range as-is.
        assertEquals("1500", v.string(DecimalStyle.ENGINEERING));

        Decimal128 w = d("0.00001234");
        assertEquals("1.234E-5", w.string(DecimalStyle.EXPONENTIAL));
        assertEquals("0.00001234", w.string());
    }

    @Test
    void decimalFlagsBitLayout() {
        // Raw bit positions are load-bearing: they must equal the core's
        // Exception754 ordering so a snapshot crosses as a bare int.
        assertEquals(1 << 0, DecimalFlags.INVALID_OPERATION.rawValue);
        assertEquals(1 << 1, DecimalFlags.DIVISION_BY_ZERO.rawValue);
        assertEquals(1 << 2, DecimalFlags.OVERFLOW.rawValue);
        assertEquals(1 << 3, DecimalFlags.UNDERFLOW.rawValue);
        assertEquals(1 << 4, DecimalFlags.INEXACT.rawValue);
    }

    @Test
    void decimalFlagsSetAlgebra() {
        DecimalFlags f = DecimalFlags.INEXACT.union(DecimalFlags.OVERFLOW);
        assertTrue(f.contains(DecimalFlags.OVERFLOW));
        assertFalse(f.contains(DecimalFlags.UNDERFLOW));
        assertEquals((1 << 4) | (1 << 2), f.rawValue);
        f = f.union(DecimalFlags.UNDERFLOW);
        assertTrue(f.contains(DecimalFlags.UNDERFLOW));
        // Round-trips through the raw int the core boundary hands back; the
        // value type gives structural equality.
        assertEquals(f, new DecimalFlags(f.rawValue));
        assertTrue(DecimalFlags.NONE.isEmpty());
    }

    @Test
    void contextAccumulatesAndClearsFlags() {
        DecimalContext ctx = new DecimalContext();
        assertTrue(ctx.raisedFlags().isEmpty());

        // 1/3 is inexact.
        ctx.divide(new Decimal128(1), new Decimal128(3));
        assertTrue(ctx.raisedFlags().contains(DecimalFlags.INEXACT));

        ctx.clearFlags();
        assertTrue(ctx.raisedFlags().isEmpty());

        // An exact operation raises nothing.
        ctx.add(new Decimal128(2), new Decimal128(2));
        assertTrue(ctx.raisedFlags().isEmpty());
    }

    @Test
    void contextSignalsDivisionByZero() {
        DecimalContext ctx = new DecimalContext();
        Decimal128 result = ctx.divide(new Decimal128(1), new Decimal128(0));
        assertTrue(result.isInfinite());
        assertTrue(ctx.raisedFlags().contains(DecimalFlags.DIVISION_BY_ZERO));
    }

    @Test
    void contextRoundingDirects() {
        DecimalContext down = new DecimalContext(Rounding.TOWARD_ZERO);
        DecimalContext up = new DecimalContext(Rounding.TOWARD_POSITIVE);
        Decimal128 a = down.divide(new Decimal128(2), new Decimal128(3));
        Decimal128 b = up.divide(new Decimal128(2), new Decimal128(3));
        assertTrue(a.string().endsWith("6"));   // 0.666…6 truncated
        assertTrue(b.string().endsWith("7"));   // rounded up
        assertTrue(down.raisedFlags().contains(DecimalFlags.INEXACT));
    }

    @Test
    void squareRootAndFma() {
        assertTrue(new Decimal128(144).sqrt().isEqual(new Decimal128(12)));
        assertTrue(new Decimal128(9).sqrt().isEqual(new Decimal128(3)));
        // a*b + c = 2*3 + 1 with a single rounding.
        assertTrue(Decimal128.fma(new Decimal128(2), new Decimal128(3), new Decimal128(1)).isEqual(new Decimal128(7)));

        DecimalContext ctx = new DecimalContext();
        ctx.sqrt(new Decimal128(2));   // √2 is inexact
        assertTrue(ctx.raisedFlags().contains(DecimalFlags.INEXACT));
    }

    @Test
    void transcendentals() {
        assertTrue(new Decimal128(0).exp().isEqual(new Decimal128(1)));      // e^0 = 1
        assertTrue(new Decimal128(2).exp10().isEqual(new Decimal128(100)));  // 10^2 = 100
        assertTrue(new Decimal128(1).log().isEqual(new Decimal128(0)));       // ln 1 = 0
        assertTrue(d("1000").log10().isEqual(new Decimal128(3)));            // log10 1000 = 3
    }

    @Test
    void remainders() {
        // Truncating: quotient toward zero (5/3 -> 1, rem 2).
        assertTrue(new Decimal128(5).remainderTrunc(new Decimal128(3)).isEqual(new Decimal128(2)));
        // IEEE nearest: quotient to nearest even (5/3 -> 2, rem -1).
        assertTrue(new Decimal128(5).remainderNear(new Decimal128(3)).isEqual(new Decimal128(-1)));
    }

    @Test
    void roundToIntegral() {
        assertTrue(d("2.5").rint().isEqual(new Decimal128(2)));   // ties to even
        assertTrue(d("3.5").rint().isEqual(new Decimal128(4)));   // ties to even
        assertTrue(Rounding.TOWARD_ZERO.roundToIntegral(d("2.5")).isEqual(new Decimal128(2)));
        assertTrue(Rounding.TOWARD_POSITIVE.roundToIntegral(d("2.5")).isEqual(new Decimal128(3)));

        DecimalContext ctx = new DecimalContext();
        ctx.roundToIntegral(d("2.5"));
        assertTrue(ctx.raisedFlags().contains(DecimalFlags.INEXACT));
    }

    @Test
    void adjacentValues() {
        assertFalse(new Decimal128(1).nextUp().isLess(new Decimal128(1)));
        assertTrue(new Decimal128(1).isLess(new Decimal128(1).nextUp()));
        assertTrue(new Decimal128(1).nextDown().isLess(new Decimal128(1)));
    }

    @Test
    void scaleAndQuantum() {
        assertTrue(new Decimal128(5).scaleB(2).isEqual(new Decimal128(500)));
        Decimal128 v = d("2.5");
        assertEquals("2.5", v.quantized(d("0.1")).string());
        assertEquals("2", v.quantized(new Decimal128(1)).string());   // to integer, ties to even
        assertTrue(v.hasSameQuantum(d("0.1")));
        assertFalse(v.hasSameQuantum(new Decimal128(1)));
    }

    @Test
    void minMax() {
        assertTrue(Decimal128.minimum(new Decimal128(2), new Decimal128(5)).isEqual(new Decimal128(2)));
        assertTrue(Decimal128.maximum(new Decimal128(2), new Decimal128(5)).isEqual(new Decimal128(5)));
        assertTrue(Decimal128.minimumMagnitude(new Decimal128(-3), new Decimal128(2)).isEqual(new Decimal128(2)));
        assertTrue(Decimal128.maximumMagnitude(new Decimal128(-3), new Decimal128(2)).isEqual(new Decimal128(-3)));
        // NaN propagates (IEEE 754-2019 minimum/maximum).
        assertTrue(Decimal128.minimum(Decimal128.NAN, new Decimal128(5)).isNaN());
    }

    @Test
    void finerClassification() {
        assertTrue(new Decimal128(1).isNormal());
        assertFalse(new Decimal128(0).isNormal());
        assertTrue(new Decimal128(1).isCanonical());
        assertFalse(new Decimal128(1).isSubnormal());
        assertTrue(d("1E-6176").isSubnormal());
    }

    @Test
    void totalOrderAndCopySign() {
        assertTrue(new Decimal128(1).isTotallyOrderedBelowOrEqualTo(new Decimal128(2)));
        assertFalse(new Decimal128(2).isTotallyOrderedBelowOrEqualTo(new Decimal128(1)));
        // NaN is greatest in total order.
        assertTrue(new Decimal128(1).isTotallyOrderedBelowOrEqualTo(Decimal128.NAN));

        // magnitude of 5, sign taken from -1 → -5.
        assertTrue(new Decimal128(5).copySign(new Decimal128(-1)).isEqual(new Decimal128(-5)));
        assertTrue(new Decimal128(-5).copySign(new Decimal128(1)).isEqual(new Decimal128(5)));
    }

    @Test
    void threeWayCompare() {
        assertEquals(DecimalComparison.ASCENDING, new Decimal128(1).comparePartial(new Decimal128(2)));
        assertEquals(DecimalComparison.EQUAL, new Decimal128(2).comparePartial(new Decimal128(2)));
        assertEquals(DecimalComparison.DESCENDING, new Decimal128(3).comparePartial(new Decimal128(2)));
        assertEquals(DecimalComparison.UNORDERED, Decimal128.NAN.comparePartial(new Decimal128(1)));
        // Cohorts compare numerically equal under the IEEE compare.
        assertEquals(DecimalComparison.EQUAL, d("1.0").comparePartial(d("1.00")));
    }

    @Test
    void compareSignalsOnNaN() {
        // Quiet compare: a quiet NaN does not signal; a signaling NaN does.
        DecimalContext q = new DecimalContext();
        q.comparePartial(Decimal128.NAN, new Decimal128(1));
        assertTrue(q.raisedFlags().isEmpty());

        DecimalContext s = new DecimalContext();
        s.comparePartial(Decimal128.SIGNALING_NAN, new Decimal128(1));
        assertTrue(s.raisedFlags().contains(DecimalFlags.INVALID_OPERATION));

        // Signaling compare: even a quiet NaN signals.
        DecimalContext sig = new DecimalContext();
        DecimalComparison r = sig.comparePartialSignaling(Decimal128.NAN, new Decimal128(1));
        assertEquals(DecimalComparison.UNORDERED, r);
        assertTrue(sig.raisedFlags().contains(DecimalFlags.INVALID_OPERATION));
    }

    @Test
    void totalOrderingThreeWay() {
        assertEquals(DecimalComparison.ASCENDING, new Decimal128(1).totalOrdering(new Decimal128(2)));
        assertEquals(DecimalComparison.EQUAL, new Decimal128(2).totalOrdering(new Decimal128(2)));
        // Distinct cohorts are NOT equal under total order.
        assertTrue(d("1.0").totalOrdering(d("1.00")) != DecimalComparison.EQUAL);
        // Magnitude total order ignores sign.
        assertEquals(DecimalComparison.EQUAL, new Decimal128(-5).totalMagnitudeOrdering(new Decimal128(5)));
    }

    @Test
    void ieeePredicates() {
        assertTrue(new Decimal128(1).isEqual(new Decimal128(1)));
        assertTrue(new Decimal128(1).isLess(new Decimal128(2)));
        assertTrue(new Decimal128(2).isLessThanOrEqualTo(new Decimal128(2)));
        assertTrue(Decimal128.NAN.isUnordered(new Decimal128(1)));
        assertFalse(new Decimal128(1).isUnordered(new Decimal128(2)));
        // NaN is unequal and not less-than anything.
        assertFalse(Decimal128.NAN.isEqual(Decimal128.NAN));
        assertFalse(Decimal128.NAN.isLess(new Decimal128(1)));
    }

    @Test
    void integerDivisionAndRemainder() {
        assertTrue(new Decimal128(7).divideToIntegralValue(new Decimal128(2)).isEqual(new Decimal128(3)));
        DecimalContext ctx = new DecimalContext();
        Decimal128 r = ctx.remainderNear(new Decimal128(7), new Decimal128(0));
        assertTrue(r.isNaN());
        assertTrue(ctx.raisedFlags().contains(DecimalFlags.INVALID_OPERATION));
    }

    @Test
    void minMaxNumberIgnoresNaN() {
        // "Number" forms return the number when one operand is NaN…
        assertTrue(Decimal128.maximumNumber(Decimal128.NAN, new Decimal128(5)).isEqual(new Decimal128(5)));
        assertTrue(Decimal128.minimumNumber(new Decimal128(2), Decimal128.NAN).isEqual(new Decimal128(2)));
        // …whereas the propagating forms yield NaN.
        assertTrue(Decimal128.maximum(Decimal128.NAN, new Decimal128(5)).isNaN());
    }

    @Test
    void contextParseIEEE() {
        // Valid, in-precision: exact, no flags.
        DecimalContext ctx = new DecimalContext();
        assertEquals("3.14", ctx.parseOrNaN("3.14").string());
        assertTrue(ctx.raisedFlags().isEmpty());

        // Over-precision literal (35 digits) is rounded → inexact.
        DecimalContext ctxRound = new DecimalContext();
        Decimal128 v = ctxRound.parseOrNaN("1.0000000000000000000000000000000005");
        assertTrue(v.isFinite());
        assertTrue(ctxRound.raisedFlags().contains(DecimalFlags.INEXACT));

        // Malformed input → quiet NaN + invalidOperation (never null/trap).
        DecimalContext ctxBad = new DecimalContext();
        assertTrue(ctxBad.parseOrNaN("not a number").isNaN());
        assertTrue(ctxBad.raisedFlags().contains(DecimalFlags.INVALID_OPERATION));

        // Rounding direction governs the over-precision rounding.
        DecimalContext up = new DecimalContext(Rounding.TOWARD_POSITIVE);
        Decimal128 r = up.parseOrNaN("1.0000000000000000000000000000000001");
        assertTrue(r.string().endsWith("1"));   // rounded up at the 34th digit
    }

    @Test
    void classAndQuantumExponent() {
        assertEquals(DecimalClass.POSITIVE_NORMAL, new Decimal128(1).decimalClass());
        assertEquals(DecimalClass.NEGATIVE_NORMAL, new Decimal128(-1).decimalClass());
        assertEquals(DecimalClass.POSITIVE_ZERO, new Decimal128(0).decimalClass());
        assertEquals(DecimalClass.NEGATIVE_ZERO, new Decimal128(0).negate().decimalClass());
        assertEquals(DecimalClass.POSITIVE_INFINITY, Decimal128.POSITIVE_INFINITY.decimalClass());
        assertEquals(DecimalClass.QUIET_NAN, Decimal128.NAN.decimalClass());
        assertEquals(DecimalClass.SIGNALING_NAN, Decimal128.SIGNALING_NAN.decimalClass());
        assertEquals(DecimalClass.POSITIVE_SUBNORMAL, d("1E-6176").decimalClass());

        // Quantum exponent = the value's decimal (stored) exponent.
        assertEquals(-2, d("1.00").quantumExponent());
        assertEquals(5, d("1E5").quantumExponent());
        // NaN is an invalid quantum query.
        DecimalContext ctx = new DecimalContext();
        ctx.quantumExponent(Decimal128.NAN);
        assertTrue(ctx.raisedFlags().contains(DecimalFlags.INVALID_OPERATION));
    }

    @Test
    void toInt64Conversions() {
        Decimal128 threeSeven = d("3.7");
        Decimal128 twoFive = d("2.5");

        // (a) Range guard: rounding-independent, range only (not integrality).
        // Java has no unsigned integer type, so only the signed guard exists.
        assertTrue(threeSeven.fitsInLong());
        assertTrue(threeSeven.negate().fitsInLong());
        assertFalse(d("1E100").fitsInLong());
        assertFalse(Decimal128.NAN.fitsInLong());
        assertFalse(Decimal128.POSITIVE_INFINITY.fitsInLong());

        // (b) Fallible-exact: succeeds only for exact integers in range, else throws.
        assertEquals(3L, new Decimal128(3).longValueExact());
        assertEquals(-3L, new Decimal128(-3).longValueExact());
        assertThrows(ArithmeticException.class, () -> threeSeven.longValueExact());       // fractional
        assertThrows(ArithmeticException.class, () -> d("1E100").longValueExact());       // out of range
        assertThrows(ArithmeticException.class, () -> Decimal128.NAN.longValueExact());   // NaN
        assertThrows(ArithmeticException.class,
                () -> Decimal128.POSITIVE_INFINITY.longValueExact());                     // infinity

        // (c) Directed forms round a fraction (unchanged).
        assertEquals(4L, Rounding.TIES_TO_EVEN.toInt64(threeSeven));
        assertEquals(2L, Rounding.TIES_TO_EVEN.toInt64(twoFive));      // ties to even
        assertEquals(3L, Rounding.TOWARD_POSITIVE.toInt64(twoFive));

        // signal-inexact variant records a discarded fraction…
        DecimalContext ctx = new DecimalContext(Rounding.TOWARD_ZERO);
        ctx.toInt64SignalingInexact(threeSeven);
        assertTrue(ctx.raisedFlags().contains(DecimalFlags.INEXACT));
        // …but an exact value raises nothing.
        DecimalContext ctxExact = new DecimalContext(Rounding.TOWARD_ZERO);
        ctxExact.toInt64SignalingInexact(new Decimal128(5));
        assertTrue(ctxExact.raisedFlags().isEmpty());

        // Out-of-range is an invalid conversion.
        DecimalContext ctxRange = new DecimalContext(Rounding.TOWARD_ZERO);
        ctxRange.toInt64(d("1E100"));
        assertTrue(ctxRange.raisedFlags().contains(DecimalFlags.INVALID_OPERATION));
    }

    @Test
    void bidDpdInterchange() {
        // Both encodings round-trip losslessly, preserving value AND cohort.
        long[] bits = new long[2];
        for (String s : List.of("3.14", "-1E+10", "0", "-0", "1.00", "Infinity", "-Infinity", "NaN")) {
            Decimal128 v = d(s);
            String raw = v.string(DecimalStyle.COEFFICIENT_EXPONENT);
            v.toBid128(bits);
            Decimal128 fromBid = Decimal128.fromBid128(bits[0], bits[1]);
            v.toDpd128(bits);
            Decimal128 fromDpd = Decimal128.fromDpd128(bits[0], bits[1]);
            assertEquals(raw, fromBid.string(DecimalStyle.COEFFICIENT_EXPONENT));
            assertEquals(raw, fromDpd.string(DecimalStyle.COEFFICIENT_EXPONENT));
        }
        // Cohort survives the round trip (1.00 stays 1.00, not 1).
        Decimal128 oneHundredths = d("1.00");
        oneHundredths.toDpd128(bits);
        Decimal128 rt = Decimal128.fromDpd128(bits[0], bits[1]);
        assertEquals("1.00", rt.string());
        // The two encodings of the same value decode equal.
        Decimal128 fortyTwo = new Decimal128(42);
        fortyTwo.toBid128(bits);
        assertTrue(Decimal128.fromBid128(bits[0], bits[1]).isEqual(fortyTwo));
    }

    @Test
    void stripTrailingZerosAndLogB() {
        assertEquals("1.2", d("1.200").stripTrailingZeros().string());
        assertTrue(d("1000").logB().isEqual(new Decimal128(3)));   // adjusted exponent

        DecimalContext ctx = new DecimalContext();
        Decimal128 r = ctx.logB(new Decimal128(0));
        assertTrue(r.isInfinite() && r.isNegative());              // logB(0) = -∞
        assertTrue(ctx.raisedFlags().contains(DecimalFlags.DIVISION_BY_ZERO));
    }
}
