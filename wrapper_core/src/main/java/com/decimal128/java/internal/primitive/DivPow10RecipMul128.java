// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.primitive;

import static com.decimal128.java.internal.primitive.Residue.RESIDUE_EXACT;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_GT_HALF;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_HALF;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_LT_HALF;
import static com.decimal128.java.internal.primitive.U128Arith.cmp_int_128x128;
import static com.decimal128.java.internal.primitive.U128Arith.shr_128_128;
import static com.decimal128.java.internal.primitive.U256Mul.mul_256_128x128;
import static com.decimal128.java.internal.primitive.Verify.impossible;

// Single reciprocal-multiply kernel for x / 10^pow10 (128-bit dividend), pow10 1..38,
// returning the quotient and a classified residue: one 128x128->256 multiply plus a
// shift, uniform across the whole range. Backs the Core divPow10 dispatch for
// pow10 >= 2 (pow10 == 1 keeps the divide-by-10 magic). M = ceil(2^S / 5^k) with
// S = S128 + 128: multiplying the 2^(k-1)-stripped dividend by M and shifting right by
// S yields 2*(x / 10^k) -- stripping one bit short of 2^k deliberately keeps the
// half-ulp bit as the LSB. Both tables are 1-based (index 0 unused).
//
// In Java: the JVM has no native 128-bit type, so M is the flat long[] form of the
// native-128 table (lo at [p<<1], hi at [p<<1|1]); D44.
public final class DivPow10RecipMul128 {

    private DivPow10RecipMul128() {
    }

    private static final long[] RMP10_128_M = {
        0x0000000000000000L, 0x0000000000000000L, // index 0 unused
        0xCCCCCCCCCCCCCCCDL, 0xCCCCCCCCCCCCCCCCL, // 1/5^1
        0x8F5C28F5C28F5C29L, 0x28F5C28F5C28F5C2L, // 1/5^2
        0xB22D0E5604189375L, 0x4189374BC6A7EF9DL, // 1/5^3
        0xF4F0D844D013A92BL, 0x346DC5D63886594AL, // 1/5^4
        0x61F9F01B866E43ABL, 0x14F8B588E368F084L, // 1/5^5
        0xAD31FCD24E160D89L, 0x0431BDE82D7B634DL, // 1/5^6
        0x787A6520EC08D237L, 0x01AD7F29ABCAF485L, // 1/5^7
        0xF9FB841A566D74F9L, 0x015798EE2308C39DL, // 1/5^8
        0x2E62D01511F12A61L, 0x0112E0BE826D694BL, // 1/5^9
        0xDF5AB9A2072D4427L, 0x006DF37F675EF6EAL, // 1/5^10
        0x5FDEF1ED34A2A73BL, 0x0015FD7FE1796495L, // 1/5^11
        0x197F27F0F6E885C9L, 0x00119799812DEA11L, // 1/5^12
        0xE132865A5F206B07L, 0x000E12E13424BB40L, // 1/5^13
        0xC07A9C24260CF79DL, 0x0005A126E1A84AE6L, // 1/5^14
        0x66C87CE9B80A5FB1L, 0x000480EBE7B9D585L, // 1/5^15
        0xF0ADA6175F343CC5L, 0x0000734ACA5F6226L, // 1/5^16
        0xB44909BEFEB9FAD5L, 0x0000B877AA3236A4L, // 1/5^17
        0x5741CEBFCC8B9891L, 0x000024E4BBA3A487L, // 1/5^18
        0xB0D29598F4F1E837L, 0x0000760F253EDB4AL, // 1/5^19
        0x446BAA23D2EC729BL, 0x000002F394219248L, // 1/5^20
        0xA7BEED3F6FC16EBDL, 0x00000971DA05074DL, // 1/5^21
        0xB9658A9926345897L, 0x0000078E480405D7L, // 1/5^22
        0x4A289DD6DC14F03DL, 0x00000305B6680256L, // 1/5^23
        0xEA76A58924D52CE5L, 0x000001357C299A88L, // 1/5^24
        0xFBB1544EA0F76F61L, 0x0000003DE5A1EBB4L, // 1/5^25
        0x962776A54D92BF81L, 0x000000318481895DL, // 1/5^26
        0x1E07E48775EA264DL, 0x00000009E74D1B79L, // 1/5^27
        0x1806506C5E54EB71L, 0x00000007EC3DAF94L, // 1/5^28
        0xACD1D9F04B7722C1L, 0x000000065697BFA9L, // 1/5^29
        0xE14FC31A1258379BL, 0x0000000A2425FF75L, // 1/5^30
        0x5A1FE7A407567CA5L, 0x000000040E759962L, // 1/5^31
        0xA29CCA5D33EF0C77L, 0x0000000067D88F56L, // 1/5^32
        0xD0FADD61ECB1AD8BL, 0x00000000A6274BBDL, // 1/5^33
        0xF69892AD2F56BC4FL, 0x00000000213B0F25L, // 1/5^34
        0xF87A0EF0F2ABC9D9L, 0x000000001A95A5B7L, // 1/5^35
        0x5A5CE4B4B77942F5L, 0x000000002A890926L, // 1/5^36
        0x8A8B8EAEAFCA1AC9L, 0x0000000011039D42L, // 1/5^37
        0xB54F1C89565B9EF5L, 0x0000000003671F73L, // 1/5^38
    };

    private static final int[] RMP10_128_S128 = {
        0, 2, 2, 5, 7, 8, 8, 9, 11, 13, 14, 14, 16, 18, 19, 21, 20, 23, 23, 27, 24, 28, 30, 31, 32,
        32, 34, 34, 36, 38, 41, 42, 41, 44, 44, 46, 49, 50, 50,
    };

    // Dword accessors over the RMP10_128_M table; dw0/dw1 are the low/high 64 bits
    // of the 5^k reciprocal M. Mirrors rmp10_256_dw*.
    private static long rmp10_128_dw0(int k) {
        // Storage: M = ceil(2^S/5^k), interleaved at RMP10_128_M[(k<<1)+0..1]. The
        // kernel range-guards k (1..38), so no BCE mask.
        return RMP10_128_M[k << 1];
    }

    private static long rmp10_128_dw1(int k) {
        return RMP10_128_M[(k << 1) | 1];
    }

    // Single reciprocal-multiply kernel for x / 10^pow10 (128-bit dividend), pow10
    // 1..38, returning the quotient and the classified residue. One 128*128->256
    // multiply plus a shift, uniform across the whole range. Backs Core's divPow10
    // dispatch for pow10 >= 2 (pow10 == 1 keeps the divide-by-10 magic).
    public static Quot128Residue divPow10_q128res_128_recipmul(long xDw0, long xDw1, int pow10) {
        if (pow10 > 0 && pow10 <= 38) {
            int k = pow10;
            long mLo = rmp10_128_dw0(pow10);
            long mHi = rmp10_128_dw1(pow10);
            int s128 = RMP10_128_S128[pow10]; // = S - 128

            // Strip k-1 low bits (the 2^(k-1) factor of 10^k); track as sticky.
            // k-1 <= 37 < 64, so the stripped bits live entirely in the low dword.
            U128 dividendAlfa = shr_128_128(xDw0, xDw1, k - 1);
            long alfaMask = (1L << (k - 1)) - 1L;
            boolean stickyAlfa = (xDw0 & alfaMask) != 0L;

            // 256-bit product of the stripped dividend by the 5^k reciprocal.
            // p.high = (dw2, dw3), p.low = (dw0, dw1).
            U256 p = mul_256_128x128(dividendAlfa.dw0, dividendAlfa.dw1, mLo, mHi);

            // quotPlusRound = prod >> S = p.high >> S128; q = >> 1; round = LSB.
            U128 quotPlusRound = shr_128_128(p.dw2, p.dw3, s128);
            U128 q = shr_128_128(quotPlusRound.dw0, quotPlusRound.dw1, 1);
            boolean roundBit = (quotPlusRound.dw0 & 1L) != 0L;

            // stickyBeta = (prod mod 2^S) >= M, without a 256-bit compare.
            // S128 <= 50 < 64, so highFrac lives in the low dword of p.high.
            long highFrac = p.dw2 & ((1L << s128) - 1L);
            boolean stickyBeta = (highFrac != 0L) || (cmp_int_128x128(p.dw0, p.dw1, mLo, mHi) >= 0);

            boolean sticky = stickyAlfa || stickyBeta;

            int residue;
            if (roundBit && sticky) {
                residue = RESIDUE_GT_HALF;
            } else if (roundBit) {
                residue = RESIDUE_HALF;
            } else if (sticky) {
                residue = RESIDUE_LT_HALF;
            } else {
                residue = RESIDUE_EXACT;
            }

            return new Quot128Residue(q.dw0, q.dw1, residue);
        }
        throw impossible("why am I here?");
    }
}
