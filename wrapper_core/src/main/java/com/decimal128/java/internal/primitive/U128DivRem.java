// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.primitive;

import static com.decimal128.java.internal.primitive.Tier0.udiv_64_64x64;
import static com.decimal128.java.internal.primitive.Tier0.umulHi_64_64x64;
import static com.decimal128.java.internal.primitive.U128Arith.cmp_int_128x128;
import static com.decimal128.java.internal.primitive.Unsigned.carryBitOf;
import static com.decimal128.java.internal.primitive.Verify.demand;
import static com.decimal128.java.internal.primitive.Verify.verify;
import static com.decimal128.java.internal.primitive.ReciprocalDivMG.divRem_q64r64_128x64x64_v_mg;
import static com.decimal128.java.internal.primitive.ReciprocalDivMG.vReciprocal_64_64_mg;

// The 128-bit divRem family (PrimitiveLayer.md Section 4.2, D15).
//
// In Java: there is no 128-bit division, so the 128/64 quotient-fits step is divlu
// (Knuth Algorithm D, two corrected 32-bit quotient digits), and the general 128/128 is
// one clz-normalized single-digit Knuth step with multiply-back correction (D15).
// divlu is package-private and platform-local (PrimitiveLayer.md Section 3.4); the
// simple-division unit consumes it too.
public final class U128DivRem {

    private U128DivRem() {
    }

    /// Returns `(x / y, x % y)` for a 64-bit divisor; `y` nonzero.
    public static Quot128Rem64 divRem_q128r64_128x64(long xDw0, long xDw1, long y) {
        demand("division by zero", y != 0L);
        long q1 = udiv_64_64x64(xDw1, y);
        long r1 = xDw1 - q1 * y; // xDw1 % y via mul-back; reuses q1 (HotSpot does not fuse udiv/urem)
        Quot128Rem64 lo = new Quot128Rem64();
        divlu(lo, r1, xDw0, y); // r1 < y, so the quotient fits 64
        // divlu filled lo with (quotDw0, 0, remDw0); promote it to the 128-bit
        // result in place by setting the high quotient limb -- reuse the buffer
        // instead of allocating a second aggregate.
        lo.quotDw1 = q1;
        return lo;
    }

    /// Returns `(x / y, x % y)` for a 192-bit dividend `(xDw2:xDw1:xDw0)` and a 64-bit
    /// divisor, when the quotient fits 128 bits (PrimitiveLayer.md D54). Precondition:
    /// `xDw2 <u y`, which is exactly that bound and also excludes `y == 0`. Two quotient
    /// words, high first: one M&G reciprocal build + two DIV2BY1 steps.
    public static Quot128Rem64 divRem_q128r64_192x64(long xDw0, long xDw1, long xDw2, long y) {
        verify("quotient exceeds 128 bits", () -> Long.compareUnsigned(xDw2, y) < 0);
        Quot128Rem64 out = new Quot128Rem64();
        int shift = Long.numberOfLeadingZeros(y);
        long dn = y << shift;
        long v = vReciprocal_64_64_mg(dn);
        long u2 = xDw2, u1 = xDw1, u0 = xDw0;
        if (shift != 0) {
            u2 = (xDw2 << shift) | (xDw1 >>> (64 - shift));
            u1 = (xDw1 << shift) | (xDw0 >>> (64 - shift));
            u0 = xDw0 << shift;
        }
        divRem_q64r64_128x64x64_v_mg(out, u2, u1, dn, v);
        long q1 = out.quotDw0;
        divRem_q64r64_128x64x64_v_mg(out, out.remDw0, u0, dn, v);
        out.quotDw1 = q1;
        out.remDw0 = out.remDw0 >>> shift;
        return out;
    }

    /// Returns `(x / y, x % y)`; `y` nonzero (D15).
    public static Quot128Rem128 divRem_q128r128_128x128(
            long xDw0, long xDw1, long yDw0, long yDw1) {
        demand("division by zero", (yDw0 | yDw1) != 0L);

        if (yDw1 == 0L) {
            // Divisor < 2^64: the 128/64 kernel gives a 128-bit quotient and
            // a 64-bit remainder.
            Quot128Rem64 qr = divRem_q128r64_128x64(xDw0, xDw1, yDw0);
            return new Quot128Rem128(qr.quotDw0, qr.quotDw1, qr.remDw0, 0L);
        }

        // Divisor >= 2^64, so the quotient fits in 64 bits.
        if (cmp_int_128x128(xDw0, xDw1, yDw0, yDw1) < 0) {
            return new Quot128Rem128(0L, 0L, xDw0, xDw1); // x < y
        }
        return divHiDivisor(xDw0, xDw1, yDw0, yDw1);
    }

    // x >= y, y >= 2^64. One normalized Knuth quotient digit (q < 2^64) with
    // multiply-back correction.
    private static Quot128Rem128 divHiDivisor(long x0, long x1, long y0, long y1) {
        int s = Long.numberOfLeadingZeros(y1); // 0..63
        long yN1;
        long yN0 = y0 << s;
        long xN2;
        long xN1;
        long xN0 = x0 << s;
        if (s == 0) {
            yN1 = y1;
            xN2 = 0L;
            xN1 = x1;
        } else {
            yN1 = (y1 << s) | (y0 >>> (64 - s));
            xN2 = x1 >>> (64 - s);
            xN1 = (x1 << s) | (x0 >>> (64 - s));
        }

        // Estimate qhat = (xN2:xN1) / yN1; xN2 < yN1 holds after normalizing,
        // so the quotient fits 64 bits. qhat is within +2 of the true digit.
        Quot128Rem64 est = new Quot128Rem64();
        divlu(est, xN2, xN1, yN1);
        long qhat = est.quotDw0;

        // pr = qhat * (yN1:yN0), a 3-limb product.
        long h0 = umulHi_64_64x64(qhat, yN0);
        long pr0 = qhat * yN0;
        long h1 = umulHi_64_64x64(qhat, yN1);
        long pr1 = h0 + qhat * yN1;
        long pr2 = h1 + carryBitOf(pr1, h0);

        // (r2:r1:r0) = (xN2:xN1:xN0) - pr
        long r0 = xN0 - pr0;
        long bA = carryBitOf(xN0, pr0);
        long t1 = xN1 - pr1;
        long bB = carryBitOf(xN1, pr1);
        long r1 = t1 - bA;
        long b = bB | carryBitOf(t1, bA);
        long r2 = xN2 - pr2 - b;

        // Multiply-back correction: while the subtraction borrowed, qhat was
        // too large; add the divisor back (at most twice).
        while (r2 != 0L) {
            qhat -= 1L;
            long nr0 = r0 + yN0;
            long c0 = carryBitOf(nr0, r0);
            long s1 = r1 + yN1;
            long c1a = carryBitOf(s1, r1);
            long nr1 = s1 + c0;
            long c1 = c1a | carryBitOf(nr1, s1);
            r0 = nr0;
            r1 = nr1;
            r2 = r2 + c1;
        }

        // Real remainder = normalized remainder (r1:r0) >> s.
        long remLo = (s == 0) ? r0 : (r0 >>> s) | (r1 << (64 - s));
        long remHi = r1 >>> s;
        return new Quot128Rem128(qhat, 0L, remLo, remHi);
    }

    // (u1:u0) / v with u1 < v (quotient fits 64 bits). Knuth Algorithm D
    // specialized to two 32-bit quotient digits (Hacker's Delight divlu).
    // Shared platform-local helper (Section 3.4).
    static void divlu(Quot128Rem64 out, long u1, long u0, long v) {
        verify("", () -> out.quotDw1 == 0L);
        final long b = 1L << 32;
        int s = Long.numberOfLeadingZeros(v);
        long vN = v << s;
        long vn1 = vN >>> 32;
        long vn0 = vN & 0xFFFF_FFFFL;
        long un32 = (s == 0) ? u1 : (u1 << s) | (u0 >>> (64 - s));
        long un10 = u0 << s;
        long un1 = un10 >>> 32;
        long un0 = un10 & 0xFFFF_FFFFL;

        long q1 = udiv_64_64x64(un32, vn1);
        long rhat = un32 - q1 * vn1;
        while (Long.compareUnsigned(q1, b) >= 0
                || Long.compareUnsigned(q1 * vn0, b * rhat + un1) > 0) {
            q1 -= 1L;
            rhat += vn1;
            if (Long.compareUnsigned(rhat, b) >= 0) {
                break;
            }
        }

        long un21 = un32 * b + un1 - q1 * vN;
        long q0 = udiv_64_64x64(un21, vn1);
        rhat = un21 - q0 * vn1;
        while (Long.compareUnsigned(q0, b) >= 0
                || Long.compareUnsigned(q0 * vn0, b * rhat + un0) > 0) {
            q0 -= 1L;
            rhat += vn1;
            if (Long.compareUnsigned(rhat, b) >= 0) {
                break;
            }
        }

        long rem = (un21 * b + un0 - q0 * vN) >>> s;
        long q = q1 * b + q0;
        out.quotDw0 = q;
        out.remDw0 = rem;
    }
}
