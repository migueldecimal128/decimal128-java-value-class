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
import static com.decimal128.java.internal.primitive.PrimitiveTables.pow5_64;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.math.BigInteger;
import org.junit.jupiter.api.Test;

// The shared power tables (PrimitiveLayer.md §4.5, D16/D53), checked through
// the dword read surface every port exposes (the storage layout is per port).
class TestPrimitiveTables {

    private static BigInteger u(long x) {
        return new BigInteger(Long.toUnsignedString(x));
    }

    @Test
    void pow10_u128_entriesMatch() {
        // Region A: 10^0..10^38.
        for (int p = 0; p <= 38; p++) {
            BigInteger v = u(pow10_128_dw1(p)).shiftLeft(64).or(u(pow10_128_dw0(p)));
            assertEquals(BigInteger.TEN.pow(p), v, "10^" + p);
        }
    }

    @Test
    void pow10_256_entriesMatch() {
        // Region B: 10^39..10^77, indexed by i = p - 39.
        for (int p = 39; p <= 77; p++) {
            int i = p - 39;
            BigInteger v = u(pow10_256_dw3(i)).shiftLeft(192).or(u(pow10_256_dw2(i)).shiftLeft(128))
                    .or(u(pow10_256_dw1(i)).shiftLeft(64)).or(u(pow10_256_dw0(i)));
            assertEquals(BigInteger.TEN.pow(p), v, "10^" + p);
        }
    }

    @Test
    void pow10_320_entriesMatch() {
        // Region C (D48): 10^78..10^96, indexed by i = p - 78.
        for (int p = 78; p <= 96; p++) {
            int i = p - 78;
            BigInteger v = u(pow10_320_dw4(i)).shiftLeft(256).or(u(pow10_320_dw3(i)).shiftLeft(192))
                    .or(u(pow10_320_dw2(i)).shiftLeft(128)).or(u(pow10_320_dw1(i)).shiftLeft(64))
                    .or(u(pow10_320_dw0(i)));
            assertEquals(BigInteger.TEN.pow(p), v, "10^" + p);
        }
    }

    @Test
    void pow5_64_entriesMatch() {
        // 5^0..5^13.
        for (int p = 0; p <= 13; p++) {
            assertEquals(BigInteger.valueOf(5).pow(p), u(pow5_64(p)), "5^" + p);
        }
    }
}
