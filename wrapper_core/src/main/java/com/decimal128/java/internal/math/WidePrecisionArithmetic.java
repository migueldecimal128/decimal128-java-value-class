// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.math;

import static com.decimal128.java.internal.math.FixedPointExpLog.p10lo;
import static com.decimal128.java.internal.math.FixedPointExpLog.wordsMultiply;
import static com.decimal128.java.internal.math.FixedPointExpLog.wordsNegate;
import static com.decimal128.java.internal.math.FixedPointExpLog.wordsSquare;
import static com.decimal128.java.internal.math.MultiPrecisionElementary.divide128By64;
import static com.decimal128.java.internal.math.MultiPrecisionElementary.unsignedToDouble;
import static com.decimal128.java.internal.primitive.DivPow10WordReciprocal.udiv128Pow10;

// Binary floating point of bn 64-bit words: add, multiply, divide, square root and times a power
// of ten, each right to a few last bits. Used at 4 words by FixedPointHyperbolic and at 6 and 12
// by WidePrecisionKernel. A port of decimal128-c's WidePrecisionArithmeticBody.h, itself ported
// from decimal128-c-libbid 648b420 (src/bid_wide_impl.h).
// A number is (-1)^neg * 0.w * 2^e, with the top bit of w set, or zero, with w all 0.
//
// In Java: the C includes its body once for each BN, naming the functions name_wBN; here one
// instance for each word count (W4, W6 and W12) carries bn, and its methods keep the C's names.
// The C's wf is WideFloat, a value record whose words are never written after it is made; the
// C's assignments to a copy's e or neg are withExponent and withSign. To allocate less, of(1) is
// made once, mulw multiplies by its one word in place, divw divides a word with no remainder above
// it in 64 bits, and add shifts b's words without copying them first: the same words as the C's.
final class WidePrecisionArithmetic {

    static final WidePrecisionArithmetic W4 = new WidePrecisionArithmetic(4);
    static final WidePrecisionArithmetic W6 = new WidePrecisionArithmetic(6);
    static final WidePrecisionArithmetic W12 = new WidePrecisionArithmetic(12);

    /// The number of words.
    final int bn;

    /// 1, made once: a WideFloat is never written.
    private final WideFloat one;

    private WidePrecisionArithmetic(int bn) {
        this.bn = bn;
        this.one = of(1);
    }

    /// (-1)^neg * 0.w * 2^e, w least significant word first.
    value record WideFloat(long[] w, int e, boolean neg) {

        WideFloat withExponent(int newE) {
            return new WideFloat(w, newE, neg);
        }

        WideFloat withSign(boolean newNeg) {
            return new WideFloat(w, e, newNeg);
        }
    }

    boolean isZero(WideFloat a) {
        return a.w()[bn - 1] == 0;
    }

    private static int bitLen(long w) {
        return 64 - Long.numberOfLeadingZeros(w);
    }

    WideFloat norm(long[] w, int n, int e, boolean neg) { // n words, at least bn + 1
        long[] r = new long[bn];
        int top = n - 1;
        while ((top >= 0) && (w[top] == 0)) {
            top--;
        }
        if (top < 0) {
            return new WideFloat(r, 0, false);
        }
        int sh = 64 - bitLen(w[top]);
        for (int i = 0; i < bn; i++) {
            long hi = (top - i >= 0) ? w[top - i] : 0, lo = (top - i - 1 >= 0) ? w[top - i - 1] : 0;
            r[bn - 1 - i] = (sh == 0) ? hi : ((hi << sh) | (lo >>> (64 - sh)));
        }
        return new WideFloat(r, e - 64 * (n - 1 - top) - sh, neg);
    }

    WideFloat of(long v) {
        if ((v == 1) && (one != null)) {
            return one;
        }
        long[] w = new long[bn + 1];
        w[bn] = (v < 0) ? -v : v;
        return norm(w, bn + 1, 64, v < 0);
    }

    WideFloat of128(long cLo, long cHi) {
        long[] w = new long[bn + 1];
        w[bn] = cHi;
        w[bn - 1] = cLo;
        return norm(w, bn + 1, 128, false);
    }

    WideFloat load(long[] c, int e) { // of 12 words
        long[] w = new long[bn];
        for (int i = 0; i < bn; i++) {
            w[i] = c[12 - bn + i];
        }
        return new WideFloat(w, e, false);
    }

    WideFloat mul(WideFloat a, WideFloat b) {
        long[] p = new long[2 * bn];
        wordsMultiply(p, 0, a.w(), bn, b.w(), bn);
        return norm(p, 2 * bn, a.e() + b.e(), a.neg() != b.neg());
    }

    /// a^2, the same as mul(a, a): the exact square, normalized.
    WideFloat sqr(WideFloat a) {
        long[] p = new long[2 * bn];
        wordsSquare(p, 0, a.w(), bn);
        return norm(p, 2 * bn, 2 * a.e(), false);
    }

    WideFloat mulw(WideFloat a, long m) {
        long[] p = new long[bn + 1], w = a.w();
        long c = 0;
        for (int j = 0; j < bn; j++) { // the C's words_mul(p, &m, 1, a.w, BN)
            long lo = m * w[j] + c;
            c = Math.unsignedMultiplyHigh(m, w[j]) + ((Long.compareUnsigned(lo, c) < 0) ? 1 : 0);
            p[j] = lo;
        }
        p[bn] = c;
        return norm(p, bn + 1, a.e() + 64, a.neg());
    }

    WideFloat divw(WideFloat a, long d) {
        long[] q = new long[bn + 2];
        long r = 0;
        for (int i = bn + 1; i >= 0; i--) {
            long lo = (i >= 2) ? a.w()[i - 2] : 0;
            q[i] = (r == 0) ? Long.divideUnsigned(lo, d) : divide128By64(r, lo, d);
            r = lo - q[i] * d; // the remainder, below d
        }
        return norm(q, bn + 2, a.e(), a.neg());
    }

    /// a / 10^k, k from 0 to 19: divw by 10^k with reciprocal multiplies, no divide (the C's
    /// divPow10w).
    WideFloat divPow10w(WideFloat a, int k) {
        long[] q = new long[bn + 2];
        long d = p10lo(k), r = 0;
        for (int i = bn + 1; i >= 0; i--) {
            long lo = (i >= 2) ? a.w[i - 2] : 0;
            q[i] = udiv128Pow10(r, lo, k);
            r = lo - q[i] * d;
        }
        return norm(q, bn + 2, a.e, a.neg);
    }

    WideFloat negate(WideFloat a) {
        return a.withSign(!a.neg());
    }

    WideFloat scale(WideFloat a, int n) {
        return a.withExponent(a.e() + n);
    }

    WideFloat add(WideFloat a, WideFloat b) {
        if (isZero(a)) {
            return b;
        }
        if (isZero(b)) {
            return a;
        }
        if (a.e() < b.e()) {
            WideFloat t = a;
            a = b;
            b = t;
        }
        if (a.e() - b.e() > 64 * (bn + 1)) {
            return a;
        }
        long[] x = new long[bn + 2], z = new long[bn + 2], bw = b.w();
        long c = 0;
        for (int i = 0; i < bn; i++) {
            x[i + 1] = a.w()[i];
        }
        // z = y >> (a.e - b.e), y being b.w one word up (the C's words_shr(z, BN + 2, y, BN + 2, ...))
        int shift = a.e() - b.e(), ws = shift >> 6, bs = shift & 63;
        for (int i = 0; i < bn + 2; i++) {
            int k = i + ws; // y[k] is bw[k - 1]
            long lo = ((k >= 1) && (k <= bn)) ? bw[k - 1] : 0, hi = ((k + 1 >= 1) && (k + 1 <= bn)) ? bw[k] : 0;
            z[i] = (bs == 0) ? lo : ((lo >>> bs) | (hi << (64 - bs)));
        }
        if (a.neg() == b.neg()) {
            for (int i = 0; i < bn + 2; i++) {
                long s = x[i] + z[i] + c;
                c = ((x[i] & z[i]) | ((x[i] | z[i]) & ~s)) >>> 63; // the C's addCarry64
                x[i] = s;
            }
            return norm(x, bn + 2, a.e() + 64, a.neg());
        }
        for (int i = 0; i < bn + 2; i++) {
            long d = x[i] - z[i] - c;
            c = ((~x[i] & z[i]) | (~(x[i] ^ z[i]) & d)) >>> 63; // the C's subBorrow64
            x[i] = d;
        }
        if (c != 0) {
            wordsNegate(x, bn + 2);
        }
        return norm(x, bn + 2, a.e() + 64, a.neg() != (c != 0));
    }

    WideFloat sub(WideFloat a, WideFloat b) {
        return add(a, negate(b));
    }

    double toDouble(WideFloat a) { // for |exponent| below 1000
        double d = Math.scalb(unsignedToDouble(a.w()[bn - 1]) + unsignedToDouble(a.w()[bn - 2]) * 0x1p-64, a.e() - 64);
        return a.neg() ? -d : d;
    }

    WideFloat ofDouble(double d) {
        // the C's frexp: d = m 2^e, m in [0.5, 1), or both 0
        int e = (d == 0) ? 0 : Math.getExponent(d) + 1;
        double m = Math.scalb(d, -e);
        return scale(of((long) Math.scalb(m, 53)), e - 53);
    }

    WideFloat inv(WideFloat a) {
        int e = a.e();
        a = a.withExponent(0);
        WideFloat r = ofDouble(1 / toDouble(a));
        for (int bits = 50; bits < 64 * bn; bits *= 2) {
            r = add(r, mul(r, sub(of(1), mul(a, r))));
        }
        return scale(r, -e);
    }

    WideFloat div(WideFloat a, WideFloat b) {
        return mul(a, inv(b));
    }

    /// a * 10^j
    WideFloat pow10(WideFloat a, int j) {
        int n = (j < 0) ? -j : j;
        if (n <= 76) {
            for (; n > 0; n -= 19) {
                int t = (n < 19) ? n : 19;
                a = (j < 0) ? divPow10w(a, t) : mulw(a, p10lo(t));
            }
            return a;
        }
        WideFloat r = of(1), p = of(10);
        for (; n > 0; n >>= 1) {
            if ((n & 1) != 0) {
                r = mul(r, p);
            }
            p = sqr(p);
        }
        return (j < 0) ? div(a, r) : mul(a, r);
    }

    WideFloat sqrt(WideFloat a) { // a >= 0
        if (isZero(a)) {
            return a;
        }
        int half = a.e() >> 1;
        a = a.withExponent(a.e() & 1);
        WideFloat r = ofDouble(1 / Math.sqrt(toDouble(a)));
        for (int bits = 50; bits < 64 * bn; bits *= 2) {
            WideFloat t = sub(of(1), mul(a, sqr(r)));
            r = add(r, scale(mul(r, t), -1));
        }
        return scale(mul(a, r), half);
    }
}
