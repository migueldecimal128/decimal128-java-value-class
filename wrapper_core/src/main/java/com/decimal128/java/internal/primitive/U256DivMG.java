// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.primitive;

import static com.decimal128.java.internal.primitive.ReciprocalDivMG.divRem_q64r128_192x128x64_v_mg;
import static com.decimal128.java.internal.primitive.ReciprocalDivMG.vReciprocal_64_128_mg;
import static com.decimal128.java.internal.primitive.U128Arith.cmp_int_128x128;
import static com.decimal128.java.internal.primitive.Verify.verify;

import com.decimal128.java.internal.primitive.Quot128Rem128;
import com.decimal128.java.internal.primitive.Quot256Rem128;
import com.decimal128.java.internal.primitive.Quot64Rem128;
import com.decimal128.java.internal.primitive.U128;
import com.decimal128.java.internal.primitive.U256;

// Moller & Granlund reciprocal-divide wrappers (core), replacing Knuth Algorithm D for
// the x > 2^128, y > 2^64 case: instead of one hardware divide per quotient limb, build
// a reciprocal once and issue DIV3BY2 steps (Alg. 5, in the Primitive layer). Two
// wrappers, deliberately distinct:
//   - the divide hot path needs only a <= 128-bit quotient (D128 contract) -> the
//     branch-light 2-step div_256_128_q128r128_mg;
//   - sqrt consumes the full U256 quotient -> the div_256_128_q256r128_mg schoolbook
//     loop.
// Do NOT collapse the hot path into the loop.
//
// In Java: the 128-bit intermediates are synthesized from longs; the DIV3BY2 steps fill
// one reused Quot64Rem128 buffer, so a divide allocates no per-step garbage.
public final class U256DivMG {

    private U256DivMG() {
    }

    // M&G 256/128 division for the Decimal128 divide: x > 2^128, y > 2^64,
    // quotient <= 2^128 (divide contract). One reciprocal build + two DIV3BY2 steps.
    public static Quot128Rem128 div_256_128_q128r128_mg(U256 x, U128 y) {
        verify("", () -> y.dw1 != 0L);

        int shift = Long.numberOfLeadingZeros(y.dw1); // 0..63 (y.dw1 != 0)
        long d1 = (shift == 0) ? y.dw1 : (y.dw1 << shift) | (y.dw0 >>> (64 - shift));
        long d0 = (shift == 0) ? y.dw0 : (y.dw0 << shift); // normalized, top bit set
        long v = vReciprocal_64_128_mg(d1, d0);

        // Normalize the dividend into limbs u0..u4 (u4 == 0 for a <=128-bit quotient).
        long u0 = (shift == 0) ? x.dw0 : (x.dw0 << shift);
        long u1 = (shift == 0) ? x.dw1 : (x.dw1 << shift) | (x.dw0 >>> (64 - shift));
        long u2 = (shift == 0) ? x.dw2 : (x.dw2 << shift) | (x.dw1 >>> (64 - shift));
        long u3 = (shift == 0) ? x.dw3 : (x.dw3 << shift) | (x.dw2 >>> (64 - shift));
        long u4 = (shift == 0) ? 0L : (x.dw3 >>> (64 - shift));
        verify("quotient exceeds 128 bits", () -> u4 == 0L);
        // Running remainder = top 128 bits of the normalized dividend; < d (qh == 0).
        verify("quotient exceeds 128 bits (qh)", () -> cmp_int_128x128(u2, u3, d0, d1) < 0);

        Quot64Rem128 buf = new Quot64Rem128();
        divRem_q64r128_192x128x64_v_mg(buf, u3, u2, u1, d1, d0, v);
        long qHi = buf.quotDw0;
        long remLo = buf.remDw0;
        long remHi = buf.remDw1;
        divRem_q64r128_192x128x64_v_mg(buf, remHi, remLo, u0, d1, d0, v);
        long qLo = buf.quotDw0;
        remLo = buf.remDw0;
        remHi = buf.remDw1;

        long remainderLo = (shift == 0) ? remLo : (remLo >>> shift) | (remHi << (64 - shift));
        long remainderHi = (shift == 0) ? remHi : (remHi >>> shift);
        return new Quot128Rem128(qLo, qHi, remainderLo, remainderHi);
    }

    // Full-quotient M&G 256/128 division: x > 2^128, y > 2^64, quotient up to
    // ~192 bits. The sqrt / D38 callers consume the whole U256 quotient (unlike the
    // divide path's <=128-bit `div_256_128_q128r128_mg`). Schoolbook over the 5-limb
    // dividend / 2-limb divisor: the top two limbs give the 2^192 digit
    // (qh in {0,1}, normalized-divisor property), then one DIV3BY2 per lower limb.
    public static Quot256Rem128 div_256_128_q256r128_mg(U256 x, U128 y) {
        verify("", () -> y.dw1 != 0L);

        int shift = Long.numberOfLeadingZeros(y.dw1); // 0..63
        long d1 = (shift == 0) ? y.dw1 : (y.dw1 << shift) | (y.dw0 >>> (64 - shift));
        long d0 = (shift == 0) ? y.dw0 : (y.dw0 << shift);
        long v = vReciprocal_64_128_mg(d1, d0);

        long u0 = (shift == 0) ? x.dw0 : (x.dw0 << shift);
        long u1 = (shift == 0) ? x.dw1 : (x.dw1 << shift) | (x.dw0 >>> (64 - shift));
        long u2 = (shift == 0) ? x.dw2 : (x.dw2 << shift) | (x.dw1 >>> (64 - shift));
        long u3 = (shift == 0) ? x.dw3 : (x.dw3 << shift) | (x.dw2 >>> (64 - shift));
        long u4 = (shift == 0) ? 0L : (x.dw3 >>> (64 - shift));

        // Top two limbs -> 2^192 quotient digit qh in {0,1}.
        long remLo;
        long remHi;
        long qh;
        if (cmp_int_128x128(u3, u4, d0, d1) >= 0) { // (u4:u3) >= d
            remLo = u3 - d0;
            remHi = u4 - d1 - ((Long.compareUnsigned(u3, d0) < 0) ? 1L : 0L); // borrow
            qh = 1L;
        } else {
            remLo = u3;
            remHi = u4;
            qh = 0L;
        }

        Quot64Rem128 buf = new Quot64Rem128();
        divRem_q64r128_192x128x64_v_mg(buf, remHi, remLo, u2, d1, d0, v);
        long q2 = buf.quotDw0;
        remLo = buf.remDw0;
        remHi = buf.remDw1;
        divRem_q64r128_192x128x64_v_mg(buf, remHi, remLo, u1, d1, d0, v);
        long q1 = buf.quotDw0;
        remLo = buf.remDw0;
        remHi = buf.remDw1;
        divRem_q64r128_192x128x64_v_mg(buf, remHi, remLo, u0, d1, d0, v);
        long q0 = buf.quotDw0;
        remLo = buf.remDw0;
        remHi = buf.remDw1;

        long remainderLo = (shift == 0) ? remLo : (remLo >>> shift) | (remHi << (64 - shift));
        long remainderHi = (shift == 0) ? remHi : (remHi >>> shift);
        return new Quot256Rem128(q0, q1, q2, qh, remainderLo, remainderHi);
    }
}
