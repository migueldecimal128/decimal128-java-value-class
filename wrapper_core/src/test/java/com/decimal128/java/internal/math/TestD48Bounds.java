// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.math;

import static com.decimal128.java.Decimal128.d128_sciExp;
import static com.decimal128.java.Decimal128.d128_signFlag;
import static com.decimal128.java.internal.core.D128Parse.d128_parse;
import static com.decimal128.java.internal.core.D48.d48_multiply;
import static com.decimal128.java.internal.core.D48.d48_qExp;
import static com.decimal128.java.internal.core.D48.d48_sciExp;
import static com.decimal128.java.internal.core.D48.d48_signFlag;
import static com.decimal128.java.internal.core.D48RoundToIntegral.d48_toLongOrMin;
import static com.decimal128.java.internal.math.D128ExpD48.exp10Scaled_d48;
import static com.decimal128.java.internal.math.D128ExpD48.expScaled_d48;
import static com.decimal128.java.internal.math.D128LogD48.d48_fromD128;
import static com.decimal128.java.internal.math.D128LogD48.d48_logMagnitude;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.decimal128.java.Decimal128;
import com.decimal128.java.internal.core.D48;
import java.io.IOException;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

// D48 kernel error bounds (D48JavaWorkOrder.md Phase 3, J-11; Swift
// TestD48Bounds.swift, Zig d48_bounds_test.zig): for every
// resources/d48/transc_truth.txt line (130-digit truth from Python decimal), the
// error of the D48 kernel value in units of its last digit. Each per-function
// count and maximum must equal the other ports' (exp 400 / 42, exp10 378 / 41, ln
// 400 / 93, log10 400 / 42, pow 400 / 3,764), and every value must be under the
// bound the boundary test assumes (10^4; pow 10^4 + 1000·|u|). Runs on the D48
// kernels directly, so it needs no switch.
class TestD48Bounds {

    private record Big(boolean neg, BigInteger c, int q) {
    }

    private static Big parseBig(String tok) {
        boolean neg = tok.startsWith("-");
        String body = neg ? tok.substring(1) : tok;
        int e = body.indexOf('E');
        return new Big(neg, new BigInteger(body.substring(0, e)), Integer.parseInt(body.substring(e + 1)));
    }

    private static BigInteger coeff(D48 z) {
        BigInteger m = BigInteger.ONE.shiftLeft(64).subtract(BigInteger.ONE);
        return BigInteger.valueOf(z.coeffDw2).and(m).shiftLeft(128)
            .or(BigInteger.valueOf(z.coeffDw1).and(m).shiftLeft(64))
            .or(BigInteger.valueOf(z.coeffDw0).and(m));
    }

    /// |R − truth| in units of R's last digit (rounded up), R = coeff·10^qExp; a
    /// huge sentinel on a sign mismatch or an absurd exponent spread.
    private static BigInteger unitsOff(boolean neg, BigInteger c, int qExp, Big t) {
        BigInteger huge = BigInteger.ONE.shiftLeft(1000);
        if (neg != t.neg()) {
            return huge;
        }
        int m = Math.min(qExp, t.q());
        if ((qExp - m > 250) || (t.q() - m > 250)) {
            return huge;
        }
        BigInteger a = c.multiply(BigInteger.TEN.pow(qExp - m));
        BigInteger b = t.c().multiply(BigInteger.TEN.pow(t.q() - m));
        BigInteger diff = a.subtract(b).abs();
        BigInteger unit = BigInteger.TEN.pow(qExp - m);
        return diff.add(unit).subtract(BigInteger.ONE).divide(unit);
    }

    // The other ports' count and maximum per function on the same vectors (Zig,
    // Swift, C, Rust, Go).
    private static final Map<String, int[]> PORTS = Map.of(
        "exp", new int[] {400, 42}, "exp10", new int[] {378, 41}, "ln", new int[] {400, 93},
        "log10", new int[] {400, 42}, "pow", new int[] {400, 3764});

    @Test
    void kernelErrorsAtOrBelowZigMaxima() throws IOException {
        String dir = System.getProperty("resources.dir", "resources");
        List<String> lines = Files.readAllLines(Path.of(dir, "d48", "transc_truth.txt"), StandardCharsets.UTF_8);
        Map<String, Integer> n = new TreeMap<>();
        Map<String, BigInteger> maxErr = new TreeMap<>();
        int over = 0;
        BigInteger bound = BigInteger.valueOf(10_000);
        for (String line : lines) {
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            String[] tok = line.split(" ");
            String fn = tok[0];
            Decimal128 x = d128_parse(tok[1]);
            Decimal128 y = null;
            int arrow = 2;
            if (!tok[2].equals("->")) {
                y = d128_parse(tok[2]);
                arrow = 3;
            }
            Big truth = parseBig(tok[arrow + 1]);
            D48 x48 = d48_fromD128(x, d128_signFlag(x));

            BigInteger err;
            BigInteger limit = bound;
            switch (fn) {
                case "exp": {
                    if (d128_sciExp(x) >= 6) {
                        continue;
                    }
                    D128ExpD48.Scaled s = expScaled_d48(x);
                    err = unitsOff(false, coeff(s.z), d48_qExp(s.z) + s.n, truth);
                    break;
                }
                case "exp10": {
                    if (d48_toLongOrMin(x48) != Long.MIN_VALUE) {
                        continue;   // exact integer power
                    }
                    D128ExpD48.Scaled s = exp10Scaled_d48(x48);
                    err = unitsOff(false, coeff(s.z), d48_qExp(s.z) + s.n, truth);
                    break;
                }
                case "ln":
                case "log10": {
                    D48 r = d48_logMagnitude(x48, fn.equals("log10"));
                    err = unitsOff(d48_signFlag(r), coeff(r), d48_qExp(r), truth);
                    break;
                }
                case "pow": {
                    D48 u = d48_multiply(d48_fromD128(y, d128_signFlag(y)), d48_logMagnitude(x48, true));
                    if (d48_toLongOrMin(u) != Long.MIN_VALUE) {
                        continue;
                    }
                    D128ExpD48.Scaled s = exp10Scaled_d48(u);
                    err = unitsOff(false, coeff(s.z), d48_qExp(s.z) + s.n, truth);
                    limit = bound.add(BigInteger.valueOf(1000).multiply(BigInteger.TEN.pow(Math.max(0, d48_sciExp(u) + 1))));
                    break;
                }
                default:
                    throw new AssertionError("unknown fn " + fn);
            }
            n.merge(fn, 1, Integer::sum);
            if (err.compareTo(maxErr.getOrDefault(fn, BigInteger.ZERO)) > 0) {
                maxErr.put(fn, err);
            }
            if (err.compareTo(limit) > 0) {
                over += 1;
            }
        }
        for (String fn : List.of("exp", "exp10", "ln", "log10", "pow")) {
            BigInteger m = maxErr.getOrDefault(fn, BigInteger.ZERO);
            int[] want = PORTS.get(fn);
            System.out.println("BOUNDS " + fn + ": n=" + n.getOrDefault(fn, 0) + " D48 max " + m + " units (ports: n="
                + want[0] + " max " + want[1] + ")");
            assertEquals(want[0], n.getOrDefault(fn, 0), fn + " vector count");
            assertEquals(BigInteger.valueOf(want[1]), m, fn + " maximum error");
        }
        assertEquals(0, over, over + " kernel values outside the boundary-test bound");
    }
}
