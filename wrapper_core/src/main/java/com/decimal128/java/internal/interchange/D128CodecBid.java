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
import static com.decimal128.java.internal.primitive.Tier0.ucmp_int_64x64;
import static com.decimal128.java.internal.primitive.Tier0.ushr_64_64;
import static com.decimal128.java.internal.primitive.U128Arith.fromLoHi_128_64x64;
import static com.decimal128.java.internal.primitive.U128Arith.isZero_bool_128;
import static com.decimal128.java.internal.primitive.Verify.verify;

import com.decimal128.java.internal.primitive.U128;

/*
BID (Binary Integer Decimal) encode/decode for decimal128, plus a decimal64-BID
decode (d128_from_bid64).

Unlike DPD, BID stores the coefficient as a plain
binary integer in the trailing significand T, with the top 3 coefficient
bits encoded in the G combination field. There is no declet encoding.

128-bit BID layout (IEEE 754-2019 Section 3.5.2):
  bit 127:    sign
  bits 126..110: 17-bit G combination field (encodes biased exponent + top
                 3 bits of coefficient, or non-finite tag)
  bits 109..0:  110-bit trailing significand T

Combination field encoding:
  G[0:1]  = 00,01,10        Case A: exponent MSBs in G[0:9], MSD bits in G[10:12]
  G[0:3]  = 1100,1101,1110  Case B: exponent MSBs in G[2:11], MSD bits = 100<G12>
  G[0:4]  = 11110           Infinity
  G[0:4]  = 11111           NaN (G[5] = signaling flag)
*/
public final class D128CodecBid {

    private D128CodecBid() {
    }

    private static final int QTINY_NEG_6176 = -6176;
    private static final int QMAX_6111 = 6111;

    // 10^34 - 1 split into hi/lo 64-bit halves (34 nines).
    private static final long COEFF_MAX_HI = 0x0001_ED09_BEAD_87C0L;
    private static final long COEFF_MAX_LO = 0x378D_8E63_FFFF_FFFFL;

    // 10^33 - 1 split into hi/lo 64-bit halves (33 nines).
    private static final long PAYLOAD_MAX_HI = 0x0000_314D_C644_8D93L;
    private static final long PAYLOAD_MAX_LO = 0x38C1_5B09_FFFF_FFFFL;

    // 10^16 - 1 (16 nines) — decimal64 canonical coefficient maximum. Fits one long.
    private static final long COEFF64_MAX = 9_999_999_999_999_999L;
    // 10^15 - 1 (15 nines) — decimal64 canonical NaN payload maximum. Fits one long.
    private static final long PAYLOAD64_MAX = 999_999_999_999_999L;

    // ----- Encode -----

    // Encodes a Decimal128 value into its 128-bit BID representation. The high 64 bits
    // hold the sign, 17-bit combination field G, and upper 46 bits of the
    // 110-bit trailing significand T. The low 64 bits hold the lower 64 bits of T.
    public static U128 bid128Encode(Decimal128 d) {
        // Pick the source coefficient based on classification:
        //   finite -> d128_u128(d) (raw 113-bit binary coefficient, < 10^34)
        //   NaN    -> d128_nanPayload(d) (raw 110-bit payload, < 10^33)
        //   Inf    -> 0 (no coefficient bits in T)
        U128 coeff;
        if (d128_isFinite(d)) {
            coeff = d128_u128(d);
        } else if (d128_isNaN(d)) {
            coeff = d128_nanPayload(d);
        } else {
            verify("", () -> d128_isInfinite(d));
            coeff = new U128(0, 0);
        }

        // Extract the top 3 bits of the coefficient (bits 109..107) and the
        // lower 110 bits separately. For BID, those top 3 bits live inside G,
        // and the remaining 110 form T.
        long coeffHi64 = coeff.dw1; // upper 64 bits of the 128-bit coeff container
        int mostSigBits3 = ((int) ushr_64_64(coeffHi64, 110 - 64)) & 0x07;

        long signCombo = encodeSignAndGCombinationFieldBid128(d, mostSigBits3);

        // Upper 46 bits of T live in dw1 (below bit 46).
        long significandHi46 = coeffHi64 & ((1L << (110 - 64)) - 1);
        long bidHi = signCombo | significandHi46;
        long bidLo = coeff.dw0;

        return fromLoHi_128_64x64(bidLo, bidHi);
    }

    // Encodes the BID-128 sign bit and 17-bit G combination field, returning them
    // positioned in the upper 18 bits of an `long` (sign in bit 63, G in bits 62..46).
    //
    // For finite values, G encodes the biased exponent (14 bits) shifted left by 3
    // and OR'd with the top 3 coefficient bits.
    // For Infinity / NaN, G uses the reserved patterns.
    private static long encodeSignAndGCombinationFieldBid128(Decimal128 d, int mostSigBits3) {
        long signBitLong = (long) d128_signBit(d) << 63;
        int gCombinationField;

        if (d128_isFinite(d)) {
            int qExp = d128_qExp(d);
            verify("", () -> qExp >= QTINY_NEG_6176 && qExp <= QMAX_6111);
            int biasedQExp = qExp - QTINY_NEG_6176; // bias is 6176; QTINY is -6176
            // The biased exponent must fit in 14 bits; the top 2 bits cannot be
            // 11 (that pattern is reserved for non-finite tags).
            verify("", () -> (biasedQExp & 0x3000) != 0x3000);
            gCombinationField = (biasedQExp << 3) | mostSigBits3;
        } else if (d128_isInfinite(d)) {
            // G[0:4] = 11110
            gCombinationField = 0b11110 << 12;
        } else {
            verify("", () -> d128_isNaN(d));
            if (d128_isSignaling(d)) {
                // G[0:5] = 111111
                gCombinationField = 0b111111 << 11;
            } else {
                // G[0:5] = 111110
                gCombinationField = 0b111110 << 11;
            }
        }

        return signBitLong | ((long) gCombinationField << 46);
    }

    // ----- Decode -----

    // Decodes a `Decimal128` from its 128-bit BID encoding (IEEE 754-2019 Section 3.5.2).
    //
    // Combination field decoding:
    // G[0:1] = 00,01,10        -- Case A: biased exponent E in G[0:9],
    // coefficient MSD bits in G[10:12]
    // G[0:3] = 1100,1101,1110  -- Case B: biased exponent E in G[2:11],
    // coefficient prefix = 100<G12>
    // G[0:4] = 11110           -- Infinity (lower bits discarded)
    // G[0:4] = 11111           -- NaN; G[5] selects signaling vs quiet,
    // T is the payload
    //
    // Non-canonical finite coefficients (those exceeding 10^34 - 1) are treated as
    // zero per the IEEE specification. Non-canonical NaN payloads (>= 10^33) are
    // zeroed by `Decimal128.nan`.
    public static Decimal128 bid128Decode(long bidHi, long bidLo) {
        // IEEE 754-2019 Table 3.6 Decimal128 interchange format parameters, p 23
        int bias = 6176;
        int w5 = 17; // combination field width
        int t = 110; // trailing significand width

        boolean sign = ushr_64_64(bidHi, 63) != 0;
        int combination = ((int) ushr_64_64(bidHi, t - 64)) & 0x1FFFF;
        long coeffTHi = bidHi & ((1L << (t - 64)) - 1); // lower 46 bits of bidHi

        int top2 = combination >> (w5 - 2);
        int top4 = combination >> (w5 - 4);
        int top5 = combination >> (w5 - 5);

        long coeffHiPrefix;
        int qExp;

        if (top2 != 0b11) {
            // Case A: biased exponent in top 14 bits of G, coefficient prefix
            // in low 3 bits of G.
            int biasedExponentE = combination >> 3;
            qExp = biasedExponentE - bias;
            coeffHiPrefix = combination & 0x07;
        } else if (top4 != 0b1111) {
            // Case B: biased exponent in middle 14 bits of G, coefficient prefix
            // = 8 + low bit of G. IEEE 754-2019 §3.5.2 c) 2) ii)
            int biasedExponentE = (combination >> 1) & ((1 << 14) - 1);
            qExp = biasedExponentE - bias;
            coeffHiPrefix = 8 + (combination & 1);
        } else if (top5 == 0b11110) {
            // Infinity: lower bits ignored.
            return d128_infinity(sign);
        } else {
            verify("", () -> top5 == 0b11111);
            // NaN: T is the 110-bit payload (top 46 bits in coeffTHi, low 64 in
            // bidLo). Payloads that exceed 10^33 − 1 are canonicalized to zero
            // by the d128_nan_64x64 factory.
            boolean isSignaling = ((combination >> (w5 - 6)) & 1) != 0;
            // Payload limbs are bidLo (low 64) and coeffTHi (high 46).
            long payloadCanonLo;
            long payloadCanonHi;
            if (ucmp_int_64x64(coeffTHi, PAYLOAD_MAX_HI) > 0
                || (coeffTHi == PAYLOAD_MAX_HI && ucmp_int_64x64(bidLo, PAYLOAD_MAX_LO) > 0)) {
                payloadCanonLo = 0;
                payloadCanonHi = 0;
            } else {
                payloadCanonLo = bidLo;
                payloadCanonHi = coeffTHi;
            }
            return d128_nan_64x64(sign, isSignaling, payloadCanonLo, payloadCanonHi);
        }

        // Finite: assemble the 113-bit coefficient from the prefix and T.
        long dw1Bits = (coeffHiPrefix << (t - 64)) | coeffTHi;
        long dw0Bits = bidLo;

        // Non-canonical finite coefficient (> 10^34 - 1) is treated as zero per
        // IEEE 754-2019 §3.5.2 p 21.
        if (isZero_bool_128(dw0Bits, dw1Bits)
            || ucmp_int_64x64(dw1Bits, COEFF_MAX_HI) > 0
            || (dw1Bits == COEFF_MAX_HI && ucmp_int_64x64(dw0Bits, COEFF_MAX_LO) > 0)) {
            return d128_zero(sign, qExp);
        }
        return decimalFNZ_64x64(sign, qExp, dw0Bits, dw1Bits);
    }

    // ----- Decimal128 convenience surface -----

    // Decode a Decimal128 from a 128-bit BID-encoded value.
    public static Decimal128 d128_from_bid128(U128 bid) {
        return bid128Decode(bid.dw1, bid.dw0);
    }

    // Encode this Decimal128 into a 128-bit BID-encoded value.
    public static U128 d128_to_bid128(Decimal128 x) {
        return bid128Encode(x);
    }

    // ----- Decimal64 (BID) decode -----

    // Decodes a `Decimal128` from a 64-bit BID-encoded decimal64 value (IEEE 754-2019
    // Section 3.5.2). Every decimal64 value is a strict subset of decimal128, so this decode
    // is exact and lossless -- there is no rounding, no context, and no signaling. The
    // coefficient (<= 16 digits, < 2^54) and NaN payload (<= 15 digits) each fit in a
    // single 64-bit word, so unlike `bid128Decode` this is entirely single-word.
    //
    // Non-canonical finite coefficients (those exceeding 10^16 - 1) are treated as
    // zero per the IEEE specification. Non-canonical NaN payloads (>= 10^15) are
    // canonicalized to zero.
    public static Decimal128 bid64Decode(long bid64) {
        // IEEE 754-2019 Table 3.6 Decimal64 interchange format parameters, p 23.
        int bias = 398;
        int w5 = 13; // combination field width
        int t = 50; // trailing significand width

        boolean sign = ushr_64_64(bid64, 63) != 0;
        int combination = ((int) ushr_64_64(bid64, t)) & 0x1FFF;
        long coeffT = bid64 & ((1L << t) - 1); // lower 50 bits of T

        int top2 = combination >> (w5 - 2);
        int top4 = combination >> (w5 - 4);
        int top5 = combination >> (w5 - 5);

        long coeffPrefix;
        int qExp;

        if (top2 != 0b11) {
            // Case A: biased exponent in top 10 bits of G, coefficient prefix
            // in low 3 bits of G.
            int biasedExponentE = combination >> 3;
            qExp = biasedExponentE - bias;
            coeffPrefix = combination & 0x07;
        } else if (top4 != 0b1111) {
            // Case B: biased exponent in middle 10 bits of G, coefficient prefix
            // = 8 + low bit of G. IEEE 754-2019 §3.5.2 c) 2) ii)
            int biasedExponentE = (combination >> 1) & ((1 << 10) - 1);
            qExp = biasedExponentE - bias;
            coeffPrefix = 8 + (combination & 1);
        } else if (top5 == 0b11110) {
            // Infinity: lower bits ignored.
            return d128_infinity(sign);
        } else {
            verify("", () -> top5 == 0b11111);
            // NaN: T is the 50-bit payload. Payloads exceeding 10^15 − 1 are
            // canonicalized to zero by the d128_nan_64x64 factory.
            boolean isSignaling = ((combination >> (w5 - 6)) & 1) != 0;
            long payloadCanon;
            if (ucmp_int_64x64(coeffT, PAYLOAD64_MAX) > 0) {
                payloadCanon = 0;
            } else {
                payloadCanon = coeffT;
            }
            return d128_nan_64x64(sign, isSignaling, payloadCanon, 0);
        }

        // Finite: coefficient = prefix (bits 53..50) | T; fits one long, upper word 0.
        long coeff = (coeffPrefix << t) | coeffT;

        // Non-canonical finite coefficient (> 10^16 - 1) is treated as zero.
        if (coeff == 0 || ucmp_int_64x64(coeff, COEFF64_MAX) > 0) {
            return d128_zero(sign, qExp);
        }
        return decimalFNZ_64x64(sign, qExp, coeff, 0);
    }

    // Decode a `Decimal128` from a 64-bit BID-encoded decimal64 value, its bit pattern
    // taken as one 64-bit word, mirroring the seam of `d128_from_bid128`.
    public static Decimal128 d128_from_bid64(long bid64) {
        return bid64Decode(bid64);
    }
}
