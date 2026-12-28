// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.primitive;

import static com.decimal128.java.internal.primitive.Tier0.umulHi_64_64x64;
import static com.decimal128.java.internal.primitive.Unsigned.carryBitOf;
import static com.decimal128.java.internal.primitive.Verify.impossible;

// The U256 mul family (PrimitiveLayer.md Section 4.2), in the D9 full segment grammar.
// The limb forms (operand-major, ascending per D23) are the uniform-API
// implementations; ops trap where the result must fit. mul_256_128x64 has no core
// consumer (the D21 test), so it is Primitive-interior only (PrimitiveLayer.md Section
// 3.4), consumed by mulPow10_256_256.
//
// In Java: schoolbook 64x64 partial products via umulHi, summed with explicit carry
// columns (the JVM-honest body for Swift's native multipliedFullWidth on UInt128).
public final class U256Mul {

    private U256Mul() {
    }

    // Returns `x * y`; the result fits in 192 bits by construction.
    //
    // Primitive-interior helper (Section 3.4, D21 test): no core consumes it, so it
    // has no limb form and is `internal` -- invisible outside the module.
    static U256 mul_256_128x64(long xDw0, long xDw1, long y) {
        long p0lo = xDw0 * y;
        long p0hi = umulHi_64_64x64(xDw0, y);
        long p1lo = xDw1 * y;
        long p1hi = umulHi_64_64x64(xDw1, y);
        long mid = p0hi + p1lo;
        long carry = carryBitOf(mid, p0hi);
        long hi = p1hi + carry;
        return new U256(p0lo, mid, hi, 0L);
    }

    /// Returns the full-width 128*128->256 product.
    public static U256 mul_256_128x128(long xDw0, long xDw1, long yDw0, long yDw1) {
        long p00lo = xDw0 * yDw0;
        long p00hi = umulHi_64_64x64(xDw0, yDw0);
        long p01lo = xDw0 * yDw1;
        long p01hi = umulHi_64_64x64(xDw0, yDw1);
        long p10lo = xDw1 * yDw0;
        long p10hi = umulHi_64_64x64(xDw1, yDw0);
        long p11lo = xDw1 * yDw1;
        long p11hi = umulHi_64_64x64(xDw1, yDw1);

        long r0 = p00lo;

        // Column 1: p00hi + p01lo + p10lo
        long s1 = p00hi + p01lo;
        long c1a = carryBitOf(s1, p00hi);
        long r1 = s1 + p10lo;
        long c1b = carryBitOf(r1, s1);
        long carry1 = c1a + c1b;

        // Column 2: carry1 + p01hi + p10hi + p11lo
        long s2 = p01hi + p10hi;
        long c2a = carryBitOf(s2, p01hi);
        long s2b = s2 + p11lo;
        long c2b = carryBitOf(s2b, s2);
        long r2 = s2b + carry1;
        long c2c = carryBitOf(r2, s2b);
        long carry2 = c2a + c2b + c2c;

        // Column 3: carry2 + p11hi (cannot overflow — full product fits 256)
        long r3 = p11hi + carry2;
        return new U256(r0, r1, r2, r3);
    }

    /// Returns `x * y`, trapping if the result exceeds 2^256.
    public static U256 mul_256_256x64(
            long xDw0, long xDw1, long xDw2, long xDw3, long y) {
        long p0lo = xDw0 * y;
        long p0hi = umulHi_64_64x64(xDw0, y);
        long r0 = p0lo;

        long p1lo = xDw1 * y;
        long p1hi = umulHi_64_64x64(xDw1, y);
        long r1 = p1lo + p0hi;
        long p1HiC = p1hi + carryBitOf(r1, p1lo);

        long p2lo = xDw2 * y;
        long p2hi = umulHi_64_64x64(xDw2, y);
        long r2 = p2lo + p1HiC;
        long p2HiC = p2hi + carryBitOf(r2, p2lo);

        long p3lo = xDw3 * y;
        long p3hi = umulHi_64_64x64(xDw3, y);
        long r3 = p3lo + p2HiC;
        long c3 = carryBitOf(r3, p3lo);

        if (p3hi != 0L || c3 != 0L) {
            impossible("mul_256_256x64 overflow");
        }
        return new U256(r0, r1, r2, r3);
    }

    /// Returns `x * y`, trapping if the result exceeds 2^256.
    public static U256 mul_256_256x128(
            long xDw0, long xDw1, long xDw2, long xDw3, long yDw0, long yDw1) {
        // Built from two exact 128x128 subproducts: lo = (x0,x1)*y, hi = (x2,x3)*y; the
        // result is lo + (hi << 128), and the bits of hi above 128 (and any carry past
        // 256) are overflow.
        U256 lo = mul_256_128x128(xDw0, xDw1, yDw0, yDw1);
        U256 hi = mul_256_128x128(xDw2, xDw3, yDw0, yDw1);
        if ((hi.dw2 | hi.dw3) != 0L) {
            impossible("mul_256_256x128 overflow");
        }
        long r2 = lo.dw2 + hi.dw0;
        long c = carryBitOf(r2, lo.dw2);
        long s3 = lo.dw3 + hi.dw1;
        long c3a = carryBitOf(s3, lo.dw3);
        long r3 = s3 + c;
        long c3 = c3a | carryBitOf(r3, s3);
        if (c3 != 0L) {
            impossible("mul_256_256x128 overflow");
        }
        return new U256(lo.dw0, lo.dw1, r2, r3);
    }

    /// Returns `x * y`, trapping if the result exceeds 2^256.
    public static U256 mul_256_256x256(
            long xDw0, long xDw1, long xDw2, long xDw3,
            long yDw0, long yDw1, long yDw2, long yDw3) {
        // Column accumulator over a 128-bit running sum (acc[0]=lo, acc[1]=hi,
        // acc[2]=overflow flag), keeping one limb of carry per column. The overflow
        // detection is conservative: inputs whose intermediate columns exceed the
        // 128-bit accumulator trap even if the final product would fit; its real
        // consumer (mulPow10_256_256) stays inside the supported envelope. NB the
        // long[3] acc is NOT a JVM heap cost: HotSpot escape analysis scalar-replaces
        // this straight-line, constant-indexed, non-escaping array (measured 2026-07-03
        // -- byte-identical to a hand-scalarized cLo/cHi/ov form, 48 B/op = the U256
        // result alone, on both the direct-call and inlined paths). Scalarizing was
        // evaluated and reverted (Punchlist).
        long[] acc = new long[3];

        // Column 0
        acc[0] = xDw0 * yDw0;
        acc[1] = umulHi_64_64x64(xDw0, yDw0);
        long r0 = acc[0];
        shift64(acc);

        // Column 1
        addProduct(acc, xDw1, yDw0);
        addProduct(acc, xDw0, yDw1);
        long r1 = acc[0];
        shift64(acc);

        // Column 2
        addProduct(acc, xDw2, yDw0);
        addProduct(acc, xDw1, yDw1);
        addProduct(acc, xDw0, yDw2);
        long r2 = acc[0];
        shift64(acc);

        // Column 3
        addProduct(acc, xDw3, yDw0);
        addProduct(acc, xDw2, yDw1);
        addProduct(acc, xDw1, yDw2);
        addProduct(acc, xDw0, yDw3);
        long r3 = acc[0];
        shift64(acc);

        // Columns 4+: anything non-zero here is overflow.
        addProduct(acc, xDw3, yDw1);
        addProduct(acc, xDw2, yDw2);
        addProduct(acc, xDw1, yDw3);
        addProduct(acc, xDw3, yDw2);
        addProduct(acc, xDw2, yDw3);
        addProduct(acc, xDw3, yDw3);

        if (acc[2] != 0L || acc[0] != 0L || acc[1] != 0L) {
            impossible("mul_256_256x256 overflow");
        }
        return new U256(r0, r1, r2, r3);
    }

    // acc += a*b in a 128-bit running column; didOverflow records a carry out of
    // the column.
    private static void addProduct(long[] acc, long a, long b) {
        long plo = a * b;
        long phi = umulHi_64_64x64(a, b);
        long nlo = acc[0] + plo;
        long c0 = carryBitOf(nlo, acc[0]);
        long nhi = acc[1] + phi;
        long c1 = carryBitOf(nhi, acc[1]);
        long nhi2 = nhi + c0;
        long c2 = carryBitOf(nhi2, nhi);
        acc[2] |= (c1 | c2);
        acc[0] = nlo;
        acc[1] = nhi2;
    }

    // col >>= 64: the high limb becomes the carry into the next column.
    private static void shift64(long[] acc) {
        acc[0] = acc[1];
        acc[1] = 0L;
    }
}
