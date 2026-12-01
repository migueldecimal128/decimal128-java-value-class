// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core;

import static com.decimal128.java.internal.core.D48Finalize.d48_finalize_320;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_EXACT;
import static com.decimal128.java.internal.primitive.U320Mul.mul_320_192x192;
import static com.decimal128.java.internal.primitive.U320Pow10.digitLen_320;

import com.decimal128.java.internal.primitive.U192;
import com.decimal128.java.internal.primitive.U320;

// D48 -- the 48-digit internal extended-precision domain: round-half-even, no flags, no
// rounding modes, finite only, no -0, unbounded exponent; 48 digits, with 96-digit
// (U320) exact intermediates. The coefficient is three dword limbs (lo first, D23;
// < 10^48 < 2^160); qExpAndSignBit packs the signed quantum exponent over the sign
// bit. This file holds the type, its accessors, and multiply/square (which route
// through d48_finalize_320).
//
// In Java: the small int field is declared first (JVM header-gap packing,
// CrossPlatformArchitecture.md Section 4.8); Swift and C declare it last. An immutable
// final class, value-returned (P5).
public value class D48 {

    public final int qExpAndSignBit;
    public final long coeffDw0;
    public final long coeffDw1;
    public final long coeffDw2;

    /// Explicit sign + qExp + coefficient dword limbs (lo first).
    public D48(boolean signFlag, int qExp, long coeffDw0, long coeffDw1, long coeffDw2) {
        this.qExpAndSignBit = (qExp << 1) | ((signFlag) ? 1 : 0);
        this.coeffDw0 = coeffDw0;
        this.coeffDw1 = coeffDw1;
        this.coeffDw2 = coeffDw2;
    }

    /// Raw-limb literal constructor: the pre-packed (qExp << 1 | sign) field
    /// first, then the coefficient dwords (the generated constants' form).
    public D48(int qExpAndSignBit, long coeffDw0, long coeffDw1, long coeffDw2) {
        this.qExpAndSignBit = qExpAndSignBit;
        this.coeffDw0 = coeffDw0;
        this.coeffDw1 = coeffDw1;
        this.coeffDw2 = coeffDw2;
    }

    public static final int D48_DIGITS = 48;

    public static final D48 D48_ZERO = new D48(0, 0L, 0L, 0L);

    /// From an explicit sign, qExp, and a coefficient below 10^48 (the value is
    /// < 2^160, held as a U192).
    public static D48 d48_fromSignQExp_160(boolean sign, int qExp, U192 coeff) {
        return new D48(sign, qExp, coeff.dw0, coeff.dw1, coeff.dw2);
    }

    /// From an explicit sign, qExp, and raw coefficient dwords (lo first).
    public static D48 d48_fromSignQExp_64x64x64(boolean sign, int qExp, long dw0, long dw1, long dw2) {
        return new D48(sign, qExp, dw0, dw1, dw2);
    }

    /// From a packed qExpAndSignBit field and a coefficient below 10^48.
    public static D48 d48_fromQExpAndSignBit_160(int qExpAndSignBit, U192 coeff) {
        return new D48(qExpAndSignBit, coeff.dw0, coeff.dw1, coeff.dw2);
    }

    public static int d48_qExp(D48 x) {
        return x.qExpAndSignBit >> 1;
    }

    public static int d48_signBit(D48 x) {
        return x.qExpAndSignBit & 1;
    }

    public static boolean d48_signFlag(D48 x) {
        return d48_signBit(x) != 0;
    }

    public static boolean d48_isZero(D48 x) {
        return (x.coeffDw0 | x.coeffDw1 | x.coeffDw2) == 0L;
    }

    public static D48 d48_negated(D48 x) {
        return new D48(x.qExpAndSignBit ^ 1, x.coeffDw0, x.coeffDw1, x.coeffDw2);
    }

    /// The coefficient as a U192 / U320 value.
    public static U192 d48_u160(D48 x) {
        return new U192(x.coeffDw0, x.coeffDw1, x.coeffDw2);
    }

    public static U320 d48_u320(D48 x) {
        return new U320(x.coeffDw0, x.coeffDw1, x.coeffDw2, 0L, 0L);
    }

    public static int d48_digitLen(D48 x) {
        return digitLen_320(x.coeffDw0, x.coeffDw1, x.coeffDw2, 0L, 0L);
    }

    public static int d48_sciExp(D48 x) {
        return d48_qExp(x) + d48_digitLen(x) - 1;
    }

    public static D48 d48_multiply(D48 x, D48 y) {
        boolean zSign = d48_signFlag(x) != d48_signFlag(y);
        int zExp = d48_qExp(x) + d48_qExp(y);
        U320 p = mul_320_192x192(x.coeffDw0, x.coeffDw1, x.coeffDw2, y.coeffDw0, y.coeffDw1, y.coeffDw2);
        return d48_finalize_320(zSign, zExp, p, RESIDUE_EXACT);
    }

    public static D48 d48_square(D48 x) {
        int zExp = d48_qExp(x) + d48_qExp(x);
        U320 p = mul_320_192x192(x.coeffDw0, x.coeffDw1, x.coeffDw2, x.coeffDw0, x.coeffDw1, x.coeffDw2);
        return d48_finalize_320(false, zExp, p, RESIDUE_EXACT);
    }

    /// n as a D48 (exact, qExp 0); |n| is taken as unsigned, so the minimum is
    /// safe.
    public static D48 d48_fromInt32(int n) {
        // Integer.MIN_VALUE is safe.
        long mag = Math.abs((long) n);
        return new D48(n < 0, 0, mag, 0L, 0L);
    }
}
