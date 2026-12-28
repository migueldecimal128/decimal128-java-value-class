// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core;

import com.decimal128.java.Decimal128;

import static com.decimal128.java.Decimal128.d128_hi49;
import static com.decimal128.java.Decimal128.d128_isFinite;
import static com.decimal128.java.Decimal128.d128_isNaN;
import static com.decimal128.java.Decimal128.d128_qExp;
import static com.decimal128.java.Decimal128.d128_signBit;
import static com.decimal128.java.Decimal128.d128_ubdLo64;
import static com.decimal128.java.internal.core.HashKey.HASHKEY_NAN;
import static com.decimal128.java.internal.core.HashKey.HASHKEY_POS;
import static com.decimal128.java.internal.core.HashKey.HASHKEY_POS_INF;
import static com.decimal128.java.internal.primitive.U128Strip.strip_s128sc_128;
import static com.decimal128.java.internal.primitive.Verify.verify;

import com.decimal128.java.internal.primitive.Stripped128StripCount;

// hashKey, a non-computational operation: the canonical hash key of a value
// (WrapperLayer.md Section 4.2). Two values have equal keys exactly when they
// compare equal under IEEE ==, or are both NaN. A hash is built over the key,
// never over the stored words.
public final class D128HashKey {

    private D128HashKey() {
    }

    // 5^-1 mod 2^64: n * INV5_64 mod 2^64 maps the multiples of 5 below 2^64 onto
    // [0, MAX_QUOT5_64] and nothing else there.
    private static final long INV5_64 = 0xCCCC_CCCC_CCCC_CCCDL;

    // floor((2^64-1)/5).
    private static final long MAX_QUOT5_64 = 0x3333_3333_3333_3333L;

    // floor((2^64-1)/10).
    private static final long MAX_QUOT10_64 = 0x1999_9999_9999_9999L;

    // Returns the canonical hash key of `x`: equal keys exactly when
    // `d128_isEqual(x, y)`, or both are NaN.
    //
    // Most coefficients end in a non-zero digit and are their own key, which one
    // modular-inverse divisibility test settles. A one-word coefficient `c` is a
    // multiple of 10 iff rotr(c * 5^-1 mod 2^64, 1) <= floor((2^64-1)/10): the rotate
    // moves bit 0 to bit 63, so an odd `c` fails the compare. A two-word coefficient
    // hi*2^64 + lo is = lo + hi + carry (mod 5), since 2^64 = 1 (mod 5) and a carry
    // out of lo + hi is 2^64 again; it is a multiple of 10 iff lo is even and that
    // sum is a multiple of 5. A multiple of 10 is stripped by
    // `u64StripAllTrailingZeroDigits` (one word) or `strip_s128sc_128` (two words).
    public static HashKey d128_hashKey(Decimal128 x) {
        // The compares are unsigned (Long.compareUnsigned).
        if (!d128_isFinite(x)) {
            if (d128_isNaN(x)) {
                return new HashKey(0, 0, 0, HASHKEY_NAN);
            }
            return new HashKey(0, 0, 0, HASHKEY_POS_INF + d128_signBit(x));
        }
        long cDw0 = d128_ubdLo64(x);
        long cDw1 = d128_hi49(x);
        if ((cDw0 | cDw1) == 0) {
            return new HashKey(0, 0, 0, HASHKEY_POS);
        }
        int tag = d128_signBit(x);
        int exp = d128_qExp(x);
        if (cDw1 == 0) {
            long q = cDw0 * INV5_64;
            if (Long.compareUnsigned((q >>> 1) | (q << 63), MAX_QUOT10_64) > 0) {
                return new HashKey(cDw0, 0, exp, tag);
            }
            return u64StripAllTrailingZeroDigits(cDw0, exp, tag);
        }
        // Both tests are folded into one bit so the common exit takes no branch on
        // the parity of the coefficient.
        long sum = cDw0 + cDw1;
        long carry = (Long.compareUnsigned(sum, cDw0) < 0) ? 1 : 0;
        long notMul5 = (Long.compareUnsigned((sum + carry) * INV5_64, MAX_QUOT5_64) > 0) ? 1 : 0;
        if ((notMul5 | (cDw0 & 1)) != 0) {
            return new HashKey(cDw0, cDw1, exp, tag);
        }
        Stripped128StripCount ss = strip_s128sc_128(cDw0, cDw1, 33);
        return new HashKey(ss.strippedDw0, ss.strippedDw1, exp + ss.stripCount, tag);
    }

    // The key of a one-word coefficient `c0`, a non-zero multiple of 10: every
    // trailing zero digit removed and `exp` raised by the count. The first division
    // by 10 is unsigned (`c0` may be 2^63 or more); its quotient is below 2^61, so
    // at most 18 zeros remain, and exact tests at 10^16, 10^8, 10^4, 10^2 and 10,
    // each taken when it divides, remove any such count. Every divisor is a
    // constant, so each test is a multiplication.
    //
    // In Java: the key is built here, since a method returns one value.
    static HashKey u64StripAllTrailingZeroDigits(long c0, int exp, int tag) {
        verify("", () -> (c0 != 0) && (Long.remainderUnsigned(c0, 10) == 0));
        long c = Long.divideUnsigned(c0, 10);
        int count = 1;
        if ((c % 10_000_000_000_000_000L) == 0) {
            c = c / 10_000_000_000_000_000L;
            count += 16;
        }
        if ((c % 100_000_000L) == 0) {
            c = c / 100_000_000L;
            count += 8;
        }
        if ((c % 10_000L) == 0) {
            c = c / 10_000L;
            count += 4;
        }
        if ((c % 100L) == 0) {
            c = c / 100L;
            count += 2;
        }
        if ((c % 10L) == 0) {
            c = c / 10L;
            count += 1;
        }
        return new HashKey(c, 0, exp + count, tag);
    }

    // Returns a 64-bit hash of `x` consistent with IEEE equality: equal hashes when
    // `d128_isEqual(x, y)`, and one hash for every NaN. It is a fixed function of
    // the value: the four fields of `d128_hashKey(x)` mixed by the murmur3 64-bit
    // finalizer, the same function as decimal128-c's `d128_hash64`.
    public static long d128_hash64(Decimal128 x) {
        HashKey k = d128_hashKey(x);
        long expTag = ((long) k.exp << 32) | (k.tag & 0xFFFF_FFFFL);
        long h = fmix64(k.coeffDw0);
        h = fmix64(h ^ k.coeffDw1);
        return fmix64(h ^ expTag);
    }

    // The murmur3 64-bit finalizer: every input bit affects every output bit.
    private static long fmix64(long h) {
        h ^= h >>> 33;
        h *= 0xFF51_AFD7_ED55_8CCDL;
        h ^= h >>> 33;
        h *= 0xC4CE_B9FE_1A85_EC53L;
        h ^= h >>> 33;
        return h;
    }
}
