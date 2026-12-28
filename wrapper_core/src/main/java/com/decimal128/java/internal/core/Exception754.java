// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core;

// The five IEEE 754-2019 exceptions that may be signaled by decimal floating-point
// operations. Each one's value is a fixed bit position in the Flags word. The values
// are part of the on-the-wire flag encoding (CrossPlatformArchitecture.md Section 6.4);
// do not reorder.
//
// In Java: the enum maps to an int holder (CrossPlatformArchitecture.md Section 6.3).
// The values are currency passed as bare ints across the cores, so they carry the
// EXC754_ tag (cf. RESIDUE_, CMP754_) for static-import use.
public final class Exception754 {

    private Exception754() {
    }

    public static final int EXC754_INVALID_OPERATION = 0;
    public static final int EXC754_DIVISION_BY_ZERO = 1;
    public static final int EXC754_OVERFLOW = 2;
    public static final int EXC754_UNDERFLOW = 3;
    public static final int EXC754_INEXACT = 4;

    // The bit mask for this exception within an Int64 flag word.
    public static long exc754Mask(int exception) {
        return 1L << exception;
    }
}
