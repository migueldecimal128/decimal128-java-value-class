// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.primitive;

import static com.decimal128.java.internal.primitive.Unsigned.carryBitOf;
import static com.decimal128.java.internal.primitive.Verify.impossible;
import static com.decimal128.java.internal.primitive.Tier0.umulHi_64_64x64;
import static com.decimal128.java.internal.primitive.Verify.verify;
import static com.decimal128.java.internal.primitive.U128Arith.subBorrow;

// The U256 add/sub/subAbs family (PrimitiveLayer.md Section 4.2), in the D9 full
// segment grammar op_result_operands. The limb forms (operand-major, ascending per D23)
// are the uniform-API implementations. Unlike the wrapping U128 vocabulary, the add/sub
// forms trap where the result must fit: overflow on add, underflow on sub.
//
// In Java: there is no 128-bit type, so each body is a 4-limb ripple carry/borrow chain
// over signed long, detecting carry with the unsignedLT idiom of PrimitiveLayer.md
// Section 6.2 -- same names, signatures and trapping behavior, platform-honest bodies
// (P1).
public final class U256AddSub {

    private U256AddSub() {
    }

    /// Returns `x + y` as a U256; cannot overflow.
    public static U256 add_256_128x128(long xDw0, long xDw1, long yDw0, long yDw1) {
        long r0 = xDw0 + yDw0;
        long c = carryBitOf(r0, xDw0);
        long s1 = xDw1 + yDw1;
        long c1 = carryBitOf(s1, xDw1);
        long r1 = s1 + c;
        long r2 = c1 | carryBitOf(r1, s1); // 129th-bit carry into dw2
        return new U256(r0, r1, r2, 0L);
    }

    /// Returns `x + y`, trapping on 256-bit overflow.
    public static U256 add_256_256x64(
            long xDw0, long xDw1, long xDw2, long xDw3, long y) {
        long r0 = xDw0 + y;
        long c = carryBitOf(r0, xDw0);
        long r1 = xDw1 + c;
        c = carryBitOf(r1, xDw1);
        long r2 = xDw2 + c;
        c = carryBitOf(r2, xDw2);
        long r3 = xDw3 + c;
        c = carryBitOf(r3, xDw3);
        if (c != 0L) {
            impossible("add_256_256x64 overflow");
        }
        return new U256(r0, r1, r2, r3);
    }

    /// Returns `x + y`, trapping on 256-bit overflow.
    public static U256 add_256_256x128(
            long xDw0, long xDw1, long xDw2, long xDw3, long yDw0, long yDw1) {
        long r0 = xDw0 + yDw0;
        long c = carryBitOf(r0, xDw0);
        long s1 = xDw1 + yDw1;
        long c1 = carryBitOf(s1, xDw1);
        long r1 = s1 + c;
        c = c1 | carryBitOf(r1, s1);
        long r2 = xDw2 + c;
        c = carryBitOf(r2, xDw2);
        long r3 = xDw3 + c;
        c = carryBitOf(r3, xDw3);
        if (c != 0L) {
            impossible("add_256_256x128 overflow");
        }
        return new U256(r0, r1, r2, r3);
    }

    /// Returns `x + y`, trapping on 256-bit overflow.
    public static U256 add_256_256x256(
            long xDw0, long xDw1, long xDw2, long xDw3,
            long yDw0, long yDw1, long yDw2, long yDw3) {
        long r0 = xDw0 + yDw0;
        long c = carryBitOf(r0, xDw0);
        long s1 = xDw1 + yDw1;
        long c1 = carryBitOf(s1, xDw1);
        long r1 = s1 + c;
        c = c1 | carryBitOf(r1, s1);
        long s2 = xDw2 + yDw2;
        long c2 = carryBitOf(s2, xDw2);
        long r2 = s2 + c;
        c = c2 | carryBitOf(r2, s2);
        long s3 = xDw3 + yDw3;
        long c3 = carryBitOf(s3, xDw3);
        long r3 = s3 + c;
        c = c3 | carryBitOf(r3, s3);
        if (c != 0L) {
            impossible("add_256_256x256 overflow");
        }
        return new U256(r0, r1, r2, r3);
    }

    /// Returns `x - y`, trapping on underflow.
    public static U256 sub_256_256x256(
            long xDw0, long xDw1, long xDw2, long xDw3,
            long yDw0, long yDw1, long yDw2, long yDw3) {
        long r0 = xDw0 - yDw0;
        long b = carryBitOf(xDw0, yDw0);
        long d1 = xDw1 - yDw1;
        long b1 = carryBitOf(xDw1, yDw1);
        long r1 = d1 - b;
        b = b1 | carryBitOf(d1, b);
        long d2 = xDw2 - yDw2;
        long b2 = carryBitOf(xDw2, yDw2);
        long r2 = d2 - b;
        b = b2 | carryBitOf(d2, b);
        long d3 = xDw3 - yDw3;
        long b3 = carryBitOf(xDw3, yDw3);
        long r3 = d3 - b;
        b = b3 | carryBitOf(d3, b);
        if (b != 0L) {
            impossible("sub_256_256x256 underflow");
        }
        return new U256(r0, r1, r2, r3);
    }

    // Returns `|x - y|` and whether the operands were swapped (y > x).
    // Branch-free conditional negate; the borrow flag is the swap flag (D14).
    public static Diff128Swap subAbs_d128swap_128x128(long xDw0, long xDw1, long yDw0, long yDw1) {
        long borrow0 = subBorrow(xDw0, yDw0);
        long lo = xDw0 - yDw0;
        long hi = xDw1 - yDw1 - borrow0;
        // Borrow-out of the full 128-bit subtract == (x <u y).
        boolean swap = Long.compareUnsigned(xDw1, yDw1) < 0
                || (xDw1 == yDw1 && borrow0 != 0L);
        // (diff ^ mask) - mask, as a 128-bit subtract of (mask:mask).
        long mask = (swap) ? -1L : 0L;
        long mlo = lo ^ mask;
        long mhi = hi ^ mask;
        long rlo = mlo - mask;
        long rhi = mhi - mask - subBorrow(mlo, mask);
        return new Diff128Swap(rlo, rhi, swap);
    }

    /// Returns `|x - y|` and whether the operands were swapped (y > x).
    /// Single-pass borrow chain + branch-free conditional negate (D2).
    public static Diff256Swap subAbs_d256swap_256x128(
            long xDw0, long xDw1, long xDw2, long xDw3, long yDw0, long yDw1) {
        return subAbs_d256swap_256x256(xDw0, xDw1, xDw2, xDw3, yDw0, yDw1, 0L, 0L);
    }

    /// Returns `|x - y|` and whether the operands were swapped (y > x).
    /// Single-pass borrow chain + branch-free conditional negate (D2).
    public static Diff256Swap subAbs_d256swap_256x256(
            long xDw0, long xDw1, long xDw2, long xDw3,
            long yDw0, long yDw1, long yDw2, long yDw3) {
        // diff = x - y (mod 2^256), swap = borrow-out (x < y); then
        // (diff ^ mask) + (mask & 1) negates the 256-bit diff when swap, branch-free.
        long d0 = xDw0 - yDw0;
        long b = carryBitOf(xDw0, yDw0);
        long t1 = xDw1 - yDw1;
        long b1 = carryBitOf(xDw1, yDw1);
        long d1 = t1 - b;
        b = b1 | carryBitOf(t1, b);
        long t2 = xDw2 - yDw2;
        long b2 = carryBitOf(xDw2, yDw2);
        long d2 = t2 - b;
        b = b2 | carryBitOf(t2, b);
        long t3 = xDw3 - yDw3;
        long b3 = carryBitOf(xDw3, yDw3);
        long d3 = t3 - b;
        b = b3 | carryBitOf(t3, b);

        boolean swap = b != 0L;
        long mask = (swap) ? -1L : 0L;
        long n0 = d0 ^ mask;
        long n1 = d1 ^ mask;
        long n2 = d2 ^ mask;
        long n3 = d3 ^ mask;
        long add = mask & 1L; // 1 when swap, added at limb 0
        long r0 = n0 + add;
        long c = carryBitOf(r0, n0);
        long r1 = n1 + c;
        c = carryBitOf(r1, n1);
        long r2 = n2 + c;
        c = carryBitOf(r2, n2);
        long r3 = n3 + c;
        return new Diff256Swap(r0, r1, r2, r3, swap);
    }

    // Signed-named unsigned magnitude compare of two U256 values, limb-wise from
    // the most significant dword down (cf. cmp_int_128x128). Returns <0 / 0 / >0.
    // Added for the Core residue cores, which need the 256-bit form the native
    // Swift `>=`/`==` on U256 implied (the cross-platform sweep's cmp_int_256x256).
    public static int cmp_int_256x256(
        long xDw0, long xDw1, long xDw2, long xDw3,
        long yDw0, long yDw1, long yDw2, long yDw3) {
        int c = Long.compareUnsigned(xDw3, yDw3);
        if (c != 0) {
            return c;
        }
        c = Long.compareUnsigned(xDw2, yDw2);
        if (c != 0) {
            return c;
        }
        c = Long.compareUnsigned(xDw1, yDw1);
        if (c != 0) {
            return c;
        }
        return Long.compareUnsigned(xDw0, yDw0);
    }
}
