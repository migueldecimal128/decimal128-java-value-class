// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core;

import static com.decimal128.java.Decimal128.d128_ubdHi64;
import static com.decimal128.java.Decimal128.d128_ubdLo64;
import com.decimal128.java.Decimal128;

// IEEE 754-2019 Section 5.5.1 non-computational sign operations: negate, abs, copy and
// copySign. Pure bit manipulation of the sign bit; no rounding, no flags.
public final class D128NonComputational {

    private D128NonComputational() {
    }

    public static Decimal128 d128_negate(Decimal128 x) {
        return new Decimal128(d128_ubdLo64(x), d128_ubdHi64(x) ^ (1L << 49));
    }

    public static Decimal128 d128_negate(Decimal128 x, boolean performNegation) {
        return new Decimal128(d128_ubdLo64(x), d128_ubdHi64(x) ^ (((performNegation) ? 1L : 0L) << 49));
    }

    public static Decimal128 d128_abs(Decimal128 x) {
        return new Decimal128(d128_ubdLo64(x), d128_ubdHi64(x) & ~(1L << 49));
    }

    public static Decimal128 d128_copy(Decimal128 x) {
        return x;
    }

    public static Decimal128 d128_copySign(Decimal128 x, Decimal128 signDonor) {
        // Transplant the donor's sign bit (dfd bit 113 = dw1 bit 49).
        long signBit = 1L << 49;
        return new Decimal128(d128_ubdLo64(x), (d128_ubdHi64(x) & ~signBit) | (d128_ubdHi64(signDonor) & signBit));
    }
}
