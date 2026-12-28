// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

// Transcendental microbenchmark for the Java port (D48JavaWorkOrder.md J-12): exp,
// exp10, log, log10, pow, pown n > 0, pown n < 0, compound (CompoundD48OnePlusXWorkOrder.md) and
// logp1 / log2p1 / log10p1 / expm1 / exp10m1 (LogP1ExpM1WorkOrder.md),
// each over its 64-input pool from the transcendental benchmark pools
// (decimal128-resources/d48/bench_pool.txt, named for the D48 work that created them;
// the same pools every port's transcendental bench runs, ties-to-even), cycled one
// input per call. Ops call the public flag-free
// methods (`exp()`, `pow(Decimal128)`, `pown(int)`, ...).
//
// BenchMain's harness: inputs are read from a `volatile` array each iteration (no
// hoisting), each result is stored into a heap array slot (Escape Analysis cannot
// scalar-replace it, so the result allocation is paid), the slots are reduced into
// a sink after each run, a ~300 ms warmup per op (C2), min over 7 reps. Reports
// ns / op and heap bytes / op (post-warmup, ThreadMXBean.getThreadAllocatedBytes).
//
// IMPORTANT: benchmark the PRODUCTION config — build with Verify.VERIFY_ENABLED=false
// (a local edit, reverted after; the repo default is `true`).
//
// Run: ./gradlew :benchmark:run -q --console=plain -PmainClass=bench.transc.TranscBench

package bench.transc;

import com.decimal128.java.Decimal128;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

public final class TranscBench {

    static final int POOL = 64;                       // inputs per op (power of two ⇒ `& mask`)
    static final int POOL_MASK = POOL - 1;

    // volatile ⇒ the JIT re-reads the pool reference each iteration (no hoisting).
    static volatile Decimal128[] XS, YS;
    static volatile int[] NS;
    static long SINK;

    // Result objects escape here (a heap array store EA cannot see through).
    static final int ESC_MASK = 0x3FF;
    static final Decimal128[] DESC = new Decimal128[ESC_MASK + 1];

    static void sink() {
        long s = 0;
        for (Decimal128 d : DESC) {
            if (d != null) {
                s ^= Decimal128.d128_ubdLo64(d);
            }
        }
        SINK ^= s;
    }

    interface K {
        void run(long n);
    }

    static final com.sun.management.ThreadMXBean TMX =
        (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();

    static void warmup(K k) {
        long ws = System.nanoTime();
        while (System.nanoTime() - ws < 300_000_000L) {
            k.run(1 << 12);
        }
    }

    static double measure(K k) {
        warmup(k);
        long calib = 1 << 10;                              // calibrate per-op cost
        double perOp = 1.0;
        while (calib <= (1L << 30)) {
            long t0 = System.nanoTime();
            k.run(calib);
            long dt = System.nanoTime() - t0;
            if (dt > 3_000_000) {
                perOp = (double) dt / calib;
                break;
            }
            calib <<= 3;
        }
        long iters = Math.max(10_000, (long) (100_000_000.0 / Math.max(perOp, 0.05)));
        double best = Double.MAX_VALUE;
        for (int r = 0; r < 7; r++) {
            long t0 = System.nanoTime();
            k.run(iters);
            long dt = System.nanoTime() - t0;
            best = Math.min(best, (double) dt / iters);
        }
        return best;
    }

    // Heap bytes allocated per op, post-warmup (so EA-elided allocations don't count).
    static double allocBytesPerOp(K k) {
        warmup(k);
        long m = 200_000L;
        long tid = Thread.currentThread().threadId();
        long b0 = TMX.getThreadAllocatedBytes(tid);
        k.run(m);
        long b1 = TMX.getThreadAllocatedBytes(tid);
        return (double) (b1 - b0) / m;
    }

    static K kernel(String op) {
        switch (op) {
            case "exp":
                return n -> {
                    for (long i = 0; i < n; i++) {
                        DESC[(int) i & ESC_MASK] = XS[(int) i & POOL_MASK].exp();
                    }
                    sink();
                };
            case "exp10":
                return n -> {
                    for (long i = 0; i < n; i++) {
                        DESC[(int) i & ESC_MASK] = XS[(int) i & POOL_MASK].exp10();
                    }
                    sink();
                };
            case "log":
                return n -> {
                    for (long i = 0; i < n; i++) {
                        DESC[(int) i & ESC_MASK] = XS[(int) i & POOL_MASK].log();
                    }
                    sink();
                };
            case "log10":
                return n -> {
                    for (long i = 0; i < n; i++) {
                        DESC[(int) i & ESC_MASK] = XS[(int) i & POOL_MASK].log10();
                    }
                    sink();
                };
            case "logp1":
                return n -> {
                    for (long i = 0; i < n; i++) {
                        DESC[(int) i & ESC_MASK] = XS[(int) i & POOL_MASK].logp1();
                    }
                    sink();
                };
            case "log2p1":
                return n -> {
                    for (long i = 0; i < n; i++) {
                        DESC[(int) i & ESC_MASK] = XS[(int) i & POOL_MASK].log2p1();
                    }
                    sink();
                };
            case "log10p1":
                return n -> {
                    for (long i = 0; i < n; i++) {
                        DESC[(int) i & ESC_MASK] = XS[(int) i & POOL_MASK].log10p1();
                    }
                    sink();
                };
            case "expm1":
                return n -> {
                    for (long i = 0; i < n; i++) {
                        DESC[(int) i & ESC_MASK] = XS[(int) i & POOL_MASK].expm1();
                    }
                    sink();
                };
            case "exp10m1":
                return n -> {
                    for (long i = 0; i < n; i++) {
                        DESC[(int) i & ESC_MASK] = XS[(int) i & POOL_MASK].exp10m1();
                    }
                    sink();
                };
            case "pow":
                return n -> {
                    for (long i = 0; i < n; i++) {
                        int j = (int) i & POOL_MASK;
                        DESC[(int) i & ESC_MASK] = XS[j].pow(YS[j]);
                    }
                    sink();
                };
            case "compound":
                return n -> {
                    for (long i = 0; i < n; i++) {
                        int j = (int) i & POOL_MASK;
                        DESC[(int) i & ESC_MASK] = XS[j].compound(NS[j]);
                    }
                    sink();
                };
            default:                                       // pown_pos, pown_neg
                return n -> {
                    for (long i = 0; i < n; i++) {
                        int j = (int) i & POOL_MASK;
                        DESC[(int) i & ESC_MASK] = XS[j].pown(NS[j]);
                    }
                    sink();
                };
        }
    }

    /// Load one op's pool: `op x [y|n]` lines of bench_pool.txt, exactly POOL of them.
    static void load(List<String> lines, String op) {
        Decimal128[] xs = new Decimal128[POOL];
        Decimal128[] ys = new Decimal128[POOL];
        int[] ns = new int[POOL];
        int k = 0;
        for (String line : lines) {
            String[] f = line.strip().split("\\s+");
            if (f.length < 2 || f[0].startsWith("#") || !f[0].equals(op)) {
                continue;
            }
            if (k == POOL) {
                throw new IllegalStateException(op + ": more than " + POOL + " pool lines");
            }
            xs[k] = Decimal128.parse(f[1]);
            if (op.equals("pow")) {
                ys[k] = Decimal128.parse(f[2]);
            } else if (op.startsWith("pown") || op.equals("compound")) {
                ns[k] = Integer.parseInt(f[2]);
            }
            k += 1;
        }
        if (k != POOL) {
            throw new IllegalStateException(op + ": " + k + " pool lines, want " + POOL);
        }
        XS = xs;
        YS = ys;
        NS = ns;
    }

    public static void main(String[] args) throws IOException {
        String resourcesDir = System.getProperty("resources.dir", "resources");
        List<String> lines = Files.readAllLines(Path.of(resourcesDir, "d48", "bench_pool.txt"));
        String[] ops = {"exp", "exp10", "log", "log10", "pow", "pown_pos", "pown_neg", "compound",
            "logp1", "log2p1", "log10p1", "expm1", "exp10m1"};
        System.out.println("== Java transcendentals (bench_pool.txt, 64 inputs/op, ties-to-even) ==");
        System.out.println("op            ns/op   bytes/op");
        for (String op : ops) {
            load(lines, op);
            K k = kernel(op);
            double ns = measure(k);
            double bpo = allocBytesPerOp(k);
            System.out.printf("%-9s  %9.1f  %9.1f%n", op, ns, bpo);
        }
        if (SINK == 0x1234_5678) {
            System.out.println("sink");                    // keep SINK live
        }
    }
}
