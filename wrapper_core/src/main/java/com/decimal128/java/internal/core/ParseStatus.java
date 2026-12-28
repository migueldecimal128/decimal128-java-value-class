// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core;

// Internal status returned by the numeric parser, mapped to an InvalidCause / result
// by the caller. A diagnostic tag only; the integer values are not load-bearing.
//
// In Java: like InvalidCause, an internal, qualified-access status (ParseStatus.SUCCESS),
// not bare-int currency, so the member names stay unprefixed; the values are
// sequential in declared order. Swift's raw-value-less enum maps to an int holder
// (CrossPlatformArchitecture.md Section 6.3).
public final class ParseStatus {

    private ParseStatus() {
    }

    public static final int EMPTY_STRING = 0;
    public static final int FAILURE_PARSING_INFINITY = 1;
    public static final int FAILURE_PARSING_NAN = 2;
    public static final int DOUBLE_DOT = 3;
    public static final int NO_COEFFICIENT_DIGIT = 4;
    public static final int NO_EXPONENT_DIGIT = 5;
    public static final int UNEXPECTED_CHAR = 6;
    public static final int INVALID_UNDERSCORE_LOCATION = 7;
    public static final int INVALID_FORMAT = 8;
    public static final int SUCCESS = 9;
}
