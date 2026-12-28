// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java;

import static com.decimal128.java.Decimal128.CLASS_NEGATIVE_INFINITY;
import static com.decimal128.java.Decimal128.CLASS_NEGATIVE_NORMAL;
import static com.decimal128.java.Decimal128.CLASS_NEGATIVE_SUBNORMAL;
import static com.decimal128.java.Decimal128.CLASS_NEGATIVE_ZERO;
import static com.decimal128.java.Decimal128.CLASS_POSITIVE_INFINITY;
import static com.decimal128.java.Decimal128.CLASS_POSITIVE_NORMAL;
import static com.decimal128.java.Decimal128.CLASS_POSITIVE_SUBNORMAL;
import static com.decimal128.java.Decimal128.CLASS_POSITIVE_ZERO;
import static com.decimal128.java.Decimal128.CLASS_QUIET_NAN;
import static com.decimal128.java.Decimal128.CLASS_SIGNALING_NAN;

/**
 * The IEEE 754 class of a {@link Decimal128} value.
 *
 * <p>Java's standard library has no {@code FloatingPointClassification} analog
 * (the type the Swift reference reuses), so the wrapper defines its own enum.
 * {@link #code} mirrors the core's {@code CLASS_*} codes exactly -- and since they
 * equal the ordinals, the mapping is a direct index, no {@code switch}
 * (WrapperLayer.md Section 4.9).
 */
public enum DecimalClass {
    SIGNALING_NAN(CLASS_SIGNALING_NAN),
    QUIET_NAN(CLASS_QUIET_NAN),
    NEGATIVE_INFINITY(CLASS_NEGATIVE_INFINITY),
    NEGATIVE_NORMAL(CLASS_NEGATIVE_NORMAL),
    NEGATIVE_SUBNORMAL(CLASS_NEGATIVE_SUBNORMAL),
    NEGATIVE_ZERO(CLASS_NEGATIVE_ZERO),
    POSITIVE_ZERO(CLASS_POSITIVE_ZERO),
    POSITIVE_SUBNORMAL(CLASS_POSITIVE_SUBNORMAL),
    POSITIVE_NORMAL(CLASS_POSITIVE_NORMAL),
    POSITIVE_INFINITY(CLASS_POSITIVE_INFINITY);

    /** The core {@code CLASS_*} code this class maps to (0-9, equal to the ordinal). */
    public final int code;

    DecimalClass(int code) {
        this.code = code;
    }

    private static final DecimalClass[] BY_CODE = values();

    /** The class whose {@link #code} equals {@code code} (codes are dense 0-9 = ordinal). */
    public static DecimalClass fromCode(int code) {
        return BY_CODE[code];
    }
}
