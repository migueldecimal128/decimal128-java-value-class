// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core;

// The canonical hash key of a value (WrapperLayer.md Section 4.2).
//
// A non-zero finite value has its coefficient with all trailing zeros removed and
// its exponent raised by their count, so every member of a cohort gives one key.
// A zero gives the key of +0E+0, an infinity its sign alone and a NaN its kind
// alone. The exponent is not capped by the format's range: the key is not an
// encoding. The kind and the sign share the one `tag` field, so the key has four
// fields.
//
// Cross-platform shape (CrossPlatformArchitecture.md Section 5): Swift, C, Go and
// Rust return this struct by value; Java value-returns it under escape analysis.
public value class HashKey {

    // Tags of a HashKey: the kind and the sign in one field. A finite tag is the
    // sign bit, so it is HASHKEY_POS or HASHKEY_NEG; an infinity's tag is
    // HASHKEY_POS_INF plus the sign bit.
    public static final int HASHKEY_POS = 0;     // a positive finite value, or any zero
    public static final int HASHKEY_NEG = 1;     // a negative non-zero finite value
    public static final int HASHKEY_POS_INF = 2; // +inf
    public static final int HASHKEY_NEG_INF = 3; // -inf
    public static final int HASHKEY_NAN = 4;     // a NaN, quiet or signaling, of either sign

    public final long coeffDw0; // coefficient bits 63..0; zero for zero, infinities and NaN
    public final long coeffDw1; // coefficient bits 112..64; zero for zero, infinities and NaN
    public final int exp;       // exponent of the stripped coefficient; zero for zero, infinities and NaN
    public final int tag;       // one of HASHKEY_POS .. HASHKEY_NAN

    public HashKey(long coeffDw0, long coeffDw1, int exp, int tag) {
        this.coeffDw0 = coeffDw0;
        this.coeffDw1 = coeffDw1;
        this.exp = exp;
        this.tag = tag;
    }
}
