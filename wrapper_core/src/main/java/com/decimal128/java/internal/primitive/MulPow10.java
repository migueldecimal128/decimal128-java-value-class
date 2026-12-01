// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.primitive;

import static com.decimal128.java.internal.primitive.CalcBitLenDigitLen.digitLen_int_256;
import static com.decimal128.java.internal.primitive.PrimitiveTables.POW10;
import static com.decimal128.java.internal.primitive.PrimitiveTables.POW10_BCE;
import static com.decimal128.java.internal.primitive.PrimitiveTables.POW10_QUAD_BASE;
import static com.decimal128.java.internal.primitive.Tier0.umulHi_64_64x64;
import static com.decimal128.java.internal.primitive.U128Arith.mul_128_128x128;
import static com.decimal128.java.internal.primitive.U256Mul.mul_256_128x128;
import static com.decimal128.java.internal.primitive.U256Mul.mul_256_128x64;
import static com.decimal128.java.internal.primitive.U256Mul.mul_256_256x128;
import static com.decimal128.java.internal.primitive.U256Mul.mul_256_256x256;
import static com.decimal128.java.internal.primitive.U256Mul.mul_256_256x64;
import static com.decimal128.java.internal.primitive.Unsigned.carryBitOf;
import static com.decimal128.java.internal.primitive.Verify.demand;
import static com.decimal128.java.internal.primitive.Verify.impossible;
import static com.decimal128.java.internal.primitive.Verify.verify;

// The mulPow10 family (PrimitiveLayer.md D4): multiply by 10^pow10, table-driven over
// the POW10 store (10^0..10^38 as two-dword entries, 10^39..10^77 as four-dword
// entries read through pow10_256_dw0..3), dispatching by result width and operand
// magnitude, and trapping where the result must fit. The Int exponent operand is
// implied by the op name.
//
// In Java: the table is one flat long[] limb array (PrimitiveTables): the lo/hi limbs
// of 10^p at POW10[(p<<1)] and POW10[(p<<1)|1], a four-limb entry at
// POW10[POW10_QUAD_BASE + ((p-39)<<2) ...]. The D4 fused forms are omitted (D25).
public final class MulPow10 {

    private MulPow10() {
    }

    // Returns the low 128 bits of `x * 10^pow10` (wrapping).
    public static void mulPow10_128_128(U128 out, long xDw0, long xDw1, int pow10) {
        int i = (pow10 << 1) & POW10_BCE;
        mul_128_128x128(out, xDw0, xDw1, POW10[i], POW10[i | 1]);
    }

    public static U128 mulPow10_128_128(long xDw0, long xDw1, int pow10) {
        U128 out = new U128();
        mulPow10_128_128(out, xDw0, xDw1, pow10);
        return out;
    }

    /// Returns `x * 10^pow10` as a U256, trapping where the result must fit.
    public static U256 mulPow10_256_128(long xDw0, long xDw1, int pow10) {
        if (pow10 <= 38) {
            int i = pow10 << 1;
            return mul_256_128x128(xDw0, xDw1, POW10[i], POW10[i | 1]);
        }
        if (pow10 <= 77) {
            int b = (POW10_QUAD_BASE + ((pow10 - 39) << 2)) & POW10_BCE;
            return mul_256_256x128(
                    POW10[b], POW10[b + 1], POW10[b + 2], POW10[b + 3],
                    xDw0, xDw1);
        }
        throw impossible("mulPow10: pow10 exceeds maximum of 77");
    }

    /// Returns `x * 10^pow10`, trapping where the result must fit.
    public static U256 mulPow10_256_256(
            long xDw0, long xDw1, long xDw2, long xDw3, int pow10) {
        // Dispatches to the narrowest exact multiply: a zero high half (dw2|dw3 == 0) or
        // a small power lets a 64- or 128-bit multiplier do the work; only a wide x with
        // a high power reaches the conservative mul_256_256x256.
        boolean hiZero = (xDw2 | xDw3) == 0L;

        if (pow10 <= 0) {
            demand("", pow10 >= 0);
            return new U256(xDw0, xDw1, xDw2, xDw3);
        }
        if (pow10 <= 19) {
            long p64 = POW10[(pow10 << 1) & POW10_BCE]; // 10^0..10^19 fit 64 bits
            if (hiZero) {
                return mul_256_128x64(xDw0, xDw1, p64);
            }
            return mul_256_256x64(xDw0, xDw1, xDw2, xDw3, p64);
        }
        if (pow10 <= 38) {
            int i = (pow10 << 1) & POW10_BCE;
            long p0 = POW10[i];
            long p1 = POW10[i | 1];
            if (hiZero) {
                return mul_256_128x128(xDw0, xDw1, p0, p1);
            }
            return mul_256_256x128(xDw0, xDw1, xDw2, xDw3, p0, p1);
        }
        if (pow10 <= 77) {
            int b = (POW10_QUAD_BASE + ((pow10 - 39) << 2)) & POW10_BCE;
            long q0 = POW10[b];
            long q1 = POW10[b + 1];
            long q2 = POW10[b + 2];
            long q3 = POW10[b + 3];
            if (hiZero) {
                if (xDw1 == 0L) {
                    return mul_256_256x64(q0, q1, q2, q3, xDw0);
                }
                return mul_256_256x128(q0, q1, q2, q3, xDw0, xDw1);
            }
            return mul_256_256x256(xDw0, xDw1, xDw2, xDw3, q0, q1, q2, q3);
        }
        throw impossible("mulPow10: pow10 exceeds maximum of 77");
    }

    // Returns `x * 10^pow10 + addend`, interleaving the limb products with
    // the addend's carry chain. Preconditions: pow10 in [0, 19], result
    // fits 77 digits.
    static U256 fusedMulPow10Add_256_256x64(
            long xDw0, long xDw1, long xDw2, long xDw3, int pow10, long addend) {
        // The D25 survivor (no uniform-API consumer; package-private Section 3.4) --
        // consumed by U256.from's 19-digit-chunk accumulation.
        final int p = pow10;
        demand("fusedMulPow10Add: pow10 outside [0, 19]", p >= 0 && p <= 19);
        demand("overflows 77 digits",
                digitLen_int_256(xDw0, xDw1, xDw2, xDw3) + p <= 77);
        long y = POW10[(pow10 << 1) & POW10_BCE]; // 10^pow10 < 2^64

        long l0 = xDw0 * y;
        long h0 = umulHi_64_64x64(xDw0, y);
        long l1 = xDw1 * y;
        long h1 = umulHi_64_64x64(xDw1, y);
        long l2 = xDw2 * y;
        long h2 = umulHi_64_64x64(xDw2, y);
        long l3 = xDw3 * y;
        long h3 = umulHi_64_64x64(xDw3, y);
        verify("", () -> h3 == 0L); // no high limb by the no-overflow precondition

        long r0 = l0 + addend;
        long c0 = carryBitOf(r0, l0);

        long r1t = h0 + l1;
        long c1a = carryBitOf(r1t, h0);
        long r1 = r1t + c0;
        long c1 = c1a + carryBitOf(r1, r1t);

        long r2t = h1 + l2;
        long c2a = carryBitOf(r2t, h1);
        long r2 = r2t + c1;
        long c2 = c2a + carryBitOf(r2, r2t);

        long r3t = h2 + l3;
        long c3a = carryBitOf(r3t, h2);
        long r3 = r3t + c2;
        long c3b = carryBitOf(r3, r3t);
        verify("", () -> c3a == 0L && c3b == 0L);

        return new U256(r0, r1, r2, r3);
    }
}
