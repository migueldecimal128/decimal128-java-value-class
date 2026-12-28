// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.primitive;

// JVM-family unsigned idioms (PrimitiveLayer.md Section 6.2). Package-private
// platform-local decomposition (Section 3.4) — not uniform API, invisible
// outside the module. Swift/C reach the same semantics through native
// unsigned casts and reporting-overflow ops; these are the JVM spelling.
//
// There is no Swift parallel for these helpers (Swift uses native
// addingReportingOverflow); the cross-platform parallel is at the operation
// level (add_256_256x256, ...), not here. P4 sanctions this divergence.
final class Unsigned {

    private Unsigned() {
    }

    // Unsigned less-than via the bias trick (Section 6.2): flipping the sign
    // bit maps the unsigned order onto the signed order.
    static boolean unsignedLT(long a, long b) {
        return (a ^ Long.MIN_VALUE) < (b ^ Long.MIN_VALUE);
    }

    // Unsigned-add carry/borrow bit (parent Section 4.5 carryBitOf): the 64-bit
    // 0/1 lift of the unsigned comparison a < b. Fuses the Section 6.2 unsignedLT
    // idiom with the 0/1 lift — the only shape in which carryBitOf is ever used —
    // when synthesizing multi-limb carry and borrow chains by hand.
    static long carryBitOf(long a, long b) {
        return ((a ^ Long.MIN_VALUE) < (b ^ Long.MIN_VALUE)) ? 1L : 0L;
    }
}
