// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.primitive;

import static com.decimal128.java.internal.primitive.MulPow10.mulPow10_256_128;
import static com.decimal128.java.internal.primitive.PrimitiveTables.pow10_128_dw0;
import static com.decimal128.java.internal.primitive.Residue.residueFromRemainderDivisor_128;
import static com.decimal128.java.internal.primitive.U128DivRem.divRem_q128r64_128x64;
import static com.decimal128.java.internal.primitive.U128DivRem.divRem_q128r64_192x64;
import static com.decimal128.java.internal.primitive.U256Div.u256DivRem128;
import static com.decimal128.java.internal.primitive.U256Div.u256DivRem_128;
import static com.decimal128.java.internal.primitive.U256Div.u256DivResidue_128;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigInteger;
import org.junit.jupiter.api.Test;

// divRem_q128r64_192x64 (PrimitiveLayer.md D54) against a BigInteger oracle, and
// the one-word-divisor branch of u256DivRem_128 / u256DivResidue_128 against the
// old full-quotient path (u256DivRem128 + 128-bit residue) that sqrt/D38 keep.
class TestDiv192 {

    private long rng = 0x0D54_D54D_54D5_4D54L;

    private long nextRand() {
        rng ^= rng << 13;
        rng ^= rng >>> 7;
        rng ^= rng << 17;
        return rng;
    }

    private static BigInteger u(long x) {
        return new BigInteger(Long.toUnsignedString(x));
    }

    private static BigInteger big(long x0, long x1, long x2) {
        return u(x2).shiftLeft(128).or(u(x1).shiftLeft(64)).or(u(x0));
    }

    // Round-trip oracle: q*y + r == x and 0 <= r < y uniquely determine (q, r).
    private static void checkPrimitive(long x0, long x1, long x2, long y) {
        Quot128Rem64 qr = divRem_q128r64_192x64(x0, x1, x2, y);
        BigInteger q = big(qr.quotDw0, qr.quotDw1, 0L);
        BigInteger r = u(qr.remDw0);
        BigInteger d = u(y);
        assertTrue(q.multiply(d).add(r).equals(big(x0, x1, x2)) && r.compareTo(d) < 0,
                () -> "divRem_q128r64_192x64(" + Long.toHexString(x2) + ":" + Long.toHexString(x1)
                        + ":" + Long.toHexString(x0) + " / " + Long.toHexString(y) + ") round-trip fails");
    }

    // New one-word branch vs the old full-quotient path: identical q, r, residue.
    private static void checkDifferential(long x0, long x1, long x2, long y) {
        U256 x = new U256(x0, x1, x2, 0L);
        U128 d = new U128(y, 0L);
        Quot256Rem128 old = u256DivRem128(x, d);
        int oldRes = residueFromRemainderDivisor_128(old.remDw0, old.remDw1, d.dw0, d.dw1);
        Quot128Rem128 got = u256DivRem_128(x, d);
        assertTrue(got.quotDw0 == old.quotDw0 && got.quotDw1 == old.quotDw1 && old.quotDw2 == 0L
                && old.quotDw3 == 0L && got.remDw0 == old.remDw0 && got.remDw1 == old.remDw1,
                () -> "u256DivRem_128 differs from old path (y=" + Long.toHexString(y) + ")");
        Quot128Residue gr = u256DivResidue_128(x, d);
        assertTrue(gr.quotDw0 == old.quotDw0 && gr.quotDw1 == old.quotDw1 && gr.residue == oldRes,
                () -> "u256DivResidue_128 differs from old path (y=" + Long.toHexString(y) + ")");
    }

    // Random (x2, y) with x2 <u y, the primitive's precondition.
    private long[] randCase() {
        int bits = 1 + (int) Long.remainderUnsigned(nextRand(), 64);
        long uy = nextRand() >>> (64 - bits);
        if (Long.compareUnsigned(uy, 2) < 0) {
            uy = 2;
        }
        long x0 = nextRand();
        long x1 = nextRand();
        long x2 = Long.remainderUnsigned(nextRand(), uy);
        return new long[] {x0, x1, x2, uy};
    }

    // Decimal digit count of the 128-bit value (c1:c0); 0 for zero.
    private static int digitLen(long c0, long c1) {
        int n = 0;
        while (c0 != 0L || c1 != 0L) {
            Quot128Rem64 qr = divRem_q128r64_128x64(c0, c1, 10L);
            c0 = qr.quotDw0;
            c1 = qr.quotDw1;
            n++;
        }
        return n;
    }

    @Test
    void div192() {
        final long m = -1L;
        long[] ys = {1L, 2L, 3L, 10L, 0xFFFFL, 0x10000L, 0xFFFF_FFFFL, 0x1_0000_0000L,
            1L << 62, 1L << 63, m, 999_999_999_999_999_999L, 1_000_000_000_000_000_000L};
        long[][] lows = {{0L, 0L}, {m, m}, {1L, 0L}, {m, 0L}, {0L, m}};
        for (long y : ys) {
            for (long x2 : new long[] {0L, 1L, Long.divideUnsigned(y, 2), y - 1}) {
                if (Long.compareUnsigned(x2, y) >= 0) {
                    continue;
                }
                for (long[] lo : lows) {
                    checkPrimitive(lo[0], lo[1], x2, y);
                    checkDifferential(lo[0], lo[1], x2, y);
                }
            }
        }
        for (int i = 0; i < 500_000; i++) {
            long[] c = randCase();
            checkPrimitive(c[0], c[1], c[2], c[3]);
            checkDifferential(c[0], c[1], c[2], c[3]);
        }
        // The d128 divide's own inputs: a coefficient of dx digits scaled by 10^k
        // over every one-word divisor width dy (1..19 digits), k making the
        // quotient 34-35 digits (the WD scaled path).
        for (int i = 0; i < 200_000; i++) {
            int dy = 1 + (int) Long.remainderUnsigned(nextRand(), 19);
            int dx = 1 + (int) Long.remainderUnsigned(nextRand(), 34);
            long lo = pow10_128_dw0(dy - 1);
            long y = lo + Long.remainderUnsigned(nextRand(), pow10_128_dw0(dy) - lo);
            long c0 = nextRand();
            long c1 = nextRand() >>> 15;
            while (digitLen(c0, c1) > dx) {
                c0 = (c0 >>> 3) | (c1 << 61);
                c1 = c1 >>> 3;
            }
            if (c0 == 0L && c1 == 0L) {
                continue;
            }
            int k = 34 - (digitLen(c0, c1) - dy);
            U256 x = mulPow10_256_128(c0, c1, k);
            final int fdx = dx, fdy = dy, fk = k;
            assertTrue(x.dw3 == 0L, () -> "scaled dividend exceeds 192 bits (dx=" + fdx + " dy=" + fdy + " k=" + fk + ")");
            checkDifferential(x.dw0, x.dw1, x.dw2, y);
        }
    }
}
