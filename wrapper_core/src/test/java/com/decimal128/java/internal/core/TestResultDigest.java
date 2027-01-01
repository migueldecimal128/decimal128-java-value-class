// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT
// Result digests (PortParityCheckWorkOrder.md, check C1). Every core computes
// the digests in resources/rosetta/digests.tsv from the same generated inputs:
// a hash of the BID128 result and the exception flags of every call. A
// difference in any result, in any port, changes the digest. The generator,
// operands and hash are specified in resources/rosetta/digests.md.
//
// Lines whose digest is "-" are computed and printed, for recording. Set
// PARITY_DIGEST_RECORD=1 to print every line instead of checking it.

package com.decimal128.java.internal.core;

import static com.decimal128.java.internal.core.D128ArithAdd.d128_add_rnd_ctxnull;
import static com.decimal128.java.internal.core.D128ArithDiv.d128_divide_rnd_ctxnull;
import static com.decimal128.java.internal.core.D128ArithFma.d128_fma_rnd_ctxnull;
import static com.decimal128.java.internal.core.D128ArithMul.d128_multiply_rnd_ctxnull;
import static com.decimal128.java.internal.core.D128ArithSub.d128_subtract_rnd_ctxnull;
import static com.decimal128.java.internal.core.D128LogBScaleB.d128_quantize_rnd_ctxnull;
import static com.decimal128.java.internal.core.D128Parse.d128_parse;
import static com.decimal128.java.internal.core.D128Sqrt.d128_sqrt_rnd_ctxnull;
import static com.decimal128.java.internal.interchange.D128CodecBid.d128_to_bid128;
import static com.decimal128.java.internal.math.D128Compound.d128_compound_rnd_ctxnull;
import static com.decimal128.java.internal.math.D128Exp.d128_exp10_rnd_ctxnull;
import static com.decimal128.java.internal.math.D128Exp.d128_exp_rnd_ctxnull;
import static com.decimal128.java.internal.math.D128Log.d128_log_rnd_ctxnull;
import static com.decimal128.java.internal.math.D128Log.d128_log10_rnd_ctxnull;
import static com.decimal128.java.internal.math.D128LogP1ExpM1.d128_exp10m1_rnd_ctxnull;
import static com.decimal128.java.internal.math.D128LogP1ExpM1.d128_expm1_rnd_ctxnull;
import static com.decimal128.java.internal.math.D128LogP1ExpM1.d128_logp1_rnd_ctxnull;
import static com.decimal128.java.internal.math.D128LogP1ExpM1.d128_log10p1_rnd_ctxnull;
import static com.decimal128.java.internal.math.D128LogP1ExpM1.d128_log2p1_rnd_ctxnull;
import static com.decimal128.java.internal.math.D128Pow.d128_pow_rnd_ctxnull;
import static com.decimal128.java.internal.math.D128Exp.d128_exp2_rnd_ctxnull;
import static com.decimal128.java.internal.math.D128Log.d128_log2_rnd_ctxnull;
import static com.decimal128.java.internal.math.D128LogP1ExpM1.d128_exp2m1_rnd_ctxnull;
import static com.decimal128.java.internal.math.D128RSqrt.d128_rSqrt_rnd_ctxnull;
import static com.decimal128.java.internal.math.D128Hypot.d128_hypot_rnd_ctxnull;
import static com.decimal128.java.internal.math.D128Hyperbolic.d128_sinh_rnd_ctxnull;
import static com.decimal128.java.internal.math.D128Hyperbolic.d128_cosh_rnd_ctxnull;
import static com.decimal128.java.internal.math.D128Hyperbolic.d128_tanh_rnd_ctxnull;
import static com.decimal128.java.internal.math.D128Hyperbolic.d128_asinh_rnd_ctxnull;
import static com.decimal128.java.internal.math.D128Hyperbolic.d128_acosh_rnd_ctxnull;
import static com.decimal128.java.internal.math.D128Hyperbolic.d128_atanh_rnd_ctxnull;
import static com.decimal128.java.internal.math.D128Trig.d128_sin_rnd_ctxnull;
import static com.decimal128.java.internal.math.D128Trig.d128_cos_rnd_ctxnull;
import static com.decimal128.java.internal.math.D128Trig.d128_tan_rnd_ctxnull;
import static com.decimal128.java.internal.math.D128InverseTrig.d128_asin_rnd_ctxnull;
import static com.decimal128.java.internal.math.D128InverseTrig.d128_acos_rnd_ctxnull;
import static com.decimal128.java.internal.math.D128InverseTrig.d128_atan_rnd_ctxnull;
import static com.decimal128.java.internal.math.D128TrigPi.d128_sinPi_rnd_ctxnull;
import static com.decimal128.java.internal.math.D128TrigPi.d128_cosPi_rnd_ctxnull;
import static com.decimal128.java.internal.math.D128TrigPi.d128_tanPi_rnd_ctxnull;
import static com.decimal128.java.internal.math.D128InverseTrig.d128_asinPi_rnd_ctxnull;
import static com.decimal128.java.internal.math.D128InverseTrig.d128_acosPi_rnd_ctxnull;
import static com.decimal128.java.internal.math.D128InverseTrig.d128_atanPi_rnd_ctxnull;
import static com.decimal128.java.internal.math.D128InverseTrig.d128_atan2_rnd_ctxnull;
import static com.decimal128.java.internal.math.D128InverseTrig.d128_atan2Pi_rnd_ctxnull;
import static com.decimal128.java.internal.math.D128Powr.d128_powr_rnd_ctxnull;
import static com.decimal128.java.internal.math.D128Pown.d128_pown_rnd_ctxnull;
import static com.decimal128.java.internal.math.D128Rootn.d128_rootn_rnd_ctxnull;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.decimal128.java.Decimal128;
import com.decimal128.java.internal.primitive.U128;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class TestResultDigest {

    // SplitMix64, as in digests.md.
    private static final class DigestRng {
        long state;

        DigestRng(long seed) {
            state = seed;
        }
    }

    // The SplitMix64 output function.
    private static long digestMix(long zIn) {
        long z = zIn;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    private static long digestNext(DigestRng rng) {
        rng.state += 0x9E3779B97F4A7C15L;
        return digestMix(rng.state);
    }

    private static int digestBelow(DigestRng rng, long m) {
        return (int) Long.remainderUnsigned(digestNext(rng), m);
    }

    // A decimal operand string (digests.md, "Operands").
    private static String digestDecimalString(DigestRng rng) {
        int c = digestBelow(rng, 16);
        if (c == 0) {
            int k = digestBelow(rng, 6);
            if (k == 0) {
                return "NaN";
            }
            if (k == 1) {
                return "-NaN";
            }
            if (k == 2) {
                return "sNaN";
            }
            if (k == 3) {
                return "Inf";
            }
            if (k == 4) {
                return "-Inf";
            }
            int s = digestBelow(rng, 2);
            int e = digestBelow(rng, 41) - 20;
            return ((s == 1) ? "-" : "") + "0E" + e;
        }
        int s = digestBelow(rng, 2);
        int n = 1 + digestBelow(rng, 34);
        StringBuilder b = new StringBuilder();
        if (s == 1) {
            b.append('-');
        }
        int i = 0;
        while (i < n) {
            b.append((char) ('0' + digestBelow(rng, 10)));
            i += 1;
        }
        int q = 0;
        if (c <= 2) {
            q = digestBelow(rng, 12288) - 6176;
        } else {
            int e = digestBelow(rng, 41) - 20;
            q = e - (n - 1);
        }
        b.append('E').append(q);
        return b.toString();
    }

    private static Decimal128 digestDecimal(DigestRng rng) {
        String text = digestDecimalString(rng);
        Decimal128 x = d128_parse(text);
        assertNotNull(x, "digest operand did not parse: " + text);
        return x;
    }

    // An integer operand in [-1000, 1000].
    private static int digestInteger(DigestRng rng) {
        return digestBelow(rng, 2001) - 1000;
    }

    // One call of op, drawing its operands in argument order.
    private static Decimal128 digestCall(String op, DigestRng rng, int mode, Context ctx) {
        if (op.equals("sqrt")) {
            return d128_sqrt_rnd_ctxnull(digestDecimal(rng), mode, ctx);
        }
        if (op.equals("exp")) {
            return d128_exp_rnd_ctxnull(digestDecimal(rng), mode, ctx);
        }
        if (op.equals("exp10")) {
            return d128_exp10_rnd_ctxnull(digestDecimal(rng), mode, ctx);
        }
        if (op.equals("expm1")) {
            return d128_expm1_rnd_ctxnull(digestDecimal(rng), mode, ctx);
        }
        if (op.equals("exp10m1")) {
            return d128_exp10m1_rnd_ctxnull(digestDecimal(rng), mode, ctx);
        }
        if (op.equals("exp2")) {
            return d128_exp2_rnd_ctxnull(digestDecimal(rng), mode, ctx);
        }
        if (op.equals("exp2m1")) {
            return d128_exp2m1_rnd_ctxnull(digestDecimal(rng), mode, ctx);
        }
        if (op.equals("log2")) {
            return d128_log2_rnd_ctxnull(digestDecimal(rng), mode, ctx);
        }
        if (op.equals("rSqrt")) {
            return d128_rSqrt_rnd_ctxnull(digestDecimal(rng), mode, ctx);
        }
        if (op.equals("sinh")) {
            return d128_sinh_rnd_ctxnull(digestDecimal(rng), mode, ctx);
        }
        if (op.equals("cosh")) {
            return d128_cosh_rnd_ctxnull(digestDecimal(rng), mode, ctx);
        }
        if (op.equals("tanh")) {
            return d128_tanh_rnd_ctxnull(digestDecimal(rng), mode, ctx);
        }
        if (op.equals("asinh")) {
            return d128_asinh_rnd_ctxnull(digestDecimal(rng), mode, ctx);
        }
        if (op.equals("acosh")) {
            return d128_acosh_rnd_ctxnull(digestDecimal(rng), mode, ctx);
        }
        if (op.equals("atanh")) {
            return d128_atanh_rnd_ctxnull(digestDecimal(rng), mode, ctx);
        }
        if (op.equals("sin")) {
            return d128_sin_rnd_ctxnull(digestDecimal(rng), mode, ctx);
        }
        if (op.equals("cos")) {
            return d128_cos_rnd_ctxnull(digestDecimal(rng), mode, ctx);
        }
        if (op.equals("tan")) {
            return d128_tan_rnd_ctxnull(digestDecimal(rng), mode, ctx);
        }
        if (op.equals("asin")) {
            return d128_asin_rnd_ctxnull(digestDecimal(rng), mode, ctx);
        }
        if (op.equals("acos")) {
            return d128_acos_rnd_ctxnull(digestDecimal(rng), mode, ctx);
        }
        if (op.equals("atan")) {
            return d128_atan_rnd_ctxnull(digestDecimal(rng), mode, ctx);
        }
        if (op.equals("sinPi")) {
            return d128_sinPi_rnd_ctxnull(digestDecimal(rng), mode, ctx);
        }
        if (op.equals("cosPi")) {
            return d128_cosPi_rnd_ctxnull(digestDecimal(rng), mode, ctx);
        }
        if (op.equals("tanPi")) {
            return d128_tanPi_rnd_ctxnull(digestDecimal(rng), mode, ctx);
        }
        if (op.equals("asinPi")) {
            return d128_asinPi_rnd_ctxnull(digestDecimal(rng), mode, ctx);
        }
        if (op.equals("acosPi")) {
            return d128_acosPi_rnd_ctxnull(digestDecimal(rng), mode, ctx);
        }
        if (op.equals("atanPi")) {
            return d128_atanPi_rnd_ctxnull(digestDecimal(rng), mode, ctx);
        }
        if (op.equals("log")) {
            return d128_log_rnd_ctxnull(digestDecimal(rng), mode, ctx);
        }
        if (op.equals("logp1")) {
            return d128_logp1_rnd_ctxnull(digestDecimal(rng), mode, ctx);
        }
        if (op.equals("log10")) {
            return d128_log10_rnd_ctxnull(digestDecimal(rng), mode, ctx);
        }
        if (op.equals("log10p1")) {
            return d128_log10p1_rnd_ctxnull(digestDecimal(rng), mode, ctx);
        }
        if (op.equals("log2p1")) {
            return d128_log2p1_rnd_ctxnull(digestDecimal(rng), mode, ctx);
        }
        if (op.equals("compound") || op.equals("pown") || op.equals("rootn")) {
            Decimal128 x = digestDecimal(rng);
            int n = digestInteger(rng);
            if (op.equals("compound")) {
                return d128_compound_rnd_ctxnull(x, n, mode, ctx);
            }
            if (op.equals("pown")) {
                return d128_pown_rnd_ctxnull(x, n, mode, ctx);
            }
            return d128_rootn_rnd_ctxnull(x, n, mode, ctx);
        }
        Decimal128 x = digestDecimal(rng);
        Decimal128 y = digestDecimal(rng);
        if (op.equals("add")) {
            return d128_add_rnd_ctxnull(x, y, mode, ctx);
        }
        if (op.equals("subtract")) {
            return d128_subtract_rnd_ctxnull(x, y, mode, ctx);
        }
        if (op.equals("multiply")) {
            return d128_multiply_rnd_ctxnull(x, y, mode, ctx);
        }
        if (op.equals("divide")) {
            return d128_divide_rnd_ctxnull(x, y, mode, ctx);
        }
        if (op.equals("pow")) {
            return d128_pow_rnd_ctxnull(x, y, mode, ctx);
        }
        if (op.equals("powr")) {
            return d128_powr_rnd_ctxnull(x, y, mode, ctx);
        }
        if (op.equals("hypot")) {
            return d128_hypot_rnd_ctxnull(x, y, mode, ctx);
        }
        if (op.equals("quantize")) {
            return d128_quantize_rnd_ctxnull(x, y, mode, ctx);
        }
        // The first operand drawn is the first argument: atan2(y, x) is called with (x, y) here.
        if (op.equals("atan2")) {
            return d128_atan2_rnd_ctxnull(x, y, mode, ctx);
        }
        if (op.equals("atan2Pi")) {
            return d128_atan2Pi_rnd_ctxnull(x, y, mode, ctx);
        }
        if (op.equals("fma")) {
            Decimal128 z = digestDecimal(rng);
            return d128_fma_rnd_ctxnull(x, y, z, mode, ctx);
        }
        throw new AssertionError("digests.tsv: unknown op " + op);
    }

    // The digest of one table line (digests.md, "Digest").
    private static long digestLine(String op, int mode, int count, long seed) {
        DigestRng rng = new DigestRng(seed);
        long h = 0;
        int i = 0;
        while (i < count) {
            Context ctx = new Context();
            U128 r = d128_to_bid128(digestCall(op, rng, mode, ctx));
            long lo = r.dw0;
            long hi = r.dw1;
            long f = ctx.flags.raw();
            h = digestMix(h ^ lo);
            h = digestMix(h ^ hi);
            h = digestMix(h ^ f);
            i += 1;
        }
        return h;
    }

    @Test
    void resultDigests() throws IOException {
        boolean record = "1".equals(System.getenv("PARITY_DIGEST_RECORD"));
        String text;
        try (InputStream in = TestResultDigest.class.getResourceAsStream("/digests.tsv")) {
            assertNotNull(in, "digests.tsv not on the test classpath");
            text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        int failures = 0;
        int checked = 0;
        for (String line : text.split("\n")) {
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            String[] f = line.split("\t");
            assertEquals(5, f.length, "digests.tsv: bad line " + line);
            String got = String.format("%016x",
                digestLine(f[0], Integer.parseInt(f[1]), Integer.parseInt(f[2]), Long.parseUnsignedLong(f[3])));
            if (record || f[4].equals("-")) {
                System.out.println(f[0] + "\t" + f[1] + "\t" + f[2] + "\t" + f[3] + "\t" + got);
                continue;
            }
            if (!got.equals(f[4])) {
                System.err.println("FAIL digest " + f[0] + " mode " + f[1] + ": expected " + f[4] + ", got " + got);
                failures += 1;
            }
            checked += 1;
        }
        assertTrue(record || (checked > 0), "digests.tsv: no recorded digests");
        assertEquals(0, failures, "result_digest: failures");
    }
}
