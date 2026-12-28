// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core;

import com.decimal128.java.Decimal128;

import static com.decimal128.java.internal.primitive.U256Div.u256DivRem128;
import static com.decimal128.java.internal.primitive.MulPow10.mulPow10_256_128;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_EXACT;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_GT_HALF;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_LT_HALF;
import static com.decimal128.java.internal.primitive.U128Arith.isZero_bool_128;
import static com.decimal128.java.internal.primitive.U256AddSub.add_256_256x256;
import static com.decimal128.java.internal.primitive.U256AddSub.cmp_int_256x256;
import static com.decimal128.java.internal.primitive.U256AddSub.sub_256_256x256;
import static com.decimal128.java.internal.primitive.U256Double.u128FromDouble;
import static com.decimal128.java.internal.primitive.U256Double.u256ToFloorDouble;
import static com.decimal128.java.internal.primitive.U256Mul.mul_256_256x256;
import static com.decimal128.java.internal.primitive.U256.shr1_256_256;
import static com.decimal128.java.internal.primitive.Verify.verify;

import com.decimal128.java.internal.primitive.Quot256Rem128;
import com.decimal128.java.internal.primitive.U128;
import com.decimal128.java.internal.primitive.U256;

// Exact integer floor square root over U256, for the D128 squareRoot. It scales the
// coefficient into a 75-76 digit integer R whose exact floor root is 38 digits, then
// rounds from the exact remainder.
public final class U256Sqrt {

    private U256Sqrt() {
    }

    public value record SqrtFloor(int resultQExp, U256 s, int residue) {
    }

    public static SqrtFloor sqrtFloorScaled(U128 coeff, int qExp, int digitLen) {
        int scaleUp = 76 - digitLen;
        if (((scaleUp - qExp) & 1) != 0) {
            scaleUp -= 1; // keep (scaleUp - qExp) even
        }
        U256 r = mulPow10_256_128(coeff.dw0, coeff.dw1, scaleUp);

        U256 s = isqrtFloor(r); // exact: s^2 <= R < (s+1)^2
        U256 rem = subU(r, sqrU(s)); // exact remainder, 0 <= rem <= 2s

        // rem==0 -> exact; rem<=s -> below half; else above half. A HALF tie is
        // impossible (the half-point root s+1/2 has (s+1/2)^2 = s^2+s+1/4, never
        // an integer remainder).
        int residue;
        if (isZeroU(rem)) {
            residue = RESIDUE_EXACT;
        } else if (cmpUnsigned256(rem, s) <= 0) {
            residue = RESIDUE_LT_HALF;
        } else {
            residue = RESIDUE_GT_HALF;
        }

        int resultQExp = (qExp - scaleUp) >> 1; // (qExp - scaleUp) is even => exact
        return new SqrtFloor(resultQExp, s, residue);
    }

    // Exact integer floor square root: returns the unique `s` with
    // `s^2 <= R < (s+1)^2`. Integer Newton -- one unconditional step from the seed
    // makes the iterate an overestimate (the integer-Newton invariant
    // `x >= floor(sqrtR)`), then it descends until it stops decreasing. A
    // bidirectional +/-1 pin makes the exact-floor guarantee independent of any
    // seed/rounding edge case.
    public static U256 isqrtFloor(U256 r) {
        U256 seed = u256FromU128(u128FromDouble(Math.sqrt(u256ToFloorDouble(r))));
        U256 x = (cmpUnsigned256(seed, U256.ONE) < 0) ? U256.ONE : seed;
        x = shr1U(addU(x, divU(r, x))); // now x >= floor(sqrt(R))
        while (true) {
            U256 y = shr1U(addU(x, divU(r, x)));
            if (cmpUnsigned256(y, x) >= 0) {
                break;
            }
            x = y;
        }
        while (cmpUnsigned256(sqrU(x), r) > 0) {
            x = subU(x, U256.ONE);
        }
        while (cmpUnsigned256(sqrU(addU(x, U256.ONE)), r) <= 0) {
            x = addU(x, U256.ONE);
        }
        return x;
    }

    // ----- U256 spellings -----

    private static U256 u256FromU128(U128 v) {
        return new U256(v.dw0, v.dw1, 0, 0);
    }

    private static int cmpUnsigned256(U256 x, U256 y) {
        return cmp_int_256x256(x.dw0, x.dw1, x.dw2, x.dw3, y.dw0, y.dw1, y.dw2, y.dw3);
    }

    private static boolean isZeroU(U256 x) {
        return (x.dw0 | x.dw1 | x.dw2 | x.dw3) == 0;
    }

    private static U256 sqrU(U256 x) {
        return mul_256_256x256(x.dw0, x.dw1, x.dw2, x.dw3, x.dw0, x.dw1, x.dw2, x.dw3);
    }

    private static U256 addU(U256 x, U256 y) {
        return add_256_256x256(x.dw0, x.dw1, x.dw2, x.dw3, y.dw0, y.dw1, y.dw2, y.dw3);
    }

    private static U256 subU(U256 x, U256 y) {
        return sub_256_256x256(x.dw0, x.dw1, x.dw2, x.dw3, y.dw0, y.dw1, y.dw2, y.dw3);
    }

    private static U256 shr1U(U256 x) {
        return shr1_256_256(x.dw0, x.dw1, x.dw2, x.dw3);
    }

    // `R / x` where `x = floor(sqrtR)` is <=38 digits < 2^127 -- it always fits U128, so
    // this takes the 256/128 path instead of general 256/256 Knuth. The seed
    // widens a U128 (hi==0) and every iterate stays ~= sqrtR, so the invariant holds.
    private static U256 divU(U256 R, U256 x) {
        verify("", () -> isZero_bool_128(x.dw2, x.dw3));
        Quot256Rem128 qr = u256DivRem128(R, new U128(x.dw0, x.dw1));
        return new U256(qr.quotDw0, qr.quotDw1, qr.quotDw2, qr.quotDw3);
    }
}
