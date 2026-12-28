// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java;

/**
 * The outcome of an IEEE 754 comparison of two {@link Decimal128} values.
 *
 * <p>{@link #UNORDERED} arises only from the quiet/signaling numeric comparisons
 * when an operand is NaN; the total-order comparisons never produce it.
 */
public enum DecimalComparison {
    /** The receiver is less than the operand. */
    ASCENDING,

    /** The two compare equal (numerically, or -- for total order -- identically). */
    EQUAL,

    /** The receiver is greater than the operand. */
    DESCENDING,

    /** At least one operand is NaN, so the two are not numerically ordered. */
    UNORDERED,
}
