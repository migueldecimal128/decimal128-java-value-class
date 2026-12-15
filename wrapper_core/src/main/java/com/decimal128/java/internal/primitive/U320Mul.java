// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.primitive;

import static com.decimal128.java.internal.primitive.PrimitiveTables.pow10_128_dw0;
import static com.decimal128.java.internal.primitive.PrimitiveTables.pow10_128_dw1;
import static com.decimal128.java.internal.primitive.PrimitiveTables.pow10_256_dw0;
import static com.decimal128.java.internal.primitive.PrimitiveTables.pow10_256_dw1;
import static com.decimal128.java.internal.primitive.PrimitiveTables.pow10_256_dw2;
import static com.decimal128.java.internal.primitive.PrimitiveTables.pow10_256_dw3;
import static com.decimal128.java.internal.primitive.PrimitiveTables.pow10_320_dw0;
import static com.decimal128.java.internal.primitive.PrimitiveTables.pow10_320_dw1;
import static com.decimal128.java.internal.primitive.PrimitiveTables.pow10_320_dw2;
import static com.decimal128.java.internal.primitive.PrimitiveTables.pow10_320_dw3;
import static com.decimal128.java.internal.primitive.PrimitiveTables.pow10_320_dw4;
import static com.decimal128.java.internal.primitive.Tier0.umulHi_64_64x64;
import static com.decimal128.java.internal.primitive.U320.limbLen_320;
import static com.decimal128.java.internal.primitive.Unsigned.carryBitOf;
import static com.decimal128.java.internal.primitive.Verify.verify;

// U320 multiplies; nothing in the library uses them now. In every port but Zig, each
// product is written out as 64x64 -> 128 limb products in comba (column) order into an
// accumulator wide enough that a column sum never loses a carry -- the shape of
// mul512_256x256 (DivPow10RecipMul256).
//
// In Java: the products are x * y and umulHi_64_64x64 (the Math.unsignedMultiplyHigh
// intrinsic) into a scalar three-long column accumulator acc0:acc1:acc2, carries by
// carryBitOf (DivPow10RecipMul256's comba), so a call allocates only its result.
public final class U320Mul {

    private U320Mul() {
    }

    /// x * y for two 48-digit coefficients (each < 2^160, so the product is < 2^320):
    /// the 3x3 comba, nine limb products.
    public static U320 mul_320_192x192(long a0, long a1, long a2, long b0, long b1, long b2) {
        long acc0 = 0L;
        long acc1 = 0L;
        long acc2 = 0L;
        long lo;
        long hi;
        long n0;
        long n1;
        long n1b;
        // column 0
        lo = a0 * b0; hi = umulHi_64_64x64(a0, b0);
        n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
        acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
        long r0 = acc0; acc0 = acc1; acc1 = acc2; acc2 = 0L;
        // column 1
        lo = a0 * b1; hi = umulHi_64_64x64(a0, b1);
        n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
        acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
        lo = a1 * b0; hi = umulHi_64_64x64(a1, b0);
        n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
        acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
        long r1 = acc0; acc0 = acc1; acc1 = acc2; acc2 = 0L;
        // column 2
        lo = a0 * b2; hi = umulHi_64_64x64(a0, b2);
        n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
        acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
        lo = a1 * b1; hi = umulHi_64_64x64(a1, b1);
        n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
        acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
        lo = a2 * b0; hi = umulHi_64_64x64(a2, b0);
        n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
        acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
        long r2 = acc0; acc0 = acc1; acc1 = acc2; acc2 = 0L;
        // column 3
        lo = a1 * b2; hi = umulHi_64_64x64(a1, b2);
        n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
        acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
        lo = a2 * b1; hi = umulHi_64_64x64(a2, b1);
        n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
        acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
        long r3 = acc0; acc0 = acc1; acc1 = acc2; acc2 = 0L;
        // column 4
        lo = a2 * b2; hi = umulHi_64_64x64(a2, b2);
        n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
        acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
        long r4 = acc0;
        long r5 = acc1;
        verify("mul_320_192x192 overflow", () -> r5 == 0L);
        return new U320(r0, r1, r2, r3, r4);
    }

    /// The full 640-bit product x * y as (lo, hi) halves: the 5x5 comba, 25 limb
    /// products. The recipmul divPow10 kernel's reciprocal multiply.
    public static U640 mulWide_640_320x320(long a0, long a1, long a2, long a3, long a4,
            long b0, long b1, long b2, long b3, long b4) {
        long acc0 = 0L;
        long acc1 = 0L;
        long acc2 = 0L;
        long lo;
        long hi;
        long n0;
        long n1;
        long n1b;
        // column 0
        lo = a0 * b0; hi = umulHi_64_64x64(a0, b0);
        n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
        acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
        long r0 = acc0; acc0 = acc1; acc1 = acc2; acc2 = 0L;
        // column 1
        lo = a0 * b1; hi = umulHi_64_64x64(a0, b1);
        n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
        acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
        lo = a1 * b0; hi = umulHi_64_64x64(a1, b0);
        n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
        acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
        long r1 = acc0; acc0 = acc1; acc1 = acc2; acc2 = 0L;
        // column 2
        lo = a0 * b2; hi = umulHi_64_64x64(a0, b2);
        n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
        acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
        lo = a1 * b1; hi = umulHi_64_64x64(a1, b1);
        n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
        acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
        lo = a2 * b0; hi = umulHi_64_64x64(a2, b0);
        n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
        acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
        long r2 = acc0; acc0 = acc1; acc1 = acc2; acc2 = 0L;
        // column 3
        lo = a0 * b3; hi = umulHi_64_64x64(a0, b3);
        n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
        acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
        lo = a1 * b2; hi = umulHi_64_64x64(a1, b2);
        n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
        acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
        lo = a2 * b1; hi = umulHi_64_64x64(a2, b1);
        n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
        acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
        lo = a3 * b0; hi = umulHi_64_64x64(a3, b0);
        n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
        acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
        long r3 = acc0; acc0 = acc1; acc1 = acc2; acc2 = 0L;
        // column 4
        lo = a0 * b4; hi = umulHi_64_64x64(a0, b4);
        n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
        acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
        lo = a1 * b3; hi = umulHi_64_64x64(a1, b3);
        n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
        acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
        lo = a2 * b2; hi = umulHi_64_64x64(a2, b2);
        n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
        acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
        lo = a3 * b1; hi = umulHi_64_64x64(a3, b1);
        n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
        acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
        lo = a4 * b0; hi = umulHi_64_64x64(a4, b0);
        n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
        acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
        long r4 = acc0; acc0 = acc1; acc1 = acc2; acc2 = 0L;
        // column 5
        lo = a1 * b4; hi = umulHi_64_64x64(a1, b4);
        n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
        acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
        lo = a2 * b3; hi = umulHi_64_64x64(a2, b3);
        n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
        acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
        lo = a3 * b2; hi = umulHi_64_64x64(a3, b2);
        n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
        acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
        lo = a4 * b1; hi = umulHi_64_64x64(a4, b1);
        n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
        acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
        long r5 = acc0; acc0 = acc1; acc1 = acc2; acc2 = 0L;
        // column 6
        lo = a2 * b4; hi = umulHi_64_64x64(a2, b4);
        n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
        acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
        lo = a3 * b3; hi = umulHi_64_64x64(a3, b3);
        n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
        acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
        lo = a4 * b2; hi = umulHi_64_64x64(a4, b2);
        n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
        acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
        long r6 = acc0; acc0 = acc1; acc1 = acc2; acc2 = 0L;
        // column 7
        lo = a3 * b4; hi = umulHi_64_64x64(a3, b4);
        n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
        acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
        lo = a4 * b3; hi = umulHi_64_64x64(a4, b3);
        n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
        acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
        long r7 = acc0; acc0 = acc1; acc1 = acc2; acc2 = 0L;
        // column 8
        lo = a4 * b4; hi = umulHi_64_64x64(a4, b4);
        n0 = acc0 + lo; n1 = acc1 + hi; n1b = n1 + carryBitOf(n0, acc0);
        acc2 += carryBitOf(n1, acc1) + carryBitOf(n1b, n1); acc0 = n0; acc1 = n1b;
        long r8 = acc0;
        long r9 = acc1;
        return new U640(new U320(r0, r1, r2, r3, r4), new U320(r5, r6, r7, r8, r9));
    }

    // ----- Width-aware multiply by 10^k (Swift D-4) -----

    /// x * 10^k, 0 <= k <= 96; the product must fit 320 bits.
    ///
    /// 10^k is read at its own width, never built as a five-limb value: 1 limb for
    /// k <= 19 (10^19 < 2^64), 2 for k <= 38 (region A), 3 for k <= 57 (10^57 <
    /// 2^192; region B's top dword is zero), 4 for k <= 77 (region B), 5 for
    /// 78..96 (region C). Only x's nonzero limbs take part, so a three-limb
    /// coefficient times 10^k (k <= 19) costs three limb products, not fifteen.
    /// Region B's zero low dword for k >= 64 is part of the value (2^64 divides
    /// 10^k), not padding, and is not special-cased.
    public static U320 mulPow10_320(long x0, long x1, long x2, long x3, long x4, int k) {
        verify("", () -> (k >= 0) && (k <= 96));
        if (k == 0) {
            return new U320(x0, x1, x2, x3, x4);
        }
        // A three-limb x (any 48-digit coefficient) times a three-limb 10^k (k <= 57):
        // the straight-line 3x3 product (J-6; Go's Phase 5 option A).
        if (((x3 | x4) == 0L) && (k <= 57)) {
            if (k <= 38) {
                return mul_320_192x192(x0, x1, x2, pow10_128_dw0(k), pow10_128_dw1(k), 0L);
            }
            int i = k - 39;
            return mul_320_192x192(x0, x1, x2, pow10_256_dw0(i), pow10_256_dw1(i), pow10_256_dw2(i));
        }
        if (k <= 38) {
            return mulTrunc_320(x0, x1, x2, x3, x4, pow10_128_dw0(k), pow10_128_dw1(k), 0L, 0L, 0L,
                (k <= 19) ? 1 : 2);
        }
        if (k <= 77) {
            int i = k - 39;
            return mulTrunc_320(x0, x1, x2, x3, x4, pow10_256_dw0(i), pow10_256_dw1(i), pow10_256_dw2(i),
                pow10_256_dw3(i), 0L, (k <= 57) ? 3 : 4);
        }
        int i = k - 78;
        return mulTrunc_320(x0, x1, x2, x3, x4, pow10_320_dw0(i), pow10_320_dw1(i), pow10_320_dw2(i),
            pow10_320_dw3(i), pow10_320_dw4(i), 5);
    }

    /// x * m for an mLen-limb m, the product known to fit 320 bits: operand-scanning
    /// schoolbook over x's nonzero limbs and m's limbs only.
    private static U320 mulTrunc_320(long x0, long x1, long x2, long x3, long x4,
            long m0, long m1, long m2, long m3, long m4, int mLen) {
        long[] a = {x0, x1, x2, x3, x4};
        long[] m = {m0, m1, m2, m3, m4};
        int xLen = limbLen_320(x0, x1, x2, x3, x4);
        verify("mulPow10_320 overflow", () -> (xLen == 0) || (xLen + mLen <= 6));
        long[] r = new long[5];
        int i = 0;
        while (i < xLen) {
            long carry = 0L;
            int j = 0;
            while ((j < mLen) && (i + j < 5)) {
                long lo = a[i] * m[j];
                long hi = umulHi_64_64x64(a[i], m[j]);
                long s1 = lo + r[i + j];
                long s2 = s1 + carry;
                r[i + j] = s2;
                carry = hi + carryBitOf(s1, lo) + carryBitOf(s2, s1);
                j += 1;
            }
            if (i + mLen < 5) {
                r[i + mLen] = carry;
            } else {
                long c = carry;
                verify("mulPow10_320 overflow", () -> c == 0L);
            }
            i += 1;
        }
        return new U320(r[0], r[1], r[2], r[3], r[4]);
    }

    /// x * y for a one-limb y; the product must fit 320 bits (exp's range
    /// reduction n * ln10).
    public static U320 mul_320_320x64(long x0, long x1, long x2, long x3, long x4, long y) {
        return mulTrunc_320(x0, x1, x2, x3, x4, y, 0L, 0L, 0L, 0L, (y == 0L) ? 0 : 1);
    }
}
