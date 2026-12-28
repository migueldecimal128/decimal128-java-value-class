// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core;

// The cause carried with a signaled INVALID_OPERATION: a diagnostic tag that lets
// callers (and the test harness) tell causes apart. The engine sets the
// INVALID_OPERATION flag regardless of the cause; the integer values are not
// load-bearing (no wire or bit encoding depends on them).
//
// In Java: Swift's raw-value-less enum maps to an int holder (CrossPlatformArchitecture.md
// Section 6.3). These are not bare-int currency across the cores (unlike
// EXC754_/CMP754_/RESIDUE_): they are accessed qualified, as InvalidCause.NAN_OPERAND,
// so the member names stay unprefixed. The values are sequential in declared order.
public final class InvalidCause {

    private InvalidCause() {
    }

    public static final int NAN_OPERAND = 0;       // an operand was a NaN
    public static final int SNAN_OPERAND = 1;      // an operand was an sNaN
    public static final int MAGNITUDE_SUBTRACTION_OF_INFINITIES = 2; // e.g., (+inf) + (-inf)
    public static final int MUL_ZERO_BY_INFINITY = 3; // e.g., 0 * inf
    public static final int DIV_ZERO_BY_ZERO = 4;
    public static final int DIV_INF_BY_INF = 5;
    public static final int DIV_BY_ZERO_IN_REMAINDER_OP = 6;
    public static final int INF_NUMERATOR_IN_REMAINDER_OP = 7;
    public static final int UNABLE_TO_SCALE = 8;
    public static final int PARSE_MALFORMED = 9;
    public static final int PARSE_EMPTY_STRING = 10;
    public static final int PARSE_DOUBLE_DOT = 11;
    public static final int PARSE_INVALID_UNDERSCORE_LOCATION = 12;
    public static final int PARSE_NO_EXPONENT_DIGIT = 13;
    public static final int PARSE_UNEXPECTED_CHAR = 14;
    public static final int PARSE_NO_COEFFICIENT_DIGIT = 15;
    public static final int PARSE_COEFFICIENT_EXCEEDS_MAX_PRECISION = 16;
    public static final int PARSE_VALUE_OUT_OF_RANGE = 17;
    public static final int PARSE_NON_DIGIT_AFTER_NAN = 18;
    public static final int PARSE_NAN_PAYLOAD_TOO_LONG = 19;
    public static final int SQUARE_ROOT_OF_NEG_FINITE_NON_ZERO = 20; // e.g., sqrt(-1)
    public static final int SQUARE_ROOT_OF_NEG_INFINITY = 21;
    public static final int LOG_OF_NEG_VALUE = 22;
    public static final int LOG_OF_NEG_NUMBER = 23;
    public static final int POWER_OF_NEG_BASE_NON_INTEGER_EXPONENT = 24;
    public static final int COMPOUND_X_LT_NEG_ONE = 25;
    public static final int COMPOUND_ARGS_INVALID = 26;
    public static final int ROOTN_BAD_ARGS = 27;
    public static final int QUANTUM_SCALE_OUT_OF_RANGE = 28;
    public static final int QUANTIZE_RESULT_WOULD_EXCEED_PRECISION = 29;
    public static final int QUANTIZE_EXACTLY_ONE_OPERAND_IS_INFINITE = 30;
    public static final int QUANTUM_OF_NON_FINITE = 31;
    public static final int DIV_INT_OVERFLOWS_COEFFICIENT = 32; // e.g. 10^34 / 10^-16
    public static final int CONVERT_NON_FINITE_TO_INTEGER = 33;
    public static final int OUTSIDE_DOMAIN = 34; // e.g. acosh(0.5), atanh(2)
    public static final int OTHER = 35;
}
