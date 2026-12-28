// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

// Comparison microbenchmark for the Java port (BenchmarkMatrix.md taxonomy):
// decimal128 vs java.math.BigDecimal pinned to MathContext.DECIMAL128 (34 digits,
// HALF_EVEN). Bands SQ/NQ/OQ/FQ + mul/div + P-fin, using the SAME fixed operands as
// the Go/Rust/Swift harnesses so absolutes are cross-port comparable.
//
// Manual JVM timing (lighter than reviving JMH, consistent with the other ports'
// manual harnesses). Three JVM-specific guards:
//   * operands are read from `volatile` fields each iteration, so C2 cannot hoist the
//     loop-invariant op out of the loop;
//   * each result OBJECT is stored into a heap array slot, which is a hard escape point
//     C2's Escape Analysis cannot see through, so the per-op result allocation is NOT
//     scalar-replaced away (the old "fold ubdLo64 into a long SINK" let EA elide the
//     allocation on the cheap fast paths, understating SQ/NQ-add by ~3×);
//   * the arrays are reduced into a `SINK` after each run so the stores are not
//     dead-code-eliminated.
// Plus a ~300 ms warmup per kernel (let C2 OSR-compile the loop) and min-over-reps.
// ours(raw) is the same kernel with the operands read as volatile long words and
// wrapped per iteration instead of read as volatile Decimal128 fields; same result
// store. raw vs ours isolates the cost of loading a Decimal128 operand
// (JavaValueClassWorkOrder.md §13). For an identity class the wrapped operands are
// themselves allocated (raw bytes/op 96 = two operands + result); for a value class
// they are not (40 = the stored result only).
// Headline is the ratio (BigDecimal / ours). Operators are the public methods (tte).
//
// IMPORTANT: benchmark the PRODUCTION config — build with Verify.VERIFY_ENABLED=false
// (the repo default is `true` for development). With verify on, the assertion-dense
// FNZ/finalize paths are heavily inflated (e.g. sub-FQ ~71 ns vs ~15 ns off), because
// Java's verify(BooleanSupplier) is far costlier than Kotlin's inline verify.
//
// Run: ./gradlew :benchmark:run -q --console=plain

package bench;

import com.decimal128.java.Decimal128;
import java.lang.management.ManagementFactory;
import java.math.BigDecimal;
import java.math.MathContext;

public final class BenchMain {

    static final MathContext MC = MathContext.DECIMAL128;

    // volatile ⇒ the JIT cannot prove these constant across the loop ⇒ no hoisting.
    static volatile Decimal128 DVA, DVB;
    // Raw-operand twins: the same operands as volatile (ubdLo64, ubdHi64) words.
    static volatile long DLA, DHA, DLB, DHB;
    static volatile BigDecimal BVA, BVB;
    static long SINK;

    // Result objects escape here. A reference stored into a heap array cannot be
    // scalar-replaced by Escape Analysis, so each op pays its real allocation (what
    // production code pays when a result is kept). Power-of-two size ⇒ cheap `& mask`.
    static final int ESC_MASK = 0x3FF;                 // 1024 slots
    static final Decimal128[] DESC = new Decimal128[ESC_MASK + 1];
    static final BigDecimal[] BESC = new BigDecimal[ESC_MASK + 1];

    static void sinkOurs() { long s = 0; for (Decimal128 d : DESC) if (d != null) s ^= Decimal128.d128_ubdLo64(d); SINK ^= s; }
    static void sinkBD()   { long s = 0; for (BigDecimal b : BESC) if (b != null) s += b.scale(); SINK += s; }

    interface K { void run(long n); }

    static final com.sun.management.ThreadMXBean TMX =
        (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();

    // Heap bytes allocated per op, post-warmup (so EA-elided allocations don't count).
    static double allocBytesPerOp(K k) {
        long ws = System.nanoTime();
        while (System.nanoTime() - ws < 300_000_000L) k.run(1 << 16);  // warmup ⇒ C2 + EA
        long m = 5_000_000L;
        long tid = Thread.currentThread().threadId();
        long b0 = TMX.getThreadAllocatedBytes(tid);
        k.run(m);
        long b1 = TMX.getThreadAllocatedBytes(tid);
        return (double) (b1 - b0) / m;
    }

    static double measure(K k) {
        long ws = System.nanoTime();                       // ~300 ms warmup (OSR)
        while (System.nanoTime() - ws < 300_000_000L) k.run(1 << 16);
        long calib = 1 << 16;                              // calibrate per-op cost
        double perOp = 1.0;
        while (calib <= (1L << 30)) {
            long t0 = System.nanoTime();
            k.run(calib);
            long dt = System.nanoTime() - t0;
            if (dt > 3_000_000) { perOp = (double) dt / calib; break; }
            calib <<= 3;
        }
        long iters = Math.max(100_000, (long) (30_000_000.0 / Math.max(perOp, 0.05)));
        double best = Double.MAX_VALUE;
        for (int r = 0; r < 7; r++) {
            long t0 = System.nanoTime();
            k.run(iters);
            long dt = System.nanoTime() - t0;
            best = Math.min(best, (double) dt / iters);
        }
        return best;
    }

    static K oursKernel(char op) {
        switch (op) {
            case '+': return n -> { for (long i = 0; i < n; i++) DESC[(int) i & ESC_MASK] = DVA.add(DVB); sinkOurs(); };
            case '-': return n -> { for (long i = 0; i < n; i++) DESC[(int) i & ESC_MASK] = DVA.subtract(DVB); sinkOurs(); };
            case '*': return n -> { for (long i = 0; i < n; i++) DESC[(int) i & ESC_MASK] = DVA.multiply(DVB); sinkOurs(); };
            default:  return n -> { for (long i = 0; i < n; i++) DESC[(int) i & ESC_MASK] = DVA.divide(DVB); sinkOurs(); };
        }
    }

    // Raw-operand: oursKernel with the operands read as volatile long words and wrapped per
    // iteration (no volatile Decimal128 field read). Same result store, so raw vs ours
    // differs only in operand sourcing (JavaValueClassWorkOrder.md §13).
    static K rawKernel(char op) {
        switch (op) {
            case '+': return n -> { for (long i = 0; i < n; i++) DESC[(int) i & ESC_MASK] = new Decimal128(DLA, DHA).add(new Decimal128(DLB, DHB)); sinkOurs(); };
            case '-': return n -> { for (long i = 0; i < n; i++) DESC[(int) i & ESC_MASK] = new Decimal128(DLA, DHA).subtract(new Decimal128(DLB, DHB)); sinkOurs(); };
            case '*': return n -> { for (long i = 0; i < n; i++) DESC[(int) i & ESC_MASK] = new Decimal128(DLA, DHA).multiply(new Decimal128(DLB, DHB)); sinkOurs(); };
            default:  return n -> { for (long i = 0; i < n; i++) DESC[(int) i & ESC_MASK] = new Decimal128(DLA, DHA).divide(new Decimal128(DLB, DHB)); sinkOurs(); };
        }
    }

    static void setOperands(String a, String b) {
        DVA = Decimal128.parse(a); DVB = Decimal128.parse(b);
        DLA = Decimal128.d128_ubdLo64(DVA); DHA = Decimal128.d128_ubdHi64(DVA);
        DLB = Decimal128.d128_ubdLo64(DVB); DHB = Decimal128.d128_ubdHi64(DVB);
    }

    static K bdKernel(char op) {
        switch (op) {
            case '+': return n -> { for (long i = 0; i < n; i++) BESC[(int) i & ESC_MASK] = BVA.add(BVB, MC); sinkBD(); };
            case '-': return n -> { for (long i = 0; i < n; i++) BESC[(int) i & ESC_MASK] = BVA.subtract(BVB, MC); sinkBD(); };
            case '*': return n -> { for (long i = 0; i < n; i++) BESC[(int) i & ESC_MASK] = BVA.multiply(BVB, MC); sinkBD(); };
            default:  return n -> { for (long i = 0; i < n; i++) BESC[(int) i & ESC_MASK] = BVA.divide(BVB, MC); sinkBD(); };
        }
    }

    record Case(String label, String a, String b, char op) {}

    public static void main(String[] args) {
        String A34 = "12345.67890123456789012345678901234";
        String B34 = "98765.43210987654321098765432109876";
        Case[] cases = {
            new Case("add  SQ", "123456.789", "987654.321", '+'),
            new Case("sub  SQ", "123456.789", "987654.321", '-'),
            new Case("add  NQ", "12345.678", "9876.54321", '+'),
            new Case("sub  NQ", "12345.678", "9876.54321", '-'),
            new Case("add  OQ", "1234567890123456789012345678901234", "9876543210987654321098765432109876E-4", '+'),
            new Case("sub  OQ", "1234567890123456789012345678901234", "9876543210987654321098765432109876E-4", '-'),
            new Case("add  FQ", "1.23456789E+30", "9.87654321E-30", '+'),
            new Case("sub  FQ", "1.23456789E+30", "9.87654321E-30", '-'),
            new Case("mul  34", A34, B34, '*'),
            new Case("div  34", A34, B34, '/'),
            new Case("add  Pfin", "12345.678", "9876.54321", '+'),
            new Case("mul  Pfin", "12345.678", "9876.54321", '*'),
            new Case("div  Pfin", "12345.678", "9876.54321", '/'),
            // PT measurement: non-PT small divisor vs power-of-ten divisor (two encodings).
            new Case("div  CD ", A34, "98.76", '/'),  // non-PT general small divisor
            new Case("div  PT ", A34, "1000", '/'),   // power of ten, Cy=1000 (m=3 + strip)
            new Case("div  PT1", A34, "1E3", '/'),    // power of ten, Cy=1 (m=0, trivial)
        };

        System.out.println("== Java: decimal128 vs BigDecimal (MathContext.DECIMAL128) — ns/op (fixed operands), ratio = BD/ours ==");
        System.out.println("op   band       ours        BD     ratio   ours(raw)");
        for (Case c : cases) {
            setOperands(c.a(), c.b());
            BVA = new BigDecimal(c.a()); BVB = new BigDecimal(c.b());
            double o = measure(oursKernel(c.op()));
            double d = measure(bdKernel(c.op()));
            double w = measure(rawKernel(c.op()));
            System.out.printf("%-9s  %7.2f  %8.2f  %6.2fx  %9.2f%n", c.label(), o, d, d / o, w);
        }
        System.out.println();
        System.out.println("== Java: decimal128 heap allocation per op (ours), post-warmup ==");
        System.out.println("op   band     bytes/op  raw bytes/op");
        for (Case c : cases) {
            setOperands(c.a(), c.b());
            double bpo = allocBytesPerOp(oursKernel(c.op()));
            double rbpo = allocBytesPerOp(rawKernel(c.op()));
            System.out.printf("%-9s  %8.1f  %12.1f%n", c.label(), bpo, rbpo);
        }
        if (SINK == 0x1234_5678) System.out.println("sink");  // keep SINK live
    }
}
