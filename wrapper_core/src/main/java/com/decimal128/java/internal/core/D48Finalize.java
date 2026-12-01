// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core;

import static com.decimal128.java.internal.core.D48.D48_ZERO;
import static com.decimal128.java.internal.core.Residue.residueMerge;
import static com.decimal128.java.internal.primitive.DivPow10RecipMul320.divPow10_q320res;
import static com.decimal128.java.internal.primitive.DivPow10RecipMul320.divPow10_q320res_320_recipmul_1;
import static com.decimal128.java.internal.primitive.DivPow10RecipMul320.divPow10_q320res_320_recipmul_47;
import static com.decimal128.java.internal.primitive.DivPow10RecipMul320.divPow10_q320res_320_recipmul_48;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_GT_HALF;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_HALF;
import static com.decimal128.java.internal.primitive.U320.cmp_int_320x320;
import static com.decimal128.java.internal.primitive.U320Pow10.digitLen_320;
import static com.decimal128.java.internal.primitive.Verify.verify;

import com.decimal128.java.internal.primitive.Quot320Residue;
import com.decimal128.java.internal.primitive.U320;

// Round a (sign, qExp, coefficient, residue) into a 48-digit D48 (round-half-even):
// one entry, d48_finalize_320, over U320.
public final class D48Finalize {

    private D48Finalize() {
    }

    // 10^47 and 10^48 as limb literals (Swift D-4): the carry check and the carry
    // result; every other power of ten is read at its width.
    private static final long POW10_47_DW0 = 0x5986_8000_0000_0000L;
    private static final long POW10_47_DW1 = 0xB4A0_5BC8_A8A4_DE84L;
    private static final long POW10_47_DW2 = 0x1184_27B3L;
    private static final long POW10_48_DW0 = 0x7F41_0000_0000_0000L;
    private static final long POW10_48_DW1 = 0x0E43_95D6_9670_B12BL;
    private static final long POW10_48_DW2 = 0xAF29_8D05L;

    private static boolean roundsHalfEven(int residue, long c0) {
        return (residue == RESIDUE_GT_HALF) || ((residue == RESIDUE_HALF) && ((c0 & 1L) != 0L));
    }

    /// Round a < 10^48 coefficient by `residue`; a carry to 10^48 rescales to
    /// 10^47 at qExp + 1.
    private static D48 d48_scaleDownTail(boolean sign, int qExp, long c0, long c1, long c2, long c3, long c4,
            int residue) {
        // Dwords; dw3 = dw4 = 0. The carry check runs only after a round-up (J-6; Go's
        // Phase 5 option A).
        verify("", () -> cmp_int_320x320(c0, c1, c2, c3, c4, POW10_48_DW0, POW10_48_DW1, POW10_48_DW2, 0L, 0L) < 0);
        if (!roundsHalfEven(residue, c0)) {
            if ((c0 | c1 | c2) == 0L) {
                return D48_ZERO;
            }
            return new D48(sign, qExp, c0, c1, c2);
        }
        // coeff + 1 over three limbs (coeff < 10^48 < 2^160: no carry out of dw2).
        long r0 = c0 + 1L;
        long r1 = c1 + ((r0 == 0L) ? 1L : 0L);
        long r2 = c2 + (((r0 | r1) == 0L) ? 1L : 0L);
        if ((r0 != POW10_48_DW0) || (r1 != POW10_48_DW1) || (r2 != POW10_48_DW2)) {
            return new D48(sign, qExp, r0, r1, r2);
        }
        // Round pushed us to == 10^48: scale down by 10 (exact).
        return new D48(sign, qExp + 1, POW10_47_DW0, POW10_47_DW1, POW10_47_DW2);
    }

    // Rounds (sign, qExp, coefficient, residue) into a 48-digit D48
    // (ties-to-even): one entry over U320, where D38 has d38_finalize_128 and
    // _256.
    public static D48 d48_finalize_320(boolean sign, int qExp, U320 coeff, int residue) {
        long c0 = coeff.dw0;
        long c1 = coeff.dw1;
        long c2 = coeff.dw2;
        long c3 = coeff.dw3;
        long c4 = coeff.dw4;
        int digitLen = digitLen_320(c0, c1, c2, c3, c4);
        if (digitLen <= 48) {
            return d48_scaleDownTail(sign, qExp, c0, c1, c2, c3, c4, residue);
        }
        int qDelta = digitLen - 48;
        // Fast paths for the common drops (Swift Phase 5): products of two
        // 48-digit values have 95-96 digits; divide quotients 49.
        Quot320Residue qr;
        if (qDelta == 48) {
            qr = divPow10_q320res_320_recipmul_48(c0, c1, c2, c3, c4);
        } else if (qDelta == 47) {
            qr = divPow10_q320res_320_recipmul_47(c0, c1, c2, c3, c4);
        } else if (qDelta == 1) {
            qr = divPow10_q320res_320_recipmul_1(c0, c1, c2, c3, c4);
        } else {
            qr = divPow10_q320res(c0, c1, c2, c3, c4, qDelta);
        }
        int totalResidue = residueMerge(qr.residue, residue);
        return d48_scaleDownTail(sign, qExp + qDelta, qr.quotDw0, qr.quotDw1, qr.quotDw2, qr.quotDw3, qr.quotDw4,
            totalResidue);
    }
}
