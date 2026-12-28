// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.primitive;

import static com.decimal128.java.internal.primitive.Verify.verify;

// Tier 0 (PrimitiveLayer.md Section 3.2): the irreducible scalar operations. Dword
// operands cross the uniform API as signed long (the JVM's 64-bit contract); the u op
// prefix marks the unsigned semantics the bodies apply via bit-pattern
// reinterpretation (D11).
//
// In Java: the bodies reach the unsigned semantics through the JDK's unsigned
// intrinsics (PrimitiveLayer.md Section 8.4). Every tier-0 op returns a single value --
// no aggregates, no out-parameters. This is the one layer where library calls are
// sanctioned (the intrinsics ARE the irreducible operations); the general stdlib ban
// (CrossPlatformArchitecture.md Section 3.4) does not reach here.
public final class Tier0 {

    private Tier0() {
    }

    /// High 64 bits of the unsigned 64*64 product.
    public static long umulHi_64_64x64(long a, long b) {
        return Math.unsignedMultiplyHigh(a, b);
    }

    /// Unsigned 64/64 quotient.
    public static long udiv_64_64x64(long a, long b) {
        return Long.divideUnsigned(a, b);
    }

    /// Unsigned 64/64 remainder.
    public static long urem_64_64x64(long a, long b) {
        return Long.remainderUnsigned(a, b);
    }

    /// -1/0/+1 unsigned compare.
    public static int ucmp_int_64x64(long a, long b) {
        // Long.compareUnsigned delegates to Long.compare, which yields exactly -1/0/+1,
        // matching the contract.
        return Long.compareUnsigned(a, b);
    }

    /// Leading zero count; `clz_int_64(0) == 64`.
    public static int clz_int_64(long a) {
        // Long.numberOfLeadingZeros(0) is defined as 64, so no zero guard is needed
        // (unlike C's __builtin_clzll).
        return Long.numberOfLeadingZeros(a);
    }

    /// Logical right shift; n in 0..<64.
    public static long ushr_64_64(long a, int n) {
        verify("", () -> n >= 0 && n < 64);
        return a >>> n;
    }

    /// High 32 bits of a dword, zero-extended (the value occupies bits 0..<32).
    public static long hi32_64(long dw) {
        return dw >>> 32;
    }

    /// Low 32 bits of a dword, zero-extended.
    public static long lo32_64(long dw) {
        return dw & 0xFFFF_FFFFL;
    }
}
