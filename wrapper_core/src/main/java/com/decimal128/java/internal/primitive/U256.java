// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.primitive;

import java.util.ArrayList;
import static com.decimal128.java.internal.primitive.U128Arith.or_128_128x128;
import static com.decimal128.java.internal.primitive.U128Arith.shl_128_128;
import static com.decimal128.java.internal.primitive.U128Arith.shr_128_128;
import static com.decimal128.java.internal.primitive.Verify.verify;

// U256 -- a pure 256-bit arithmetic magnitude (PrimitiveLayer.md Section 4.2): four
// signed long dwords, dw0 least significant (D23/D28). The field list (names, types,
// order) is the uniform cross-platform surface.
//
// In Java: an immutable final class, value-returned (P5; see U128). There is no native
// 128-bit type, so the four limbs are physically real and arithmetic is synthesized from
// them (see U256AddSub / U256Mul). from / toString are platform-local parse/print
// conveniences (PrimitiveLayer.md Section 3.4), as Swift's U256.from / description.
public value class U256 {

    public static final U256 ZERO = new U256(0L, 0L, 0L, 0L);
    public static final U256 ONE = new U256(1L, 0L, 0L, 0L);

    public final long dw0;
    public final long dw1;
    public final long dw2;
    public final long dw3;

    public U256(long dw0, long dw1, long dw2, long dw3) {
        this.dw0 = dw0;
        this.dw1 = dw1;
        this.dw2 = dw2;
        this.dw3 = dw3;
    }

    // Parses an unsigned decimal string (underscores allowed, leading zeros
    // stripped), accumulating 19-digit chunks. Up to 77 significant digits;
    // anything else is impossible.
    public static U256 from(String str) {
        long r0 = 0L;
        long r1 = 0L;
        long r2 = 0L;
        long r3 = 0L;
        long acc = 0L;
        int accCount = 0;
        int totalSig = 0;
        boolean seenNonZero = false;

        int n = str.length();
        int i = 0;
        while (i < n) {
            char ch = str.charAt(i);
            i += 1;
            if (ch == '_') {
                continue;
            }
            if (ch < '0' || ch > '9') {
                throw Verify.impossible("U256.from: invalid character");
            }
            long digit = ch - '0';
            if (!seenNonZero) {
                if (digit == 0) {
                    continue;
                }
                seenNonZero = true;
            }
            totalSig += 1;
            if (totalSig > 77) {
                throw Verify.impossible("U256.from: more than 77 significant digits");
            }
            acc = acc * 10L + digit;
            accCount += 1;
            if (accCount == 19) {
                U256 t = MulPow10.fusedMulPow10Add_256_256x64(r0, r1, r2, r3, 19, acc);
                r0 = t.dw0;
                r1 = t.dw1;
                r2 = t.dw2;
                r3 = t.dw3;
                acc = 0L;
                accCount = 0;
            }
        }
        if (accCount > 0) {
            U256 t = MulPow10.fusedMulPow10Add_256_256x64(r0, r1, r2, r3, accCount, acc);
            r0 = t.dw0;
            r1 = t.dw1;
            r2 = t.dw2;
            r3 = t.dw3;
        }
        return new U256(r0, r1, r2, r3);
    }

    // Decimal rendering: extract 19-digit chunks from the low end (10^19 fits
    // a dword, so the simple-division entry does a hardware-shaped divide),
    // then assemble most-significant first.
    @Override
    public String toString() {
        int digitCount = CalcBitLenDigitLen.digitLen_int_256(dw0, dw1, dw2, dw3);
        if (digitCount == 0) {
            return "0";
        }
        long chunkDivisor = 0x8AC7230489E80000L; // 10^19
        long c0 = dw0;
        long c1 = dw1;
        long c2 = dw2;
        long c3 = dw3;
        ArrayList<String> chunks = new ArrayList<>(); // low chunk first
        while (digitCount > 19) {
            Quot256Rem64 qr = U256DivRem64.divRem_q256r64_256x64(c0, c1, c2, c3, chunkDivisor);
            chunks.add(Long.toUnsignedString(qr.remDw0));
            c0 = qr.quotDw0;
            c1 = qr.quotDw1;
            c2 = qr.quotDw2;
            c3 = qr.quotDw3;
            digitCount -= 19;
        }
        StringBuilder sb = new StringBuilder(Long.toUnsignedString(c0)); // most-significant
        int j = chunks.size() - 1;
        while (j >= 0) {
            String cs = chunks.get(j);
            int pad = cs.length();
            while (pad < 19) {
                sb.append('0');
                pad += 1;
            }
            sb.append(cs);
            j -= 1;
        }
        return sb.toString();
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof U256)) {
            return false;
        }
        U256 v = (U256) o;
        return dw0 == v.dw0 && dw1 == v.dw1 && dw2 == v.dw2 && dw3 == v.dw3;
    }

    @Override
    public int hashCode() {
        long h = dw0 ^ (dw1 * 31L) ^ (dw2 * 131L) ^ (dw3 * 1311L);
        return (int) (h ^ (h >>> 32));
    }

    /// Returns `x` shifted left by exactly 1 bit.
    public static U256 shl1_256_256(long xDw0, long xDw1, long xDw2, long xDw3) {
        U128 hiSh = shl_128_128(xDw2, xDw3, 1);
        U128 loTop = shr_128_128(xDw0, xDw1, 127);
        U128 newHi = or_128_128x128(hiSh.dw0, hiSh.dw1, loTop.dw0, loTop.dw1);
        U128 newLo = shl_128_128(xDw0, xDw1, 1);
        return new U256(newLo.dw0, newLo.dw1, newHi.dw0, newHi.dw1);
    }

    /// Returns `x` shifted right by exactly 1 bit.
    /// The bottom bit of `hi` flows into the top bit of the new `lo`.
    public static U256 shr1_256_256(long xDw0, long xDw1, long xDw2, long xDw3) {
        U128 loSh = shr_128_128(xDw0, xDw1, 1);
        U128 hiBot = shl_128_128(xDw2, xDw3, 127);
        U128 newLo = or_128_128x128(loSh.dw0, loSh.dw1, hiBot.dw0, hiBot.dw1);
        U128 newHi = shr_128_128(xDw2, xDw3, 1);
        return new U256(newLo.dw0, newLo.dw1, newHi.dw0, newHi.dw1);
    }

    /// Returns `x` shifted right by `n` bits; `n` in `0..<256`.
    public static U256 shr_256_256(long xDw0, long xDw1, long xDw2, long xDw3, int n) {
        verify("", () -> n >= 0 && n < 256);
        if (n == 0) {
            return new U256(xDw0, xDw1, xDw2, xDw3);
        }
        if (n < 128) {
            // newLo = (lo >> n) | (hi << (128 - n)); newHi = hi >> n
            U128 loSh = shr_128_128(xDw0, xDw1, n);
            U128 hiUp = shl_128_128(xDw2, xDw3, 128 - n);
            U128 newLo = or_128_128x128(loSh.dw0, loSh.dw1, hiUp.dw0, hiUp.dw1);
            U128 newHi = shr_128_128(xDw2, xDw3, n);
            return new U256(newLo.dw0, newLo.dw1, newHi.dw0, newHi.dw1);
        }
        // 128 <= n < 256: result fits in the low half.
        U128 newLo = shr_128_128(xDw2, xDw3, n - 128);
        return new U256(newLo.dw0, newLo.dw1, 0L, 0L);
    }
}
