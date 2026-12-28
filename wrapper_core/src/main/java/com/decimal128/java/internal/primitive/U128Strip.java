// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.primitive;

import static com.decimal128.java.internal.primitive.DivPow10Barrett.divPow10_q128r64_128_barrett;
import static com.decimal128.java.internal.primitive.MulPow10.mulPow10_128_128;
import static com.decimal128.java.internal.primitive.PrimitiveTables.BARRETT_POW10_MAX;
import static com.decimal128.java.internal.primitive.U128Arith.add_128_128x128;
import static com.decimal128.java.internal.primitive.Verify.verify;

// Trailing-zero decimal-digit stripping (D18, relocated by D20): strips up to
// maxToStrip trailing zero digits from a nonzero c. Bulk removal goes through the
// exact-remainder Barrett pow10 unit in chunks of BARRETT_POW10_MAX; a nonzero
// remainder ends the bulk phase and the dword tail helper finishes the job. The
// trailing-zero count is platform-local (D21).
//
// In Java: the trailing-zero count is Long.numberOfTrailingZeros.
public final class U128Strip {

    private U128Strip() {
    }

    /// Strips up to `maxToStrip` trailing zero decimal digits from `c`
    /// (D18 shape). Bulk removal goes through the
    /// exact-remainder Barrett pow10 unit in chunks of BARRETT_POW10_MAX;
    /// a nonzero remainder ends the bulk phase and the dword tail helper
    /// finishes the job.
    public static Stripped128StripCount strip_s128sc_128(long cDw0, long cDw1, int maxToStrip) {
        verify("", () -> (cDw0 | cDw1) != 0L);
        long s0 = cDw0;
        long s1 = cDw1;
        int remaining = maxToStrip;
        int stripCount128 = 0;
        while (true) {
            // Trailing-zero count of the low limb; 64 when s0 == 0, which
            // exceeds BARRETT_POW10_MAX, so the chunk clamp is unaffected.
            int ntzBits = Long.numberOfTrailingZeros(s0);
            if (ntzBits == 0 || remaining == 0) {
                return new Stripped128StripCount(s0, s1, stripCount128);
            }
            int chunk = (ntzBits < remaining) ? ntzBits : remaining;
            if (chunk > BARRETT_POW10_MAX) {
                chunk = BARRETT_POW10_MAX;
            }
            Quot128Rem64 qr = divPow10_q128r64_128_barrett(s0, s1, chunk);
            long rem = qr.remDw0;
            if (rem != 0L) {
                long[] sub = u64StripTrailingZeroDigits(rem, remaining);
                long stripped64 = sub[0];
                int stripCount64 = (int) sub[1];
                U128 scaled = mulPow10_128_128(qr.quotDw0, qr.quotDw1, chunk - stripCount64);
                U128 stripped = add_128_128x128(scaled.dw0, scaled.dw1, stripped64, 0L);
                return new Stripped128StripCount(
                        stripped.dw0, stripped.dw1, stripCount128 + stripCount64);
            }
            s0 = qr.quotDw0;
            s1 = qr.quotDw1;
            stripCount128 += chunk;
            remaining -= chunk;
        }
    }

    // Strips up to maxToStrip trailing zero digits from a single dword (< 10^14),
    // descending by powers of two; returns the stripped value and the count.
    private static long[] u64StripTrailingZeroDigits(long dw, int maxToStrip) {
        // Returns {stripped, stripCount} (platform-local 2-tuple; Section 3.4). NB the
        // returned long[] is NOT a JVM heap cost: this private helper has a single call
        // site, HotSpot inlines it into strip_s128sc_128, and escape analysis then
        // scalar-replaces the array (measured 2026-07-03 -- byte-identical 32 B/op, the
        // Stripped128StripCount result alone, vs an allocation-free packed-long twin;
        // the loop-body Quot128Rem64/U128 intermediates are EA'd too). No scalarization
        // warranted (Punchlist).
        verify("", () -> dw != 0L);
        verify("", () -> Long.compareUnsigned(dw, 100_000_000_000_000L) < 0); // < 10^14
        long t = dw;
        int ntzBits = Long.numberOfTrailingZeros(dw);
        int limit = maxToStrip;
        int ntzd = 0;

        if (ntzBits >= 8 && limit >= 8 && t >= 100_000_000L && t % 100_000_000L == 0L) {
            t /= 100_000_000L;
            ntzBits = Long.numberOfTrailingZeros(t);
            limit -= 8;
            ntzd += 8;
        }
        if (ntzBits >= 4 && limit >= 4 && t >= 10_000L && t % 10_000L == 0L) {
            t /= 10_000L;
            ntzBits = Long.numberOfTrailingZeros(t);
            limit -= 4;
            ntzd += 4;
        }
        if (ntzBits >= 2 && limit >= 2 && t >= 100L && t % 100L == 0L) {
            t /= 100L;
            ntzBits = Long.numberOfTrailingZeros(t);
            limit -= 2;
            ntzd += 2;
        }
        if (ntzBits >= 1 && limit >= 1 && t >= 10L && t % 10L == 0L) {
            t /= 10L;
            ntzd += 1;
        }
        return new long[] {t, ntzd};
    }
}
