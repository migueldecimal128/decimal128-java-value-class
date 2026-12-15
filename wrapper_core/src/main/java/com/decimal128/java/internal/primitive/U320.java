// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.primitive;

import static com.decimal128.java.internal.primitive.Unsigned.carryBitOf;
import static com.decimal128.java.internal.primitive.Verify.impossible;
import static com.decimal128.java.internal.primitive.Verify.verify;

// U192 and U320, the integer types of the 320-bit primitives: U192 holds a 48-digit
// coefficient as a value (< 10^48 < 2^160, three limbs); U320 holds a value below 10^96
// (< 2^320, five limbs). Nothing in the library uses them now; TestU320 tests them.
// Both mirror U256: signed long limb fields in ascending order
// (D23), with the arithmetic on unsigned 64-bit limbs.
//
// In Java: U192 has its own file. U320 is an immutable final class, value-returned (P5),
// as U256, and also holds U320.swift's functions as static methods (J-2): they take
// dwords and return a U320 (or a scalar), so a call allocates only its result. Swift's
// tuple-returning limbsDown_320 / limbsUp_320 have no Java spelling; the shifts pick
// their limbs with limbAt (one switch per output limb) and the double-shift trick
// (v >>> s | (w << 1) << (63 - s)), which needs no s == 0 special case.
public value class U320 {

    public static final U320 ZERO = new U320(0L, 0L, 0L, 0L, 0L);

    public final long dw0;
    public final long dw1;
    public final long dw2;
    public final long dw3;
    public final long dw4;

    public U320(long dw0, long dw1, long dw2, long dw3, long dw4) {
        this.dw0 = dw0;
        this.dw1 = dw1;
        this.dw2 = dw2;
        this.dw3 = dw3;
        this.dw4 = dw4;
    }

    /// The one-limb U320 (Swift U320(dw0:)).
    public U320(long dw0) {
        this(dw0, 0L, 0L, 0L, 0L);
    }

    /// Widen a U192 (zero-extended).
    public U320(U192 x) {
        this(x.dw0, x.dw1, x.dw2, 0L, 0L);
    }

    public boolean isZero() {
        return (dw0 | dw1 | dw2 | dw3 | dw4) == 0L;
    }

    /// Narrow to a U192; the value must fit (dw3 == dw4 == 0).
    public U192 u192() {
        verify("U320 does not fit 192 bits", () -> (dw3 | dw4) == 0L);
        return new U192(dw0, dw1, dw2);
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof U320)) {
            return false;
        }
        U320 v = (U320) o;
        return dw0 == v.dw0 && dw1 == v.dw1 && dw2 == v.dw2 && dw3 == v.dw3 && dw4 == v.dw4;
    }

    @Override
    public int hashCode() {
        long h = dw0 ^ (dw1 * 31L) ^ (dw2 * 131L) ^ (dw3 * 1311L) ^ (dw4 * 13111L);
        return (int) (h ^ (h >>> 32));
    }

    // ----- Compare, bit length -----

    /// -1, 0 or 1 as x <, ==, > y (unsigned).
    public static int cmp_int_320x320(long x0, long x1, long x2, long x3, long x4,
            long y0, long y1, long y2, long y3, long y4) {
        if (x4 != y4) {
            return Long.compareUnsigned(x4, y4);
        }
        if (x3 != y3) {
            return Long.compareUnsigned(x3, y3);
        }
        if (x2 != y2) {
            return Long.compareUnsigned(x2, y2);
        }
        if (x1 != y1) {
            return Long.compareUnsigned(x1, y1);
        }
        return Long.compareUnsigned(x0, y0);
    }

    /// Number of significant bits; 0 for x == 0.
    public static int bitLen_int_320(long x0, long x1, long x2, long x3, long x4) {
        if (x4 != 0L) {
            return 320 - Long.numberOfLeadingZeros(x4);
        }
        if (x3 != 0L) {
            return 256 - Long.numberOfLeadingZeros(x3);
        }
        if (x2 != 0L) {
            return 192 - Long.numberOfLeadingZeros(x2);
        }
        if (x1 != 0L) {
            return 128 - Long.numberOfLeadingZeros(x1);
        }
        return 64 - Long.numberOfLeadingZeros(x0);
    }

    /// Limb length: 0 for x == 0, else 1 + the index of the top nonzero limb.
    public static int limbLen_320(long x0, long x1, long x2, long x3, long x4) {
        if (x4 != 0L) {
            return 5;
        }
        if (x3 != 0L) {
            return 4;
        }
        if (x2 != 0L) {
            return 3;
        }
        if (x1 != 0L) {
            return 2;
        }
        return (x0 != 0L) ? 1 : 0;
    }

    // ----- Shifts -----

    /// Limb i of x (0 outside 0..4).
    private static long limbAt(long x0, long x1, long x2, long x3, long x4, int i) {
        if (i == 0) {
            return x0;
        } else if (i == 1) {
            return x1;
        } else if (i == 2) {
            return x2;
        } else if (i == 3) {
            return x3;
        } else if (i == 4) {
            return x4;
        } else {
            return 0L;
        }
    }

    /// x << n, 0 <= n < 320; bits shifted past 2^320 must be zero.
    public static U320 shl_320_320(long x0, long x1, long x2, long x3, long x4, int n) {
        verify("", () -> (n >= 0) && (n < 320));
        verify("shl_320_320 overflow", () -> (n == 0) || (bitLen_int_320(x0, x1, x2, x3, x4) + n <= 320));
        int q = n >> 6;
        int s = n & 63;
        int t = 63 - s;
        long a0 = limbAt(x0, x1, x2, x3, x4, -q);
        long a1 = limbAt(x0, x1, x2, x3, x4, 1 - q);
        long a2 = limbAt(x0, x1, x2, x3, x4, 2 - q);
        long a3 = limbAt(x0, x1, x2, x3, x4, 3 - q);
        long a4 = limbAt(x0, x1, x2, x3, x4, 4 - q);
        return new U320(
            a0 << s,
            (a1 << s) | ((a0 >>> 1) >>> t),
            (a2 << s) | ((a1 >>> 1) >>> t),
            (a3 << s) | ((a2 >>> 1) >>> t),
            (a4 << s) | ((a3 >>> 1) >>> t));
    }

    /// x >> n, 0 <= n < 320.
    public static U320 shr_320_320(long x0, long x1, long x2, long x3, long x4, int n) {
        verify("", () -> (n >= 0) && (n < 320));
        int q = n >> 6;
        int s = n & 63;
        int t = 63 - s;
        long a0 = limbAt(x0, x1, x2, x3, x4, q);
        long a1 = limbAt(x0, x1, x2, x3, x4, q + 1);
        long a2 = limbAt(x0, x1, x2, x3, x4, q + 2);
        long a3 = limbAt(x0, x1, x2, x3, x4, q + 3);
        long a4 = limbAt(x0, x1, x2, x3, x4, q + 4);
        return new U320(
            (a0 >>> s) | ((a1 << 1) << t),
            (a1 >>> s) | ((a2 << 1) << t),
            (a2 >>> s) | ((a3 << 1) << t),
            (a3 >>> s) | ((a4 << 1) << t),
            a4 >>> s);
    }

    /// The low-n-bits mask for limb i (bits 64i .. 64i+63): all ones, partial or
    /// none, branch-free.
    private static long lowMaskLimb(int n, int i) {
        int m = n - 64 * i;                 // bits of this limb below n
        if (m >= 64) {
            return -1L;
        }
        if (m <= 0) {
            return 0L;
        }
        return (1L << m) - 1L;
    }

    /// True iff any of the low n bits (0 <= n <= 320) of x are set.
    public static boolean lowBitsNonZero_320(long x0, long x1, long x2, long x3, long x4, int n) {
        verify("", () -> (n >= 0) && (n <= 320));
        return ((x0 & lowMaskLimb(n, 0)) | (x1 & lowMaskLimb(n, 1)) | (x2 & lowMaskLimb(n, 2))
            | (x3 & lowMaskLimb(n, 3)) | (x4 & lowMaskLimb(n, 4))) != 0L;
    }

    // ----- Add / sub -----

    /// x + y, trapping on 320-bit overflow.
    public static U320 add_320_320x320(long x0, long x1, long x2, long x3, long x4,
            long y0, long y1, long y2, long y3, long y4) {
        long r0 = x0 + y0;
        long c = carryBitOf(r0, x0);
        long s1 = x1 + y1;
        long r1 = s1 + c;
        c = carryBitOf(s1, x1) | carryBitOf(r1, s1);
        long s2 = x2 + y2;
        long r2 = s2 + c;
        c = carryBitOf(s2, x2) | carryBitOf(r2, s2);
        long s3 = x3 + y3;
        long r3 = s3 + c;
        c = carryBitOf(s3, x3) | carryBitOf(r3, s3);
        long s4 = x4 + y4;
        long r4 = s4 + c;
        c = carryBitOf(s4, x4) | carryBitOf(r4, s4);
        if (c != 0L) {
            throw impossible("add_320_320x320 overflow");
        }
        return new U320(r0, r1, r2, r3, r4);
    }

    /// x + y for a one-limb y, trapping on 320-bit overflow.
    public static U320 add_320_320x64(long x0, long x1, long x2, long x3, long x4, long y) {
        return add_320_320x320(x0, x1, x2, x3, x4, y, 0L, 0L, 0L, 0L);
    }

    /// x - y, trapping on underflow (x < y).
    public static U320 sub_320_320x320(long x0, long x1, long x2, long x3, long x4,
            long y0, long y1, long y2, long y3, long y4) {
        long r0 = x0 - y0;
        long b = carryBitOf(x0, y0);
        long s1 = x1 - y1;
        long r1 = s1 - b;
        b = carryBitOf(x1, y1) | carryBitOf(s1, b);
        long s2 = x2 - y2;
        long r2 = s2 - b;
        b = carryBitOf(x2, y2) | carryBitOf(s2, b);
        long s3 = x3 - y3;
        long r3 = s3 - b;
        b = carryBitOf(x3, y3) | carryBitOf(s3, b);
        long s4 = x4 - y4;
        long r4 = s4 - b;
        b = carryBitOf(x4, y4) | carryBitOf(s4, b);
        if (b != 0L) {
            throw impossible("sub_320_320x320 underflow");
        }
        return new U320(r0, r1, r2, r3, r4);
    }
}
