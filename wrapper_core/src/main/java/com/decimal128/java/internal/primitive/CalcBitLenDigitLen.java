// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.primitive;

import static com.decimal128.java.internal.primitive.PrimitiveTables.POW10;
import static com.decimal128.java.internal.primitive.PrimitiveTables.POW10_BCE;
import static com.decimal128.java.internal.primitive.PrimitiveTables.POW10_QUAD_BASE;
import static com.decimal128.java.internal.primitive.U128Arith.cmp_int_128x128;

// The length family (PrimitiveLayer.md D6, D22): bitLen/digitLen over 128- and 256-bit
// magnitudes. Limb forms only (D23/D24): operands are ascending dword limbs; trailing
// scalars (the precomputed bitLen) last. digitLen is the two-step (bitLen * 1233) >> 12
// floor estimate plus one unsigned POW10 compare; bitLen composes from leading-zero
// counts. Lengths are always recomputed, never cached (D7). digitLen_int_32 is the
// scalar (32-bit-operand) member of the contract length family (D32, narrowing D22);
// helpers such as calcBitLenInt and calcDigitLen64 are platform-local decomposition per
// D6, not contract.
//
// In Java: the unsigned POW10 compare is what the JVM cannot write natively, which is
// what put the family in this layer. bitLen uses Long.numberOfLeadingZeros, which
// yields 64 at zero.
public final class CalcBitLenDigitLen {

    private CalcBitLenDigitLen() {
    }

    // Decimal digit length of a small non-negative scalar (qExp etc.): the same
    // (bitLen * 1233) >> 12 estimate plus one POW10 compare as the 128-bit form.
    public static int digitLen_int_32(int x) {
        int bitLen = 64 - Long.numberOfLeadingZeros(x);
        int loDigitCount = (bitLen * 1233) >> 12;
        int idx = (loDigitCount << 1) & POW10_BCE;
        if (Long.compareUnsigned(x, POW10[idx]) < 0) {
            return loDigitCount;
        }
        return loDigitCount + 1;
    }

    public static int bitLen_int_128(long xDw0, long xDw1) {
        if (xDw1 != 0L) {
            return 128 - Long.numberOfLeadingZeros(xDw1);
        }
        return 64 - Long.numberOfLeadingZeros(xDw0);
    }

    public static int digitLen_int_128(long xDw0, long xDw1) {
        return digitLen_int_128_withBitLen(xDw0, xDw1, bitLen_int_128(xDw0, xDw1));
    }

    public static int digitLen_int_128_withBitLen(long xDw0, long xDw1, int bitLen) {
        int loDigitCount = (bitLen * 1233) >> 12;
        int hiDigitCount = loDigitCount + 1;
        int i = (loDigitCount << 1) & POW10_BCE;
        if (cmp_int_128x128(xDw0, xDw1, POW10[i], POW10[i | 1]) < 0) {
            return loDigitCount;
        }
        return hiDigitCount;
    }

    public static int bitLen_int_256(long xDw0, long xDw1, long xDw2, long xDw3) {
        if ((xDw2 | xDw3) != 0L) {
            return 128 + bitLen_int_128(xDw2, xDw3);
        }
        return bitLen_int_128(xDw0, xDw1);
    }

    public static int digitLen_int_256(long xDw0, long xDw1, long xDw2, long xDw3) {
        if ((xDw2 | xDw3) != 0L) {
            return digitLen_int_256_withBitLen(
                    xDw0, xDw1, xDw2, xDw3, bitLen_int_256(xDw0, xDw1, xDw2, xDw3));
        }
        return digitLen_int_128_withBitLen(xDw0, xDw1, bitLen_int_128(xDw0, xDw1));
    }

    public static int digitLen_int_256_withBitLen(
            long xDw0, long xDw1, long xDw2, long xDw3, int bitLen) {
        if (bitLen <= 128) {
            return digitLen_int_128_withBitLen(xDw0, xDw1, bitLen);
        }
        // bitLen > 128: 10^39 (region B offset POW10_QUAD_BASE) has bit length 130.
        int loDigitCount = (bitLen * 1233) >> 12;
        if (loDigitCount < 39) {
            loDigitCount = 39;
        }
        int b = (POW10_QUAD_BASE + ((loDigitCount - 39) << 2)) & POW10_BCE;
        int cmp = ucmp256(xDw0, xDw1, xDw2, xDw3,
                POW10[b], POW10[b + 1], POW10[b + 2], POW10[b + 3]);
        return (cmp < 0) ? loDigitCount : loDigitCount + 1;
    }

    // -1/0/+1 unsigned 256-bit compare, high limb first (platform-local;
    // Section 3.4). Not a uniform-API op — only the length family needs it.
    private static int ucmp256(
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
