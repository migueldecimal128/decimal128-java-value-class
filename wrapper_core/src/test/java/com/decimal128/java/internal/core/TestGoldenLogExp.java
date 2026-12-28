// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core;

import com.decimal128.java.Decimal128;

import static com.decimal128.java.Decimal128.d128_bitwiseEQ;
import static com.decimal128.java.internal.core.CodecHexParse.bid128ParseIntelHex;
import static com.decimal128.java.internal.interchange.D128CodecBid.d128_from_bid128;
import static com.decimal128.java.internal.core.Exception754.EXC754_DIVISION_BY_ZERO;
import static com.decimal128.java.internal.core.Exception754.EXC754_INEXACT;
import static com.decimal128.java.internal.core.Exception754.EXC754_INVALID_OPERATION;
import static com.decimal128.java.internal.core.Exception754.EXC754_OVERFLOW;
import static com.decimal128.java.internal.core.Exception754.EXC754_UNDERFLOW;
import static com.decimal128.java.internal.core.Exception754.exc754Mask;
import static com.decimal128.java.internal.core.Round.ROUND_TIES_TO_AWAY;
import static com.decimal128.java.internal.core.Round.ROUND_TIES_TO_EVEN;
import static com.decimal128.java.internal.core.Round.ROUND_TOWARD_NEGATIVE;
import static com.decimal128.java.internal.core.Round.ROUND_TOWARD_POSITIVE;
import static com.decimal128.java.internal.core.Round.ROUND_TOWARD_ZERO;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.decimal128.java.internal.math.D128Exp;
import com.decimal128.java.internal.math.D128Log;
import com.decimal128.java.internal.primitive.U128;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

// Bit-for-bit regression against the Kotlin-legacy ln/log10/exp/exp10 output
// (golden/kotlin_logexp.txt, Intel readtest.in format with Kotlin RESULT/FLAGS).
// Each case runs with the line's rounding mode; value (bitwiseEQ) and flags
// must match exactly. This is the faithful-port oracle for the transcendentals.
class TestGoldenLogExp {

    private static final int[] ROUNDING_MAP = {
        ROUND_TIES_TO_EVEN, ROUND_TOWARD_NEGATIVE, ROUND_TOWARD_POSITIVE,
        ROUND_TOWARD_ZERO, ROUND_TIES_TO_AWAY,
    };

    private record GoldenCase(String text, int rounding, Decimal128 op1, Decimal128 expected, long expFlags) {
    }

    /// Golden lines whose Kotlin result is wrong, with the correct BID result
    /// (Swift TestGoldenLogExp.kotlinErrors; D48JavaWorkOrder.md J-15). exp of a
    /// tiny positive x under round-toward-positive: e^x > 1, so the result is the
    /// next decimal128 above 1 (1.000…001, coefficient 10^33 + 1), not 1.
    /// Kotlin's 38-digit exp rounded 1 + x to exactly 1; the multiple-precision exp
    /// rounds it correctly.
    private static final Map<String, String> KOTLIN_ERRORS = Map.of(
        "bid128_exp 2 [00000000000000000000000000000001] [2ffe314dc6448d9338c15b0a00000000] 20",
        "[2ffe314dc6448d9338c15b0a00000001]",
        "bid128_exp 2 [00000000000000000000000000000003] [2ffe314dc6448d9338c15b0a00000000] 20",
        "[2ffe314dc6448d9338c15b0a00000001]",
        "bid128_exp 2 [0000106f4216d9dbbd95c90355555555] [2ffe314dc6448d9338c15b0a00000000] 20",
        "[2ffe314dc6448d9338c15b0a00000001]",
        "bid128_exp 2 [00420000000000000000000000000001] [2ffe314dc6448d9338c15b0a00000000] 20",
        "[2ffe314dc6448d9338c15b0a00000001]",
        "bid128_exp 2 [00420000000000000000000000000003] [2ffe314dc6448d9338c15b0a00000000] 20",
        "[2ffe314dc6448d9338c15b0a00000001]");

    private static long flagsFromByte(int fr) {
        long bits = 0;
        if ((fr & 0x01) != 0) {
            bits |= exc754Mask(EXC754_INVALID_OPERATION);
        }
        if ((fr & 0x04) != 0) {
            bits |= exc754Mask(EXC754_DIVISION_BY_ZERO);
        }
        if ((fr & 0x08) != 0) {
            bits |= exc754Mask(EXC754_OVERFLOW);
        }
        if ((fr & 0x10) != 0) {
            bits |= exc754Mask(EXC754_UNDERFLOW);
        }
        if ((fr & 0x20) != 0) {
            bits |= exc754Mask(EXC754_INEXACT);
        }
        return bits;
    }

    private static List<GoldenCase> load(String op) {
        List<GoldenCase> cases = new ArrayList<>();
        try (InputStream in = TestGoldenLogExp.class.getResourceAsStream("/golden/kotlin_logexp.txt")) {
            assertTrue(in != null, "golden resource missing");
            BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            String line;
            while ((line = r.readLine()) != null) {
                line = line.trim();
                if (line.isEmpty() || line.startsWith("--")) {
                    continue;
                }
                String[] t = line.split("\\s+");
                // <op> <rounding> [<op1>] [<res>] <flags>
                if (t.length < 5 || !t[0].equals(op)) {
                    continue;
                }
                int rounding = ROUNDING_MAP[Integer.parseInt(t[1])];
                U128 op1Bid = bid128ParseIntelHex(t[2]);
                U128 resBid = bid128ParseIntelHex(t[3]);
                long expFlags = flagsFromByte(Integer.parseInt(t[4], 16));
                cases.add(new GoldenCase(String.join(" ", t), rounding, d128_from_bid128(op1Bid),
                    d128_from_bid128(resBid), expFlags));
            }
        } catch (java.io.IOException e) {
            throw new RuntimeException(e);
        }
        return cases;
    }

    private interface Op {
        Decimal128 apply(Decimal128 x, Context ctx);
    }

    private static void run(String op, Op fn) {
        List<GoldenCase> cases = load(op);
        assertTrue(!cases.isEmpty(), "no golden cases for " + op);
        int fails = 0;
        int corrected = 0;
        StringBuilder sb = new StringBuilder();
        for (GoldenCase c : cases) {
            Context ctx = Context.ieee754().withRounding(c.rounding());
            Decimal128 actual = fn.apply(c.op1(), ctx);
            Decimal128 expected = c.expected();
            String fix = KOTLIN_ERRORS.get(c.text());
            if (fix != null) {
                expected = d128_from_bid128(bid128ParseIntelHex(fix));
                corrected += 1;
            }
            boolean valuesMatch = d128_bitwiseEQ(actual, expected);
            boolean flagsMatch = ctx.flags.raw() == c.expFlags();
            if (!valuesMatch || !flagsMatch) {
                fails += 1;
                if (fails <= 5) {
                    sb.append("\n  ").append(op).append(" mismatch: ").append(c.text());
                }
            }
        }
        System.out.println("=== golden " + op + ": " + cases.size() + " cases, " + corrected + " Kotlin errors corrected, "
            + fails + " mismatched ===");
        assertEquals(0, fails, "golden " + op + ": " + fails + "/" + cases.size() + " mismatched" + sb);
        long listed = KOTLIN_ERRORS.keySet().stream().filter(k -> k.startsWith(op + " ")).count();
        assertEquals(listed, corrected, "golden " + op + ": corrections applied");
    }

    @Test
    void log() {
        run("bid128_log", D128Log::d128_log_ctx);
    }

    @Test
    void log10() {
        run("bid128_log10", D128Log::d128_log10_ctx);
    }

    @Test
    void exp() {
        run("bid128_exp", D128Exp::d128_exp_ctx);
    }

    @Test
    void exp10() {
        run("bid128_exp10", D128Exp::d128_exp10_ctx);
    }
}
