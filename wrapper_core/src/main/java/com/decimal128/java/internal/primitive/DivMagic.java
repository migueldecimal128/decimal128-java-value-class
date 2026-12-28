// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.primitive;

import static com.decimal128.java.internal.primitive.Residue.residueFromDecimalDigit;
import static com.decimal128.java.internal.primitive.U128Arith.mul_128_128x128;
import static com.decimal128.java.internal.primitive.U128Arith.shr_128_128;
import static com.decimal128.java.internal.primitive.U128Arith.sub_128_128x128;
import static com.decimal128.java.internal.primitive.U256Mul.mul_256_128x128;

// The magic divide-by-10 (D19): a fixed-reciprocal high-word multiply (the barrettStep
// pattern with a hardcoded constant), returning the quotient and the residue of the
// single discarded digit.
public final class DivMagic {

    private DivMagic() {
    }

    // 128-bit reciprocal of 10 (0xCCCC...CCCD) and its post-shift.
    private static final long MAGIC_LO = 0xCCCC_CCCC_CCCC_CCCDL;
    private static final long MAGIC_HI = 0xCCCC_CCCC_CCCC_CCCCL;
    private static final int MAGIC_SHIFT = 3;

    // Divides by 10 via a fixed-reciprocal multiply (the barrettStep pattern with a
    // hardcoded constant), returning quotient and the residue of the single
    // discarded digit.
    public static Quot128Residue div1e1_q128res_128_magic(long xDw0, long xDw1) {
        // high 128 bits of x * magic
        U256 prod = mul_256_128x128(xDw0, xDw1, MAGIC_LO, MAGIC_HI);
        U128 quot = shr_128_128(prod.dw2, prod.dw3, MAGIC_SHIFT);
        U128 prod10 = mul_128_128x128(quot.dw0, quot.dw1, 10L, 0L);
        long rem = sub_128_128x128(xDw0, xDw1, prod10.dw0, prod10.dw1).dw0;
        int residue = residueFromDecimalDigit((int) rem);
        return new Quot128Residue(quot.dw0, quot.dw1, residue);
    }
}
