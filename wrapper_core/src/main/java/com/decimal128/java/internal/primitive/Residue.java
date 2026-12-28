// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.primitive;

import static com.decimal128.java.internal.primitive.PrimitiveTables.pow10_128_dw0;
import static com.decimal128.java.internal.primitive.PrimitiveTables.pow10_128_dw1;
import static com.decimal128.java.internal.primitive.Tier0.ucmp_int_64x64;
import static com.decimal128.java.internal.primitive.Tier0.ushr_64_64;
import static com.decimal128.java.internal.primitive.U128Arith.cmp_int_128x128;
import static com.decimal128.java.internal.primitive.U128Arith.isZero_bool_128;
import static com.decimal128.java.internal.primitive.U128Arith.shl_128_128;
import static com.decimal128.java.internal.primitive.Verify.verify;

public final class Residue {

    private Residue() {
    }

    public static final int RESIDUE_EXACT = 0;
    public static final int RESIDUE_LT_HALF = 1;
    public static final int RESIDUE_HALF = 2;
    public static final int RESIDUE_GT_HALF = 3;

    // Residue of a single discarded decimal digit: 0 -> EXACT, 1-4 ->
    // LT_HALF, 5 -> HALF, 6-9 -> GT_HALF, packed two bits per digit.
    private static final int DIGIT_MAP = 0b11_11_11_11_10_01_01_01_01_00;

    // Debug spelling of a residue value.
    public static String residueName(int residue) {
        if (residue == RESIDUE_EXACT) {
            return "EXACT";
        }
        if (residue == RESIDUE_LT_HALF) {
            return "LT_HALF";
        }
        if (residue == RESIDUE_HALF) {
            return "HALF";
        }
        if (residue == RESIDUE_GT_HALF) {
            return "GT_HALF";
        }
        return "<<< INVALID RESIDUE >>>";
    }

    // Residue of a single discarded decimal digit: 0 -> EXACT, 1-4 -> LT_HALF, 5
    // -> HALF, 6-9 -> GT_HALF.
    public static int residueFromDecimalDigit(int digit) {
        verify("", () -> digit < 10);
        return (DIGIT_MAP >> (digit << 1)) & 3;
    }

    // Residue of the remainder of a truncating division. The divPow10 kernels
    // classify in place and return Quot*Residue directly (the D17 shape). The
    // _pow10 forms look up the 10^pow10 divisor; the _divisor forms take an
    // arbitrary divisor (also used by Core's general-division residue).
    public static int residueFromRemainderPow10_64(long remainder, int pow10) {
        return residueFromRemainderDivisor_64(remainder, pow10_128_dw0(pow10));
    }

    public static int residueFromRemainderDivisor_64(long remainder, long divisor) {
        if (ushr_64_64(remainder, 63) == 0) {
            if (remainder == 0) {
                return RESIDUE_EXACT;
            }
            long doubled = remainder << 1;
            // doubled vs divisor: -1 -> LT, 0 -> HALF, +1 -> GT; residue LT=1,HALF=2,GT=3
            int c = ucmp_int_64x64(doubled, divisor);
            int ge = c >= (0) ? 1 : 0;
            int eq = c == (0) ? 1 : 0;
            // round = ge, sticky = !eq -> LT:0|1=1, HALF:1|0=2, GT:1|1=3
            return (ge << 1) | (1 ^ eq);
        }
        return RESIDUE_GT_HALF;
    }

    // Residue of a 128-bit remainder against 10^pow10.
    public static int residueFromRemainderPow10_128(long remDw0, long remDw1, int pow10) {
        verify("", () -> pow10 >= 0 && pow10 <= 38);
        return residueFromRemainderDivisor_128(remDw0, remDw1, pow10_128_dw0(pow10), pow10_128_dw1(pow10));
    }

    public static int residueFromRemainderDivisor_128(long remDw0, long remDw1, long divDw0, long divDw1) {
        if ((remDw1 >> 63) == 0) {
            if (isZero_bool_128(remDw0, remDw1)) {
                return RESIDUE_EXACT;
            }
            U128 doubled = shl_128_128(remDw0, remDw1, 1);
            int c = cmp_int_128x128(doubled.dw0, doubled.dw1, divDw0, divDw1);
            int ge = c >= (0) ? 1 : 0;
            int eq = c == (0) ? 1 : 0;
            return (ge << 1) | (1 ^ eq);
        }
        return RESIDUE_GT_HALF;
    }
}
