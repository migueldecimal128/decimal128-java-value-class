// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.primitive;

import static com.decimal128.java.internal.primitive.Tier0.umulHi_64_64x64;
import static com.decimal128.java.internal.primitive.Verify.verify;

// The U128 core vocabulary (PrimitiveLayer.md Section 5, D5): the uniformly named
// operations through which core code expresses all 128-bit arithmetic. The limb forms
// (xDw0, xDw1, ... -- operand-major, ascending per D23) are the uniform-API
// implementations. Arithmetic is wrapping (bit-bucket semantics), matching the native
// &+ / &- / &* expressions these calls replace in core.
//
// In Java: there is no 128-bit type, so each body synthesizes the result from the two
// signed long limbs with the unsigned idioms of PrimitiveLayer.md Section 6.2 (xor /
// mask algebra and unsigned compares for carry, borrow and ordering): the sanctioned
// platform-honest divergence P1 -- same names and signatures, different bodies.
public final class U128Arith {

    private U128Arith() {
    }

    // Carry-out (0/1) of an unsigned 64-bit add `sum = a + b`: the sum
    // wrapped iff it is unsigned-less-than either addend (§6.2).
    private static long addCarry(long sum, long a) {
        return (Long.compareUnsigned(sum, a) < 0) ? 1L : 0L;
    }

    // Borrow-out (0/1) of an unsigned 64-bit subtract `a - b` (§6.2).
    static long subBorrow(long a, long b) {
        return (Long.compareUnsigned(a, b) < 0) ? 1L : 0L;
    }

    public static void add_128_128x128(U128 out, long xDw0, long xDw1, long yDw0, long yDw1) {
        long lo = xDw0 + yDw0;
        long hi = xDw1 + yDw1 + addCarry(lo, xDw0);
        out.dw0 = lo;
        out.dw1 = hi;
    }

    public static U128 add_128_128x128(long xDw0, long xDw1, long yDw0, long yDw1) {
        U128 out = new U128();
        add_128_128x128(out, xDw0, xDw1, yDw0, yDw1);
        return out;
    }

    public static void sub_128_128x128(U128 out, long xDw0, long xDw1, long yDw0, long yDw1) {
        long lo = xDw0 - yDw0;
        long hi = xDw1 - yDw1 - subBorrow(xDw0, yDw0);
        out.dw0 = lo;
        out.dw1 = hi;
    }

    public static U128 sub_128_128x128(long xDw0, long xDw1, long yDw0, long yDw1) {
        U128 out = new U128();
        sub_128_128x128(out, xDw0, xDw1, yDw0, yDw1);
        return out;
    }

    public static void mul_128_128x128(U128 out, long xDw0, long xDw1, long yDw0, long yDw1) {
        long lo = xDw0 * yDw0;
        long hi = umulHi_64_64x64(xDw0, yDw0) + xDw0 * yDw1 + xDw1 * yDw0;
        out.dw0 = lo;
        out.dw1 = hi;
    }

    public static U128 mul_128_128x128(long xDw0, long xDw1, long yDw0, long yDw1) {
        U128 out = new U128();
        mul_128_128x128(out, xDw0, xDw1, yDw0, yDw1);
        return out;
    }

    public static U128 shl_128_128(long xDw0, long xDw1, int n) {
        verify("", () -> n >= 0 && n < 128);
        if (n == 0) {
            return new U128(xDw0, xDw1);
        }
        if (n < 64) {
            long hi = (xDw1 << n) | (xDw0 >>> (64 - n));
            long lo = xDw0 << n;
            return new U128(lo, hi);
        }
        // 64 <= n < 128: Java shifts mask the count to 6 bits, so n-64 here.
        return new U128(0L, xDw0 << (n - 64));
    }

    public static U128 shr_128_128(long xDw0, long xDw1, int n) {
        verify("", () -> n >= 0 && n < 128);
        if (n == 0) {
            return new U128(xDw0, xDw1);
        }
        if (n < 64) {
            long lo = (xDw0 >>> n) | (xDw1 << (64 - n));
            long hi = xDw1 >>> n;
            return new U128(lo, hi);
        }
        // 64 <= n < 128
        return new U128(xDw1 >>> (n - 64), 0L);
    }

    public static U128 and_128_128x128(long xDw0, long xDw1, long yDw0, long yDw1) {
        return new U128(xDw0 & yDw0, xDw1 & yDw1);
    }

    public static U128 or_128_128x128(long xDw0, long xDw1, long yDw0, long yDw1) {
        return new U128(xDw0 | yDw0, xDw1 | yDw1);
    }

    public static U128 not_128_128(long xDw0, long xDw1) {
        return new U128(~xDw0, ~xDw1);
    }

    // -1/0/+1 unsigned 128-bit compare: high limb first, the low limb to break a
    // tie.
    public static int cmp_int_128x128(long xDw0, long xDw1, long yDw0, long yDw1) {
        // Long.compareUnsigned already yields exactly -1/0/+1.
        int hiCmp = Long.compareUnsigned(xDw1, yDw1);
        return (hiCmp != 0) ? hiCmp : Long.compareUnsigned(xDw0, yDw0);
    }

    public static boolean isZero_bool_128(long xDw0, long xDw1) {
        return (xDw0 | xDw1) == 0L;
    }

    // Composes a U128 from its low and high dwords (signed dwords, read as
    // unsigned).
    public static U128 fromLoHi_128_64x64(long dw0, long dw1) {
        return new U128(dw0, dw1);
    }

    // Full-width 64*64->128 product (PrimitiveLayer.md Section 4.2).
    public static U128 mul_128_64x64(long x, long y) {
        return new U128(x * y, umulHi_64_64x64(x, y));
    }
}
