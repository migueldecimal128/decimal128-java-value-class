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
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_EXACT;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_GT_HALF;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_HALF;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_LT_HALF;
import static com.decimal128.java.internal.primitive.U128Arith.cmp_int_128x128;
import static com.decimal128.java.internal.primitive.U320.add_320_320x320;
import static com.decimal128.java.internal.primitive.U320.bitLen_int_320;
import static com.decimal128.java.internal.primitive.U320.cmp_int_320x320;
import static com.decimal128.java.internal.primitive.Verify.verify;

// Comparisons against 10^p for U320 values (nothing in the library uses them now): the
// digit count, and the residue of a remainder against a power of ten or a general
// divisor. Every power of ten is read at its own width from regions A/B (10^0..10^77)
// or region C (10^78..10^96); none is built as a five-limb value.
public final class U320Pow10 {

    private U320Pow10() {
    }

    /// -1, 0 or 1 as x <, ==, > 10^p, 0 <= p <= 96. Compares only the limbs 10^p
    /// occupies; any nonzero limb of x above them makes x larger.
    public static int cmp_int_320_pow10(long x0, long x1, long x2, long x3, long x4, int p) {
        verify("", () -> (p >= 0) && (p <= 96));
        if (p <= 38) {
            if ((x2 | x3 | x4) != 0L) {
                return 1;
            }
            return cmp_int_128x128(x0, x1, pow10_128_dw0(p), pow10_128_dw1(p));
        }
        if (p <= 77) {
            if (x4 != 0L) {
                return 1;
            }
            int i = p - 39;
            return cmp_int_320x320(x0, x1, x2, x3, 0L,
                pow10_256_dw0(i), pow10_256_dw1(i), pow10_256_dw2(i), pow10_256_dw3(i), 0L);
        }
        int i = p - 78;
        return cmp_int_320x320(x0, x1, x2, x3, x4,
            pow10_320_dw0(i), pow10_320_dw1(i), pow10_320_dw2(i), pow10_320_dw3(i), pow10_320_dw4(i));
    }

    /// Decimal digit count; 0 for x == 0 (as digitLen_int_128). The bit-length
    /// estimate picks 10^lo, and the comparison runs at that power's width.
    public static int digitLen_320(long x0, long x1, long x2, long x3, long x4) {
        int bits = bitLen_int_320(x0, x1, x2, x3, x4);
        if (bits == 0) {
            return 0;
        }
        int lo = (bits * 1233) >> 12;  // <= 96 for bits <= 320
        return (cmp_int_320_pow10(x0, x1, x2, x3, x4, lo) < 0) ? lo : lo + 1;
    }

    /// Residue of `rem` against 10^p, 0 <= rem < 10^p, p <= 48: for the add/sub
    /// paths where the smaller operand drops entirely. rem < 10^48 < 2^160, so 2*rem
    /// and 10^p both fit three limbs.
    public static int residueFromRemainderPow10_320(long r0, long r1, long r2, long r3, long r4, int p) {
        verify("", () -> (p >= 0) && (p <= 48));
        verify("rem >= 10^p", () -> cmp_int_320_pow10(r0, r1, r2, r3, r4, p) < 0);
        if ((r0 | r1 | r2 | r3 | r4) == 0L) {
            return RESIDUE_EXACT;
        }
        U320 twice = add_320_320x320(r0, r1, r2, r3, r4, r0, r1, r2, r3, r4);
        int c = cmp_int_320_pow10(twice.dw0, twice.dw1, twice.dw2, twice.dw3, twice.dw4, p);
        if (c < 0) {
            return RESIDUE_LT_HALF;
        }
        if (c == 0) {
            return RESIDUE_HALF;
        }
        return RESIDUE_GT_HALF;
    }

    /// Residue of `rem` against a general divisor, 0 <= rem < divisor <= 10^96 (so
    /// 2*rem < 2^320), such as a divide's remainder.
    public static int residueFromRemainderDivisor_320(long r0, long r1, long r2, long r3, long r4,
            long d0, long d1, long d2, long d3, long d4) {
        verify("rem >= divisor", () -> cmp_int_320x320(r0, r1, r2, r3, r4, d0, d1, d2, d3, d4) < 0);
        if ((r0 | r1 | r2 | r3 | r4) == 0L) {
            return RESIDUE_EXACT;
        }
        U320 twice = add_320_320x320(r0, r1, r2, r3, r4, r0, r1, r2, r3, r4);
        int c = cmp_int_320x320(twice.dw0, twice.dw1, twice.dw2, twice.dw3, twice.dw4, d0, d1, d2, d3, d4);
        if (c < 0) {
            return RESIDUE_LT_HALF;
        }
        if (c == 0) {
            return RESIDUE_HALF;
        }
        return RESIDUE_GT_HALF;
    }
}
