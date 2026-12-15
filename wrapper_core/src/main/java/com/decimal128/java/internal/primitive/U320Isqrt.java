// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.primitive;

import static com.decimal128.java.internal.primitive.U128DivRem.divRem_q128r128_128x128;
import static com.decimal128.java.internal.primitive.U320.add_320_320x320;
import static com.decimal128.java.internal.primitive.U320.bitLen_int_320;
import static com.decimal128.java.internal.primitive.U320.cmp_int_320x320;
import static com.decimal128.java.internal.primitive.U320.shl_320_320;
import static com.decimal128.java.internal.primitive.U320.shr_320_320;
import static com.decimal128.java.internal.primitive.U320DivMG.divRem_320_160_mg;
import static com.decimal128.java.internal.primitive.Unsigned.carryBitOf;

// Floor square root of a U320, for U320Sqrt (nothing in the library uses either now):
// Newton from above, s <- (s + r/s) / 2 with the 320/160 MG divide, until s stops
// decreasing (about three divides for 95-96-digit radicands). The floor root is unique,
// so the result is the same in every port whatever the start.
//
// In Java: the start (>= the root) comes from a double sqrt of the top 62-63 bits;
// radicands of at most 128 bits take the same iteration on 128 bits.
public final class U320Isqrt {

    private U320Isqrt() {
    }

    /// floor(sqrt(r)); the root of a U320 is < 2^160, returned as a U192.
    public static U192 isqrt_320(long r0, long r1, long r2, long r3, long r4) {
        int bits = bitLen_int_320(r0, r1, r2, r3, r4);
        if (bits <= 128) {
            return new U192(isqrt_128(r0, r1));
        }
        // Top 62-63 bits with an even shift, so sqrt(r) ~ sqrt(t)·2^(shift/2).
        int shift = (bits - 62) & ~1;
        long t = shr_320_320(r0, r1, r2, r3, r4, shift).dw0;   // < 2^63
        double f = Math.sqrt((double) t);                       // < 2^32, relative error < 2^-52
        // sqrt(r) < sqrt(t + 1)·2^(shift/2); scale f by 2^20 and pad so the start
        // is never below the root (Newton from above needs that).
        int half = shift >> 1;                                  // >= 33
        long start = (long) (f * 1048576.0);                    // < 2^52
        U320 x = shl_320_320(start + 4L, 0L, 0L, 0L, 0L, half - 20);
        // Near 2^320 the padded start can reach 2^160; the root is below it, so
        // the largest 160-bit value is still a start from above (and a valid
        // divisor).
        if (bitLen_int_320(x.dw0, x.dw1, x.dw2, x.dw3, x.dw4) > 160) {
            x = new U320(-1L, -1L, -1L >>> 32, 0L, 0L);
        }
        while (true) {
            Quot320Rem160 qr = divRem_320_160_mg(r0, r1, r2, r3, r4, x.dw0, x.dw1, x.dw2);
            U320 sum = add_320_320x320(x.dw0, x.dw1, x.dw2, x.dw3, x.dw4,
                qr.quotDw0, qr.quotDw1, qr.quotDw2, qr.quotDw3, qr.quotDw4);
            U320 y = shr_320_320(sum.dw0, sum.dw1, sum.dw2, sum.dw3, sum.dw4, 1);
            if (cmp_int_320x320(y.dw0, y.dw1, y.dw2, y.dw3, y.dw4, x.dw0, x.dw1, x.dw2, x.dw3, x.dw4) >= 0) {
                break;
            }
            x = y;
        }
        return x.u192();
    }

    /// floor(sqrt(r)) for a 128-bit radicand, Newton from above.
    private static long isqrt_128(long lo, long hi) {
        if ((hi == 0L) && (Long.compareUnsigned(lo, 2L) < 0)) {
            return lo;
        }
        // Start above the root: the double estimate (relative error ~2^-52)
        // padded by 2^-40 of itself plus 2, capped at 2^64 - 1 (the largest
        // possible root).
        double f = Math.sqrt(unsignedToDouble(hi) * 0x1p64 + unsignedToDouble(lo));
        double padded = f * (1.0 + 0x1p-40) + 2.0;
        long x = (padded >= 0x1p64) ? -1L : doubleToUnsigned(padded);
        while (true) {
            // y = (x + r/x) >> 1 on 128 bits (x < 2^64, r/x < 2^128, no overflow).
            // A y of 2^64 or more is >= x, so the iteration stops (as Swift's
            // UInt128 compare).
            Quot128Rem128 qr = divRem_q128r128_128x128(lo, hi, x, 0L);
            long sLo = qr.quotDw0 + x;
            long sHi = qr.quotDw1 + carryBitOf(sLo, x);
            long y = (sLo >>> 1) | (sHi << 63);
            if (((sHi >>> 1) != 0L) || (Long.compareUnsigned(y, x) >= 0)) {
                break;
            }
            x = y;
        }
        return x;
    }

    /// The unsigned 64-bit value of v as a double (correctly rounded).
    private static double unsignedToDouble(long v) {
        if (v >= 0L) {
            return (double) v;
        }
        // Halve with the low bit kept as sticky, convert, double: one rounding.
        return (double) ((v >>> 1) | (v & 1L)) * 2.0;
    }

    /// A double in [0, 2^64) truncated to its unsigned 64-bit value.
    private static long doubleToUnsigned(double d) {
        if (d < 0x1p63) {
            return (long) d;
        }
        return ((long) (d - 0x1p63)) ^ Long.MIN_VALUE;
    }
}
