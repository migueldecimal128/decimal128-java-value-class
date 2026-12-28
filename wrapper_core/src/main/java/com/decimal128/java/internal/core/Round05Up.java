// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core;

import com.decimal128.java.Decimal128;

import static com.decimal128.java.Decimal128.d128_hi49;
import static com.decimal128.java.Decimal128.d128_isFinite;
import static com.decimal128.java.Decimal128.d128_qExp;
import static com.decimal128.java.Decimal128.d128_ubdHi64;
import static com.decimal128.java.Decimal128.d128_ubdLo64;
import static com.decimal128.java.internal.core.Exception754.EXC754_INEXACT;
import static com.decimal128.java.internal.primitive.Verify.verify;

// The cold route for GDAS round-05up. The rounding engine (Round.java, Finalize.java)
// never sees ROUND_05_UP. Instead, each operation's rounding entry recognizes it and
// re-enters itself with ROUND_TOWARD_ZERO and a local flag sink, then finishes here:
// when the truncated result is inexact and its last digit is 0 or 5, add one unit in
// the last place.
//
// That gives the round-05up result because the two directions agree on everything
// but that one digit:
// - Round-05up truncates, then moves away from zero only when the discarded digits
//   are nonzero and the kept last digit is 0 or 5.
// - Adding one to a last digit of 0 or 5 never carries, so the exponent and the
//   digit count are those of the truncated result.
// - On overflow, toward-zero gives the largest finite value, whose last digit is 9,
//   so it is unchanged; round-05up also gives the largest finite value.
// - A result that toward-zero collapses to zero is inexact with last digit 0, so it
//   becomes one unit at the result's exponent (for underflow, the smallest
//   subnormal), the round-05up result.
// - The flags are the same: the increment never crosses into or out of the
//   subnormal range, and never reaches the overflow threshold.
//
// In Java: no closures in the core (CrossPlatformArchitecture.md Section 4), so each
// entry spells the re-entry itself:
//
//     if (rounding == ROUND_05_UP) {
//         Context tz = new Context(ROUND_TOWARD_ZERO);
//         return round05Up_finish_ctxnull(op_rnd_ctxnull(..., ROUND_TOWARD_ZERO, tz),
//                                         tz.flags, ctxnull);
//     }
public final class Round05Up {

    private Round05Up() {
    }

    // Round-05up from the toward-zero result: adds one unit in the last place when
    // inexact is set and the finite result's last digit is 0 or 5; otherwise returns
    // truncated unchanged.
    public static Decimal128 round05Up_fromTowardZero(Decimal128 truncated, boolean inexact) {
        if (!inexact || !d128_isFinite(truncated)) {
            return truncated;
        }
        // A last digit of 0 or 5 is a coefficient that is a multiple of 5.
        if (!isMultipleOf5_128(d128_ubdLo64(truncated), d128_hi49(truncated))) {
            return truncated;
        }
        // The coefficient ends in 0 or 5, so it is at most 10^34 - 5: one more stays
        // canonical, and the carry out of the low word lands in the coefficient bits
        // of the high word, leaving the sign and exponent alone.
        long lo = d128_ubdLo64(truncated) + 1;
        long hi = d128_ubdHi64(truncated) + ((lo == 0) ? 1 : 0);
        Decimal128 r = new Decimal128(lo, hi);
        verify("", () -> d128_qExp(r) == d128_qExp(truncated));
        return r;
    }

    // Adds every flag in local to ctxnull's sink (no-op for a null context).
    public static void round05Up_mergeFlags_ctxnull(Flags local, Context ctxnull) {
        if (ctxnull != null) {
            ctxnull.flags.bits |= local.bits;
        }
    }

    // Finishes the route: merges the local flags into ctxnull and applies
    // round05Up_fromTowardZero with the local inexact flag.
    public static Decimal128 round05Up_finish_ctxnull(Decimal128 truncated, Flags local, Context ctxnull) {
        round05Up_mergeFlags_ctxnull(local, ctxnull);
        return round05Up_fromTowardZero(truncated, local.isSet(EXC754_INEXACT));
    }

    // Whether the 128-bit unsigned value (dw1:dw0) is a multiple of 5. Because
    // 2^32 = 1 (mod 5), the value is congruent to the sum of its four 32-bit
    // pieces; that sum is below 2^34, so one signed remainder finishes it.
    private static boolean isMultipleOf5_128(long dw0, long dw1) {
        final long mask = 0xFFFF_FFFFL;
        long sum = (dw0 & mask) + ((dw0 >>> 32) & mask) + (dw1 & mask) + ((dw1 >>> 32) & mask);
        return (sum % 5) == 0;
    }
}
