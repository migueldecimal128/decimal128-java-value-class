// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.primitive;

import static com.decimal128.java.internal.primitive.DivPow10RecipMul320.divPow10_checked_q320res;
import static com.decimal128.java.internal.primitive.DivPow10RecipMul320.divPow10_q320res;
import static com.decimal128.java.internal.primitive.DivPow10RecipMul320.divPow10_q320res_320_recipmul;
import static com.decimal128.java.internal.primitive.DivPow10RecipMul320.divPow10_q320res_320_recipmul_1;
import static com.decimal128.java.internal.primitive.DivPow10RecipMul320.divPow10_q320res_320_recipmul_47;
import static com.decimal128.java.internal.primitive.DivPow10RecipMul320.divPow10_q320res_320_recipmul_48;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_EXACT;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_GT_HALF;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_HALF;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_LT_HALF;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

// U320 primitives (D48JavaWorkOrder.md Phase 1, J-11; Swift TestU320.swift)
// against java.math.BigInteger: U192/U320 arithmetic, the width-aware
// power-of-ten helpers for every k = 0..96 (including each width-class boundary
// 19/20, 38/39, 57/58, 77/78), the recipmul divPow10-320 kernel and its fixed-k
// entries, the 320÷160 MG divide (with the crafted add-back / all-ones-limb
// cases) and isqrt_320.
//
// Swift's ten tests with the same SplitMix seeds and draw order (Swift's
// UInt64 `%` is Long.remainderUnsigned here); every check counts as one Swift
// #expect (Expect: record and continue), so a mutation's failure count compares
// across ports. Rust's two additions (fixed-k entries = the general kernel,
// mul_320_320x64) and Go's stripped-bits sticky test draw after Swift's, leaving
// Swift's counts unchanged.
class TestU320 {

    // ----- Swift #expect semantics -----

    private static final class Expect {
        final String name;
        int failures = 0;

        Expect(String name) {
            this.name = name;
        }

        void expect(boolean ok, Supplier<String> what) {
            if (!ok) {
                failures += 1;
                if (failures <= 10) {
                    System.out.println(name + ": FAIL " + what.get());
                }
            }
        }

        void done() {
            System.out.println("=== TestU320 " + name + ": " + failures + " failures ===");
            assertEquals(0, failures, name + ": " + failures + " failures");
        }
    }

    // ----- SplitMix64 (deterministic, so a failure reproduces) -----

    private static final class SplitMix {
        long state;

        SplitMix(long seed) {
            state = seed;
        }

        long next() {
            state += 0x9E3779B97F4A7C15L;
            long z = state;
            z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
            z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
            return z ^ (z >>> 31);
        }

        /// Swift's `Int(rng.next() % m)`: the UInt64 draw reduced unsigned.
        int mod(long m) {
            return (int) Long.remainderUnsigned(next(), m);
        }
    }

    // ----- BigInteger <-> U320 helpers -----

    private static final BigInteger MASK64 = BigInteger.ONE.shiftLeft(64).subtract(BigInteger.ONE);
    private static final BigInteger TWO320 = BigInteger.ONE.shiftLeft(320);
    private static final BigInteger POW10_96 = ten(96);

    private static BigInteger ten(int k) {
        return BigInteger.TEN.pow(k);
    }

    private static BigInteger u64(long v) {
        return BigInteger.valueOf(v).and(MASK64);
    }

    private static BigInteger bi(U320 x) {
        BigInteger r = BigInteger.ZERO;
        for (long dw : new long[] {x.dw4, x.dw3, x.dw2, x.dw1, x.dw0}) {
            r = r.shiftLeft(64).add(u64(dw));
        }
        return r;
    }

    private static BigInteger bi(U192 x) {
        return bi(new U320(x));
    }

    private static BigInteger bi(Quot320Residue g) {
        return bi(g.quot());
    }

    private static U320 u320(BigInteger x) {
        if (x.signum() < 0 || x.bitLength() > 320) {
            throw new IllegalArgumentException("u320: out of range");
        }
        return new U320(x.longValue(), x.shiftRight(64).longValue(), x.shiftRight(128).longValue(),
            x.shiftRight(192).longValue(), x.shiftRight(256).longValue());
    }

    private static U192 u192(BigInteger x) {
        return u320(x).u192();
    }

    /// A uniformly random value of exactly `bits` bits (bits >= 1), or 0 for bits 0.
    private static BigInteger randomBits(SplitMix rng, int bits) {
        if (bits == 0) {
            return BigInteger.ZERO;
        }
        BigInteger r = BigInteger.ZERO;
        int have = 0;
        while (have < bits) {
            r = r.shiftLeft(64).add(u64(rng.next()));
            have += 64;
        }
        r = r.shiftRight(have - bits);
        BigInteger top = BigInteger.ONE.shiftLeft(bits - 1);
        return (r.compareTo(top) < 0) ? r.add(top) : r;
    }

    /// A random value below `max` (max > 0).
    private static BigInteger randomBelow(SplitMix rng, BigInteger max) {
        return randomBits(rng, max.bitLength() + 64).mod(max);
    }

    private static int expectedResidue(BigInteger r, BigInteger d) {
        if (r.signum() == 0) {
            return RESIDUE_EXACT;
        }
        int c = r.shiftLeft(1).compareTo(d);
        return (c < 0) ? RESIDUE_LT_HALF : ((c == 0) ? RESIDUE_HALF : RESIDUE_GT_HALF);
    }

    // Thin U320-value wrappers over the dword-signature primitives (J-2).

    private static U320 add(U320 x, U320 y) {
        return U320.add_320_320x320(x.dw0, x.dw1, x.dw2, x.dw3, x.dw4, y.dw0, y.dw1, y.dw2, y.dw3, y.dw4);
    }

    private static U320 sub(U320 x, U320 y) {
        return U320.sub_320_320x320(x.dw0, x.dw1, x.dw2, x.dw3, x.dw4, y.dw0, y.dw1, y.dw2, y.dw3, y.dw4);
    }

    private static int cmp(U320 x, U320 y) {
        return U320.cmp_int_320x320(x.dw0, x.dw1, x.dw2, x.dw3, x.dw4, y.dw0, y.dw1, y.dw2, y.dw3, y.dw4);
    }

    private static int bitLen(U320 x) {
        return U320.bitLen_int_320(x.dw0, x.dw1, x.dw2, x.dw3, x.dw4);
    }

    private static U320 shr(U320 x, int n) {
        return U320.shr_320_320(x.dw0, x.dw1, x.dw2, x.dw3, x.dw4, n);
    }

    private static U320 shl(U320 x, int n) {
        return U320.shl_320_320(x.dw0, x.dw1, x.dw2, x.dw3, x.dw4, n);
    }

    private static boolean lowBitsNonZero(U320 x, int n) {
        return U320.lowBitsNonZero_320(x.dw0, x.dw1, x.dw2, x.dw3, x.dw4, n);
    }

    private static U320 mul192(U192 x, U192 y) {
        return U320Mul.mul_320_192x192(x.dw0, x.dw1, x.dw2, y.dw0, y.dw1, y.dw2);
    }

    private static U640 mulWide(U320 x, U320 y) {
        return U320Mul.mulWide_640_320x320(x.dw0, x.dw1, x.dw2, x.dw3, x.dw4, y.dw0, y.dw1, y.dw2, y.dw3, y.dw4);
    }

    private static U320 mulPow10(U320 x, int k) {
        return U320Mul.mulPow10_320(x.dw0, x.dw1, x.dw2, x.dw3, x.dw4, k);
    }

    private static U320 mul64(U320 x, long y) {
        return U320Mul.mul_320_320x64(x.dw0, x.dw1, x.dw2, x.dw3, x.dw4, y);
    }

    private static int digitLen(U320 x) {
        return U320Pow10.digitLen_320(x.dw0, x.dw1, x.dw2, x.dw3, x.dw4);
    }

    private static int cmpPow10(U320 x, int p) {
        return U320Pow10.cmp_int_320_pow10(x.dw0, x.dw1, x.dw2, x.dw3, x.dw4, p);
    }

    private static Quot320Residue recipmul(U320 x, int k) {
        return divPow10_q320res_320_recipmul(x.dw0, x.dw1, x.dw2, x.dw3, x.dw4, k);
    }

    private static Quot320Rem160 divRem(U320 x, U192 y) {
        return U320DivMG.divRem_320_160_mg(x.dw0, x.dw1, x.dw2, x.dw3, x.dw4, y.dw0, y.dw1, y.dw2);
    }

    private static U192 isqrt(U320 r) {
        return U320Isqrt.isqrt_320(r.dw0, r.dw1, r.dw2, r.dw3, r.dw4);
    }

    // ----- arithmetic -----

    @Test
    void addSubShiftsCompare() {
        Expect e = new Expect("addSubShiftsCompare");
        SplitMix rng = new SplitMix(1);
        for (int it = 0; it < 5000; it++) {
            BigInteger a = randomBits(rng, rng.mod(320));
            BigInteger b = randomBits(rng, rng.mod(320));
            BigInteger hi = (a.compareTo(b) >= 0) ? a : b;
            BigInteger lo = (a.compareTo(b) >= 0) ? b : a;
            if (hi.add(lo).compareTo(TWO320) < 0) {
                e.expect(bi(add(u320(hi), u320(lo))).equals(hi.add(lo)), () -> "add " + hi + " " + lo);
            }
            e.expect(bi(sub(u320(hi), u320(lo))).equals(hi.subtract(lo)), () -> "sub " + hi + " " + lo);
            e.expect(cmp(u320(a), u320(b)) == a.compareTo(b), () -> "cmp " + a + " " + b);
            e.expect(bitLen(u320(a)) == a.bitLength(), () -> "bitLen " + a);
            int n = rng.mod(320);
            e.expect(bi(shr(u320(a), n)).equals(a.shiftRight(n)), () -> "shr " + a + " " + n);
            if (a.bitLength() + n <= 320) {
                e.expect(bi(shl(u320(a), n)).equals(a.shiftLeft(n)), () -> "shl " + a + " " + n);
            }
            int low = rng.mod(321);
            boolean want = a.mod(BigInteger.ONE.shiftLeft(low)).signum() != 0 && low > 0;
            e.expect(lowBitsNonZero(u320(a), low) == want, () -> "lowBitsNonZero n=" + low + " a=" + a);
        }
        e.done();
    }

    @Test
    void multiplies() {
        Expect e = new Expect("multiplies");
        SplitMix rng = new SplitMix(2);
        BigInteger all1 = BigInteger.ONE.shiftLeft(160).subtract(BigInteger.ONE);
        BigInteger all1w = TWO320.subtract(BigInteger.ONE);
        List<BigInteger[]> pairs = new ArrayList<>();
        pairs.add(new BigInteger[] {all1, all1});
        pairs.add(new BigInteger[] {BigInteger.ZERO, all1});
        pairs.add(new BigInteger[] {BigInteger.ONE, all1});
        for (int i = 0; i < 4000; i++) {
            BigInteger a = randomBits(rng, rng.mod(161));
            BigInteger b = randomBits(rng, rng.mod(161));
            pairs.add(new BigInteger[] {a, b});
        }
        for (BigInteger[] p : pairs) {
            e.expect(bi(mul192(u192(p[0]), u192(p[1]))).equals(p[0].multiply(p[1])),
                () -> "mul192 " + p[0] + " " + p[1]);
        }
        List<BigInteger[]> wide = new ArrayList<>();
        wide.add(new BigInteger[] {all1w, all1w});
        wide.add(new BigInteger[] {all1w, BigInteger.ONE});
        wide.add(new BigInteger[] {BigInteger.ZERO, all1w});
        for (int i = 0; i < 4000; i++) {
            BigInteger a = randomBits(rng, rng.mod(321));
            BigInteger b = randomBits(rng, rng.mod(321));
            wide.add(new BigInteger[] {a, b});
        }
        for (BigInteger[] p : wide) {
            U640 w = mulWide(u320(p[0]), u320(p[1]));
            e.expect(bi(w.hi).shiftLeft(320).add(bi(w.lo)).equals(p[0].multiply(p[1])),
                () -> "mulWide " + p[0] + " " + p[1]);
        }
        // mul_320_320x64 (exp's n * ln10): random 320-bit x, one-limb y, fitting
        // (Rust's addition, after Swift's draws).
        for (int i = 0; i < 4000; i++) {
            long v = rng.next();
            long y = v >>> rng.mod(64);
            BigInteger x = randomBits(rng, rng.mod(321));
            if (x.multiply(u64(y)).compareTo(TWO320) < 0) {
                e.expect(bi(mul64(u320(x), y)).equals(x.multiply(u64(y))), () -> "mul64 " + x + " " + y);
            }
        }
        e.done();
    }

    // ----- powers of ten (D-4), every k -----

    @Test
    void mulPow10EveryKAndWidthClass() {
        Expect e = new Expect("mulPow10EveryKAndWidthClass");
        SplitMix rng = new SplitMix(3);
        int[] widths = {1, 63, 64, 65, 127, 128, 129, 160, 191, 192, 193, 255, 256, 257};
        for (int k = 0; k <= 96; k++) {
            int kk = k;
            BigInteger p = ten(k);
            e.expect(bi(mulPow10(new U320(1L), k)).equals(p), () -> "10^" + kk);
            // The largest x whose product still fits, and random x below it, of
            // every limb length that fits.
            BigInteger maxX = TWO320.subtract(BigInteger.ONE).divide(p);
            List<BigInteger> xs = new ArrayList<>(List.of(BigInteger.ZERO, BigInteger.ONE, maxX,
                maxX.divide(BigInteger.TEN)));
            for (int i = 0; i < 60; i++) {
                xs.add(randomBelow(rng, maxX.add(BigInteger.ONE)));
            }
            for (int bits : widths) {
                if (bits <= maxX.bitLength()) {
                    BigInteger x = randomBits(rng, bits);
                    if (x.compareTo(maxX) <= 0) {
                        xs.add(x);
                    }
                }
            }
            for (BigInteger x : xs) {
                e.expect(bi(mulPow10(u320(x), k)).equals(x.multiply(p)), () -> "x=" + x + " k=" + kk);
            }
        }
        e.done();
    }

    @Test
    void digitLenAndComparesEveryK() {
        Expect e = new Expect("digitLenAndComparesEveryK");
        SplitMix rng = new SplitMix(4);
        e.expect(digitLen(U320.ZERO) == 0, () -> "digitLen 0");
        int[] widths = {65, 129, 193, 257, 320};
        for (int k = 0; k <= 96; k++) {
            int kk = k;
            BigInteger p = ten(k);
            e.expect(digitLen(u320(p)) == k + 1, () -> "10^" + kk);
            if (k > 0) {
                e.expect(digitLen(u320(p.subtract(BigInteger.ONE))) == k, () -> "10^" + kk + "-1");
            }
            e.expect(cmpPow10(u320(p), k) == 0, () -> "cmp 10^" + kk);
            e.expect(cmpPow10(u320(p.add(BigInteger.ONE)), k) == 1, () -> "cmp 10^" + kk + "+1");
            if (k > 0) {
                e.expect(cmpPow10(u320(p.subtract(BigInteger.ONE)), k) == -1, () -> "cmp 10^" + kk + "-1");
            }
            // A value above 10^k whose extra width sits in limbs 10^k doesn't use.
            for (int bits : widths) {
                if (bits > p.bitLength()) {
                    BigInteger x = randomBits(rng, bits);
                    e.expect(cmpPow10(u320(x), k) == 1, () -> "cmp wide " + x + " k=" + kk);
                }
            }
        }
        for (int i = 0; i < 5000; i++) {
            BigInteger x = randomBits(rng, rng.mod(321));
            int want = (x.signum() == 0) ? 0 : x.toString().length();
            e.expect(digitLen(u320(x)) == want, () -> "digitLen " + x);
        }
        e.expect(digitLen(u320(TWO320.subtract(BigInteger.ONE))) == 97, () -> "digitLen 2^320-1");
        e.done();
    }

    @Test
    void residuesAgainstPow10AndDivisor() {
        Expect e = new Expect("residuesAgainstPow10AndDivisor");
        SplitMix rng = new SplitMix(5);
        BigInteger two = BigInteger.TWO;
        for (int p = 0; p <= 48; p++) {
            int pp = p;
            BigInteger d = ten(p);
            List<BigInteger> rems = new ArrayList<>(List.of(BigInteger.ZERO, d.subtract(BigInteger.ONE)));
            if (p > 0) {
                BigInteger half = d.divide(two);
                rems.addAll(List.of(BigInteger.ONE, half.subtract(BigInteger.ONE), half, half.add(BigInteger.ONE)));
            }
            for (int i = 0; i < 50; i++) {
                rems.add(randomBelow(rng, d));
            }
            for (BigInteger r : rems) {
                if (r.compareTo(d) < 0) {
                    U320 ru = u320(r);
                    int got = U320Pow10.residueFromRemainderPow10_320(ru.dw0, ru.dw1, ru.dw2, ru.dw3, ru.dw4, p);
                    e.expect(got == expectedResidue(r, d), () -> "p=" + pp + " r=" + r);
                }
            }
        }
        for (int i = 0; i < 5000; i++) {
            BigInteger d = randomBits(rng, rng.mod(318) + 1);
            BigInteger r0 = randomBelow(rng, d);
            BigInteger r = (rng.mod(4) == 0) ? d.divide(two) : r0;
            U320 ru = u320(r);
            U320 du = u320(d);
            int got = U320Pow10.residueFromRemainderDivisor_320(ru.dw0, ru.dw1, ru.dw2, ru.dw3, ru.dw4,
                du.dw0, du.dw1, du.dw2, du.dw3, du.dw4);
            e.expect(got == expectedResidue(r, d), () -> "divisor d=" + d + " r=" + r);
        }
        e.done();
    }

    // ----- recipmul divPow10-320 -----

    private static void checkDivPow10(Expect e, BigInteger x, int k) {
        Quot320Residue g = recipmul(u320(x), k);
        BigInteger d = ten(k);
        e.expect(bi(g).equals(x.divide(d)), () -> "quot x=" + x + " k=" + k);
        e.expect(g.residue == expectedResidue(x.mod(d), d), () -> "residue x=" + x + " k=" + k);
        // The fixed-k entries equal the general kernel (Rust's addition).
        U320 u = u320(x);
        Quot320Residue f;
        switch (k) {
            case 48:
                f = divPow10_q320res_320_recipmul_48(u.dw0, u.dw1, u.dw2, u.dw3, u.dw4);
                break;
            case 47:
                f = divPow10_q320res_320_recipmul_47(u.dw0, u.dw1, u.dw2, u.dw3, u.dw4);
                break;
            case 1:
                f = divPow10_q320res_320_recipmul_1(u.dw0, u.dw1, u.dw2, u.dw3, u.dw4);
                break;
            default:
                return;
        }
        e.expect(f.equals(g), () -> "fixed-k " + k + " x=" + x);
    }

    @Test
    void recipmulBoundaryAndRandomEveryK() {
        Expect e = new Expect("recipmulBoundaryAndRandomEveryK");
        SplitMix rng = new SplitMix(6);
        BigInteger xHi = POW10_96.subtract(BigInteger.ONE);
        for (int k = 1; k <= 96; k++) {
            BigInteger d = ten(k);
            BigInteger half = d.divide(BigInteger.TWO);
            List<BigInteger> xs = new ArrayList<>(List.of(BigInteger.ZERO, BigInteger.ONE, d.subtract(BigInteger.ONE),
                d, d.add(BigInteger.ONE), half, half.add(BigInteger.ONE), xHi, xHi.subtract(BigInteger.ONE),
                xHi.subtract(half)));
            for (int i = 0; i < 40; i++) {
                BigInteger bd = randomBelow(rng, ten(96 - k)).multiply(d);
                xs.addAll(List.of(bd, bd.add(half), bd.add(half).subtract(BigInteger.ONE),
                    bd.add(half).add(BigInteger.ONE), bd.add(d).subtract(BigInteger.ONE)));
            }
            for (int i = 0; i < 200; i++) {
                xs.add(randomBelow(rng, POW10_96));
            }
            for (BigInteger x : xs) {
                if (x.signum() >= 0 && x.compareTo(xHi) <= 0) {
                    checkDivPow10(e, x, k);
                }
            }
        }
        e.done();
    }

    @Test
    void divPow10Wrappers() {
        Expect e = new Expect("divPow10Wrappers");
        U320 x = u320(POW10_96.subtract(BigInteger.ONE));
        Quot320Residue k0 = divPow10_q320res(x.dw0, x.dw1, x.dw2, x.dw3, x.dw4, 0);
        e.expect(k0.quot().equals(x), () -> "k=0 quot");
        e.expect(k0.residue == RESIDUE_EXACT, () -> "k=0 residue");
        Quot320Residue far = divPow10_checked_q320res(x.dw0, x.dw1, x.dw2, x.dw3, x.dw4, 200);
        e.expect(far.quot().isZero() && far.residue == RESIDUE_LT_HALF, () -> "k=200");
        e.expect(divPow10_checked_q320res(0L, 0L, 0L, 0L, 0L, 200).residue == RESIDUE_EXACT, () -> "0, k=200");
        e.expect(divPow10_checked_q320res(x.dw0, x.dw1, x.dw2, x.dw3, x.dw4, 96).residue == RESIDUE_GT_HALF,
            () -> "k=96");
        e.expect(divPow10_q320res(1250L, 0L, 0L, 0L, 0L, 2).residue == RESIDUE_HALF, () -> "1250, k=2");
        e.done();
    }

    // ----- 320 ÷ 160 MG divide -----

    private static void checkDiv(Expect e, BigInteger x, BigInteger y) {
        Quot320Rem160 g = divRem(u320(x), u192(y));
        e.expect(bi(g.quot()).equals(x.divide(y)), () -> "quot x=" + x + " y=" + y);
        e.expect(bi(g.rem()).equals(x.mod(y)), () -> "rem x=" + x + " y=" + y);
    }

    @Test
    void divRem320_160Random() {
        Expect e = new Expect("divRem320_160Random");
        SplitMix rng = new SplitMix(160);
        long[] ones = {0L, 1L, -1L, -2L, 1L << 63};
        for (int it = 0; it < 6000; it++) {
            int bits = rng.mod(160) + 1;
            // randomBits sets the top bit, so every y is exactly `bits` wide;
            // bits that are multiples of 64 give a top limb with its top bit set.
            BigInteger y = randomBits(rng, bits);
            // Quotients with all-ones / boundary limbs drive the add-back and the
            // n2:n1 == d1:d0 paths.
            BigInteger qv = BigInteger.ZERO;
            for (int i = 0; i < 5; i++) {
                long l = ((rng.next() & 1L) == 0L) ? ones[rng.mod(ones.length)] : rng.next();
                qv = qv.shiftLeft(64).add(u64(l));
            }
            BigInteger r = randomBelow(rng, y);
            BigInteger prod = qv.multiply(y).add(r);
            if (prod.compareTo(TWO320) < 0) {
                checkDiv(e, prod, y);
            }
            checkDiv(e, randomBits(rng, rng.mod(320) + 1), y);
            BigInteger exact = y.multiply(randomBits(rng, rng.mod(160) + 1));
            if (exact.compareTo(TWO320) < 0) {
                checkDiv(e, exact, y);
            }
        }
        checkDiv(e, TWO320.subtract(BigInteger.ONE), BigInteger.ONE.shiftLeft(160).subtract(BigInteger.ONE));
        checkDiv(e, TWO320.subtract(BigInteger.ONE), BigInteger.ONE);
        checkDiv(e, BigInteger.ZERO, BigInteger.valueOf(7));
        e.done();
    }

    // The add-back and the n2:n1 == d1:d0 paths need a three-limb divisor
    // (129-160 bits) and numerators random inputs reach with probability ~2^-63,
    // so build them in normalized space: yn has its top bit set and `shift` zero
    // low bits (ported from Zig u320_div_mg.zig, via Swift).
    @Test
    void divRem320_160AddBackAndAllOnesLimb() {
        Expect e = new Expect("divRem320_160AddBackAndAllOnesLimb");
        SplitMix rng = new SplitMix(3);
        BigInteger two64 = BigInteger.ONE.shiftLeft(64);
        int addBack = 0;
        int allOnes = 0;
        for (int t = 0; t < 20000; t++) {
            int bits = 129 + rng.mod(32);
            int shift = 192 - bits;                                  // 32..63
            BigInteger yn = randomBits(rng, 192);                    // top bit set
            yn = yn.subtract(yn.mod(BigInteger.ONE.shiftLeft(shift))); // clear the low `shift` bits
            BigInteger y = yn.shiftRight(shift);
            BigInteger top = yn.subtract(yn.mod(two64));             // the two limbs DIV3BY2 sees
            BigInteger xn;
            if (t % 2 == 0) {
                // Exact multiple of the top limbs + a small tail: the estimate is
                // one too large once the low limb is subtracted.
                BigInteger q = randomBits(rng, 128).shiftRight(rng.mod(64));
                xn = q.multiply(top).add(u64(rng.next()));
                addBack += 1;
            } else {
                // Remainder = yn - eps (eps below the low limb) brought down one
                // limb: its top two limbs equal the divisor's.
                BigInteger lowLimb = yn.mod(two64);
                BigInteger epsRange = lowLimb.shiftRight(shift);
                BigInteger eps = ((epsRange.signum() > 0) ? randomBelow(rng, epsRange) : BigInteger.ZERO)
                    .shiftLeft(shift);
                BigInteger a = yn.subtract(eps).shiftLeft(64).add(u64(rng.next()));
                xn = a.add(u64(rng.next() & 0xFFL).multiply(yn.shiftLeft(128)));
                allOnes += 1;
            }
            xn = xn.subtract(xn.mod(BigInteger.ONE.shiftLeft(shift)));  // clear the low `shift` bits
            BigInteger xs = xn.shiftRight(shift);
            if (xs.compareTo(TWO320) >= 0) {
                continue;
            }
            checkDiv(e, xs, y);
        }
        int ab = addBack;
        int ao = allOnes;
        e.expect(ab > 0 && ao > 0, () -> "addBack " + ab + " allOnes " + ao);
        e.done();
    }

    // ----- isqrt_320 -----

    private static void checkSqrt(Expect e, BigInteger r) {
        BigInteger s = bi(isqrt(u320(r)));
        e.expect(s.multiply(s).compareTo(r) <= 0, () -> "s^2 > r for r=" + r);
        BigInteger s1 = s.add(BigInteger.ONE);
        e.expect(s1.multiply(s1).compareTo(r) > 0, () -> "(s+1)^2 <= r for r=" + r);
    }

    @Test
    void isqrt320() {
        Expect e = new Expect("isqrt320");
        SplitMix rng = new SplitMix(96);
        for (int i = 0; i < 5000; i++) {
            checkSqrt(e, randomBits(rng, rng.mod(320) + 1));
            // Perfect squares and their neighbours.
            BigInteger s = randomBits(rng, 160).shiftRight(i % 160);
            BigInteger sq = s.multiply(s);
            e.expect(bi(isqrt(u320(sq))).equals(s), () -> "isqrt(" + s + "^2)");
            if (sq.signum() > 0) {
                e.expect(bi(isqrt(u320(sq.subtract(BigInteger.ONE)))).equals(s.subtract(BigInteger.ONE)),
                    () -> "isqrt(" + s + "^2-1)");
            }
            e.expect(bi(isqrt(u320(sq.add(s.shiftLeft(1))))).equals(s), () -> "isqrt(" + s + "^2+2s)");
        }
        for (BigInteger r : List.of(BigInteger.ZERO, BigInteger.ONE, BigInteger.TWO, BigInteger.valueOf(3),
                BigInteger.valueOf(4), POW10_96.subtract(BigInteger.ONE), TWO320.subtract(BigInteger.ONE),
                BigInteger.ONE.shiftLeft(128).subtract(BigInteger.ONE), BigInteger.ONE.shiftLeft(128))) {
            checkSqrt(e, r);
        }
        e.done();
    }

    // ----- Go's addition -----

    // The stripped low bits alone decide stickiness: x = c·10^k + 2^j with
    // j < k−1 has every bit of x >> (k−1) a multiple of 5^k, so only the
    // stickyAlfa test sees the remainder. Swift's random and boundary draws never
    // reach this; deterministic (no draws), every k and j, the general kernel and
    // the fixed-k entries.
    @Test
    void recipmulStrippedBitsSticky() {
        Expect e = new Expect("recipmulStrippedBitsSticky");
        for (int k = 2; k <= 96; k++) {
            BigInteger d = ten(k);
            for (long cf : new long[] {0L, 1L, 7L, 12345L}) {
                BigInteger base = BigInteger.valueOf(cf).multiply(d);
                for (int j = 0; j < k - 1; j++) {
                    BigInteger x = base.add(BigInteger.ONE.shiftLeft(j));
                    if (x.compareTo(POW10_96) >= 0) {
                        continue;
                    }
                    checkDivPow10(e, x, k);
                }
            }
        }
        e.done();
    }
}
