// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.interchange;

import com.decimal128.java.Decimal128;

import static com.decimal128.java.Decimal128.d128_infinity;
import static com.decimal128.java.Decimal128.d128_isFinite;
import static com.decimal128.java.Decimal128.d128_isInfinite;
import static com.decimal128.java.Decimal128.d128_isNaN;
import static com.decimal128.java.Decimal128.d128_isSignaling;
import static com.decimal128.java.Decimal128.d128_nanPayload;
import static com.decimal128.java.Decimal128.d128_nan_64x64;
import static com.decimal128.java.Decimal128.d128_qExp;
import static com.decimal128.java.Decimal128.d128_signBit;
import static com.decimal128.java.Decimal128.d128_u128;
import static com.decimal128.java.Decimal128.d128_zero;
import static com.decimal128.java.Decimal128.decimalFNZ_64x64;
import static com.decimal128.java.internal.primitive.CalcBitLenDigitLen.digitLen_int_128;
import static com.decimal128.java.internal.primitive.PrimitiveTables.isLt_pow10_34_bool_128;
import static com.decimal128.java.internal.primitive.Tier0.ucmp_int_64x64;
import static com.decimal128.java.internal.primitive.Tier0.udiv_64_64x64;
import static com.decimal128.java.internal.primitive.Tier0.umulHi_64_64x64;
import static com.decimal128.java.internal.primitive.Tier0.ushr_64_64;
import static com.decimal128.java.internal.primitive.U128Arith.add_128_128x128;
import static com.decimal128.java.internal.primitive.U128Arith.fromLoHi_128_64x64;
import static com.decimal128.java.internal.primitive.U128Arith.isZero_bool_128;
import static com.decimal128.java.internal.primitive.U128Arith.mul_128_64x64;
import static com.decimal128.java.internal.primitive.Verify.verify;
import static com.decimal128.java.internal.primitive.DivPow10WordReciprocal.udiv128Pow10;

import com.decimal128.java.internal.primitive.U128;

/*
DPD (Densely Packed Decimal) encode/decode for decimal128, plus a decimal64-DPD
decode (d128_from_dpd64). The on-the-wire format is 1 sign bit + 17-bit combination
field G + 110-bit trailing significand T encoded as 11 declets of 10 bits. The
declet codec is Cowlishaw's branchless dpd2bcd/bcd2dpd.
*/
public final class D128CodecDpd {

    private D128CodecDpd() {
    }

    private static final long EIGHTEEN_NINES = 999_999_999_999_999_999L; // 10^18 - 1
    private static final long TEN_POW_15_U64 = 1_000_000_000_000_000L;
    private static final long TEN_POW_18_U64 = 1_000_000_000_000_000_000L;

    // ----- Decode -----

    // Decodes a 128-bit decimal value from DPD (Densely Packed Decimal) format.
    //
    // The 128-bit value is split into two 64-bit words, with `dpdHi` holding the
    // most significant bits (including the sign, combination field, and upper
    // significand) and `dpdLo` holding the lower 64 bits of the significand.
    //
    // The combination field is decoded as follows:
    // - G0-G1 != 11: Case A, leading significand digit 0-7
    // - G0-G3 != 1111: Case B, leading significand digit 8-9
    // - G0-G4 == 11110: Infinity
    // - G0-G4 == 11111: NaN (G5 indicates signaling)
    //
    // The trailing significand bits are decoded from 11 DPD declets into a
    // binary integer, which is then combined with the leading digit to form
    // the full coefficient.
    public static Decimal128 dpd128Decode(long dpdHi, long dpdLo) {
        int bias = 6176;
        int w = 12; // exponent continuation width for decimal128
        int w5 = 17; // total combination field width
        int t = 110; // trailing field width

        boolean sign = ushr_64_64(dpdHi, 63) != 0;
        // combination field = top 17 bits below the sign
        int combination = ((int) ushr_64_64(dpdHi, t - 64)) & 0x1FFFF;

        // Low w bits of biased exponent are always at the bottom of G
        int expContinuation = combination & 0x0FFF; // G5..G16

        long d0;
        int qExp;
        boolean isNaN = false;

        int top2 = combination >> (w5 - 2);
        int top4 = combination >> (w5 - 4);
        int top5 = combination >> (w5 - 5);

        if (top2 != 0b11) {
            // Case A: G0G1 is 00, 01, or 10 — leading digit 0..7
            int expMSB = top2;
            int biasedExponent = (expMSB << w) | expContinuation;
            qExp = biasedExponent - bias;
            // d0 = G2 G3 G4
            d0 = (combination >> w) & 0b111;
        } else if (top4 != 0b1111) {
            // Case B: G0G1 == 11, G2G3 != 11 — leading digit 8 or 9
            int expMSB = (combination >> (w5 - 4)) & 0b11;
            int biasedExponent = (expMSB << w) | expContinuation;
            qExp = biasedExponent - bias;
            // d0 = 8 + G4
            d0 = 8 + ((combination >> w) & 0b1);
        } else if (top5 == 0b11110) {
            // Infinity
            return d128_infinity(sign);
        } else {
            // top5 == 0b11111 — NaN
            verify("", () -> top5 == 0b11111);
            isNaN = true;
            d0 = 0;
            qExp = 0;
        }

        // Reconstruction: split T into two 60-bit groups of 6 declets. The hi
        // group prepends the leading digit d0. Matches the encoder: declets5Hi
        // is 50 bits (5 declets), declets6Lo is 60 bits (6 declets). We build a
        // single 60-bit "decletsHi6" packing (d0 << 50) | (dpdHi[45:0] << 4) |
        // (dpdLo >>> 60) and run binFromDecletsUpTo7 on it.
        long decletsHi6 =
            (d0 << 50)
            | ((dpdHi & 0x3FFF_FFFF_FFFFL) << 4)
            | ushr_64_64(dpdLo, 60);
        long decletsLo6 = dpdLo & 0x0FFF_FFFF_FFFF_FFFFL; // 60 bits

        long binHi = binFromDecletsUpTo7(decletsHi6);
        long binLo = binFromDecletsUpTo7(decletsLo6);

        // Combine into a 113-bit coefficient: coeff = binHi * 10^18 + binLo.
        // binHi fits in 16 decimal digits (d0 + 5 declets = 1+15 = 16), so
        // binHi < 10^16 < 2^54, binHi * 10^18 fits in 114 bits and the total
        // coeff < 10^34 < 2^113.
        long coeffLo;
        long coeffHi;
        if (binHi == 0) {
            coeffLo = binLo;
            coeffHi = 0;
        } else {
            U128 prodHi = mul_128_64x64(binHi, TEN_POW_18_U64);
            U128 sum = add_128_128x128(prodHi.dw0, prodHi.dw1, binLo, 0);
            coeffLo = sum.dw0;
            coeffHi = sum.dw1;
        }

        if (isNaN) {
            boolean isSignaling = ((combination >> (w5 - 6)) & 1) != 0;
            return d128_nan_64x64(sign, isSignaling, coeffLo, coeffHi);
        }

        // Finite. Zero coefficient — preserve the cohort exponent.
        if (isZero_bool_128(coeffLo, coeffHi)) {
            return d128_zero(sign, qExp);
        }
        return decimalFNZ_64x64(sign, qExp, coeffLo, coeffHi);
    }

    // ----- Encode -----

    // Encodes a `Decimal128` value into DPD (Densely Packed Decimal) 128-bit format.
    //
    // The coefficient is split into three parts:
    // - The most significant digit (0..9), encoded directly into the combination field
    // - The next 15 digits, encoded as 5 DPD declets into the high significand bits
    // - The least significant 18 digits, encoded as 6 DPD declets into the low significand bits
    //
    // Returned as a `U128`:
    // - High 64 bits: sign bit, 17-bit combination field G, and upper 46 bits of T
    // - Low 64 bits: lower 64 bits of T
    public static U128 dpd128Encode(Decimal128 d) {
        // Pick the source coefficient based on classification (finite/NaN/Inf);
        // after this dispatch, a single finite-style declet split handles all.
        U128 coeff;
        if (d128_isFinite(d)) {
            coeff = d128_u128(d);
        } else if (d128_isNaN(d)) {
            coeff = d128_nanPayload(d);
        } else {
            verify("", () -> d128_isInfinite(d));
            coeff = new U128(0, 0);
        }
        final U128 coeffF = coeff;
        verify("", () -> isLt_pow10_34_bool_128(coeffF.dw0, coeffF.dw1));

        int dlen = digitLen_int_128(coeff.dw0, coeff.dw1);
        verify("", () -> dlen <= 34);

        int mostSigBcd4 = 0;
        long declets5Hi = 0;
        long binLo;

        if (dlen > 18) {
            // Peel off the low 18 digits into binLo.
            // The coefficient is below 10^34, so its high word is below 10^18 and the
            // quotient fits one word.
            long binHi = udiv128Pow10(coeff.dw1, coeff.dw0, 18);
            binLo = coeff.dw0 - binHi * TEN_POW_18_U64;
            // qHi holds the upper (dlen - 18) digits, at most 16. If the upper
            // chunk has >= 16 digits (binHi >= 10^15), peel the top digit out
            // into mostSigBcd4.
            if (ucmp_int_64x64(binHi, TEN_POW_15_U64) >= 0) {
                long tDig = udiv_64_64x64(binHi, TEN_POW_15_U64);
                binHi = binHi - (tDig * TEN_POW_15_U64);
                mostSigBcd4 = (int) tDig;
                final int msb = mostSigBcd4;
                verify("", () -> msb >= 0 && msb <= 9);
            }
            final long binHiF = binHi;
            verify("", () -> ucmp_int_64x64(binHiF, TEN_POW_15_U64) < 0);
            declets5Hi = declets6FromBin(binHi);
        } else {
            // <= 18 digits — entire coefficient fits in the low 64 bits.
            verify("", () -> coeffF.dw1 == 0);
            binLo = coeff.dw0;
        }

        long declets6Lo = declets6FromBin(binLo);
        int signCombo = encodeSignAndGCombinationFieldDpd128(d, mostSigBcd4);
        long dpdLo = (declets5Hi << 60) | declets6Lo;
        long dpdHi = ((long) signCombo << 46) | ushr_64_64(declets5Hi, 4);
        return fromLoHi_128_64x64(dpdLo, dpdHi);
    }

    // Encodes the sign bit and 17-bit G (combination) field for a DPD-128 value.
    //
    // The combination field encodes the sign, exponent MSBs, and most significant
    // digit according to the IEEE 754-2019 DPD rules:
    // - Case A (digit 0-7): `0ee ddd` or `10e eee` -- exponent MSBs in G0-G1, digit in G2-G4
    // - Case B (digit 8-9): `110e ed` or `111e ed` -- exponent MSBs in G2-G3, digit low bit in G4
    // - Infinity: G0-G4 = `11110`
    // - NaN: G0-G4 = `11111`, G5 = signaling flag
    //
    // Returns an 18-bit value: bit 17 is the sign, bits 16-0 are the G field.
    private static int encodeSignAndGCombinationFieldDpd128(Decimal128 d, int mostSigBcd4) {
        int sBit = d128_signBit(d);
        int gField;

        if (d128_isFinite(d)) {
            // Both zero and finite-non-zero take the same encoding path.
            verify("", () -> mostSigBcd4 >= 0 && mostSigBcd4 <= 9);
            int biasedQExp = d128_qExp(d) + 6176;
            int expMSB = (biasedQExp >> 12) & 0x3;
            int expLSB = biasedQExp & 0x0FFF;

            int gPrefix;
            if (mostSigBcd4 <= 7) {
                // Case A: 0xxxx or 10xxx
                gPrefix = (expMSB << 3) | (mostSigBcd4 & 0x7);
            } else {
                // Case B: 110xx or 1110x
                gPrefix = 0b11000 | (expMSB << 1) | (mostSigBcd4 & 0x1);
            }
            gField = (gPrefix << 12) | expLSB;
        } else if (d128_isInfinite(d)) {
            // G0-G4 = 11110
            gField = 0b11110 << 12;
        } else {
            // NaN
            verify("", () -> d128_isNaN(d));
            int isSignaling = (d128_isSignaling(d)) ? 1 : 0;
            gField = (0b11111 << 12) | (isSignaling << 11);
        }
        return (sBit << 17) | gField;
    }

    // ----- Declet packing helpers -----

    // Decodes up to 7 DPD declets packed into an `long` into a binary integer.
    //
    // Declets are packed 10 bits each from least significant to most significant.
    // The topmost declet may use fewer than 10 bits (at most 4), corresponding to
    // the leading digit of a 34-digit decimal128 coefficient (0-9).
    private static long binFromDecletsUpTo7(long declets7) {
        long bin = 0;
        long decletsT = declets7;
        long multiplier = 1;
        while (decletsT != 0) {
            long declet = decletsT & 0x3FF;
            long bin1 = dpdDecodeDeclet(declet);
            bin = bin + (bin1 * multiplier);
            multiplier = multiplier * 1000;
            decletsT = ushr_64_64(decletsT, 10);
        }
        return bin;
    }

    // Encodes a binary integer into 6 DPD declets.
    //
    // Repeatedly extracts the least significant 3 decimal digits via a
    // magic-constant reciprocal multiply, encodes each as a 10-bit DPD declet,
    // and packs them from least significant to most significant.
    //
    // - parameter bin: 0..999_999_999_999_999_999 (at most 18 decimal digits).
    // - returns: 60-bit value: 6 packed DPD declets, 10 bits each, LSB-first.
    private static long declets6FromBin(long bin) {
        verify("", () -> ucmp_int_64x64(bin, EIGHTEEN_NINES) <= 0);
        long t = bin;
        long declets6 = 0;
        int shift = 0;
        while (t != 0) {
            // q = t / 1000 via magic-constant reciprocal multiplication; exact
            // for t < 2^60 (bin < 10^18 keeps the high word below 2^54).
            long q = ushr_64_64(umulHi_64_64x64(t, 0x020C49BA5E353F7DL), 3);
            long r = t - (q * 1000);
            long declet = dpdEncodeDeclet(r);
            declets6 |= (declet << shift);
            shift += 10;
            t = q;
        }
        return declets6;
    }

    // ----- Declet codec (Cowlishaw's tables, branchless) -----

    // Decode a 10-bit IEEE-754 DPD declet (bits 9..0) into 0..999.
    // Mapping: bit9..bit0 -> p q r s t u v w x y
    // Equations: Cowlishaw's dpd2bcd (handles canonical and non-canonical forms).
    public static long dpdDecodeDeclet(long declet) {
        verify("", () -> ucmp_int_64x64(declet, 1023) <= 0);

        if (declet == 0) {
            return 0;
        }

        long p = ushr_64_64(declet, 9) & 1;
        long q = ushr_64_64(declet, 8) & 1;
        long r = ushr_64_64(declet, 7) & 1;
        long s = ushr_64_64(declet, 6) & 1;
        long t = ushr_64_64(declet, 5) & 1;
        long u = ushr_64_64(declet, 4) & 1;
        long v = ushr_64_64(declet, 3) & 1;
        long w = ushr_64_64(declet, 2) & 1;
        long x = ushr_64_64(declet, 1) & 1;
        long y = declet & 1;

        long ns = s ^ 1;
        long nx = x ^ 1;
        long nv = v ^ 1;
        long nw = w ^ 1;
        long nt = t ^ 1;

        long a = (v & w) & (ns | t | nx);
        long b = p & (nv | nw | (s & (t ^ 1) & x));
        long c = q & (nv | nw | (s & (t ^ 1) & x));
        long d = r;

        long e = v & ((nw & x) | ((t ^ 1) & x) | (s & x));
        long f = (s & (nv | nx)) | (p & ns & t & v & w & x);
        long g = (t & (nv | nx)) | (q & ns & t & w);
        long h = u;

        long i = v & ((nw & nx) | (w & x & (s | t)));
        long j =
            (nv & w)
            | (s & v & nw & x)
            | (p & w & (nx | (ns & (t ^ 1))));
        long k = (nv & x) | (t & nw & x) | (q & v & w & (nx | (ns & nt)));
        long m = y;

        long d2 = (a << 3) | (b << 2) | (c << 1) | d;
        long d1 = (e << 3) | (f << 2) | (g << 1) | h;
        long d0 = (i << 3) | (j << 2) | (k << 1) | m;

        verify("", () -> d2 <= 9);
        verify("", () -> d1 <= 9);
        verify("", () -> d0 <= 9);

        return d2 * 100 + d1 * 10 + d0;
    }

    // Encode 0..999 into a 10-bit IEEE-754 DPD declet.
    public static long dpdEncodeDeclet(long n) {
        verify("", () -> ucmp_int_64x64(n, 999) <= 0);

        if (n == 0) {
            return 0;
        }

        // Reciprocal-multiply digit extraction for n <= 999.
        long q10 = ushr_64_64(n * 205, 11); // n / 10
        long q100 = ushr_64_64(n * 41, 12); // n / 100

        long d2 = q100;
        long d1 = q10 - (q100 * 10);
        long d0 = n - (q10 * 10);

        // BCD bits (MSB→LSB: 8,4,2,1)
        long a = ushr_64_64(d2, 3) & 1;
        long b = ushr_64_64(d2, 2) & 1;
        long c = ushr_64_64(d2, 1) & 1;
        long d = d2 & 1;

        long e = ushr_64_64(d1, 3) & 1;
        long f = ushr_64_64(d1, 2) & 1;
        long g = ushr_64_64(d1, 1) & 1;
        long h = d1 & 1;

        long i = ushr_64_64(d0, 3) & 1;
        long j = ushr_64_64(d0, 2) & 1;
        long k = ushr_64_64(d0, 1) & 1;
        long m = d0 & 1;

        long na = a ^ 1;
        long ne = e ^ 1;
        long ni = i ^ 1;

        long p = b | ((a & j) | ((a & f) & i));
        long q = c | ((a & k) | ((a & g) & i));
        long r = d;
        long s = (f & (na | ni)) | ((na & (e & j)) | (e & i));
        long t = g | ((na & (e & k)) | (a & i));
        long u = h;
        long v = a | (e | i);
        long w = a | ((e & i) | (ne & j));
        long x = e | ((a & i) | (na & k));
        long y = m;

        return (p << 9) | (q << 8) | (r << 7) | (s << 6)
            | (t << 5) | (u << 4) | (v << 3) | (w << 2)
            | (x << 1) | y;
    }

    // ----- Decimal128 convenience surface -----

    // Decode a Decimal128 from a 128-bit DPD-encoded value.
    public static Decimal128 d128_from_dpd128(U128 dpd) {
        return dpd128Decode(dpd.dw1, dpd.dw0);
    }

    // Encode this Decimal128 into a 128-bit DPD-encoded value.
    public static U128 d128_to_dpd128(Decimal128 x) {
        return dpd128Encode(x);
    }

    // ----- Decimal64 (DPD) decode -----

    // Decodes a `Decimal128` from a 64-bit DPD-encoded decimal64 value (IEEE 754-2019
    // Section 3.5.2). Every decimal64 value is a strict subset of decimal128, so this decode
    // is exact and lossless -- there is no rounding, no context, and no signaling. The
    // 16-digit coefficient (< 2^54) and 15-digit NaN payload each fit in a single
    // 64-bit word, so unlike `dpd128Decode` this is entirely single-word.
    //
    // The 50-bit trailing significand T holds 5 DPD declets (the low 15 digits); the
    // most significant digit d0 (0..9) comes from the combination field G. Declet
    // decoding is shared with `dpd128Decode` via `binFromDecletsUpTo7` /
    // `dpdDecodeDeclet`.
    //
    // The combination field decodes exactly as for decimal128, only narrower:
    // - G0-G1 != 11: Case A, leading significand digit 0-7
    // - G0-G3 != 1111: Case B, leading significand digit 8-9
    // - G0-G4 == 11110: Infinity
    // - G0-G4 == 11111: NaN (G5 indicates signaling)
    //
    // Non-canonical finite coefficients and NaN payloads cannot arise from DPD (every
    // declet decodes to 0..999), so d0 + 5 declets tops out at exactly 10^16 - 1;
    // canonicalization is handled by the Decimal128 factories.
    public static Decimal128 dpd64Decode(long dpd64) {
        // IEEE 754-2019 Table 3.6 Decimal64 interchange format parameters, p 23.
        int bias = 398;
        int w = 8; // exponent continuation width for decimal64
        int w5 = 13; // total combination field width
        int t = 50; // trailing significand width (5 declets)

        boolean sign = ushr_64_64(dpd64, 63) != 0;
        // combination field = top 13 bits below the sign
        int combination = ((int) ushr_64_64(dpd64, t)) & 0x1FFF;
        long coeffT = dpd64 & ((1L << t) - 1); // lower 50 bits: 5 declets

        // Low w bits of the biased exponent are always at the bottom of G
        int expContinuation = combination & 0xFF; // G5..G12

        long d0;
        int qExp;
        boolean isNaN = false;

        int top2 = combination >> (w5 - 2);
        int top4 = combination >> (w5 - 4);
        int top5 = combination >> (w5 - 5);

        if (top2 != 0b11) {
            // Case A: G0G1 is 00, 01, or 10 — leading digit 0..7
            int expMSB = top2;
            int biasedExponent = (expMSB << w) | expContinuation;
            qExp = biasedExponent - bias;
            // d0 = G2 G3 G4
            d0 = (combination >> w) & 0b111;
        } else if (top4 != 0b1111) {
            // Case B: G0G1 == 11, G2G3 != 11 — leading digit 8 or 9
            int expMSB = (combination >> (w5 - 4)) & 0b11;
            int biasedExponent = (expMSB << w) | expContinuation;
            qExp = biasedExponent - bias;
            // d0 = 8 + G4
            d0 = 8 + ((combination >> w) & 0b1);
        } else if (top5 == 0b11110) {
            // Infinity
            return d128_infinity(sign);
        } else {
            // top5 == 0b11111 — NaN
            verify("", () -> top5 == 0b11111);
            isNaN = true;
            d0 = 0;
            qExp = 0;
        }

        // Fold d0 into the 6th declet slot: dpdDecodeDeclet(d) == d for one digit
        // 0..9, so binFromDecletsUpTo7 folds it in at multiplier 10^15 — the same
        // trick dpd128Decode uses for ITS leading digit. For NaN, d0 = 0 and
        // coeffT alone is the raw payload. Everything fits one long (upper word 0).
        long coeff = binFromDecletsUpTo7((d0 << 50) | coeffT);

        if (isNaN) {
            boolean isSignaling = ((combination >> (w5 - 6)) & 1) != 0; // bit 7 = G5
            return d128_nan_64x64(sign, isSignaling, coeff, 0);
        }
        if (coeff == 0) {
            return d128_zero(sign, qExp);
        }
        return decimalFNZ_64x64(sign, qExp, coeff, 0);
    }

    // Decode a `Decimal128` from a 64-bit DPD-encoded decimal64 value, its bit pattern
    // taken as one 64-bit word, mirroring the seam of `d128_from_bid64`.
    public static Decimal128 d128_from_dpd64(long dpd64) {
        return dpd64Decode(dpd64);
    }
}
