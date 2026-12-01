// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core;

import static com.decimal128.java.internal.core.D128Parse.d48_parse;
import static com.decimal128.java.internal.core.D48.D48_ZERO;
import static com.decimal128.java.internal.core.D48.d48_digitLen;
import static com.decimal128.java.internal.core.D48.d48_fromInt32;
import static com.decimal128.java.internal.core.D48.d48_isZero;
import static com.decimal128.java.internal.core.D48.d48_multiply;
import static com.decimal128.java.internal.core.D48.d48_negated;
import static com.decimal128.java.internal.core.D48.d48_qExp;
import static com.decimal128.java.internal.core.D48.d48_sciExp;
import static com.decimal128.java.internal.core.D48.d48_signFlag;
import static com.decimal128.java.internal.core.D48.d48_square;
import static com.decimal128.java.internal.core.D48AddSub.d48_add;
import static com.decimal128.java.internal.core.D48AddSub.d48_subtract;
import static com.decimal128.java.internal.core.D48Compare.d48_cmpMag;
import static com.decimal128.java.internal.core.D48Div.d48_divide;
import static com.decimal128.java.internal.core.D48Finalize.d48_finalize_320;
import static com.decimal128.java.internal.core.D48Fma.d48_fma;
import static com.decimal128.java.internal.core.D48RoundToIntegral.d48_roundToIntegralTiesToAway;
import static com.decimal128.java.internal.core.D48RoundToIntegral.d48_roundToIntegralTowardNegative;
import static com.decimal128.java.internal.core.D48RoundToIntegral.d48_toLongOrMin;
import static com.decimal128.java.internal.core.D48Sqrt.d48_sqrt;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_EXACT;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_LT_HALF;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.decimal128.java.internal.primitive.U320;
import com.decimal128.java.internal.primitive.U320Mul;
import java.io.IOException;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

// The D48 domain (D48JavaWorkOrder.md Phase 2; Swift TestD48.swift): every D48
// operation against the Python decimal prec=48 oracle in resources/d48/ops.txt
// (22,505 vectors, from decimal128-workorder/d48-prototype/gen_d48_vectors.py),
// bit for bit -- sign, qExp and coefficient; a zero result only has to be zero
// (the domain has no −0 and no zero cohort). Plus the Zig prototype's unit
// tests, as Swift ported them. ops.txt is read from the resources submodule at
// run time (J-11), through the `resources.dir` property the test task sets.
class TestD48 {

    private static D48 d48(String s) {
        return d48_parse(s);
    }

    private static final BigInteger MASK64 = BigInteger.ONE.shiftLeft(64).subtract(BigInteger.ONE);

    /// A U320 in decimal (test-only, through BigInteger).
    private static String decimal(long dw0, long dw1, long dw2, long dw3, long dw4) {
        BigInteger r = BigInteger.ZERO;
        for (long dw : new long[] {dw4, dw3, dw2, dw1, dw0}) {
            r = r.shiftLeft(64).add(BigInteger.valueOf(dw).and(MASK64));
        }
        return r.toString();
    }

    private static String show(D48 v) {
        return (d48_signFlag(v) ? "-" : "") + decimal(v.coeffDw0, v.coeffDw1, v.coeffDw2, 0L, 0L) + "E"
            + d48_qExp(v);
    }

    private static boolean sameD48(D48 got, D48 want) {
        if (d48_isZero(want)) {
            return d48_isZero(got);
        }
        return (got.qExpAndSignBit == want.qExpAndSignBit) && (got.coeffDw0 == want.coeffDw0)
            && (got.coeffDw1 == want.coeffDw1) && (got.coeffDw2 == want.coeffDw2);
    }

    private record Run(int total, List<String> failures) {
    }

    /// Run `op args -> expected` lines; returns the failing lines with what D48 gave.
    private static Run runVectors(List<String> lines) {
        int total = 0;
        List<String> failures = new ArrayList<>();
        for (String line : lines) {
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            String[] tok = line.split(" ");
            String op = tok[0];
            int arrow = List.of(tok).indexOf("->");
            List<D48> args = new ArrayList<>();
            for (int i = 1; i < arrow; i++) {
                args.add(d48(tok[i]));
            }
            String expected = tok[arrow + 1];
            total += 1;
            boolean ok;
            String got;
            switch (op) {
                case "cmp": {
                    int r = d48_cmpMag(args.get(0), args.get(1));
                    ok = r == Integer.parseInt(expected);
                    got = Integer.toString(r);
                    break;
                }
                case "tol": {
                    long r = d48_toLongOrMin(args.get(0));
                    ok = r == (expected.equals("MIN") ? Long.MIN_VALUE : Long.parseLong(expected));
                    got = Long.toString(r);
                    break;
                }
                default: {
                    D48 r;
                    switch (op) {
                        case "add": r = d48_add(args.get(0), args.get(1)); break;
                        case "sub": r = d48_subtract(args.get(0), args.get(1)); break;
                        case "mul": r = d48_multiply(args.get(0), args.get(1)); break;
                        case "sqr": r = d48_square(args.get(0)); break;
                        case "div": r = d48_divide(args.get(0), args.get(1)); break;
                        case "fma": r = d48_fma(args.get(0), args.get(1), args.get(2)); break;
                        case "sqrt": r = d48_sqrt(args.get(0)); break;
                        case "rta": r = d48_roundToIntegralTiesToAway(args.get(0)); break;
                        case "rtn": r = d48_roundToIntegralTowardNegative(args.get(0)); break;
                        default: throw new AssertionError("unknown op " + op);
                    }
                    ok = sameD48(r, d48(expected));
                    got = show(r);
                    break;
                }
            }
            if (!ok) {
                failures.add(line + "  got " + got);
            }
        }
        return new Run(total, failures);
    }

    @Test
    void matchesPythonDecimalPrec48Oracle() throws IOException {
        String dir = System.getProperty("resources.dir", "resources");
        List<String> lines = Files.readAllLines(Path.of(dir, "d48", "ops.txt"), StandardCharsets.UTF_8);
        Run run = runVectors(lines);
        for (int i = 0; i < Math.min(20, run.failures().size()); i++) {
            System.out.println("D48 FAIL: " + run.failures().get(i));
        }
        System.out.println("=== TestD48 ops.txt: " + run.total() + " vectors, " + run.failures().size() + " failures ===");
        assertEquals(22_505, run.total());
        assertTrue(run.failures().isEmpty(), run.failures().size() + " of " + run.total() + " D48 vectors failed");
    }

    /// The gate's bite check: a corrupted expected value is reported.
    @Test
    void corruptedExpectedValueIsReported() {
        String good = "mul -82004105643687E169 10000000000000E-325 -> -820041056436870000000000000E-156";
        String bad = "mul -82004105643687E169 10000000000000E-325 -> -820041056436870000000000001E-156";
        assertTrue(runVectors(List.of(good)).failures().isEmpty());
        assertEquals(1, runVectors(List.of(bad)).failures().size());
    }

    // ----- Zig prototype unit tests, ported (via Swift) -----

    private static D48 f(boolean sign, int qExp, String coeff) {
        return d48((sign ? "-" : "") + coeff + "E" + qExp);
    }

    private static U320 pow10(long c, int k) {
        return U320Mul.mulPow10_320(c, 0L, 0L, 0L, 0L, k);
    }

    @Test
    void packUnpackSignQExpThreeLimbs() {
        String nines = "9".repeat(48);
        D48 a = f(true, -1234, nines);
        assertEquals(-1234, d48_qExp(a));
        assertTrue(d48_signFlag(a));
        assertEquals(48, d48_digitLen(a));
        assertTrue(!d48_signFlag(d48_negated(a)));
        assertTrue(d48_isZero(D48_ZERO));
    }

    @Test
    void multiplyKeepsExactProductsRoundsWideOnes() {
        D48 z = d48_multiply(f(false, 2, "6"), f(true, 3, "7"));   // 6e2 * -7e3 = -42e5
        assertTrue(d48_signFlag(z) && d48_qExp(z) == 5 && show(z).equals("-42E5"));
        // (10^48 - 1)^2 = 10^96 - 2·10^48 + 1 → rounds to 99..98 (48 digits), qExp 48.
        D48 sq = d48_square(f(false, 0, "9".repeat(48)));
        assertTrue(d48_digitLen(sq) == 48 && d48_qExp(sq) == 48);
        assertEquals("9".repeat(47) + "8E48", show(sq));
        assertEquals("-9E0", show(d48_fromInt32(-9)));
    }

    @Test
    void finalizeRoundsAndRescales() {
        // 49 nines → 10^48 after rounding → 10^47 at qExp 2.
        U320 p49 = pow10(1L, 49);
        U320 nines49 = U320.sub_320_320x320(p49.dw0, p49.dw1, p49.dw2, p49.dw3, p49.dw4, 1L, 0L, 0L, 0L, 0L);
        assertEquals("1" + "0".repeat(47) + "E2", show(d48_finalize_320(false, 0, nines49, RESIDUE_EXACT)));
        // 10^95 + 5·10^47: drop 48 → 10^47 (even), exactly half → keep; with a
        // sticky incoming residue → round up.
        U320 a = pow10(1L, 95);
        U320 b = pow10(5L, 47);
        U320 c = U320.add_320_320x320(a.dw0, a.dw1, a.dw2, a.dw3, a.dw4, b.dw0, b.dw1, b.dw2, b.dw3, b.dw4);
        assertEquals("1" + "0".repeat(47) + "E48", show(d48_finalize_320(false, 0, c, RESIDUE_EXACT)));
        assertEquals("1" + "0".repeat(46) + "1E48", show(d48_finalize_320(false, 0, c, RESIDUE_LT_HALF)));
    }

    @Test
    void cmpMagAlignsExponents() {
        assertEquals(1, d48_cmpMag(f(false, 2, "5"), f(false, 0, "5")));
        assertEquals(0, d48_cmpMag(f(false, 0, "12"), f(false, -1, "120")));
        assertEquals(-1, d48_cmpMag(f(true, 0, "3"), f(false, 0, "9")));
        assertEquals(1, d48_cmpMag(f(false, 100000, "1"), f(false, -100000, "7")));   // huge gap
        assertEquals(-1, d48_cmpMag(D48_ZERO, f(false, -100000, "7")));
        assertEquals(0, d48_cmpMag(D48_ZERO, D48_ZERO));
    }

    @Test
    void fmaBasicCancellationAndWorstCaseSum() {
        assertEquals("17E0", show(d48_fma(f(false, 0, "3"), f(false, 0, "4"), f(false, 0, "5"))));
        assertTrue(d48_isZero(d48_fma(f(false, 0, "3"), f(false, 0, "4"), f(true, 0, "12"))));
        // x = y = c = 10^48 - 1 at every exponent gap: the like-sign sum stays < 10^96.
        String nines = "9".repeat(48);
        for (int gap = -200; gap <= 200; gap++) {
            D48 r = d48_fma(f(false, 0, nines), f(false, 0, nines), f(false, gap, nines));
            assertEquals(48, d48_digitLen(r), "gap " + gap);
        }
    }

    @Test
    void dividePadsExactQuotientsTo48Digits() {
        D48 r = d48_divide(f(false, 0, "6"), f(false, 0, "3"));   // 2·10^47 at qExp -47
        assertEquals("2" + "0".repeat(47) + "E-47", show(r));
        assertEquals("3".repeat(48) + "E-48", show(d48_divide(f(false, 0, "1"), f(false, 0, "3"))));
        assertEquals("-" + "6".repeat(47) + "7E-48", show(d48_divide(f(false, 0, "2"), f(true, 0, "3"))));
    }

    @Test
    void squareRoot() {
        assertEquals(0, d48_sciExp(d48_sqrt(f(false, 0, "4"))));
        assertTrue(d48_isZero(d48_sqrt(D48_ZERO)));
        assertEquals("141421356237309504880168872420969807856967187538E-47", show(d48_sqrt(f(false, 0, "2"))));
    }

    @Test
    void roundToIntegralAndToLong() {
        assertEquals("3E0", show(d48_roundToIntegralTiesToAway(f(false, -1, "25"))));
        assertEquals("-3E0", show(d48_roundToIntegralTiesToAway(f(true, -1, "25"))));
        assertEquals("2E0", show(d48_roundToIntegralTowardNegative(f(false, -1, "27"))));
        assertEquals("-3E0", show(d48_roundToIntegralTowardNegative(f(true, -1, "21"))));
        assertTrue(d48_isZero(d48_roundToIntegralTiesToAway(f(false, -200, "7"))));
        assertEquals("-1E0", show(d48_roundToIntegralTowardNegative(f(true, -200, "7"))));
        assertEquals(0L, d48_toLongOrMin(D48_ZERO));
        assertEquals(500L, d48_toLongOrMin(f(false, 2, "5")));
        assertEquals(-42L, d48_toLongOrMin(f(true, 0, "42")));
        assertEquals(Long.MIN_VALUE, d48_toLongOrMin(f(false, -1, "25")));
        assertEquals(1L, d48_toLongOrMin(f(false, -2, "100")));
        assertEquals(Long.MIN_VALUE, d48_toLongOrMin(f(true, 0, "9223372036854775808")));   // -2^63 itself
    }
}
