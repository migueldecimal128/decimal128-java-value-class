// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.primitive;

import static com.decimal128.java.internal.primitive.U256DivMG.div_256_128_q128r128_mg;
import static com.decimal128.java.internal.primitive.U256DivMG.div_256_128_q256r128_mg;
import static com.decimal128.java.internal.primitive.Residue.residueFromRemainderDivisor_128;
import static com.decimal128.java.internal.primitive.U128Arith.cmp_int_128x128;
import static com.decimal128.java.internal.primitive.U128Arith.isZero_bool_128;
import static com.decimal128.java.internal.primitive.U256DivRem64.divRem_q256r64_256x64;
import static com.decimal128.java.internal.primitive.U128DivRem.divRem_q128r128_128x128;
import static com.decimal128.java.internal.primitive.U128DivRem.divRem_q128r64_192x64;
import static com.decimal128.java.internal.primitive.Verify.verify;

import com.decimal128.java.internal.primitive.Quot128Rem128;
import com.decimal128.java.internal.primitive.Quot128Rem64;
import com.decimal128.java.internal.primitive.Quot128Residue;
import com.decimal128.java.internal.primitive.Quot256Rem128;
import com.decimal128.java.internal.primitive.Quot256Rem64;
import com.decimal128.java.internal.primitive.U128;
import com.decimal128.java.internal.primitive.U256;

// 256-bit division dispatch: fast paths for narrow divisors and narrow dividends,
// otherwise Moller-Granlund reciprocal division (U256DivMG). The divider behind the
// D128 divide (u256DivResidue_128) and the sqrt wide-quotient consumer.
public final class U256Div {

    private U256Div() {
    }

    // Returns (x / y, x % y).
    public static Quot256Rem128 u256DivRem128(U256 x, U128 y) {
        // Divisor fits in 64 bits: delegate to the 64-bit divisor path.
        if (y.dw1 == 0) {
            Quot256Rem64 qr = divRem_q256r64_256x64(x.dw0, x.dw1, x.dw2, x.dw3, y.dw0);
            return new Quot256Rem128(qr.quotDw0, qr.quotDw1, qr.quotDw2, qr.quotDw3, qr.remDw0, 0);
        }

        // x fits in 128 bits — one 128/128 divide.
        if (isZero_bool_128(x.dw2, x.dw3)) {
            if (cmp_int_128x128(x.dw0, x.dw1, y.dw0, y.dw1) < 0) {
                return new Quot256Rem128(0, 0, 0, 0, x.dw0, x.dw1);
            }
            Quot128Rem128 qr = divRem_q128r128_128x128(x.dw0, x.dw1, y.dw0, y.dw1);
            return new Quot256Rem128(qr.quotDw0, qr.quotDw1, 0, 0, qr.remDw0, qr.remDw1);
        }

        // x > 2^128 and y > 2^64: Möller–Granlund reciprocal divide, full
        // quotient (the sqrt / D38 callers consume the whole U256 quotient; the
        // <=128-bit divide path is intercepted earlier in u256DivRem_128).
        return div_256_128_q256r128_mg(x, y);
    }

    public static Quot128Rem128 u256DivRem_128(U256 x, U128 y) {
        // The D128 divide path (quotient <= 128 bits by contract) routes a one-word
        // divisor through the 192/64 primitive (D54) and its class-N case
        // (x > 2^128, y > 2^64) through the branch-light 2-step M&G divide;
        // sqrt/D38 reach the wide-quotient loop via u256DivRem128 directly.
        if (y.dw1 == 0L) {
            // The 128-bit quotient bound means x.dw3 == 0 and x.dw2 <u y, so two
            // chained 128/64 steps suffice.
            verify("quotient exceeds 128 bits",
                    () -> x.dw3 == 0L && Long.compareUnsigned(x.dw2, y.dw0) < 0);
            Quot128Rem64 qr = divRem_q128r64_192x64(x.dw0, x.dw1, x.dw2, y.dw0);
            return new Quot128Rem128(qr.quotDw0, qr.quotDw1, qr.remDw0, 0L);
        }
        if (!isZero_bool_128(x.dw2, x.dw3)) {
            return div_256_128_q128r128_mg(x, y);
        }
        Quot256Rem128 qr = u256DivRem128(x, y);
        verify("", () -> (qr.quotDw2 | qr.quotDw3) == 0);
        return new Quot128Rem128(qr.quotDw0, qr.quotDw1, qr.remDw0, qr.remDw1);
    }

    // x / y with the residue of the discarded remainder (128-bit divisor; the
    // quotient fits in 128 bits). The divider behind Decimal128 divide.
    public static Quot128Residue u256DivResidue_128(U256 x, U128 y) {
        Quot128Rem128 qr = u256DivRem_128(x, y);
        int residue = residueFromRemainderDivisor_128(qr.remDw0, qr.remDw1, y.dw0, y.dw1);
        return new Quot128Residue(qr.quotDw0, qr.quotDw1, residue);
    }
}
