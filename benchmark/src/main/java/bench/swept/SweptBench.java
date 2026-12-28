// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

// Cross-port SWEPT microbenchmark for the Java port: decimal128 averaged over a
// 4096-input operand distribution per op/band (bare `thru`), the headline
// methodology (www swept cross-port work order). Complements the fixed-operand
// best-case rows in bench.BenchMain.
//
// Operands come from the shared string corpus decimal128-resources/swept/<profile>/
// (resolved by absolute path from the `resources.dir` system property the
// :benchmark run task injects), parsed ONCE outside the timed loop with
// Decimal128.parse — the SAME strings every port sweeps, so the numbers run over
// byte-identical operands (and identical to what the C bench sweeps). A band is a
// relation between the two operands: SQ/NQ/OQ/FQ (and P-fin's MIX) feed add AND
// sub, CP/WP/XP feed mul, CD/WD/XD/ET/PT feed div. Ops call the public instance
// methods (the flag-free `_tte` rung).
//
// The magnitude profile (BenchmarkMatrix.md §2.1) is chosen by the SWEPT_PROFILE
// env var — P-gen (default, all 12 bands), P-fin (financial 64-bit: MIX + CP/WP +
// CD/WD/ET/PT), or P-max (wide-path stress: SQ/OQ/FQ + XP + XD); each profile
// gates which bands are feasible, so the run sweeps only that profile's set.
//
// Two regimes (as in BenchMain): ours(EA) folds ubdLo64 into a long sink ⇒ C2
// scalar-replaces the result (0-alloc lower bound); ours(esc) stores each result
// into a heap ring ⇒ the 32 B/op allocation is reified — the alloc-inclusive
// `thru‡` headline (what production Java pays; value-type ports never do). The
// swept index varies per iteration, itself a strong anti-hoist guard.
//
// A third column, ours(raw), is the EA kernel with the operands held as raw
// (ubdLo64, ubdHi64) words in long[] and wrapped per iteration, so no Decimal128 is
// loaded from an array. raw vs EA isolates the per-element cost of reading a
// Decimal128[]: for a value class, C2 adds an array layout check and null checks on
// every element read (JavaValueClassWorkOrder.md §13). For a value class raw is the
// op cost alone; for an identity class it also pays for allocating the two wrapped
// operands whenever the op reaches an out-of-line call (they escape into it). It
// models code that builds its operands fresh rather than reading stored ones.
// Not emitted in JSONL mode.
//
// IMPORTANT: benchmark the PRODUCTION config — Verify.VERIFY_ENABLED=false (repo
// default). Run: ./gradlew :benchmark:run -q --console=plain -PmainClass=bench.swept.SweptBench

package bench.swept;

import com.decimal128.java.Decimal128;
import java.math.BigDecimal;
import java.math.MathContext;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public final class SweptBench {

    static long SINK;

    // EA-elided fold target (0-alloc regime).
    // Escape ring: a reference stored here cannot be scalar-replaced ⇒ real alloc.
    static final int ESC_MASK = 0xFF;                  // 256 slots
    static final Decimal128[] DESC = new Decimal128[ESC_MASK + 1];
    static final BigDecimal[] BDESC = new BigDecimal[ESC_MASK + 1];   // BigDecimal peer ring

    static boolean JSONL;                              // SWEPT_JSONL ⇒ emit store JSON
    static String RUN;                                 // SWEPT_RUN provenance id

    static final int REPS = 15;

    interface K { void run(long n); }

    // Median of the per-rep ns samples (sorts in place). Odd rep count (15) ⇒ a true single
    // central order statistic (even branch = mean of two, fallback). Median (not min) is the cross-port estimator: robust
    // to the one-sided right tail of scheduler/interrupt contamination without reporting
    // an unachievable best case, matching Google Benchmark's median aggregate.
    static double median(double[] a) {
        java.util.Arrays.sort(a);
        int m = a.length / 2;
        return (a.length % 2 == 1) ? a[m] : (a[m - 1] + a[m]) / 2.0;
    }

    static double measure(K k) {
        long ws = System.nanoTime();                       // ~300 ms warmup (OSR)
        while (System.nanoTime() - ws < 300_000_000L) k.run(1 << 16);
        long calib = 1 << 16;
        double perOp = 1.0;
        while (calib <= (1L << 30)) {
            long t0 = System.nanoTime();
            k.run(calib);
            long dt = System.nanoTime() - t0;
            if (dt > 3_000_000) { perOp = (double) dt / calib; break; }
            calib <<= 3;
        }
        long iters = Math.max(100_000, (long) (30_000_000.0 / Math.max(perOp, 0.05)));
        double[] samples = new double[REPS];
        for (int r = 0; r < REPS; r++) {
            long t0 = System.nanoTime();
            k.run(iters);
            long dt = System.nanoTime() - t0;
            samples[r] = (double) dt / iters;
        }
        return median(samples);
    }

    // EA-elided: fold the result's low word into a running long ⇒ scalar-replaceable.
    static K eaKernel(char op, Decimal128[] xs, Decimal128[] ys) {
        final int n = xs.length;
        switch (op) {
            case '+': return m -> { long s = 0; int i = 0; for (long c = 0; c < m; c++) { s ^= Decimal128.d128_ubdLo64(xs[i].add(ys[i])); if (++i == n) i = 0; } SINK ^= s; };
            case '-': return m -> { long s = 0; int i = 0; for (long c = 0; c < m; c++) { s ^= Decimal128.d128_ubdLo64(xs[i].subtract(ys[i])); if (++i == n) i = 0; } SINK ^= s; };
            case '*': return m -> { long s = 0; int i = 0; for (long c = 0; c < m; c++) { s ^= Decimal128.d128_ubdLo64(xs[i].multiply(ys[i])); if (++i == n) i = 0; } SINK ^= s; };
            default:  return m -> { long s = 0; int i = 0; for (long c = 0; c < m; c++) { s ^= Decimal128.d128_ubdLo64(xs[i].divide(ys[i])); if (++i == n) i = 0; } SINK ^= s; };
        }
    }

    // Raw-operand: the EA kernel with operands held as raw (ubdLo64, ubdHi64) words in long[]
    // and wrapped per iteration, so no Decimal128 is ever loaded from an array. Differs from
    // eaKernel only in operand sourcing: raw vs EA = the per-element cost of reading a
    // Decimal128[] (for a value class: array layout check + null checks, WO §13). For an
    // identity class it also allocates the wrapped operands when they escape into a call.
    static K rawKernel(char op, long[][] w) {
        final long[] xl = w[0], xh = w[1], yl = w[2], yh = w[3];
        final int n = xl.length;
        switch (op) {
            case '+': return m -> { long s = 0; int i = 0; for (long c = 0; c < m; c++) { s ^= Decimal128.d128_ubdLo64(new Decimal128(xl[i], xh[i]).add(new Decimal128(yl[i], yh[i]))); if (++i == n) i = 0; } SINK ^= s; };
            case '-': return m -> { long s = 0; int i = 0; for (long c = 0; c < m; c++) { s ^= Decimal128.d128_ubdLo64(new Decimal128(xl[i], xh[i]).subtract(new Decimal128(yl[i], yh[i]))); if (++i == n) i = 0; } SINK ^= s; };
            case '*': return m -> { long s = 0; int i = 0; for (long c = 0; c < m; c++) { s ^= Decimal128.d128_ubdLo64(new Decimal128(xl[i], xh[i]).multiply(new Decimal128(yl[i], yh[i]))); if (++i == n) i = 0; } SINK ^= s; };
            default:  return m -> { long s = 0; int i = 0; for (long c = 0; c < m; c++) { s ^= Decimal128.d128_ubdLo64(new Decimal128(xl[i], xh[i]).divide(new Decimal128(yl[i], yh[i]))); if (++i == n) i = 0; } SINK ^= s; };
        }
    }

    // The raw words of operand arrays: { lo0, hi0, lo1, hi1, ... } per input array.
    static long[][] rawWords(Decimal128[]... arrs) {
        long[][] w = new long[2 * arrs.length][];
        for (int a = 0; a < arrs.length; a++) {
            int n = arrs[a].length;
            long[] lo = new long[n], hi = new long[n];
            for (int i = 0; i < n; i++) { lo[i] = Decimal128.d128_ubdLo64(arrs[a][i]); hi[i] = Decimal128.d128_ubdHi64(arrs[a][i]); }
            w[2 * a] = lo; w[2 * a + 1] = hi;
        }
        return w;
    }

    // Escape-forced: store each result into the heap ring ⇒ allocation is reified.
    static K escKernel(char op, Decimal128[] xs, Decimal128[] ys) {
        final int n = xs.length;
        switch (op) {
            case '+': return m -> { int i = 0; for (long c = 0; c < m; c++) { DESC[(int) c & ESC_MASK] = xs[i].add(ys[i]); if (++i == n) i = 0; } sinkEsc(); };
            case '-': return m -> { int i = 0; for (long c = 0; c < m; c++) { DESC[(int) c & ESC_MASK] = xs[i].subtract(ys[i]); if (++i == n) i = 0; } sinkEsc(); };
            case '*': return m -> { int i = 0; for (long c = 0; c < m; c++) { DESC[(int) c & ESC_MASK] = xs[i].multiply(ys[i]); if (++i == n) i = 0; } sinkEsc(); };
            default:  return m -> { int i = 0; for (long c = 0; c < m; c++) { DESC[(int) c & ESC_MASK] = xs[i].divide(ys[i]); if (++i == n) i = 0; } sinkEsc(); };
        }
    }

    static void sinkEsc() { long s = 0; for (Decimal128 d : DESC) if (d != null) s ^= Decimal128.d128_ubdLo64(d); SINK ^= s; }

    // BigDecimal peer (java's idiom baseline; arbitrary-precision, MathContext.DECIMAL128
    // = 34-digit HALF_EVEN, matching d128's width). Escape-forced (BigDecimal always
    // allocates). Arbitrary precision ⇒ represents every band (no `-` cells).
    static K bdKernel(char op, BigDecimal[] xs, BigDecimal[] ys) {
        final int n = xs.length; final MathContext mc = MathContext.DECIMAL128;
        switch (op) {
            case '+': return m -> { int i = 0; for (long c = 0; c < m; c++) { BDESC[(int) c & ESC_MASK] = xs[i].add(ys[i], mc); if (++i == n) i = 0; } sinkBd(); };
            case '-': return m -> { int i = 0; for (long c = 0; c < m; c++) { BDESC[(int) c & ESC_MASK] = xs[i].subtract(ys[i], mc); if (++i == n) i = 0; } sinkBd(); };
            case '*': return m -> { int i = 0; for (long c = 0; c < m; c++) { BDESC[(int) c & ESC_MASK] = xs[i].multiply(ys[i], mc); if (++i == n) i = 0; } sinkBd(); };
            default:  return m -> { int i = 0; for (long c = 0; c < m; c++) { BDESC[(int) c & ESC_MASK] = xs[i].divide(ys[i], mc); if (++i == n) i = 0; } sinkBd(); };
        }
    }
    static void sinkBd() { long s = 0; for (BigDecimal d : BDESC) if (d != null) s ^= d.hashCode(); SINK ^= s; }

    static BigDecimal[][] loadBandBd(String profile, String band) throws IOException {
        String dir = System.getProperty("resources.dir", "resources");
        Path path = Path.of(dir, "swept", profile, band + ".txt");
        List<BigDecimal> xs = new ArrayList<>(4096); List<BigDecimal> ys = new ArrayList<>(4096);
        for (String raw : Files.readAllLines(path)) {
            String line = raw.trim();
            if (line.isEmpty() || line.charAt(0) == '#') continue;
            int sp = line.indexOf(' ');
            xs.add(new BigDecimal(line.substring(0, sp))); ys.add(new BigDecimal(line.substring(sp + 1)));
        }
        return new BigDecimal[][] { xs.toArray(new BigDecimal[0]), ys.toArray(new BigDecimal[0]) };
    }

    // Emit one store row (JSONL only). mode: thru‡ (esc headline) / ea (0-alloc lower
    // bound) / thru (BigDecimal peer). Two d128 records per cell, plus the peer.
    static void emit(StringBuilder sb, String imp, String op, String cat, String profile, String mode, double ns) {
        if (JSONL) sb.append(String.format(
            "{\"lang\":\"java\",\"impl\":\"%s\",\"op\":\"%s\",\"cat\":\"%s\",\"profile\":\"%s\",\"arch\":\"arm64\",\"mode\":\"%s\",\"ns\":%.2f,\"run\":\"%s\"}%n",
            imp, op, cat, profile, mode, ns, RUN));
    }

    // The band set feasible under each magnitude profile (BenchmarkMatrix.md §2.1;
    // see decimal128-resources/swept/README.md). P-gen = all 12; P-fin folds add/sub
    // into the single realistic MIX stream and drops the >19-digit XP/XD; P-max keeps
    // only the wide-path bands. Add/sub alignment bands are sign-split dataset pairs
    // (AddSubSignSplitWorkOrder): <band>_ss (same-sign) / <band>_os (opposite-sign),
    // identical magnitudes; each runs on BOTH add and sub so every cell is one path.
    // MIX stays blended by design (workload realism).
    static String[] profileBands(String profile) {
        switch (profile) {
            case "P-gen": return new String[] { "SQ_ss", "SQ_os", "NQ_ss", "NQ_os", "MQ_ss", "MQ_os", "OQ_ss", "OQ_os", "FQ_ss", "FQ_os", "CP", "WP", "XP", "CD", "WD", "XD", "ET", "PT" };
            case "P-fin": return new String[] { "MIX", "CP", "WP", "CD", "WD", "ET", "PT" };
            case "P-max": return new String[] { "SQ_ss", "SQ_os", "OQ_ss", "OQ_os", "FQ_ss", "FQ_os", "XP", "XD" };
            // FMA is regime-based (3-operand self+lhs*rhs): FN (near ⇒ Barrett), FF (far ⇒ fits-128).
            case "FMA": return new String[] { "FN", "FF" };
            default: throw new IllegalArgumentException("unknown SWEPT_PROFILE '" + profile + "' (expect P-gen|P-fin|P-max|FMA)");
        }
    }

    // Load one FMA band file (3 space-separated canonical strings per line: self
    // lhs rhs) into three parallel arrays for self + lhs*rhs.
    static Decimal128[][] loadBand3(String profile, String band) throws IOException {
        String dir = System.getProperty("resources.dir", "resources");
        Path path = Path.of(dir, "swept", profile, band + ".txt");
        List<Decimal128> ss = new ArrayList<>(4096);
        List<Decimal128> ls = new ArrayList<>(4096);
        List<Decimal128> rs = new ArrayList<>(4096);
        for (String raw : Files.readAllLines(path)) {
            String line = raw.trim();
            if (line.isEmpty() || line.charAt(0) == '#') continue;
            String[] f = line.split(" ");
            Decimal128 s = Decimal128.parse(f[0]), l = Decimal128.parse(f[1]), r = Decimal128.parse(f[2]);
            if (s == null || l == null || r == null) throw new AssertionError(band + ": parse failed: " + line);
            ss.add(s); ls.add(l); rs.add(r);
        }
        return new Decimal128[][] { ss.toArray(new Decimal128[0]), ls.toArray(new Decimal128[0]), rs.toArray(new Decimal128[0]) };
    }

    // FMA kernels (Decimal128.fma(lhs, rhs, self) = lhs*rhs + self), EA-elided + escape-forced.
    static K eaFmaKernel(Decimal128[] s, Decimal128[] l, Decimal128[] r) {
        final int n = s.length;
        return m -> { long acc = 0; int i = 0; for (long c = 0; c < m; c++) { acc ^= Decimal128.d128_ubdLo64(Decimal128.fma(l[i], r[i], s[i])); if (++i == n) i = 0; } SINK ^= acc; };
    }
    static K rawFmaKernel(long[][] w) {   // w = rawWords(s, l, r)
        final long[] sl = w[0], sh = w[1], ll = w[2], lh = w[3], rl = w[4], rh = w[5];
        final int n = sl.length;
        return m -> { long acc = 0; int i = 0; for (long c = 0; c < m; c++) { acc ^= Decimal128.d128_ubdLo64(Decimal128.fma(new Decimal128(ll[i], lh[i]), new Decimal128(rl[i], rh[i]), new Decimal128(sl[i], sh[i]))); if (++i == n) i = 0; } SINK ^= acc; };
    }
    static K escFmaKernel(Decimal128[] s, Decimal128[] l, Decimal128[] r) {
        final int n = s.length;
        return m -> { int i = 0; for (long c = 0; c < m; c++) { DESC[(int) c & ESC_MASK] = Decimal128.fma(l[i], r[i], s[i]); if (++i == n) i = 0; } sinkEsc(); };
    }

    static void rowFma(StringBuilder sb, String band, Decimal128[][] d, String profile) {
        double ea = measure(eaFmaKernel(d[0], d[1], d[2]));
        double esc = measure(escFmaKernel(d[0], d[1], d[2]));   // FMA is d128-only (no BigDecimal FMA)
        double raw = measure(rawFmaKernel(rawWords(d[0], d[1], d[2])));
        if (JSONL) {
            emit(sb, "d128", "fma", band, profile, "thru‡", esc);
            emit(sb, "d128", "fma", band, profile, "ea", ea);
        } else {
            sb.append(String.format("%-3s  %-3s   %8.2f  %9.2f  %9.2f%n", "fma", band, ea, esc, raw));
        }
    }

    // Load one band into parallel operand arrays. Comment (`#`) and blank lines are
    // skipped; each data line is two space-separated canonical decimal strings.
    static Decimal128[][] loadBand(String profile, String band) throws IOException {
        String dir = System.getProperty("resources.dir", "resources");
        Path path = Path.of(dir, "swept", profile, band + ".txt");
        List<Decimal128> xs = new ArrayList<>(4096);
        List<Decimal128> ys = new ArrayList<>(4096);
        for (String raw : Files.readAllLines(path)) {
            String line = raw.trim();
            if (line.isEmpty() || line.charAt(0) == '#') continue;
            int sp = line.indexOf(' ');
            Decimal128 x = Decimal128.parse(line.substring(0, sp));
            Decimal128 y = Decimal128.parse(line.substring(sp + 1));
            if (x == null || y == null) throw new AssertionError(band + ": parse failed: " + line);
            xs.add(x); ys.add(y);
        }
        return new Decimal128[][] { xs.toArray(new Decimal128[0]), ys.toArray(new Decimal128[0]) };
    }

    static void row(StringBuilder sb, String kind, String band, char op, Decimal128[][] d, BigDecimal[][] bd, String profile) {
        double ea = measure(eaKernel(op, d[0], d[1]));
        double esc = measure(escKernel(op, d[0], d[1]));
        double raw = measure(rawKernel(op, rawWords(d[0], d[1])));
        double bdns = measure(bdKernel(op, bd[0], bd[1]));
        if (JSONL) {
            // raw is not emitted: the store has no mode for it (this repo is not a store source).
            emit(sb, "d128", kind, band, profile, "thru‡", esc);   // alloc-inclusive headline
            emit(sb, "d128", kind, band, profile, "ea", ea);       // 0-alloc lower bound
            emit(sb, "BigDecimal", kind, band, profile, "thru", bdns);
        } else {
            sb.append(String.format("%-3s  %-3s   %8.2f  %9.2f  %9.2f  bd %9.2f%n", kind, band, ea, esc, raw, bdns));
        }
    }

    public static void main(String[] args) throws IOException {
        String profile = System.getenv("SWEPT_PROFILE");
        if (profile == null || profile.isEmpty()) profile = "P-gen";
        JSONL = System.getenv("SWEPT_JSONL") != null;
        RUN = System.getenv("SWEPT_RUN");
        if (RUN == null || RUN.isEmpty()) RUN = "Rjasw2";

        StringBuilder sb = new StringBuilder();
        if (!JSONL) {
            sb.append("== Java swept (ns/op, _tte, 4096-avg ").append(profile).append("; median over reps) ==\n");
            sb.append("ours(EA) = EA-elided 0-alloc lower bound; ours(esc) = escape-forced 32 B/op reified (thru‡ headline)\n");
            sb.append("ours(raw) = EA kernel with operands from long[] words, no Decimal128[] loads (op cost alone)\n");
            sb.append("op   band     ours(EA)  ours(esc)  ours(raw)  bd(BigDecimal)\n");
        }
        // Each band's category fixes which op(s) it feeds; the alignment/MIX bands
        // feed both add and sub off one load.
        for (String band : profileBands(profile)) {
            if (band.equals("FN") || band.equals("FF")) {   // 3-operand FMA (d128-only)
                rowFma(sb, band, loadBand3(profile, band), profile);
                continue;
            }
            // Store cat = band file name minus the underscore ("SQ_ss" -> "SQss").
            String cat = band.replace("_", "");
            boolean addSub = band.equals("MIX")
                || band.startsWith("SQ_") || band.startsWith("NQ_") || band.startsWith("MQ_")
                || band.startsWith("OQ_") || band.startsWith("FQ_");
            if (addSub) {
                Decimal128[][] d = loadBand(profile, band);
                BigDecimal[][] bd = loadBandBd(profile, band);
                row(sb, "add", cat, '+', d, bd, profile);
                row(sb, "sub", cat, '-', d, bd, profile);
            } else if (band.equals("CP") || band.equals("WP") || band.equals("XP")) {
                row(sb, "mul", cat, '*', loadBand(profile, band), loadBandBd(profile, band), profile);
            } else {
                row(sb, "div", cat, '/', loadBand(profile, band), loadBandBd(profile, band), profile);
            }
        }
        System.out.print(sb);
        if (SINK == 0x1234_5678L) System.out.println("sink");  // keep SINK live
    }
}
