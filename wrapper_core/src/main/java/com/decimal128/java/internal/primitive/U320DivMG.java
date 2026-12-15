// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.primitive;

import static com.decimal128.java.internal.primitive.ReciprocalDivMG.divRem_q64r128_192x128x64_v_mg;
import static com.decimal128.java.internal.primitive.ReciprocalDivMG.divRem_q64r64_128x64x64_v_mg;
import static com.decimal128.java.internal.primitive.ReciprocalDivMG.vReciprocal_64_128_mg;
import static com.decimal128.java.internal.primitive.ReciprocalDivMG.vReciprocal_64_64_mg;
import static com.decimal128.java.internal.primitive.Tier0.umulHi_64_64x64;
import static com.decimal128.java.internal.primitive.U320.bitLen_int_320;
import static com.decimal128.java.internal.primitive.Unsigned.carryBitOf;
import static com.decimal128.java.internal.primitive.Unsigned.unsignedLT;
import static com.decimal128.java.internal.primitive.Verify.demand;
import static com.decimal128.java.internal.primitive.Verify.verify;

// 320/160 division, for U320Isqrt (nothing in the library uses either now). Schoolbook
// over 64-bit limbs in the shape of GMP's mpn_sbpi1_div_qr: normalize, then per
// quotient limb one Moller-Granlund DIV3BY2 estimate on the top three remainder limbs
// (ReciprocalDivMG), a multiply-subtract of the divisor's remaining low limb, and at
// most one add-back. A one-limb divisor takes the DIV2BY1 loop instead. When the top
// two remainder limbs equal the divisor's, DIV3BY2's precondition fails and the
// quotient limb is 2^64 - 1.
//
// In Java: the limb arrays and the two MG step buffers (the steps fill a caller-reused
// buffer, PrimitiveLayer.md Section 6.4) are allocated once per call, not per step.
public final class U320DivMG {

    private U320DivMG() {
    }

    /// x / y and x mod y for a nonzero y < 2^160 (as a U192) and any x < 2^320.
    public static Quot320Rem160 divRem_320_160_mg(long x0, long x1, long x2, long x3, long x4,
            long y0, long y1, long y2) {
        demand("division by zero", (y0 | y1 | y2) != 0L);
        int yBits = bitLen_int_320(y0, y1, y2, 0L, 0L);
        verify("divisor wider than 160 bits", () -> yBits <= 160);
        int yLimbs = (yBits + 63) >> 6;            // 1..3
        int shift = 64 * yLimbs - yBits;           // leading zeros of the top limb
        long[] ya = {y0, y1, y2};
        long[] xa = {x0, x1, x2, x3, x4};

        // Normalized divisor d[0..2] (top bit of d[yLimbs-1] set) and dividend
        // u[0..5]; u[6] = 0 guards the first step.
        long[] d = new long[3];
        long[] u = new long[7];
        if (shift == 0) {
            int i = 0;
            while (i < 3) {
                d[i] = ya[i];
                i += 1;
            }
            i = 0;
            while (i < 5) {
                u[i] = xa[i];
                i += 1;
            }
        } else {
            int rs = 64 - shift;
            d[0] = ya[0] << shift;
            d[1] = (ya[1] << shift) | (ya[0] >>> rs);
            d[2] = (ya[2] << shift) | (ya[1] >>> rs);
            u[0] = xa[0] << shift;
            int i = 1;
            while (i < 5) {
                u[i] = (xa[i] << shift) | (xa[i - 1] >>> rs);
                i += 1;
            }
            u[5] = xa[4] >>> rs;
        }
        long[] q = new long[6];

        if (yLimbs == 1) {
            long dd = d[0];
            long v = vReciprocal_64_64_mg(dd);
            Quot128Rem64 s = new Quot128Rem64();
            long r = 0L;
            int i = 5;
            while (i >= 0) {
                divRem_q64r64_128x64x64_v_mg(s, r, u[i], dd, v);
                q[i] = s.quotDw0;
                r = s.remDw0;
                i -= 1;
            }
            return assemble_320(q, r >>> shift, 0L, 0L);
        }

        int n = yLimbs;                             // 2 or 3
        long d1 = d[n - 1];
        long d0 = d[n - 2];
        long v = vReciprocal_64_128_mg(d1, d0);
        Quot64Rem128 s = new Quot64Rem128();

        int j = 6 - n;
        while (j >= 0) {          // quotient limbs q[0 .. 6-n]
            long n2 = u[j + n];
            long n1 = u[j + n - 1];
            long qj;
            if ((n2 == d1) && (n1 == d0)) {
                // DIV3BY2's precondition fails; the quotient limb is 2^64 - 1.
                qj = -1L;
                long cy = 0L;
                int i = 0;
                while (i < n) {
                    long pLo = qj * d[i];
                    long pHi = umulHi_64_64x64(qj, d[i]);
                    long lo = pLo + cy;
                    cy = pHi + carryBitOf(lo, pLo);
                    if (unsignedLT(u[j + i], lo)) {
                        cy += 1L;
                    }
                    u[j + i] = u[j + i] - lo;
                    i += 1;
                }
                u[j + n] = u[j + n] - cy;
                long top = u[j + n];
                verify("", () -> top == 0L);
            } else {
                divRem_q64r128_192x128x64_v_mg(s, n2, n1, u[j + n - 2], d1, d0, v);
                qj = s.quotDw0;
                long r0 = s.remDw0;
                long r1 = s.remDw1;
                // Subtract qj · d[0 .. n-3] (one limb when n == 3) below the estimate.
                long cy = 0L;
                int i = 0;
                while (i < n - 2) {
                    long pLo = qj * d[i];
                    long pHi = umulHi_64_64x64(qj, d[i]);
                    long lo = pLo + cy;
                    cy = pHi + carryBitOf(lo, pLo);
                    if (unsignedLT(u[j + i], lo)) {
                        cy += 1L;
                    }
                    u[j + i] = u[j + i] - lo;
                    i += 1;
                }
                long b0 = carryBitOf(r0, cy);
                r0 = r0 - cy;
                long b1 = carryBitOf(r1, b0);
                r1 = r1 - b0;
                u[j + n - 2] = r0;
                if (b1 != 0L) {
                    // qj was one too large: add the divisor back.
                    long c = 0L;
                    i = 0;
                    while (i < n - 1) {
                        long t1 = u[j + i] + d[i];
                        long t2 = t1 + c;
                        c = carryBitOf(t1, d[i]) + carryBitOf(t2, t1);
                        u[j + i] = t2;
                        i += 1;
                    }
                    r1 = r1 + d1 + c;
                    qj = qj - 1L;
                }
                u[j + n - 1] = r1;
                u[j + n] = 0L;
            }
            q[j] = qj;
            j -= 1;
        }

        // Remainder: u[0 .. n-1] >> shift.
        long[] rem = new long[3];
        int i = 0;
        while (i < n) {
            long w = u[i] >>> shift;
            if ((shift != 0) && (i + 1 < n)) {
                w |= u[i + 1] << (64 - shift);
            }
            rem[i] = w;
            i += 1;
        }
        return assemble_320(q, rem[0], rem[1], rem[2]);
    }

    private static Quot320Rem160 assemble_320(long[] q, long rem0, long rem1, long rem2) {
        verify("quotient wider than 320 bits", () -> q[5] == 0L);
        return new Quot320Rem160(q[0], q[1], q[2], q[3], q[4], rem0, rem1, rem2);
    }
}
