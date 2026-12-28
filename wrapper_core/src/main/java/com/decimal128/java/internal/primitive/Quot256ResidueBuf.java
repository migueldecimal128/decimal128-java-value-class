// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.primitive;

// JVM-family fill-in buffer (CrossPlatformArchitecture.md Section 6.4 / the §5a
// allocation rule): a mutable, reusable carrier for a 256-bit quotient magnitude
// paired with its classified residue. One instance is reused across the 1-6
// Barrett chunks of a single div_256_pow10_q256res call, so that loop allocates
// one buffer instead of a Quot256Residue (and a U256) per chunk — the same
// allocation collapse the Quot64Rem128 buffer gives the DIV3BY2 step loop.
//
// Value-struct ports (Swift/C/Rust/Go) have no allocation to remove: they keep
// the immutable, value-returned Quot256Residue and let the compiler scalarize the
// per-chunk aggregate, so this buffer is a JVM-family (Java/Kotlin) divergence.
public final class Quot256ResidueBuf {

    public long quotDw0;
    public long quotDw1;
    public long quotDw2;
    public long quotDw3;
    public int residue;

    public Quot256ResidueBuf() {
    }
}
