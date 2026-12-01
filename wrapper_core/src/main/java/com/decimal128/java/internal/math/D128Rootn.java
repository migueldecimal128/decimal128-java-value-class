// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.math;

import com.decimal128.java.internal.core.Context;
import com.decimal128.java.Decimal128;
import com.decimal128.java.internal.core.D48;
import com.decimal128.java.internal.primitive.Quot128Rem64;
import com.decimal128.java.internal.primitive.U128;
import com.decimal128.java.internal.primitive.U256;
import com.decimal128.java.internal.primitive.U320;
import com.decimal128.java.internal.math.D128ExpD48.Scaled;

import static com.decimal128.java.internal.math.D128Pow.ctz128;
import static com.decimal128.java.internal.core.Context.ctxNanOperand1_ctxnull;
import static com.decimal128.java.internal.core.Context.ctxSignalDivByZero_ctxnull;
import static com.decimal128.java.internal.core.Context.ctxSignalInvalidOperation_ctxnull;
import static com.decimal128.java.Decimal128.D128_NEG_INFINITY;
import static com.decimal128.java.Decimal128.D128_POS_INFINITY;
import static com.decimal128.java.Decimal128.D128_ZERO;
import static com.decimal128.java.Decimal128.d128_fromInt64;
import static com.decimal128.java.Decimal128.d128_isFIN;
import static com.decimal128.java.Decimal128.d128_isINF;
import static com.decimal128.java.Decimal128.d128_isNAN;
import static com.decimal128.java.Decimal128.d128_isZER;
import static com.decimal128.java.Decimal128.d128_signFlag;
import static com.decimal128.java.Decimal128.d128_zero;
import static com.decimal128.java.internal.core.D128ArithDiv.d128_divide_rnd_ctxnull;
import static com.decimal128.java.internal.core.D128NonComputational.d128_negate;
import static com.decimal128.java.internal.core.D48.d48_sciExp;
import static com.decimal128.java.internal.core.D48.d48_signFlag;
import static com.decimal128.java.internal.core.D48Decide.TINY_SCI_EXP;
import static com.decimal128.java.internal.core.D48Decide.d48_onePlusTiny;
import static com.decimal128.java.internal.core.D48RoundToIntegral.d48_toLongOrMin;
import static com.decimal128.java.internal.core.Finalize.finalize_128_ctxnull;
import static com.decimal128.java.internal.core.Finalize.finalize_256_ctxnull;
import static com.decimal128.java.internal.math.D128ExpD48.E_EXP_D48;
import static com.decimal128.java.internal.math.D128ExpD48.ambiguousScaled;
import static com.decimal128.java.internal.math.D128ExpD48.exp10Scaled_d48;
import static com.decimal128.java.internal.math.D128ExpD48.finalizeScaled;
import static com.decimal128.java.internal.math.D128LogD48.d48_logMagnitude;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_EXACT;
import static com.decimal128.java.internal.primitive.U128Arith.cmp_int_128x128;
import static com.decimal128.java.internal.primitive.U320.add_320_320x320;
import static com.decimal128.java.internal.primitive.U320Mul.mulPow10_320;
import static com.decimal128.java.internal.core.D128Sqrt.d128_sqrt_rnd_ctxnull;
import static com.decimal128.java.internal.core.D128Sqrt.d128_sqrt_tte;
import static com.decimal128.java.internal.core.InvalidCause.ROOTN_BAD_ARGS;
import static com.decimal128.java.internal.core.Round.ROUND_TIES_TO_EVEN;
import static com.decimal128.java.internal.core.Round.forMagnitude;
import static com.decimal128.java.Decimal128.d128_isFNZ;
import static com.decimal128.java.Decimal128.d128_qExp;
import static com.decimal128.java.Decimal128.d128_u128;
import static com.decimal128.java.internal.core.D48.d48_fromInt32;
import static com.decimal128.java.internal.core.D48.d48_qExp;
import static com.decimal128.java.internal.core.D48Decide.d48_ambiguous;
import static com.decimal128.java.internal.core.D48Decide.d48_exactWithPreferred;
import static com.decimal128.java.internal.core.D48Decide.d48_forceInexact;
import static com.decimal128.java.internal.core.D48Decide.finalizeD48_ctxnull;
import static com.decimal128.java.internal.core.D48Div.d48_divide;
import static com.decimal128.java.internal.core.D48Sqrt.d48_sqrt;
import static com.decimal128.java.internal.math.D128LogD48.d48_fromD128;
import static com.decimal128.java.internal.primitive.U128Arith.shr_128_128;
import static com.decimal128.java.internal.primitive.U128DivRem.divRem_q128r64_128x64;
import static com.decimal128.java.internal.primitive.U256Mul.mul_256_128x128;
import static com.decimal128.java.internal.primitive.Verify.verify;
import static com.decimal128.java.internal.core.Round.ROUND_05_UP;
import static com.decimal128.java.internal.core.Round.ROUND_TOWARD_ZERO;
import static com.decimal128.java.internal.core.Round05Up.round05Up_finish_ctxnull;

// IEEE 754-2019 Section 9.2 rootn(x, n) = x^(1/n) for integer n != 0. When |n| is a
// power of two, take sqrt repeatedly (then the reciprocal for n < 0): in D48 with one
// final round when that is two or more steps, as single D128 operations for n = 2 and
// n = +-1. Otherwise 10^(log10|x| / n) in D48, rounded once with the result's sign
// (rootnGeneral_d48). Correctly rounded except in the documented 1-ulp gap near 1 in
// directed modes (CrossPlatformArchitecture.md Section 12, "Transcendental Accuracy").
public final class D128Rootn {

    private static final Decimal128 D128_ROOTN_ONE = d128_fromInt64(1);

    private D128Rootn() {
    }

    public static Decimal128 d128_rootn_tte(Decimal128 x, int n) {
        return d128_rootn_rnd_ctxnull(x, n, ROUND_TIES_TO_EVEN, null);
    }

    public static Decimal128 d128_rootn_rnd(Decimal128 x, int n, int rnd) {
        return d128_rootn_rnd_ctxnull(x, n, rnd, null);
    }

    public static Decimal128 d128_rootn_ctx(Decimal128 x, int n, Context ctx) {
        return d128_rootn_rnd_ctxnull(x, n, ctx.round, ctx);
    }

    // IEEE 754-2019 Section 9.2 rootn(x, n) = x^(1/n) for integer n != 0.
    // Correctly rounded, except within the documented 1-ulp gap
    // (CrossPlatformArchitecture.md, "Transcendental accuracy").
    public static Decimal128 d128_rootn_rnd_ctxnull(Decimal128 x, int n, int rounding, Context ctxnull) {
        if (rounding == ROUND_05_UP) {
            // Cold route: toward zero, then fix the last digit (Round05Up.java).
            Context tz = new Context(ROUND_TOWARD_ZERO);
            Decimal128 t = d128_rootn_rnd_ctxnull(x, n, ROUND_TOWARD_ZERO, tz);
            return round05Up_finish_ctxnull(t, tz.flags, ctxnull);
        }
        if (n == 0) {
            return ctxSignalInvalidOperation_ctxnull(ctxnull, ROOTN_BAD_ARGS);
        }
        boolean xSign = d128_signFlag(x);
        boolean nIsOdd = (n & 1) != 0;

        if (d128_isFIN(x)) {
            if (d128_isZER(x)) {
                // rootn(+-0, n): n < 0 -> +-inf (divideByZero); n > 0 -> +-0.
                // Sign carries only for odd n.
                boolean resultSign = nIsOdd && xSign;
                if (n < 0) {
                    return ctxSignalDivByZero_ctxnull(ctxnull, resultSign);
                }
                return d128_zero(resultSign, 0);
            }
            if (xSign && !nIsOdd) {
                return ctxSignalInvalidOperation_ctxnull(ctxnull, ROOTN_BAD_ARGS); // even root of negative
            }
            return rootnFNZ(x, n, rounding, ctxnull);
        }
        if (d128_isNAN(x)) {
            return ctxNanOperand1_ctxnull(ctxnull, x);
        }
        verify("", () -> d128_isINF(x));
        if (xSign && nIsOdd) {
            return (n < 0) ? d128_zero(true, 0) : D128_NEG_INFINITY; // -inf, odd n
        }
        if (xSign) {
            return ctxSignalInvalidOperation_ctxnull(ctxnull, ROOTN_BAD_ARGS); // -inf, even n
        }
        return (n < 0) ? D128_ZERO : D128_POS_INFINITY; // +inf
    }

    private static Decimal128 rootnFNZ(Decimal128 x, int n, int rounding, Context ctxnull) {
        // |n| as a long magnitude (handles n == Integer.MIN_VALUE without overflow).
        long nAbs = (n < 0) ? -(long) n : (long) n;

        if (Long.bitCount(nAbs) == 1) {
            // |n| is a power of two: x^(1/n) = √ applied `shifts` times. When that
            // would round more than once (two or more √ steps, or a √ followed by
            // 1/z), run the whole chain in D48 and round once. n = 2 and n = ±1
            // stay single Decimal128 operations (below). Intermediate roots there
            // are quiet / ties-to-even; the last honors the caller's rounding +
            // flags.
            int shifts = Long.numberOfTrailingZeros(nAbs);
            int steps = shifts + ((n < 0) ? 1 : 0);
            if (steps >= 2) {
                return rootnChain_d48(x, shifts, n < 0, rounding, ctxnull);
            }
            Decimal128 z = x;
            int i = 0;
            while (i < shifts) {
                z = (i == shifts - 1) ? d128_sqrt_rnd_ctxnull(z, rounding, ctxnull) : d128_sqrt_tte(z);
                i += 1;
            }
            if (n < 0) {
                z = d128_divide_rnd_ctxnull(D128_ROOTN_ONE, z, rounding, ctxnull);
            }
            return z;
        }

        return rootnGeneral_d48(x, n, rounding, ctxnull);
    }

    // MARK: - D48 route for general n (RootnGeneralNWorkOrder.md)

    /// x^(1/n) for |n| >= 3 not a power of two (x < 0 only for odd n): 10^u with
    /// u = log10|x| / n in D48 -- n is exact and 1/n is never formed, so no rounded
    /// exponent gets magnified by |ln(result)| -- rounded once with the result's
    /// sign. |u| <= 2,059, so 10^u never over- or underflows and keeps about 8
    /// guard digits (pow's bound). An integer u, or a result too close to a
    /// rounding boundary, goes to the exact rule; then the tiny rule; anything left
    /// is rounded as is: the documented 1-ulp gap near 1.
    private static Decimal128 rootnGeneral_d48(Decimal128 x, int n, int rounding, Context ctxnull) {
        boolean sign = d128_signFlag(x);
        D48 u = d48_divide(d48_logMagnitude(d48_fromD128(x, false), true), d48_fromInt32(n));
        long l = d48_toLongOrMin(u);
        if (l != Long.MIN_VALUE) {
            // 10^u is a power of ten (rootn(1000, 3) = 10): exact iff (10^u)^n == |x|.
            Decimal128 r = rootnExactGeneral(x, n, new U128(1L, 0L), l, rounding, ctxnull);
            if (r != null) {
                return r;
            }
            r = finalize_128_ctxnull(sign, (int) l, new U128(1L, 0L), RESIDUE_EXACT, rounding, ctxnull);
            return d48_forceInexact(r, ctxnull);
        }
        Scaled s = exp10Scaled_d48(u);
        U320 uMag = mulPow10_320(1000L, 0L, 0L, 0L, 0L, Math.max(0, d48_sciExp(u) + 1));
        U320 e = add_320_320x320(E_EXP_D48.dw0, E_EXP_D48.dw1, E_EXP_D48.dw2, E_EXP_D48.dw3, E_EXP_D48.dw4,
            uMag.dw0, uMag.dw1, uMag.dw2, uMag.dw3, uMag.dw4);
        if (ambiguousScaled(s, e)) {
            // An exact root lands on a 34-digit point: test the ties-to-even candidate.
            Decimal128 candidate = finalize_256_ctxnull(false, d48_qExp(s.z) + s.n,
                new U256(s.z.coeffDw0, s.z.coeffDw1, s.z.coeffDw2, 0L), RESIDUE_EXACT, ROUND_TIES_TO_EVEN, null);
            if (d128_isFNZ(candidate)) {
                Decimal128 r = rootnExactGeneral(x, n, d128_u128(candidate), d128_qExp(candidate), rounding, ctxnull);
                if (r != null) {
                    return r;
                }
            }
            if (d48_sciExp(u) < TINY_SCI_EXP - 1) {
                // 10^u = 1 ± tiny, decided by u's sign; the magnitude rounds in the
                // mode that gives the signed result the caller's rounding.
                Decimal128 r = d48_onePlusTiny(!d48_signFlag(u), forMagnitude(rounding, sign), ctxnull);
                return d48_forceInexact((sign) ? d128_negate(r) : r, ctxnull);
            }
        }
        return finalizeScaled(sign, s.z, s.n, rounding, ctxnull);
    }

    /// If y = cy*10^qy is exactly |x|^(1/n), return +/-y at the exponent nearest the
    /// preferred floor(Q(x)/n) (RootnGeneralNWorkOrder.md RN-3); nil otherwise. Integers
    /// only, with x and y stripped of trailing zeros: n > 0 needs qx = n*qy and
    /// cy^n = cx (cx < 10^34, so the power is abandoned once it passes cx); n < 0
    /// needs cx*cy^|n| = 10^k with k = n*qy - qx, so both coefficients are 2^a*5^b
    /// and it reduces to exponent arithmetic.
    private static Decimal128 rootnExactGeneral(Decimal128 x, int n, U128 cy, long qy, int rounding,
            Context ctxnull) {
        Stripped ys = stripTens(cy, qy);
        Stripped xs = stripTens(d128_u128(x), d128_qExp(x));
        long nqy = (long) n * ys.q();   // |n| < 2^31, |qy| < 2^14: no overflow
        boolean yIsOne = (ys.c().dw0 == 1L) && (ys.c().dw1 == 0L);
        if (n > 0) {
            if (nqy != xs.q()) {
                return null;
            }
            U128 p = new U128(1L, 0L);
            if (!yIsOne) {
                int j = 0;
                while (cmp_int_128x128(p.dw0, p.dw1, xs.c().dw0, xs.c().dw1) < 0) {   // cy >= 2: at most 113 rounds
                    U256 t = mul_256_128x128(p.dw0, p.dw1, ys.c().dw0, ys.c().dw1);
                    if ((t.dw2 | t.dw3) != 0L) {
                        return null;
                    }
                    p = new U128(t.dw0, t.dw1);
                    j += 1;
                }
                if (j != n) {
                    return null;
                }
            }
            if ((p.dw0 != xs.c().dw0) || (p.dw1 != xs.c().dw1)) {
                return null;
            }
        } else {
            long k = nqy - xs.q();
            long[] fy = twoFive(ys.c());
            long[] fx = twoFive(xs.c());
            if ((fy == null) || (fx == null)) {
                return null;
            }
            // cx·cy^m = 2^(fx.a + m·fy.a) · 5^(fx.b + m·fy.b); both exponents must be k.
            long m = Math.abs((long) n);
            long a = fx[0];
            long b = fx[1];
            if (!yIsOne) {
                if (m > 400L) {
                    return null;   // cy >= 2: cy^m would dwarf any 10^k in range
                }
                a += m * fy[0];
                b += m * fy[1];
            }
            if ((a != k) || (b != k)) {
                return null;
            }
        }
        int q = d128_qExp(x);
        int preferred = q / n;
        if (((q % n) != 0) && ((q < 0) != (n < 0))) {
            preferred -= 1;   // ⌊Q(x)/n⌋
        }
        return d48_exactWithPreferred(d128_signFlag(x), ys.c(), (int) ys.q(), preferred, rounding, ctxnull);
    }

    /// x^(+/-1/2^shifts) for x > 0 over D48, rounded once. The boundary test gates the
    /// exactness check (rootnExact); a result it doesn't decide is rounded as is, and
    /// is inexact. Error bound: each sqrt halves the error so far and adds 1/2 ulp (< 1
    /// ulp in total), 1/z adds 1/2: under 1.5 units; 40 leaves wide slack.
    private static Decimal128 rootnChain_d48(Decimal128 x, int shifts, boolean invert, int rounding,
            Context ctxnull) {
        D48 z = d48_fromD128(x, false);
        int j = 0;
        while (j < shifts) {
            z = d48_sqrt(z);
            j += 1;
        }
        if (invert) {
            z = d48_divide(d48_fromInt32(1), z);
        }
        if (d48_ambiguous(new U320(z.coeffDw0, z.coeffDw1, z.coeffDw2, 0L, 0L), d48_qExp(z), new U320(40L))) {
            // Near a boundary. An exact root lands on a 34-digit point: check it exactly.
            Decimal128 candidate = finalizeD48_ctxnull(z, ROUND_TIES_TO_EVEN, null);
            Decimal128 exact = rootnExact(x, shifts, invert, candidate, rounding, ctxnull);
            if (exact != null) {
                return exact;
            }
        }
        return d48_forceInexact(finalizeD48_ctxnull(z, rounding, ctxnull), ctxnull);
    }

    /// (c, q) with c free of trailing zeros: the same value c·10^q. q is a long
    /// (J-9: rootnExact shifts it by up to 31).
    private value record Stripped(U128 c, long q) {
    }

    // (c, q) with c free of trailing zeros: the same value c*10^q.
    private static Stripped stripTens(U128 cIn, long qIn) {
        U128 c = cIn;
        long q = qIn;
        while ((c.dw0 | c.dw1) != 0L) {
            Quot128Rem64 qr = divRem_q128r64_128x64(c.dw0, c.dw1, 10L);
            if (qr.remDw0 != 0L) {
                break;
            }
            c = new U128(qr.quotDw0, qr.quotDw1);
            q += 1L;
        }
        return new Stripped(c, q);
    }

    /// c = 2^a * 5^b exactly, or nil.
    private static long[] twoFive(U128 cIn) {
        int p2 = ctz128(cIn);
        U128 c = shr_128_128(cIn.dw0, cIn.dw1, p2);
        long q5 = 0L;
        while (true) {
            Quot128Rem64 qr = divRem_q128r64_128x64(c.dw0, c.dw1, 5L);
            if (qr.remDw0 != 0L) {
                break;
            }
            c = new U128(qr.quotDw0, qr.quotDw1);
            q5 += 1L;
        }
        if ((c.dw0 != 1L) || (c.dw1 != 0L)) {
            return null;
        }
        return new long[] {p2, q5};
    }

    /// If y = candidate is exactly x^(+/-1/2^shifts), return it at the exponent
    /// closest to the preferred one the Decimal128 chain would give (sqrt: floor(Q/2) per step;
    /// 1/z: -Q(z)). Exact test in integers: y^(2^s) == x, or y^(2^s)*x == 1.
    ///
    /// y^(2^s) == x needs the power to equal x's coefficient (< 2^113), so it is
    /// computed in U128 and abandoned on overflow; y^(2^s)*x = 10^k needs both
    /// stripped coefficients to be 2^a*5^b, which reduces it to exponent arithmetic.
    private static Decimal128 rootnExact(Decimal128 x, int shifts, boolean invert, Decimal128 candidate,
            int rounding, Context ctxnull) {
        if (!d128_isFNZ(candidate)) {
            return null;
        }
        Stripped ys = stripTens(d128_u128(candidate), d128_qExp(candidate));
        Stripped xs = stripTens(d128_u128(x), d128_qExp(x));
        // ys.q * 2^shifts, shifts <= 63 (|n| <= 2^63). An exact root has |ys.q * 2^shifts|
        // within a few thousand, so a product that doesn't fit long is not exact: `<<` would
        // drop its high bits silently, hence the round-trip check.
        long qPow = ys.q() << shifts;
        if ((qPow >> shifts) != ys.q()) {
            return null;
        }
        if (!invert) {
            U128 p = ys.c();
            int j = 0;
            while (j < shifts) {
                U256 t = mul_256_128x128(p.dw0, p.dw1, p.dw0, p.dw1);
                if ((t.dw2 | t.dw3) != 0L) {
                    return null;
                }
                p = new U128(t.dw0, t.dw1);
                j += 1;
            }
            if ((p.dw0 != xs.c().dw0) || (p.dw1 != xs.c().dw1) || (qPow != xs.q())) {
                return null;
            }
        } else {
            // y^(2^s) · x = P·c_x · 10^(qPow + q_x) must equal 1.
            long qSum = qPow + xs.q();
            boolean qSumOverflow = ((qPow ^ qSum) & (xs.q() ^ qSum)) < 0L;   // addingReportingOverflow
            if (qSumOverflow) {
                return null;
            }
            long k = 0L - qSum;
            boolean kOverflow = (qSum & k) < 0L;                               // 0 - Long.MIN_VALUE
            if (kOverflow) {
                return null;
            }
            if ((k < 0L) || (k > 231L)) {
                return null;
            }
            long[] fy = twoFive(ys.c());
            long[] fx = twoFive(xs.c());
            if ((fy == null) || (fx == null)) {
                return null;
            }
            // fy.a, fy.b <= 113 (cy < 2^113): past k <= 231 once shifted, unless they are 0.
            long ya = fy[0] << shifts;
            long yb = fy[1] << shifts;
            if (((ya >> shifts) != fy[0]) || ((yb >> shifts) != fy[1])) {
                return null;
            }
            long a = ya + fx[0];
            long b = yb + fx[1];
            boolean aOverflow = ((ya ^ a) & (fx[0] ^ a)) < 0L;
            boolean bOverflow = ((yb ^ b) & (fx[1] ^ b)) < 0L;
            if (aOverflow || bOverflow || (a != k) || (b != k)) {
                return null;
            }
        }
        int preferred = d128_qExp(x);
        int j = 0;
        while (j < shifts) {
            preferred = preferred >> 1;   // ⌊Q/2⌋ (arithmetic shift)
            j += 1;
        }
        if (invert) {
            preferred = -preferred;
        }
        return d48_exactWithPreferred(false, ys.c(), (int) ys.q(), preferred, rounding, ctxnull);
    }
}
