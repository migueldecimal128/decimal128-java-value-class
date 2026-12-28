// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java;

import static com.decimal128.java.internal.print.D128Print.FORMAT_AUTO;
import static com.decimal128.java.internal.print.D128Print.FORMAT_COEFFICIENT_QEXP;
import static com.decimal128.java.internal.print.D128Print.FORMAT_ENGINEERING;
import static com.decimal128.java.internal.print.D128Print.FORMAT_EXPONENTIAL;
import static com.decimal128.java.internal.print.D128Print.FORMAT_INTEL_LIBBID;

/**
 * A textual-rendering style for {@code Decimal128.string}.
 *
 * <p>The wrapper face of the core's {@code FORMAT_*} codes (CrossPlatformArchitecture.md Section
 * 6.4, where the concept is named {@code FormatStyle}); the raw values mirror the core ordering.
 */
public enum DecimalStyle {
    /**
     * GDAS "to-scientific-string": plain decimal when the adjusted exponent
     * allows, scientific otherwise. This is what {@link Decimal128#toString} uses.
     */
    AUTOMATIC(FORMAT_AUTO),

    /** Always exponential notation. */
    EXPONENTIAL(FORMAT_EXPONENTIAL),

    /** GDAS "to-engineering-string": exponent constrained to a multiple of 3. */
    ENGINEERING(FORMAT_ENGINEERING),

    /** Raw cohort form, {@code coefficient * 10^qExp} -- preserves exact internal state. */
    COEFFICIENT_EXPONENT(FORMAT_COEFFICIENT_QEXP),

    /**
     * The text of Intel libbid's {@code bid128_to_string}: the raw cohort form with a sign
     * always ({@code +123E-2}, {@code -0E+0}), and {@code +Inf}, {@code -Inf}, {@code +NaN},
     * {@code -NaN}, {@code +SNaN}, {@code -SNaN} with no NaN payload.
     */
    INTEL_LIBBID(FORMAT_INTEL_LIBBID);

    /** The core {@code FORMAT_*} code this style maps to (0-4). */
    public final int code;

    DecimalStyle(int code) {
        this.code = code;
    }
}
