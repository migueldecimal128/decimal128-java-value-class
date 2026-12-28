// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.primitive;

import static com.decimal128.java.internal.primitive.CalcBitLenDigitLen.bitLen_int_256;
import static com.decimal128.java.internal.primitive.U128Arith.shl_128_128;
import static com.decimal128.java.internal.primitive.U256.shr_256_256;

// double bridges for the square-root seed (Core U256Sqrt). Both are decimal-agnostic
// bit math: render a 256-bit unsigned integer down to a double (floor of its top 53
// bits) so the hardware sqrt can produce a ~15-digit seed, then widen that seed back
// into a 128-bit unsigned integer.
public final class U256Double {

    private U256Double() {
    }

    // `x * 2^n` built by constructing the power of two directly -- no libm
    // dependency. `n` must keep `n + 1023` inside the double exponent field
    // (0 < n + 1023 < 2047), which holds for every bit index of a U256.
    private static double scalb2(double x, int n) {
        return x * Double.longBitsToDouble((long) (n + 1023) << 52);
    }

    // Renders the top (at most) 53 bits of `x`, scaled by their bit position --
    // i.e. `x` floored to double precision. Used only to seed the Newton
    // iteration, so discarding the low bits is immaterial.
    public static double u256ToFloorDouble(U256 x) {
        int bitLen = bitLen_int_256(x.dw0, x.dw1, x.dw2, x.dw3);
        if (bitLen == 0) {
            return 0.0;
        }
        int hiBitLen = Math.min(53, bitLen);
        int hiBitIndex = bitLen - hiBitLen;
        // After dropping the low hiBitIndex bits, <=53 bits remain — all in dw0.
        U256 topBits = shr_256_256(x.dw0, x.dw1, x.dw2, x.dw3, hiBitIndex);
        double hiBits = (double) topBits.dw0; // <=53 bits, non-negative
        return scalb2(hiBits, hiBitIndex);
    }

    // Widens a finite, non-negative double's integer value to a 128-bit
    // unsigned integer, truncating any fraction. The seed value -- `sqrt` of a
    // ~48-digit radicand -- is <= ~24 digits ~= 80 bits, so it always fits U128.
    public static U128 u128FromDouble(double d) {
        long bits = Double.doubleToRawLongBits(d);
        int exp = (int) ((bits >> 52) & 0x7FF) - 1023;
        if (exp < 0) {
            return new U128(0, 0);
        }
        long significand = (bits & ((1L << 52) - 1)) | (1L << 52);
        if (exp <= 52) {
            return new U128(significand >>> (52 - exp), 0);
        }
        return shl_128_128(significand, 0, exp - 52);
    }
}
