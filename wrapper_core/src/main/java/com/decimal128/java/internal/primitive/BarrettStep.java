// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.primitive;

import static com.decimal128.java.internal.primitive.Tier0.umulHi_64_64x64;
import static com.decimal128.java.internal.primitive.Unsigned.unsignedLT;
import static com.decimal128.java.internal.primitive.Verify.verify;

// Single Barrett-reduction step for a 64-bit dividend chunk (D10).
public final class BarrettStep {

    private BarrettStep() {
    }

    // Single Barrett-reduction step for a 64-bit dividend chunk (D10).
    //
    // Given dividend `dw`, denominator `denom`, and precomputed reciprocal
    // `mu = floor(2^64 / denom)`, returns `(q, r)` with `dw = q * denom + r`
    // and `0 <= r < denom`.
    //
    // `qHat = (dw * mu) >> 64` is never above the true quotient and at most 1
    // below it, so a single conditional subtract corrects `q` and `r` exactly.
    // Requires `dw < 2^64` and a `mu`/`denom` pair satisfying the contract
    // above (e.g. a tabulated `5^k` denominator); a wider dividend could need
    // more than one correction.
    public static void divRem_q64r64_64x64x64_mu_barrettStep(
            Quot128Rem64 out, long dw, long denom, long mu) {
        // Fill-in form (Section 6.4, JVM family): writes the 64-bit (q, r) into the
        // caller's Quot128Rem64 buffer so callers can reuse one buffer across many
        // steps. The quotient is 64-bit, so quotDw1 is left untouched and demanded to be
        // 0 on entry (the runtime guard that replaces the retired Quot64Rem64's shape).
        // Swift/C value-return a Quot64Rem64 instead.
        verify("", () -> out.quotDw1 == 0L);
        long qHat = umulHi_64_64x64(dw, mu);
        long rHat = dw - qHat * denom;
        boolean underflow = unsignedLT(rHat, denom); // rHat - denom borrows iff rHat < denom
        long rMinusDenom = rHat - denom;
        long q = qHat + ((underflow) ? 0L : 1L);
        long r = (underflow) ? rHat : rMinusDenom;
        out.quotDw0 = q;
        out.remDw0 = r;
    }
}
