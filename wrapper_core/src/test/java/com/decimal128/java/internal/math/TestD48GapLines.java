// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.math;

import static com.decimal128.java.Decimal128.d128_bitwiseEQ;
import static com.decimal128.java.internal.core.D128Parse.d128_parse;
import static com.decimal128.java.internal.core.Round.ROUND_TIES_TO_AWAY;
import static com.decimal128.java.internal.core.Round.ROUND_TIES_TO_EVEN;
import static com.decimal128.java.internal.core.Round.ROUND_TOWARD_NEGATIVE;
import static com.decimal128.java.internal.core.Round.ROUND_TOWARD_POSITIVE;
import static com.decimal128.java.internal.core.Round.ROUND_TOWARD_ZERO;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static com.decimal128.java.internal.core.Round.ROUND_AWAY_FROM_ZERO;
import static com.decimal128.java.internal.core.Round.ROUND_05_UP;

import com.decimal128.java.Decimal128;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

// D48 gap lines (D48JavaWorkOrder.md J-11; Swift TestD48GapLines.swift).
// The sweep files in resources/rosetta/native comment out each line the D48
// configuration doesn't get right, recording the Zig prototype's D48 answer:
//   // gap: <line with the correct result> | d48: <D48 result>
//   // pow-cohort: …   // compound-1+x: …   (punchlist bugs, same note shape)
// Java has no D48: every transcendental function is computed in multiple
// precision as Go's math/decimal computes them (MultiPrecisionElementary.java),
// correctly rounded. So on every such line Java must give the line's own result,
// the correct one (bitwise: value and cohort), and never the D48 answer; the
// per-file tag counts must be the other ports'.
class TestD48GapLines {

    private static final Map<String, Integer> MODES = Map.of(
        "TIES_TO_EVEN", ROUND_TIES_TO_EVEN, "TIES_TO_AWAY", ROUND_TIES_TO_AWAY,
        "TOWARD_ZERO", ROUND_TOWARD_ZERO, "TOWARD_POSITIVE", ROUND_TOWARD_POSITIVE,
        "TOWARD_NEGATIVE", ROUND_TOWARD_NEGATIVE,
        "AWAY_FROM_ZERO", ROUND_AWAY_FROM_ZERO, "05_UP", ROUND_05_UP);

    /// Run one native-dialect line's operation through the Core `_rnd` entry.
    private static Decimal128 evaluate(String op, int mode, List<String> args) {
        Decimal128 x = d128_parse(args.get(0));
        switch (op) {
            case "d128_exp_ctx": return D128Exp.d128_exp_rnd(x, mode);
            case "d128_exp10_ctx": return D128Exp.d128_exp10_rnd(x, mode);
            case "d128_log_ctx": return D128Log.d128_log_rnd(x, mode);
            case "d128_log10_ctx": return D128Log.d128_log10_rnd(x, mode);
            case "d128_logp1_ctx": return D128LogP1ExpM1.d128_logp1_rnd(x, mode);
            case "d128_log2p1_ctx": return D128LogP1ExpM1.d128_log2p1_rnd(x, mode);
            case "d128_log10p1_ctx": return D128LogP1ExpM1.d128_log10p1_rnd(x, mode);
            case "d128_expm1_ctx": return D128LogP1ExpM1.d128_expm1_rnd(x, mode);
            case "d128_exp10m1_ctx": return D128LogP1ExpM1.d128_exp10m1_rnd(x, mode);
            case "d128_pow_ctx": return D128Pow.d128_pow_rnd(x, d128_parse(args.get(1)), mode);
            case "d128_pown_ctx": return D128Pown.d128_pown_rnd(x, Integer.parseInt(args.get(1)), mode);
            case "d128_rootn_ctx": return D128Rootn.d128_rootn_rnd(x, Integer.parseInt(args.get(1)), mode);
            case "d128_compound_ctx": return D128Compound.d128_compound_rnd(x, Integer.parseInt(args.get(1)), mode);
            default: throw new AssertionError("unknown op " + op);
        }
    }

    private static String load(String file) throws IOException {
        try (InputStream in = TestD48GapLines.class.getResourceAsStream("/native/" + file)) {
            if (in == null) {
                throw new IOException("native/" + file + " not on the test classpath");
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @ParameterizedTest(name = "{0}")
    // The 1,330 compound-1+x lines moved to transcendental_compound.txt (CompoundD48OnePlusXWorkOrder.md CX-6);
    // the 238 + 36 pow-cohort lines are active since PowInexactCohortWorkOrder.md.
    @CsvSource({"transcendental_sweep.txt, 49, 0, 0", "transcendental_stress.txt, 350, 0, 0", "transcendental_pown_rootn.txt, 5, 0, 0",
        "transcendental_rootn_sweep.txt, 54, 0, 0", "transcendental_expm1.txt, 3, 0, 0",
        "transcendental_pow.txt, 16, 0, 0"})
    void everyRecordedD48GapIsCorrect(String file, int gap, int powCohort, int compound) throws IOException {
        Map<String, Integer> counts = new TreeMap<>();
        List<String> diffs = new ArrayList<>();
        for (String line : load(file).split("\n")) {
            int bar = line.indexOf(" | d48: ");
            int colon = line.indexOf(':');
            if (!line.startsWith("// ") || (bar < 0) || (colon < 0)) {
                continue;
            }
            String tag = line.substring(3, colon);
            if (!List.of("gap", "pow-cohort", "compound-1+x").contains(tag)) {
                continue;
            }
            List<String> body = Arrays.asList(line.substring(colon + 1, bar).trim().split("\\s+"));
            int arrow = body.indexOf("->");
            if ((arrow < 0) || (arrow + 1 >= body.size())) {
                throw new AssertionError("bad note line: " + line);
            }
            String want = body.get(arrow + 1);
            Decimal128 got = evaluate(body.get(0), MODES.get(body.get(1)), body.subList(2, arrow));
            counts.merge(tag, 1, Integer::sum);
            if (!d128_bitwiseEQ(got, d128_parse(want))) {
                diffs.add(tag + ": " + String.join(" ", body) + " | java: " + got);
            }
        }
        System.out.println("=== " + file + " recorded D48 gaps: " + counts + ", " + diffs.size() + " not correct ===");
        for (int i = 0; i < Math.min(20, diffs.size()); i++) {
            System.out.println("    " + diffs.get(i));
        }
        assertEquals(0, diffs.size(), diffs.size() + " lines where Java does not give the correct result");
        assertEquals(gap, counts.getOrDefault("gap", 0), "gap lines");
        assertEquals(powCohort, counts.getOrDefault("pow-cohort", 0), "pow-cohort lines");
        assertEquals(compound, counts.getOrDefault("compound-1+x", 0), "compound-1+x lines");
    }
}
