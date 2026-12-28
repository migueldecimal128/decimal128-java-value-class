// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core;

import static com.decimal128.java.Decimal128.d128_ubdHi64;
import static com.decimal128.java.Decimal128.d128_ubdLo64;
import static com.decimal128.java.internal.core.D128LogBScaleB.RECIP10_128;
import static com.decimal128.java.internal.core.D128LogBScaleB.d128_quantize_general_rnd_ctxnull;
import static com.decimal128.java.internal.core.D128LogBScaleB.d128_quantize_rnd_ctxnull;
import static com.decimal128.java.internal.core.D128LogBScaleB.d128_quantize_slow_rnd_ctxnull;
import static com.decimal128.java.internal.core.D128LogBScaleB.divPow10Recip_128;
import static com.decimal128.java.internal.core.Round.ROUND_05_UP;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.fail;

import com.decimal128.java.Decimal128;
import com.decimal128.java.internal.primitive.Quot128Rem128;
import java.math.BigInteger;
import java.util.SplittableRandom;
import org.junit.jupiter.api.Test;

// quantize to a coarser quantum (d128_quantize_slow_rnd_ctxnull's exact-division
// path, and the one-word entry ahead of it) against BigInteger and the general body: the reciprocal table, the division
// for every k, and the result bit for bit with the same flags, in every direction
// but Round05Up, with and without a context.
class TestQuantizeCoarser {

    private static final BigInteger U128_MAX = BigInteger.ONE.shiftLeft(128).subtract(BigInteger.ONE);

    private static BigInteger u128(long lo, long hi) {
        return new BigInteger(Long.toUnsignedString(hi)).shiftLeft(64).or(new BigInteger(Long.toUnsignedString(lo)));
    }

    @Test
    void recip10Table() {
        for (int k = 0; k <= 38; k++) {
            BigInteger want = U128_MAX.divide(BigInteger.TEN.pow(k));
            assertEquals(want, u128(RECIP10_128[2 * k], RECIP10_128[2 * k + 1]), "k=" + k);
        }
    }

    @Test
    void divPow10Recip128() {
        SplittableRandom rng = new SplittableRandom(12);
        for (int k = 0; k <= 38; k++) {
            BigInteger p = BigInteger.TEN.pow(k);
            for (int i = 0; i < 20000; i++) {
                BigInteger c = u128(rng.nextLong(), rng.nextLong()).shiftRight(rng.nextInt(128));
                checkDiv(c, k, p);
                // on either side of a multiple of 10^k
                BigInteger m = c.divide(p).multiply(p);
                for (int dlt = -1; dlt <= 1; dlt++) {
                    checkDiv(m.add(BigInteger.valueOf(dlt)), k, p);
                }
            }
            checkDiv(U128_MAX, k, p);
        }
    }

    private static void checkDiv(BigInteger c, int k, BigInteger p) {
        if (c.signum() < 0 || c.bitLength() > 128) {
            return;
        }
        Quot128Rem128 got = divPow10Recip_128(c.longValue(), c.shiftRight(64).longValue(), k);
        BigInteger[] want = c.divideAndRemainder(p);
        BigInteger gq = u128(got.quotDw0, got.quotDw1), gr = u128(got.remDw0, got.remDw1);
        if (!gq.equals(want[0]) || !gr.equals(want[1])) {
            fail("k=" + k + " c=" + c + ": got q=" + gq + " r=" + gr + ", want q=" + want[0] + " r=" + want[1]);
        }
    }

    // A coefficient of 0 to 34 digits, with ties and runs of nines and zeros below
    // the cut made likely.
    private static BigInteger randomCoeff(SplittableRandom rng) {
        int n = rng.nextInt(35);
        if (n == 0) {
            return BigInteger.ZERO;
        }
        char[] digits = new char[n];
        for (int i = 0; i < n; i++) {
            switch (rng.nextInt(4)) {
                case 0 -> digits[i] = '0';
                case 1 -> digits[i] = '9';
                case 2 -> digits[i] = '5';
                default -> digits[i] = (char) ('0' + rng.nextInt(10));
            }
        }
        return new BigInteger(new String(digits));
    }

    private static Decimal128 pack(boolean sign, int qExp, long lo, long hi) {
        return new Decimal128(lo, ((long) qExp << 50) | (sign ? 1L << 49 : 0L) | hi);
    }

    private static boolean sameBits(Decimal128 a, Decimal128 b) {
        return d128_ubdLo64(a) == d128_ubdLo64(b) && d128_ubdHi64(a) == d128_ubdHi64(b);
    }

    @Test
    void quantizeCoarserMatchesGeneral() {
        SplittableRandom rng = new SplittableRandom(34);
        int cases = 0;
        for (int i = 0; i < 400000; i++) {
            BigInteger c = randomCoeff(rng);
            long lo = c.longValue(), hi = c.shiftRight(64).longValue();
            boolean sign = rng.nextBoolean();
            int qx = rng.nextInt(80) - 40;
            switch (rng.nextInt(8)) {
                case 0 -> qx = -6176 + rng.nextInt(40);
                case 1 -> qx = 6111 - rng.nextInt(40);
                default -> { }
            }
            int qy = qx + rng.nextInt(40) - 3;
            if (qy < -6176 || qy > 6111) {
                continue;
            }
            Decimal128 x = pack(sign, qx, lo, hi);
            Decimal128 y = pack(rng.nextBoolean(), qy, rng.nextInt(1000), 0);
            for (int rnd = 0; rnd < ROUND_05_UP; rnd++) {
                // The slow function itself (so one-word coefficients reach the
                // coarser path too), then the public entry ahead of it.
                for (int via = 0; via < 2; via++) {
                    Decimal128 got = via == 0 ? d128_quantize_slow_rnd_ctxnull(x, y, rnd, null)
                            : d128_quantize_rnd_ctxnull(x, y, rnd, null);
                    Decimal128 want = d128_quantize_general_rnd_ctxnull(x, y, rnd, null);
                    if (!sameBits(got, want)) {
                        fail("quantize(" + x + ", " + y + ", rnd " + rnd + ", via " + via + ") = " + got
                                + ", general " + want);
                    }
                    Context cg = new Context(rnd), cw = new Context(rnd);
                    got = via == 0 ? d128_quantize_slow_rnd_ctxnull(x, y, rnd, cg)
                            : d128_quantize_rnd_ctxnull(x, y, rnd, cg);
                    want = d128_quantize_general_rnd_ctxnull(x, y, rnd, cw);
                    if (!sameBits(got, want) || cg.flags.raw() != cw.flags.raw()) {
                        fail("ctx quantize(" + x + ", " + y + ", rnd " + rnd + ", via " + via + ") = " + got
                                + " flags " + cg.flags.raw() + ", general " + want + " flags " + cw.flags.raw());
                    }
                }
            }
            cases++;
        }
        if (cases < 200000) {
            fail("only " + cases + " cases");
        }
    }

    // The one-word entry (d128_quantize_rnd_ctxnull ahead of the slow function)
    // against the general body: one-word coefficients, changes of quantum of at
    // most 19 digits either way and a little beyond, y's quantum near -6143 (the
    // entry's bound) as well as near zero and the top, every direction including
    // Round05Up, with and without a context; plus zeros, infinities and NaNs.
    @Test
    void quantizeEntryMatchesGeneral() {
        SplittableRandom rng = new SplittableRandom(64);
        Decimal128[] specials = {
            Decimal128.parse("Infinity"), Decimal128.parse("-Infinity"), Decimal128.parse("NaN"),
            Decimal128.parse("sNaN"), Decimal128.parse("-NaN7"),
        };
        int cases = 0;
        for (int i = 0; i < 400000; i++) {
            long c;
            switch (rng.nextInt(4)) {
                case 0 -> c = -1L >>> rng.nextInt(64); // all ones below some bit
                case 1 -> c = rng.nextLong();
                default -> {
                    BigInteger b = randomCoeff(rng);
                    while (b.bitLength() > 64) {
                        b = b.divide(BigInteger.TEN.pow(1 + rng.nextInt(16)));
                    }
                    c = b.longValue();
                }
            }
            int qy;
            switch (rng.nextInt(4)) {
                case 0 -> qy = -6143 + rng.nextInt(9) - 4;
                case 1 -> qy = 6111 - rng.nextInt(40);
                case 2 -> qy = -6176 + rng.nextInt(60);
                default -> qy = rng.nextInt(80) - 40;
            }
            int qx = qy + rng.nextInt(45) - 22;
            if (qx < -6176 || qx > 6111) {
                continue;
            }
            Decimal128 x = pack(rng.nextBoolean(), qx, c, 0);
            Decimal128 y = pack(rng.nextBoolean(), qy, rng.nextInt(1000), 0);
            if (rng.nextInt(64) == 0) {
                x = specials[rng.nextInt(specials.length)];
            } else if (rng.nextInt(64) == 0) {
                y = specials[rng.nextInt(specials.length)];
            }
            checkEntry(x, y);
            cases++;
        }
        if (cases < 200000) {
            fail("only " + cases + " cases");
        }
    }

    private static void checkEntry(Decimal128 x, Decimal128 y) {
        for (int rnd = 0; rnd <= ROUND_05_UP; rnd++) {
            Decimal128 got = d128_quantize_rnd_ctxnull(x, y, rnd, null);
            Decimal128 want = d128_quantize_general_rnd_ctxnull(x, y, rnd, null);
            if (!sameBits(got, want)) {
                fail("entry quantize(" + x + ", " + y + ", rnd " + rnd + ") = " + got + ", general " + want);
            }
            Context cg = new Context(rnd), cw = new Context(rnd);
            got = d128_quantize_rnd_ctxnull(x, y, rnd, cg);
            want = d128_quantize_general_rnd_ctxnull(x, y, rnd, cw);
            if (!sameBits(got, want) || cg.flags.raw() != cw.flags.raw()) {
                fail("entry ctx quantize(" + x + ", " + y + ", rnd " + rnd + ") = " + got + " flags " + cg.flags.raw()
                        + ", general " + want + " flags " + cw.flags.raw());
            }
        }
    }

    // One-word coefficients of the full unsigned range, most of them at or above
    // 2^63 (19- and 20-digit values up to 2^64 - 1), at d = 1..19 places coarser,
    // through the slow function's one-word division (called directly) and through
    // the entry, against the general body. About half have y's quantum below
    // -6143, where the entry declines and, through the public entry too, the slow
    // function's one-word branch takes the case.
    @Test
    void quantizeCoarserCoeff64Unsigned() {
        SplittableRandom rng = new SplittableRandom(63);
        int topBelowEntry = 0; // c >= 2^63, d = 19, y's quantum below -6143
        long[] edges = {-1L, Long.MIN_VALUE, Long.MIN_VALUE + 1, Long.MAX_VALUE,
            -8446744073709551616L /* 10^19 */, -8446744073709551615L, -8446744073709551617L};
        for (int i = 0; i < 200000; i++) {
            long c;
            switch (rng.nextInt(4)) {
                case 0 -> c = edges[rng.nextInt(edges.length)];
                case 1 -> c = rng.nextLong() | Long.MIN_VALUE;
                case 2 -> {
                    // a multiple of 10^d near the top, +-1 or + half
                    long p = (long) Math.pow(10, 1 + rng.nextInt(18));
                    long m = Long.divideUnsigned(rng.nextLong() | Long.MIN_VALUE, p) * p;
                    c = m + (rng.nextInt(3) - 1) + (rng.nextBoolean() ? p / 2 : 0);
                }
                default -> c = rng.nextLong();
            }
            int d = 1 + rng.nextInt(19);
            int qx = rng.nextBoolean() ? -6176 + rng.nextInt(20) : rng.nextInt(80) - 40;
            Decimal128 x = pack(rng.nextBoolean(), qx, c, 0);
            Decimal128 y = pack(rng.nextBoolean(), qx + d, rng.nextInt(1000), 0);
            if (c < 0 && d == 19 && qx + d < -6143) {
                topBelowEntry++;
            }
            for (int rnd = 0; rnd < ROUND_05_UP; rnd++) {
                Decimal128 want = d128_quantize_general_rnd_ctxnull(x, y, rnd, null);
                Decimal128 slow = d128_quantize_slow_rnd_ctxnull(x, y, rnd, null);
                Decimal128 entry = d128_quantize_rnd_ctxnull(x, y, rnd, null);
                if (!sameBits(slow, want) || !sameBits(entry, want)) {
                    fail("one-word quantize(" + x + ", " + y + ", rnd " + rnd + ") = slow " + slow + " entry " + entry
                            + ", general " + want);
                }
                Context cs = new Context(rnd), cw = new Context(rnd);
                slow = d128_quantize_slow_rnd_ctxnull(x, y, rnd, cs);
                want = d128_quantize_general_rnd_ctxnull(x, y, rnd, cw);
                if (!sameBits(slow, want) || cs.flags.raw() != cw.flags.raw()) {
                    fail("one-word ctx quantize(" + x + ", " + y + ", rnd " + rnd + ") = " + slow + " flags "
                            + cs.flags.raw() + ", general " + want + " flags " + cw.flags.raw());
                }
            }
        }
        if (topBelowEntry < 1000) {
            fail("only " + topBelowEntry + " cases at or above 2^63 with d = 19 below the entry's quantum");
        }
    }
}
