// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java;

/**
 * The set of IEEE 754-2019 exceptions raised by an operation.
 *
 * <p>A value-type snapshot read from a {@code DecimalContext}. The bit positions are identical to
 * the core's {@code Exception754} ordering, so a snapshot crosses the wrapper/core boundary as a
 * single integer with no translation (CrossPlatformArchitecture.md Section 6.4).
 */
public value class DecimalFlags {

    // Java has no operator overloading, so set algebra is spelled with named
    // methods (contains, union, subtracting).

    /**
     * The raw bitset, with the same bit positions as the core's {@code Exception754}.
     */
    public final int rawValue;

    /** Creates a flag set from its raw bitset. */
    public DecimalFlags(int rawValue) {
        this.rawValue = rawValue;
    }

    /** {@code true} if every flag in {@code other} is also set in this set. */
    public boolean contains(DecimalFlags other) {
        return (rawValue & other.rawValue) == other.rawValue;
    }

    /** The union of this set and {@code other}. */
    public DecimalFlags union(DecimalFlags other) {
        return new DecimalFlags(rawValue | other.rawValue);
    }

    /** This set with the flags in {@code other} removed. */
    public DecimalFlags subtracting(DecimalFlags other) {
        return new DecimalFlags(rawValue & ~other.rawValue);
    }

    /** {@code true} if no flags are set. */
    public boolean isEmpty() {
        return rawValue == 0;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof DecimalFlags)) {
            return false;
        }
        return rawValue == ((DecimalFlags) o).rawValue;
    }

    @Override
    public int hashCode() {
        return Integer.hashCode(rawValue);
    }

    /**
     * The set flags as a bracketed, comma-separated list of their names (e.g.
     * {@code DecimalFlags[overflow, inexact]}), or {@code DecimalFlags[]} when empty.
     */
    @Override
    public String toString() {
        if (isEmpty()) {
            return "DecimalFlags[]";
        }
        StringBuilder parts = new StringBuilder();
        if (contains(INVALID_OPERATION)) {
            append(parts, "invalidOperation");
        }
        if (contains(DIVISION_BY_ZERO)) {
            append(parts, "divisionByZero");
        }
        if (contains(OVERFLOW)) {
            append(parts, "overflow");
        }
        if (contains(UNDERFLOW)) {
            append(parts, "underflow");
        }
        if (contains(INEXACT)) {
            append(parts, "inexact");
        }
        return "DecimalFlags[" + parts + "]";
    }

    private static void append(StringBuilder parts, String name) {
        if (parts.length() > 0) {
            parts.append(", ");
        }
        parts.append(name);
    }

    /** No exceptions raised. */
    public static final DecimalFlags NONE = new DecimalFlags(0);

    /**
     * An operand or operation was mathematically undefined (e.g. {@code 0/0}, {@code inf - inf}, a
     * signaling NaN operand).
     */
    public static final DecimalFlags INVALID_OPERATION = new DecimalFlags(1 << 0);

    /** A finite nonzero value was divided by zero. */
    public static final DecimalFlags DIVISION_BY_ZERO = new DecimalFlags(1 << 1);

    /** The result's magnitude exceeded the largest representable finite value. */
    public static final DecimalFlags OVERFLOW = new DecimalFlags(1 << 2);

    /** The result was tiny and lost precision to subnormal representation. */
    public static final DecimalFlags UNDERFLOW = new DecimalFlags(1 << 3);

    /** The result had to be rounded; it is not exactly the true value. */
    public static final DecimalFlags INEXACT = new DecimalFlags(1 << 4);
}
