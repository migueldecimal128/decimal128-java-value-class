// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core;

import static com.decimal128.java.Decimal128.d128_ubdHi64;
import static com.decimal128.java.Decimal128.d128_ubdLo64;
import static com.decimal128.java.internal.core.D128LogBScaleB.RECIP10_128;
import static com.decimal128.java.internal.core.D128LogBScaleB.d128_quantize_general_rnd_ctxnull;
import static com.decimal128.java.internal.core.D128LogBScaleB.d128_quantize_rnd_ctxnull;
import static com.decimal128.java.internal.core.D128LogBScaleB.divPow10Recip_128;
import static com.decimal128.java.internal.core.Round.ROUND_05_UP;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.fail;

import com.decimal128.java.Decimal128;
import com.decimal128.java.internal.primitive.Quot128Rem128;
import java.math.BigInteger;
import java.util.SplittableRandom;
import org.junit.jupiter.api.Test;

// quantize to a coarser quantum (d128_quantize_rnd_ctxnull's exact-division path)
// against BigInteger and the general body: the reciprocal table, the division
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
                Decimal128 got = d128_quantize_rnd_ctxnull(x, y, rnd, null);
                Decimal128 want = d128_quantize_general_rnd_ctxnull(x, y, rnd, null);
                if (!sameBits(got, want)) {
                    fail("quantize(" + x + ", " + y + ", rnd " + rnd + ") = " + got + ", general " + want);
                }
                Context cg = new Context(rnd), cw = new Context(rnd);
                got = d128_quantize_rnd_ctxnull(x, y, rnd, cg);
                want = d128_quantize_general_rnd_ctxnull(x, y, rnd, cw);
                if (!sameBits(got, want) || cg.flags.raw() != cw.flags.raw()) {
                    fail("ctx quantize(" + x + ", " + y + ", rnd " + rnd + ") = " + got + " flags " + cg.flags.raw()
                            + ", general " + want + " flags " + cw.flags.raw());
                }
            }
            cases++;
        }
        if (cases < 200000) {
            fail("only " + cases + " cases");
        }
    }
}
