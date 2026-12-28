// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core;

import static com.decimal128.java.Decimal128.d128_infinity;
import static com.decimal128.java.Decimal128.d128_nan_64x64;
import static com.decimal128.java.Decimal128.d128_nanPayload;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.decimal128.java.internal.primitive.U128;
import org.junit.jupiter.api.Test;

// The one genuinely-structural remnant of the former TestNonFiniteProperties{,2,3}
// suite: the NaN-payload getter. d128_nanPayload returns a 128-bit payload, not
// an (op, operands, result) tuple, so it stays bespoke — the predicate
// assertions those tests carried are now native cases (Resources/native/
// nonfinite.txt), and payload round-tripping through formatting is covered by
// nanpayload.txt / printnan.txt.
class TestNonFinitePayload {

    @Test
    void payloadGetter() {
        assertEquals(new U128(0L, 0L), d128_nanPayload(d128_infinity(false)));
        assertEquals(new U128(1234L, 0L), d128_nanPayload(d128_nan_64x64(false, true, 1234, 0)));
        assertEquals(new U128(999L, 0L), d128_nanPayload(d128_nan_64x64(true, false, 999, 0)));
    }
}
