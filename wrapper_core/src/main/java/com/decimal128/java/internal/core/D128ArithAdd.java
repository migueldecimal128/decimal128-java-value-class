// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core;

import static com.decimal128.java.Decimal128.d128_ubdLo64;
import static com.decimal128.java.Decimal128.d128_ubdHi64;
import com.decimal128.java.Decimal128;
import static com.decimal128.java.Decimal128.d128_bothFinite;

import static com.decimal128.java.internal.core.Context.ctxNanOperand2_ctxnull;
import static com.decimal128.java.internal.core.Context.ctxSignalInvalidOperation_ctxnull;
import static com.decimal128.java.Decimal128.d128_digitLen;
import static com.decimal128.java.Decimal128.d128_hi49;
import static com.decimal128.java.Decimal128.d128_isFinite;
import static com.decimal128.java.Decimal128.d128_isNaN;
import static com.decimal128.java.Decimal128.d128_isNotFinite;
import static com.decimal128.java.Decimal128.d128_isInfinite;
import static com.decimal128.java.Decimal128.d128_isZero;
import static com.decimal128.java.Decimal128.d128_qExp;
import static com.decimal128.java.Decimal128.d128_qExpAndSignBit;
import static com.decimal128.java.Decimal128.d128_signFlag;
import static com.decimal128.java.Decimal128.d128_u128;
import static com.decimal128.java.Decimal128.d128_zero;
import static com.decimal128.java.internal.core.D128ArithCompare.cmpMagFnzFnz;
import static com.decimal128.java.internal.core.D128ArithSub.subMagUnalignedFnzFnz_rnd_ctxnull;
import static com.decimal128.java.internal.core.D128NonComputational.d128_negate;
import static com.decimal128.java.internal.core.Finalize.finalize_128_ctxnull;
import static com.decimal128.java.internal.core.Finalize.finalizeAddSubFnz_128_ctxnull;
import static com.decimal128.java.internal.core.Finalize.finalizeSwampedFnz_128_ctxnull;
import static com.decimal128.java.internal.core.Finalize.isCanonical34_128;
import static com.decimal128.java.internal.core.InvalidCause.MAGNITUDE_SUBTRACTION_OF_INFINITIES;
import static com.decimal128.java.internal.core.DivPow10.div_128_pow10_checked_q128res;
import static com.decimal128.java.internal.core.Round.ROUND_TIES_TO_EVEN;
import static com.decimal128.java.internal.core.Round.ROUND_TOWARD_NEGATIVE;
import static com.decimal128.java.internal.primitive.MulPow10.mulPow10_128_128;
import static com.decimal128.java.internal.primitive.PrimitiveTables.isLt_pow10_34_bool_128;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_EXACT;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_LT_HALF;
import static com.decimal128.java.internal.primitive.Tier0.ushr_64_64;
import static com.decimal128.java.internal.primitive.U128Arith.add_128_128x128;
import static com.decimal128.java.internal.primitive.U128Arith.fromLoHi_128_64x64;
import static com.decimal128.java.internal.primitive.U128Arith.isZero_bool_128;
import static com.decimal128.java.internal.primitive.U256AddSub.subAbs_d128swap_128x128;
import static com.decimal128.java.internal.primitive.Verify.verify;
import static com.decimal128.java.internal.primitive.PrimitiveTables.pow10_128_dw1;
import static com.decimal128.java.internal.primitive.PrimitiveTables.pow10_128_dw0;
import static com.decimal128.java.internal.primitive.PrimitiveTables.recip10_128_m;
import static com.decimal128.java.internal.primitive.PrimitiveTables.recip10_128_s;
import static com.decimal128.java.internal.core.FinalizeTte.borrow;
import static com.decimal128.java.internal.core.FinalizeTte.borrow128;
import static com.decimal128.java.internal.core.FinalizeTte.carry;
import static com.decimal128.java.internal.core.FinalizeTte.digitLen_u128;
import static com.decimal128.java.internal.core.FinalizeTte.divRemPow10_recip128;
import static com.decimal128.java.internal.core.FinalizeTte.shl64;
import static com.decimal128.java.internal.core.Round.ROUND_05_UP;
import static com.decimal128.java.internal.core.Round.ROUND_TOWARD_ZERO;
import static com.decimal128.java.internal.core.Round05Up.round05Up_finish_ctxnull;

import com.decimal128.java.internal.primitive.Diff128Swap;
import com.decimal128.java.internal.primitive.Quot128Residue;
import com.decimal128.java.internal.primitive.U128;

// IEEE 754 add. `d128_add_rnd_ctxnull` is the general body; the `_tte` (bare), `_rnd`,
// and `_ctx` forms are thin specializations of it (rounding/ctx folded in). Its fast
// entry returns directly, with no rounding and no flags, for the same sign, the same
// exponent and coefficients that each fit in 64 bits; every other case tail-calls
// the out-of-line `d128_add_slow_rnd_ctxnull`. Subtract reaches the shared
// `addFnzFnz_rnd_ctxnull` for its aligned magnitude-add subcase.
public final class D128ArithAdd {

    private D128ArithAdd() {
    }

    // The ties-to-even add without a context. One exponent and one sign, coefficients of
    // one word: the sum and its carry into x's high word, small enough for HotSpot to
    // inline into the caller as Java's other fast entries are. Everything else goes to
    // d128_add_slow_tte. Go writes both into one frame (GoUbdKernelGapWorkOrder.md L4, L5).
    public static Decimal128 d128_add_tte(Decimal128 x, Decimal128 y) {
        long xHi = d128_ubdHi64(x);
        if (((xHi ^ d128_ubdHi64(y)) | (xHi << 15)) == 0) {
            long xLo = d128_ubdLo64(x);
            long lo = xLo + d128_ubdLo64(y);
            return new Decimal128(lo, xHi + ((Long.compareUnsigned(lo, xLo) < 0) ? 1L : 0L));
        }
        return d128_add_slow_tte(x, y);
    }

    // The ties-to-even add past its first path: the shared body addSub_slow_tte.
    public static Decimal128 d128_add_slow_tte(Decimal128 x, Decimal128 y) {
        return addSub_slow_tte(x, y, false);
    }

    private static final long ADDSUB_SIGN = 1L << 49;
    private static final long ADDSUB_HI49 = (1L << 49) - 1;
    private static final long ADDSUB_EXP_MASK = ~((1L << 50) - 1); // the qExp field of a high word

    // The ties-to-even add and subtract without a context past their inline first path
    // (GoUbdKernelGapWorkOrder.md L4, L5): one body for d128_add_slow_tte and
    // d128_subtract_slow_tte. Go writes the body twice (its inliner stops at cost 80); Java
    // shares it. isSub flips y's sign (x - y = x + (-y)) and picks the subtract slow entry.
    //
    // The word paths take two finite operands with one-word coefficients (their high words
    // hold no coefficient bits, which also excludes the specials): one exponent (a sum, or a
    // difference chosen by a select), or exponents at most 19 apart. There the operand with
    // the larger exponent is scaled by 10^gap, one 64x64 multiply, and the other added or
    // subtracted: no magnitude comparison and no digit count. The result is at the smaller
    // exponent, the preferred one, so it is exact; one that needs 35 digits or more (it
    // would round) goes on. An exact cancellation is +0, as rounding ties to even gives.
    // Then coefficients of up to two words at one exponent: the two-word sum, or the
    // two-word difference chosen by selects, which cannot reach 10^34. Then those whose
    // exponents are close enough that the scaled operand still has at most 34 digits: the
    // same arithmetic in two words, also exact. Then the rounding case (L5). Everything else goes to the general slow entry, which
    // gets y itself: a NaN y never reaches the paths here (its high word holds coefficient
    // bits), so subtract's flip never changes which NaN is returned.
    static Decimal128 addSub_slow_tte(Decimal128 x, Decimal128 y, boolean isSub) {
        long xh = d128_ubdHi64(x);
        long yh = isSub ? (d128_ubdHi64(y) ^ ADDSUB_SIGN) : d128_ubdHi64(y);
        long xl = d128_ubdLo64(x), yl = d128_ubdLo64(y);
        // One exponent and one sign with one-word coefficients (the sum and its carry) is
        // taken by the inline entry (d128_add_tte, d128_subtract_tte) before this.
        if (((xh | yh) << 15) == 0) {
            // Both coefficients one word (which excludes the specials).
            if (((xh ^ yh) >>> 50) == 0) {
                // One exponent, opposite signs: the difference that did not borrow, chosen
                // by a select (either way about half the time). An exact zero is +0.
                long bw = borrow(xl, yl);
                long dv = (bw != 0) ? yl - xl : xl - yl;
                long sgn = (xh ^ (bw << 49)) & ADDSUB_SIGN;
                if (dv == 0) {
                    sgn = 0;
                }
                return new Decimal128(dv, (xh & ~ADDSUB_SIGN) | sgn);
            }
            // a has the larger exponent (the high words order by it), b the other, whose
            // exponent is the result's. Which one it is goes with the kind of data, so it
            // is a branch.
            boolean swap = xh < yh;
            long al = swap ? yl : xl, bl = swap ? xl : yl;
            long ah = swap ? yh : xh, bh = swap ? xh : yh;
            // A zero a with b not zero: the exact sum is b as it is, whose exponent is the
            // smaller, the preferred one (a zero line plus an amount, as in the tax
            // application). Tested here, where only the gap path pays for it, and not on
            // entry, where every slow add and subtract would. Two zeros go on below: the
            // difference gives +0 for opposite signs, and the sum keeps a shared sign.
            if (al == 0 && bl != 0) {
                return new Decimal128(bl, bh);
            }
            long gap = (ah >> 50) - (bh >> 50);
            if (gap <= 19) {
                long p10 = pow10_128_dw0((int) gap);
                long lo = al * p10, hi = Math.unsignedMultiplyHigh(al, p10);
                long sign = ah & ADDSUB_SIGN;
                if (((ah ^ bh) & ADDSUB_SIGN) == 0) {
                    long t = lo + bl;
                    hi += carry(t, lo);
                    lo = t;
                } else {
                    // a * 10^gap - b is negative only when a * 10^gap is below 2^64: then
                    // b's magnitude, the larger, less it, by a select.
                    long b0 = borrow(lo, bl);
                    long d = lo - bl;
                    long bw = borrow(hi, b0);
                    hi = hi - b0;
                    lo = d;
                    if (bw != 0) {
                        lo = -d;
                        hi = 0;
                        sign ^= ADDSUB_SIGN;
                    }
                    if ((hi | lo) == 0) {
                        sign = 0; // an exact cancellation: +0
                    }
                }
                // Below 10^34: the borrow of the subtraction.
                if (borrow128(lo, hi, pow10_128_dw0(34), pow10_128_dw1(34)) != 0) {
                    return new Decimal128(lo, (bh & ADDSUB_EXP_MASK) | sign | hi);
                }
            }
        }
        if (d128_bothFinite(x, y)) {
            // Coefficients of up to two words, exponents close enough that the one with the
            // larger exponent, scaled to the other's, still has at most 34 digits: the sum or
            // difference is exact at the smaller exponent, the preferred one, unless it
            // reaches 10^34.
            if (((xh ^ yh) >>> 49) == 0) {
                // One exponent and one sign: the two-word sum, exact below 10^34.
                long lo = xl + yl;
                long hi = (xh & ADDSUB_HI49) + (yh & ADDSUB_HI49) + carry(lo, xl);
                if (borrow128(lo, hi, pow10_128_dw0(34), pow10_128_dw1(34)) != 0) {
                    return new Decimal128(lo, (xh & ~ADDSUB_HI49) | hi);
                }
            } else if (((xh ^ yh) >>> 50) == 0) {
                // One exponent, opposite signs: the two-word difference that did not borrow,
                // chosen by selects. Its magnitude is at most the larger operand's, below
                // 10^34, so it is exact: no digit count and no 10^34 check. An exact zero is
                // +0.
                long x1 = xh & ADDSUB_HI49, y1 = yh & ADDSUB_HI49;
                long b0 = borrow(xl, yl);
                long l0 = xl - yl;
                long hd = x1 - y1;
                long b = borrow(x1, y1) | borrow(hd, b0); // y's magnitude was the larger
                long h0 = hd - b0;
                long nl = -l0;
                long nh = -h0 - ((l0 != 0) ? 1L : 0L);
                long lo = (b != 0) ? nl : l0;
                long hi = (b != 0) ? nh : h0;
                long sign = (xh ^ (b << 49)) & ADDSUB_SIGN;
                if ((hi | lo) == 0) {
                    sign = 0; // an exact cancellation: +0
                }
                return new Decimal128(lo, (xh & ADDSUB_EXP_MASK) | sign | hi);
            }
            boolean swap = xh < yh;
            long al = swap ? yl : xl, bl = swap ? xl : yl;
            long ah = swap ? yh : xh, bh = swap ? xh : yh;
            long a1 = ah & ADDSUB_HI49, b1 = bh & ADDSUB_HI49;
            int gap = (int) ((ah >> 50) - (bh >> 50));
            int da = 0; // a's digits; a gap of 0 always fits, so it is not counted then
            if (gap != 0) {
                da = digitLen_u128(al, a1);
            }
            if (gap <= 34 - da) {
                long t0 = pow10_128_dw0(gap), t1 = pow10_128_dw1(gap);
                long lo = al * t0;
                long hi = Math.unsignedMultiplyHigh(al, t0) + al * t1 + a1 * t0;
                long sign = ah & ADDSUB_SIGN;
                if (((ah ^ bh) & ADDSUB_SIGN) == 0) {
                    long t = lo + bl;
                    hi = hi + b1 + carry(t, lo);
                    lo = t;
                } else {
                    long b0 = borrow(lo, bl);
                    long l0 = lo - bl;
                    long hd = hi - b1;
                    long b = borrow(hi, b1) | borrow(hd, b0);
                    long h0 = hd - b0;
                    // A borrow means b's magnitude was the larger: the negation and b's
                    // sign, by selects (the borrow goes either way on aligned data).
                    long nl = -l0;
                    long nh = -h0 - ((l0 != 0) ? 1L : 0L);
                    lo = (b != 0) ? nl : l0;
                    hi = (b != 0) ? nh : h0;
                    sign ^= b << 49;
                    if ((hi | lo) == 0) {
                        sign = 0; // an exact cancellation: +0
                    }
                }
                if (borrow128(lo, hi, pow10_128_dw0(34), pow10_128_dw1(34)) != 0) {
                    return new Decimal128(lo, (bh & ADDSUB_EXP_MASK) | sign | hi);
                }
            } else if (da != 0) {
                // The result rounds (GoUbdKernelGapWorkOrder.md L5). a is scaled to 34
                // digits, p = a * 10^m, and the result is p + or - b / 10^d at the exponent
                // exp = bExp + d. b / 10^d is rounded half up by adding half of 10^d first:
                // q, and the remainder rb of b + half, which is 0 exactly at a tie. Past
                // d = 34, b is below half a unit: q = 0 and it only says the result is
                // inexact.
                int m = 34 - da;
                int dd = gap - m;
                int exp = (int) (bh >> 50) + dd;
                long t0 = pow10_128_dw0(m), t1 = pow10_128_dw1(m);
                long sl = al * t0;
                long sh = Math.unsignedMultiplyHigh(al, t0) + al * t1 + a1 * t0;
                long q0 = 0, q1 = 0, rb0 = 1, rb1 = 0, h0 = 0, h1 = 0;
                if (dd <= 34) {
                    long d0 = pow10_128_dw0(dd), d1 = pow10_128_dw1(dd);
                    h0 = (d0 >>> 1) | (d1 << 63);
                    h1 = d1 >>> 1;
                    long tl = bl + h0;
                    long th = b1 + h1 + carry(tl, bl);
                    // (th:tl) / 10^d by the reciprocal (FinalizeTte), written in.
                    int rsv = recip10_128_s(dd & 63);
                    int rsh = rsv & 63;
                    long v0 = (tl >>> rsh) | shl64(th, 64 - rsh), v1 = th >>> rsh;
                    if (rsv >= 64) {
                        v0 = th >>> rsh;
                        v1 = 0;
                    }
                    long m0 = recip10_128_m((dd << 1) & 127);
                    long m1 = recip10_128_m(((dd << 1) | 1) & 127);
                    long g00 = Math.unsignedMultiplyHigh(v0, m0);
                    long f01 = v0 * m1, g01 = Math.unsignedMultiplyHigh(v0, m1);
                    long f10 = v1 * m0, g10 = Math.unsignedMultiplyHigh(v1, m0);
                    long f11 = v1 * m1, g11 = Math.unsignedMultiplyHigh(v1, m1);
                    long mid = g00 + f01;
                    long k1 = carry(mid, g00);
                    long k2 = carry(mid + f10, mid);
                    long t = g01 + g10;
                    long c1 = carry(t, g01);
                    q0 = t + k1;
                    c1 |= carry(q0, t);
                    t = q0 + f11;
                    long c2 = carry(t, q0);
                    q0 = t + k2;
                    c2 |= carry(q0, t);
                    q1 = g11 + c1 + c2;
                    long pl = q0 * d0;
                    long ph = Math.unsignedMultiplyHigh(q0, d0) + q0 * d1 + q1 * d0;
                    rb0 = tl - pl;
                    rb1 = th - ph - borrow(tl, pl);
                    long ge = 1L ^ borrow128(rb0, rb1, d0, d1); // 1 when the remainder reaches 10^d
                    t = q0 + ge;
                    q1 += carry(t, q0);
                    q0 = t;
                    long s0 = d0 & -ge, s1 = d1 & -ge;
                    long nr0 = rb0 - s0;
                    rb1 = rb1 - s1 - borrow(rb0, s0);
                    rb0 = nr0;
                }
                boolean tie = (rb0 | rb1) == 0;
                long sign = ah & ADDSUB_SIGN; // p is the larger magnitude
                if (((ah ^ bh) & ADDSUB_SIGN) == 0) {
                    long t = sl + q0;
                    sh = sh + q1 + carry(t, sl);
                    sl = t;
                    if (borrow128(sl, sh, pow10_128_dw0(34), pow10_128_dw1(34)) == 0) {
                        // 35 digits: round once more, at exp + 1, from the truncated sum
                        // (less the unit q's rounding added) and whether anything below it
                        // is nonzero.
                        long lt = borrow128(rb0, rb1, h0, h1);
                        if (dd <= 34 && lt != 0) {
                            sh -= borrow(sl, 1);
                            sl = sl - 1;
                        }
                        boolean sticky = dd > 34 || rb0 != h0 || rb1 != h1;
                        FinalizeTte.TteWords w = new FinalizeTte.TteWords();
                        divRemPow10_recip128(w, sl, sh, 1);
                        sl = w.q0;
                        sh = w.q1;
                        long u = w.r0;
                        if (u > 5 || (u == 5 && (sticky || (sl & 1) != 0))) {
                            t = sl + 1;
                            sh += carry(t, sl);
                            sl = t;
                        }
                        exp = exp + 1;
                    } else if (tie) {
                        sl &= ~1L; // a tie: the even neighbour
                    }
                } else {
                    long t = sl - q0;
                    sh = sh - q1 - borrow(sl, q0);
                    sl = t;
                    if (tie) {
                        // p - b / 10^d lies halfway between s and s + 1: the even one.
                        t = sl + (sl & 1);
                        sh += carry(t, sl);
                        sl = t;
                    }
                    if (borrow128(pow10_128_dw0(33), pow10_128_dw1(33), sl, sh) == 0) {
                        // At most 10^33: a digit was lost to the scale. For d up to 4 the
                        // exact difference at bExp still fits two words; it is rounded to 34
                        // digits from there.
                        if (dd > 4) {
                            return slowAddSub(x, y, isSub);
                        }
                        long g0 = pow10_128_dw0(gap), g1 = pow10_128_dw1(gap);
                        long gl = al * g0;
                        long gh = Math.unsignedMultiplyHigh(al, g0) + al * g1 + a1 * g0;
                        sl = gl - bl;
                        sh = gh - b1 - borrow(gl, bl);
                        exp = (int) (bh >> 50);
                        int j = digitLen_u128(sl, sh) - 34;
                        if (j > 0) {
                            long j0 = pow10_128_dw0(j), j1 = pow10_128_dw1(j);
                            long hj = (j0 >>> 1) | (j1 << 63);
                            t = sl + hj;
                            sh = sh + (j1 >>> 1) + carry(t, sl);
                            sl = t;
                            FinalizeTte.TteWords w = new FinalizeTte.TteWords();
                            divRemPow10_recip128(w, sl, sh, j);
                            sl = w.q0;
                            sh = w.q1;
                            if ((w.r0 | w.r1) == 0) {
                                sl &= ~1L; // a tie: the even neighbour
                            }
                            exp = exp + j;
                        }
                    }
                }
                if (borrow128(sl, sh, pow10_128_dw0(34), pow10_128_dw1(34)) != 0 && exp <= 6111) {
                    return new Decimal128(sl, ((long) exp << 50) | sign | sh);
                }
            }
        }
        return slowAddSub(x, y, isSub);
    }

    private static Decimal128 slowAddSub(Decimal128 x, Decimal128 y, boolean isSub) {
        return isSub ? D128ArithSub.d128_subtract_slow_rnd_ctxnull(x, y, ROUND_TIES_TO_EVEN, null)
                     : d128_add_slow_rnd_ctxnull(x, d128_signFlag(y), y, ROUND_TIES_TO_EVEN, null);
    }

    public static Decimal128 d128_add_rnd(Decimal128 x, Decimal128 y, int rnd) {
        return d128_add_rnd_ctxnull(x, y, rnd, null);
    }

    public static Decimal128 d128_add_ctx(Decimal128 x, Decimal128 y, Context ctx) {
        return d128_add_rnd_ctxnull(x, y, ctx.round, ctx);
    }

    // Fast entry: same sign and exponent, and both coefficients below 2^64,
    // returns directly (no rounding, no flags). Every other case tail-calls the
    // out-of-line d128_add_slow_rnd_ctxnull.
    public static Decimal128 d128_add_rnd_ctxnull(Decimal128 x, Decimal128 y, int rounding, Context ctxnull) {
        // One test: (xHi ^ yHi) | xHi << 15 == 0 holds exactly when the high words
        // are equal (same qExp and sign) and hold no coefficient bits, which also
        // excludes the non-finite values (their coefficient bits are set).
        long xHi = d128_ubdHi64(x);
        if (((xHi ^ d128_ubdHi64(y)) | (xHi << 15)) == 0) {
            // The sum is below 2^65, so canonical; its carry goes into x's high
            // word, whose qExp and sign carry through unchanged. One-word
            // arithmetic on longs: the low words carry exactly when the sum is
            // unsigned-below xLo (Long.compareUnsigned is a C2 intrinsic).
            long xLo = d128_ubdLo64(x);
            long lo = xLo + d128_ubdLo64(y);
            long carry = (Long.compareUnsigned(lo, xLo) < 0) ? 1L : 0L;
            return new Decimal128(lo, xHi + carry);
        }
        if (rounding == ROUND_TIES_TO_EVEN && ctxnull == null) {
            // A caller whose rounding direction is a variable: ties to even without a
            // context takes d128_add_tte's word paths (its inline test is the one above).
            return d128_add_slow_tte(x, y);
        }
        if (rounding == ROUND_05_UP) {
            // Checked here, not in the slow entry, so that entry stays as it was.
            return d128_add05Up_ctxnull(x, y, ctxnull);
        }
        return d128_add_slow_rnd_ctxnull(x, d128_signFlag(y), y, rounding, ctxnull);
    }

    // Slow entry: the non-finite, zero, and general finite-nonzero cases. Kept out
    // of line so the fast entry stays small.
    static Decimal128 d128_add_slow_rnd_ctxnull(Decimal128 x, boolean ySign, Decimal128 y, int rounding, Context ctxnull) {
        // ySign is y's addend sign as add sees it; subtract reaches here via a negated
        // sign (no alloc).
        // Aligned operands whose coefficients sum below 2^112, ahead of the cold
        // ladder. hi49Sum fitting in 48 bits proves BOTH operands finite (nonfinite
        // coefficients are >= 10^34, whose bit 48 is set). x's sign and the
        // threaded ySign decide: the same sign adds the two-word coefficients;
        // otherwise the magnitudes subtract. Both coefficients are canonical and
        // unscaled, so the difference is < 10^34 and packs raw; swapped means
        // |x| < |y|, and the result takes the larger magnitude's sign (x's UBD sign
        // is authentic; flip it on swap). Mirror of the subtract slow entry's first
        // test.
        long xHi49 = d128_hi49(x);
        long yHi49 = d128_hi49(y);
        long hi49Sum = xHi49 + yHi49;
        if (ushr_64_64(hi49Sum, 48) == 0 && d128_qExp(x) == d128_qExp(y)) {
            if (d128_signFlag(x) == ySign) {
                // Same sign, coefficients of up to 112 bits: the two-word sum.
                // hi49Sum < 2^48, so the sum never carries into the qExp field and
                // x's qExp and sign carry through in its high word.
                U128 sum = add_128_128x128(d128_ubdLo64(x), d128_ubdHi64(x), d128_ubdLo64(y), yHi49);
                return new Decimal128(sum.dw0, sum.dw1);
            }
            Diff128Swap ds = subAbs_d128swap_128x128(d128_ubdLo64(x), xHi49, d128_ubdLo64(y), yHi49);
            if (isZero_bool_128(ds.diffDw0, ds.diffDw1)) {
                return d128_zero(rounding == ROUND_TOWARD_NEGATIVE, d128_qExp(x));
            }
            long resultQExpAndSignBit = d128_qExpAndSignBit(x) ^ ((ds.swap) ? 1 : 0);
            return new Decimal128(resultQExpAndSignBit, new U128(ds.diffDw0, ds.diffDw1));
        }
        if (d128_isNotFinite(x) || d128_isNotFinite(y)) {
            return addNonFinite_rnd_ctx_internal_ctxnull(x, ySign, y, ctxnull);
        }
        if (d128_isZero(x)) {
            if (d128_isZero(y)) {
                boolean resultSign =
                    (d128_signFlag(x) && ySign)
                    || (d128_signFlag(x) != ySign && rounding == ROUND_TOWARD_NEGATIVE);
                return d128_zero(resultSign, Math.min(d128_qExp(x), d128_qExp(y)));
            }
            return preferMinimumQExp_exact_internal(ySign, y, d128_qExp(x));
        }
        if (d128_isZero(y)) {
            return preferMinimumQExp_exact_internal(d128_signFlag(x), x, d128_qExp(y));
        }
        return addFnzFnz_rnd_ctxnull(x, ySign, y, rounding, ctxnull);
    }

    // Finite-nonzero + finite-nonzero add core: nearly aligned operands are
    // aligned exactly, the rest go to the unaligned kernels. Subtract delegates
    // here through subtract(x, y) = add(x, negate(y)), so it is module-internal
    // rather than file-private.
    static Decimal128 addFnzFnz_rnd_ctxnull(Decimal128 x, boolean ySign, Decimal128 y, int rounding, Context ctxnull) {
        int qAligned = Math.min(d128_qExp(x), d128_qExp(y));
        int absXShift = d128_qExp(x) - qAligned; // one of these is zero
        int absYShift = d128_qExp(y) - qAligned; // one of these is zero
        if (absXShift + absYShift <= 4) {
            // exponents nearly aligned: align without overflowing 128 bits.
            U128 xCoeffAligned = (absXShift == 0)
                    ? new U128(d128_ubdLo64(x), d128_hi49(x))
                    : mulPow10_128_128(d128_ubdLo64(x), d128_hi49(x), absXShift);
            U128 yCoeffAligned = (absYShift == 0)
                    ? new U128(d128_ubdLo64(y), d128_hi49(y))
                    : mulPow10_128_128(d128_ubdLo64(y), d128_hi49(y), absYShift);

            boolean resultSign;
            U128 resultCoeff;
            if (d128_signFlag(x) == ySign) {
                resultSign = d128_signFlag(x);
                resultCoeff = add_128_128x128(xCoeffAligned.dw0, xCoeffAligned.dw1, yCoeffAligned.dw0, yCoeffAligned.dw1);
            } else {
                // aligned but signs differ: absolute difference; swapped means |x| < |y|.
                Diff128Swap ds = subAbs_d128swap_128x128(xCoeffAligned.dw0, xCoeffAligned.dw1, yCoeffAligned.dw0, yCoeffAligned.dw1);
                if (isZero_bool_128(ds.diffDw0, ds.diffDw1)) {
                    return d128_zero(rounding == ROUND_TOWARD_NEGATIVE, qAligned);
                }
                resultSign = d128_signFlag(x) != ds.swap;
                resultCoeff = new U128(ds.diffDw0, ds.diffDw1);
            }
            if (isLt_pow10_34_bool_128(resultCoeff.dw0, resultCoeff.dw1)) {
                return new Decimal128(resultSign, qAligned, resultCoeff);
            }
            return finalize_128_ctxnull(resultSign, qAligned, resultCoeff, RESIDUE_EXACT, rounding, ctxnull);
        }
        // unaligned
        if (d128_signFlag(x) == ySign) {
            return addFnzFnzUnalignedLikeSign_rnd_ctxnull(x, ySign, y, rounding, ctxnull);
        } else {
            return addFnzFnzUnalignedUnlikeSign_rnd_ctxnull(x, ySign, y, rounding, ctxnull);
        }
    }

    private static Decimal128 addFnzFnzUnalignedLikeSign_rnd_ctxnull(Decimal128 x, boolean ySign, Decimal128 y, int rounding, Context ctxnull) {
        int xQ = d128_qExp(x);
        int yQ = d128_qExp(y);
        verify("", () -> xQ != yQ);
        verify("", () -> d128_signFlag(x) == ySign);

        Decimal128 m;
        Decimal128 n;
        int mQ;
        int nQ;
        if (xQ > yQ) {
            m = x;
            n = y;
            mQ = xQ;
            nQ = yQ;
        } else {
            m = y;
            n = x;
            mQ = yQ;
            nQ = xQ;
        }
        int mDigitLen = d128_digitLen(m);
        int qDelta = mQ - nQ;
        verify("", () -> qDelta > 0);
        int headroom = 34 - mDigitLen;
        int shiftLeft = Math.min(Math.max(headroom, 0), qDelta);
        U128 zCoeff = shiftLeft == (0) ? d128_u128(m) : mulPow10_128_128(d128_ubdLo64(m), d128_hi49(m), shiftLeft);
        int qAlign = mQ - shiftLeft;
        int shiftRight = qAlign - nQ;
        // MQ FAST TAIL: gap fully absorbed into m's headroom (shiftRight == 0), so n
        // already sits at the result scale and, being the same sign, its coefficient
        // simply adds. The sum is EXACT: skip the div-by-zero and residue finalize.
        if (shiftRight == 0) {
            U128 nCoeff = d128_u128(n);
            U128 sum = add_128_128x128(zCoeff.dw0, zCoeff.dw1, nCoeff.dw0, nCoeff.dw1);
            if (isLt_pow10_34_bool_128(sum.dw0, sum.dw1)) {
                return new Decimal128(d128_signFlag(x), qAlign, sum);
            }
            return finalize_128_ctxnull(d128_signFlag(x), qAlign, sum, RESIDUE_EXACT, rounding, ctxnull);
        }
        // Fully Swamped fast path: n lies strictly below the result's least-
        // significant digit (shiftRight > digitLen(n)), so its whole value is a
        // strictly-less-than-half sticky residue and adds nothing to the coefficient.
        // This is the dominant (~95%) far case; skip the wide divide and the add.
        // Output is identical to the divide path, which returns quot=0 / RESIDUE_LT_HALF.
        // (Borderline Swamped — shiftRight == digitLen(n) — is NOT taken here: its
        // residue is leading-digit-derived, so it falls through to the divide path.)
        if (shiftRight >= 35 || shiftRight > d128_digitLen(n)) {
            // zCoeff is m filled to <= 34 digits (< 10^34, nonzero); take the
            // specialized no-trim Fully Swamped entry. The discarded n is strictly
            // less than half a ULP, so the residue is LT_HALF.
            return finalizeSwampedFnz_128_ctxnull(d128_signFlag(x), qAlign, zCoeff, RESIDUE_LT_HALF, rounding, ctxnull);
        }
        Quot128Residue qr = div_128_pow10_checked_q128res(d128_u128(n), shiftRight);
        U128 q = fromLoHi_128_64x64(qr.quotDw0, qr.quotDw1);
        int residue = qr.residue;
        zCoeff = add_128_128x128(zCoeff.dw0, zCoeff.dw1, q.dw0, q.dw1);
        return finalizeAddSubFnz_128_ctxnull(d128_signFlag(x), qAlign, zCoeff, residue, rounding, ctxnull);
    }

    private static Decimal128 addFnzFnzUnalignedUnlikeSign_rnd_ctxnull(Decimal128 x, boolean ySign, Decimal128 y, int rounding, Context ctxnull) {
        verify("", () -> d128_qExp(x) != d128_qExp(y));
        verify("", () -> d128_signFlag(x) != ySign);
        int cmp = cmpMagFnzFnz(x, y);
        if (cmp > 0) {
            return subMagUnalignedFnzFnz_rnd_ctxnull(d128_signFlag(x), x, y, rounding, ctxnull);
        } else if (cmp < 0) {
            return subMagUnalignedFnzFnz_rnd_ctxnull(ySign, y, x, rounding, ctxnull);
        } else {
            return d128_zero(rounding == ROUND_TOWARD_NEGATIVE, Math.min(d128_qExp(x), d128_qExp(y)));
        }
    }

    private static Decimal128 addNonFinite_rnd_ctxnull(Decimal128 x, Decimal128 y, Context ctxnull) {
        if (d128_isNaN(x) || d128_isNaN(y)) {
            return ctxNanOperand2_ctxnull(ctxnull, x, y);
        }
        // at least one is Infinite
        verify("", () -> d128_isInfinite(x) || d128_isInfinite(y));
        if (d128_isFinite(x)) {
            return y;
        }
        if (d128_isFinite(y)) {
            return x;
        }
        if (d128_signFlag(x) == d128_signFlag(y)) {
            return x;
        }
        return ctxSignalInvalidOperation_ctxnull(ctxnull, MAGNITUDE_SUBTRACTION_OF_INFINITIES);
    }

    private static Decimal128 addNonFinite_rnd_ctx_internal_ctxnull(Decimal128 x, boolean ySign, Decimal128 y, Context ctxnull) {
        if (d128_isNaN(x) || d128_isNaN(y)) {
            return ctxNanOperand2_ctxnull(ctxnull, x, y);
        }
        // at least one is Infinite
        verify("", () -> d128_isInfinite(x) || d128_isInfinite(y));
        if (d128_isFinite(x)) {
            if (ySign == d128_signFlag(y)) {
                return y;
            } else {
                return d128_negate(y);
            }
        }
        if (d128_isFinite(y)) {
            return x;
        }
        if (d128_signFlag(x) == ySign) {
            return x;
        }
        return ctxSignalInvalidOperation_ctxnull(ctxnull, MAGNITUDE_SUBTRACTION_OF_INFINITIES);
    }

    public static Decimal128 preferMinimumQExp_exact_internal(boolean xSign, Decimal128 x, int otherExp) {
        int xQ = d128_qExp(x);
        U128 xCoeff = d128_u128(x);
        int delta = xQ - otherExp;
        if (delta <= 0) {
            if (xSign == d128_signFlag(x)) {
                return x;
            } else {
                return new Decimal128(xSign, xQ, xCoeff);
            }
        }
        int headroom = Math.max(0, 34 - d128_digitLen(x));
        if (headroom == 0) {
            if (xSign == d128_signFlag(x)) {
                return x;
            } else {
                return new Decimal128(xSign, xQ, xCoeff);
            }
        }
        int expRoom = xQ + 6176;
        int shiftLeft = Math.min(Math.min(headroom, delta), expRoom);
        U128 zCoeff = shiftLeft == (0) ? xCoeff : mulPow10_128_128(xCoeff.dw0, xCoeff.dw1, shiftLeft);
        int zQ = xQ - shiftLeft;
        verify("", () -> isCanonical34_128(zQ, zCoeff));
        return new Decimal128(xSign, zQ, zCoeff);
    }

    // ----- Shared helpers -----

    // Lowers x's exponent toward otherExp by scaling its coefficient up into the
    // free digits, exactly (the value is unchanged). Returns x unchanged when
    // there is no headroom or otherExp >= qExp(x). Shared with fma.
    public static Decimal128 preferMinimumQExp_exact(Decimal128 x, int otherExp) {
        boolean xSign = d128_signFlag(x);
        int xQ = d128_qExp(x);
        U128 xCoeff = d128_u128(x);
        int delta = xQ - otherExp;
        if (delta <= 0) {
            return x;
        }
        int headroom = Math.max(0, 34 - d128_digitLen(x));
        if (headroom == 0) {
            return x;
        }
        int expRoom = xQ + 6176;
        int shiftLeft = Math.min(Math.min(headroom, delta), expRoom);
        U128 zCoeff = shiftLeft == (0) ? xCoeff : mulPow10_128_128(xCoeff.dw0, xCoeff.dw1, shiftLeft);
        int zQ = xQ - shiftLeft;
        verify("", () -> isCanonical34_128(zQ, zCoeff));
        return new Decimal128(xSign, zQ, zCoeff);
    }

    // The round-05up route for add (Round05Up.java): toward zero, then fix the last
    // digit.
    static Decimal128 d128_add05Up_ctxnull(Decimal128 x, Decimal128 y, Context ctxnull) {
        Context tz = new Context(ROUND_TOWARD_ZERO);
        Decimal128 t = d128_add_slow_rnd_ctxnull(x, d128_signFlag(y), y, ROUND_TOWARD_ZERO, tz);
        return round05Up_finish_ctxnull(t, tz.flags, ctxnull);
    }
}
