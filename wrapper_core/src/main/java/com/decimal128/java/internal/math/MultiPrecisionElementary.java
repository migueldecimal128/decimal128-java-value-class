// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.math;

import static com.decimal128.java.Decimal128.d128_isInfinite;
import static com.decimal128.java.Decimal128.d128_qExp;
import static com.decimal128.java.Decimal128.d128_signFlag;
import static com.decimal128.java.Decimal128.d128_u128;
import static com.decimal128.java.internal.core.Finalize.finalize_128_ctxnull;
import static com.decimal128.java.internal.math.ElementaryTables.MULTI_PRECISION_LN10_WORDS;
import static com.decimal128.java.internal.math.ElementaryTables.MULTI_PRECISION_LN2_WORDS;
import static com.decimal128.java.internal.math.ElementaryTables.POWER_OF_TEN_RECIPROCALS;
import static com.decimal128.java.internal.primitive.PrimitiveTables.pow10_128_dw0;
import static com.decimal128.java.internal.primitive.PrimitiveTables.pow10_128_dw1;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_EXACT;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_LT_HALF;
import static com.decimal128.java.internal.primitive.U128Arith.fromLoHi_128_64x64;
import static com.decimal128.java.internal.primitive.DivPow10WordReciprocal.udiv128Pow10;
import static com.decimal128.java.internal.primitive.ReciprocalDivMG.vReciprocal_64_64_mgNewton;

import com.decimal128.java.Decimal128;
import com.decimal128.java.internal.core.Context;
import com.decimal128.java.internal.primitive.U128;

// A small multiple-precision binary floating-point arithmetic, and the correctly
// rounded evaluation built on it: a port of decimal128-c's MultiPrecisionElementary.c,
// itself a port of Go's math/decimal (internal/decimal mp.go and elementary.go), so
// that exp, log, log10, rootn, pow, pown and compound give Go's results bit for bit.
// exp10, ln(1 + x), log2(1 + x), log10(1 + x), e^x - 1 and 10^x - 1, which Go did not
// have when this was ported, use the same evaluation; exp2, log2 and 2^x - 1 are ported
// from Go's later expBaseDec, log2Dec and expm1Dec.
//
// Every operation takes its precision n, in 64-bit words, and truncates its result
// toward zero to n words. An evaluation computes its value at 3 words, takes 37 digits
// (the format's 34 and 3 more), and redoes it at twice the precision if an error of the
// evaluation could change those digits (Ziv's strategy).
//
// Function by function it follows the C, so that its results are the C's; each
// function's comment gives the Go name it ports. In Java:
//   - a 64-bit word is a long, compared, divided and shifted as unsigned
//     (Long.compareUnsigned, Long.divideUnsigned, >>>); Go's bits.Mul64 is
//     Math.unsignedMultiplyHigh and a product, and the carry and borrow of bits.Add64 and
//     bits.Sub64 come from carryOfSum and borrowOfDifference;
//   - a function the C gives a remainder through a pointer returns the quotient only:
//     the remainder, below the divisor, is the dividend's low word less quotient times
//     divisor (remainderOfDivision);
//   - Go's slices are an array, an offset and a length (MultiWordFloat), and the words
//     of an evaluation come from a store (WordArena): a 128-word array first, which every
//     pass in the test inputs fits, and the full 4096-word store of the C only for a pass
//     that does not fit in it (see evaluateWithRisingPrecision);
//   - Java's shifts take the count mod 64, so a shift the C guards (shiftRightOrZero)
//     stays guarded, and every other shift is by less than 64 as in the C.
final class MultiPrecisionElementary {

    private MultiPrecisionElementary() {
    }

    // MARK: - Words

    /// shiftRightOrZero is Go's shr.
    private static long shiftRightOrZero(long x, int s) {
        return (s >= 64) ? 0L : x >>> s;
    }

    /// leadingZeros64 is Go's lz64.
    private static int leadingZeros64(long x) {
        return Long.numberOfLeadingZeros(x);
    }

    /// bitLength64 is Go's len64.
    private static int bitLength64(long x) {
        return 64 - Long.numberOfLeadingZeros(x);
    }

    /// pow10_64 returns 10^k, for k in [0, 19].
    private static long pow10_64(int k) {
        return pow10_128_dw0(k);
    }

    /// carryOfSum is the carry out of a + b + c (c 0 or 1), whose 64-bit sum is sum: Go's
    /// bits.Add64's carry.
    private static long carryOfSum(long a, long b, long sum) {
        return ((a & b) | ((a | b) & ~sum)) >>> 63;
    }

    /// borrowOfDifference is the borrow out of a - b - c (c 0 or 1), whose 64-bit
    /// difference is difference: Go's bits.Sub64's borrow.
    private static long borrowOfDifference(long a, long b, long difference) {
        return ((~a & b) | (~(a ^ b) & difference)) >>> 63;
    }

    /// isBelow is the unsigned a < b.
    private static boolean isBelow(long a, long b) {
        return Long.compareUnsigned(a, b) < 0;
    }

    /// remainderOfDivision returns the remainder of a division whose dividend has the low
    /// word low, by divisor, with the quotient quotient: below the divisor, so its low word.
    private static long remainderOfDivision(long low, long quotient, long divisor) {
        return low - quotient * divisor;
    }

    /// divide128By64 is Go's bits.Div64, for hi < d: the quotient of hi*2^64 + lo by d
    /// (Hacker's Delight's divlu, on 32-bit halves).
    static long divide128By64(long hi, long lo, long d) {
        final long base = 1L << 32;
        int s = Long.numberOfLeadingZeros(d);
        long v = d << s;
        long vn1 = v >>> 32;
        long vn0 = v & 0xffffffffL;
        long un32 = (s == 0) ? hi : ((hi << s) | (lo >>> (64 - s)));
        long un10 = lo << s;
        long un1 = un10 >>> 32;
        long un0 = un10 & 0xffffffffL;
        long q1 = Long.divideUnsigned(un32, vn1);
        long rhat = un32 - q1 * vn1;
        while (Long.compareUnsigned(q1, base) >= 0 || Long.compareUnsigned(q1 * vn0, (rhat << 32) + un1) > 0) {
            q1 -= 1;
            rhat += vn1;
            if (Long.compareUnsigned(rhat, base) >= 0) {
                break;
            }
        }
        long un21 = (un32 << 32) + un1 - q1 * v;
        long q0 = Long.divideUnsigned(un21, vn1);
        rhat = un21 - q0 * vn1;
        while (Long.compareUnsigned(q0, base) >= 0 || Long.compareUnsigned(q0 * vn0, (rhat << 32) + un0) > 0) {
            q0 -= 1;
            rhat += vn1;
            if (Long.compareUnsigned(rhat, base) >= 0) {
                break;
            }
        }
        return (q1 << 32) + q0;
    }

    // MARK: - Multi-word floats (Go's mpf) and the arena

    /// A MultiWordFloat (Go's mpf) is the number (-1)^negative * words * 2^binaryExponent,
    /// where words is the integer whose wordCount words, least significant first, are
    /// words[offset ..< offset + wordCount]. A nonzero MultiWordFloat returned by a
    /// function here is normalized: the top bit of its last word is set. wordCount 0 is
    /// zero (Go's nil slice), and its words are never read. Immutable: the C's changes
    /// to a copy are new values here.
    static value class MultiWordFloat {
        final long[] words;
        final int offset;
        final int wordCount;
        final int binaryExponent;
        final boolean negative;

        MultiWordFloat(long[] words, int offset, int wordCount, int binaryExponent, boolean negative) {
            this.words = words;
            this.offset = offset;
            this.wordCount = wordCount;
            this.binaryExponent = binaryExponent;
            this.negative = negative;
        }

        /// word returns word i, least significant first.
        long word(int i) {
            return words[offset + i];
        }

        MultiWordFloat withNegative(boolean neg) {
            return (neg == negative) ? this : new MultiWordFloat(words, offset, wordCount, binaryExponent, neg);
        }
    }

    private static final long[] NO_WORDS = new long[0];

    private static final MultiWordFloat MULTI_WORD_FLOAT_ZERO = new MultiWordFloat(NO_WORDS, 0, 0, 0, false);

    /// binaryExponentAbove (Go's top) returns the exponent of the power of two just above |x|.
    private static int binaryExponentAbove(MultiWordFloat x) {
        return x.binaryExponent + 64 * x.wordCount;
    }

    /// The words of one evaluation (Go's arena), and the outcome of the evaluation (the
    /// C's ev, which its functions set through a pointer). overflowed is set when a
    /// request does not fit, and the evaluation's value is not used. In the small store
    /// (evaluateWithRisingPrecision) such a request is given words of the full store,
    /// allocated then, so that the pass goes on over words of its own (a value computed
    /// over words handed out twice could index outside an array). In the full store it is
    /// given the store's first words again, so that nothing is written outside it
    /// (evaluateWithRisingPrecision sizes its precisions to the full store; this is the
    /// backstop). taken is the array of the words the last request was given.
    static final class WordArena {
        final long[] words;
        int used;
        final int capacity;
        boolean overflowed;
        long[] fullStore; // the small store's spill: the full store
        int fullStoreUsed;
        long[] taken;
        int outcome;

        WordArena(long[] words, int capacity) {
            this.words = words;
            this.capacity = capacity;
        }
    }

    /// arenaTakeWords is Go's arenaWords: it returns the offset of k words in a.taken.
    private static int arenaTakeWords(WordArena a, int k) {
        if (a.used + k > a.capacity) {
            return arenaTakeWordsBeyond(a, k);
        }
        a.taken = a.words;
        int w = a.used;
        a.used += k;
        return w;
    }

    /// arenaTakeWordsBeyond answers a request the store has no room for (see WordArena).
    private static int arenaTakeWordsBeyond(WordArena a, int k) {
        a.overflowed = true;
        if (a.capacity >= EVALUATION_STORE_WORDS) {
            a.taken = a.words;
            return 0; // k is far below capacity: see evaluateWithRisingPrecision
        }
        if (a.fullStore == null) {
            a.fullStore = new long[EVALUATION_STORE_WORDS];
        }
        if (a.fullStoreUsed + k > EVALUATION_STORE_WORDS) {
            a.fullStoreUsed = 0; // past any pass the small store serves: its value is not used anyway
        }
        a.taken = a.fullStore;
        int w = a.fullStoreUsed;
        a.fullStoreUsed += k;
        return w;
    }

    /// copyWords copies k words from s at so to d at dof, ascending, so d may overlap s
    /// from below. Up to six words are stored one by one: System.arraycopy costs more than
    /// the copy at the sizes these evaluations use (3 to 6 words at the first precision).
    private static void copyWords(long[] d, int dof, long[] s, int so, int k) {
        if (k > 6) {
            System.arraycopy(s, so, d, dof, k);
            return;
        }
        if (k > 0) {
            d[dof] = s[so];
        }
        if (k > 1) {
            d[dof + 1] = s[so + 1];
        }
        if (k > 2) {
            d[dof + 2] = s[so + 2];
        }
        if (k > 3) {
            d[dof + 3] = s[so + 3];
        }
        if (k > 4) {
            d[dof + 4] = s[so + 4];
        }
        if (k > 5) {
            d[dof + 5] = s[so + 5];
        }
    }

    /// zeroWords sets k words of d at dof to 0, storing up to six one by one, as copyWords does.
    private static void zeroWords(long[] d, int dof, int k) {
        if (k > 6) {
            java.util.Arrays.fill(d, dof, dof + k, 0L);
            return;
        }
        if (k > 0) {
            d[dof] = 0;
        }
        if (k > 1) {
            d[dof + 1] = 0;
        }
        if (k > 2) {
            d[dof + 2] = 0;
        }
        if (k > 3) {
            d[dof + 3] = 0;
        }
        if (k > 4) {
            d[dof + 4] = 0;
        }
        if (k > 5) {
            d[dof + 5] = 0;
        }
    }

    /// arenaTakeZeroedWords is Go's arenaZeros.
    private static int arenaTakeZeroedWords(WordArena a, int k) {
        int w = arenaTakeWords(a, k);
        zeroWords(a.taken, w, k);
        return w;
    }

    /// arenaCurrentMark is Go's arenaMark.
    private static int arenaCurrentMark(WordArena a) {
        return a.used;
    }

    /// arenaReleaseToMark is Go's arenaRelease.
    private static void arenaReleaseToMark(WordArena a, int m) {
        a.used = m;
    }

    /// arenaReleaseKeeping (Go's ret) gives back the words handed out since m, and returns
    /// x in words of its own (x may be among those given back).
    private static MultiWordFloat arenaReleaseKeeping(WordArena a, int m, MultiWordFloat x) {
        arenaReleaseToMark(a, m);
        if (x.wordCount == 0) {
            return x;
        }
        int w = arenaTakeWords(a, x.wordCount);
        long[] wa = a.taken;
        copyWords(wa, w, x.words, x.offset, x.wordCount); // w is at or below x's words: an ascending copy
        return new MultiWordFloat(wa, w, x.wordCount, x.binaryExponent, x.negative);
    }

    /// copyIntoSlot (Go's mpKeep) copies x, of at most the slot's words, into the slot at
    /// so in s.
    private static MultiWordFloat copyIntoSlot(long[] s, int so, MultiWordFloat x) {
        if (x.wordCount == 0) {
            return x;
        }
        copyWords(s, so, x.words, x.offset, x.wordCount);
        return new MultiWordFloat(s, so, x.wordCount, x.binaryExponent, x.negative);
    }

    /// normalizeIntoWords (Go's mpNormTo) sets m (n words at mo), which must not overlap
    /// w, to the first n words of the integer w (l words at wo), and returns (-1)^neg * w
    /// * 2^exp truncated to them.
    private static MultiWordFloat normalizeIntoWords(long[] m, int mo, int n, long[] w, int wo, int l, int exp,
                                                     boolean neg) {
        while (l > 0 && w[wo + l - 1] == 0) {
            l--;
        }
        if (l == 0) {
            return MULTI_WORD_FLOAT_ZERO;
        }
        int lz = leadingZeros64(w[wo + l - 1]);
        int d = l - n;
        if (d >= 0) {
            int s = wo + d;
            if (lz == 0) {
                copyWords(m, mo, w, s, n);
            } else {
                long lo = (d > 0) ? w[wo + d - 1] : 0;
                for (int i = 0; i < n; i++) {
                    long hi = w[s + i];
                    m[mo + i] = (hi << lz) | (lo >>> (64 - lz));
                    lo = hi;
                }
            }
            return new MultiWordFloat(m, mo, n, exp + 64 * d - lz, neg);
        }
        for (int i = n - 1; i >= 0; i--) {
            int j = l - n + i;
            long hi = 0;
            long lo = 0;
            if (j >= 0) {
                hi = w[wo + j];
            }
            if (j >= 1) {
                lo = w[wo + j - 1];
            }
            long v = hi << lz;
            if (lz != 0) {
                v |= lo >>> (64 - lz);
            }
            m[mo + i] = v;
        }
        return new MultiWordFloat(m, mo, n, exp + 64 * (l - n) - lz, neg);
    }

    /// oneIntoWords sets m (n words at mo) to 1 and returns it: normalizeIntoWords(m, n,
    /// {1}, 1, 0, false), the C's way of making 1 in a slot.
    private static MultiWordFloat oneIntoWords(long[] m, int mo, int n) {
        zeroWords(m, mo, n - 1);
        m[mo + n - 1] = 1L << 63;
        return new MultiWordFloat(m, mo, n, 64 * (1 - n) - 63, false);
    }

    /// normalizeInArena is Go's mpNorm, of x's words and sign.
    private static MultiWordFloat normalizeInArena(WordArena a, int n, MultiWordFloat x) {
        int m = arenaTakeWords(a, n);
        return normalizeIntoWords(a.taken, m, n, x.words, x.offset, x.wordCount, x.binaryExponent, x.negative);
    }

    /// floatFromWord is Go's mpWord.
    private static MultiWordFloat floatFromWord(WordArena a, int n, long w) {
        if (w == 0) {
            return MULTI_WORD_FLOAT_ZERO;
        }
        int m = arenaTakeZeroedWords(a, n);
        long[] ma = a.taken;
        int lz = leadingZeros64(w);
        ma[m + n - 1] = w << lz;
        return new MultiWordFloat(ma, m, n, 64 * (1 - n) - lz, false);
    }

    /// floatFromUnsigned128 is Go's mpInt.
    private static MultiWordFloat floatFromUnsigned128(WordArena a, int n, long hi, long lo) {
        if (hi == 0) {
            return floatFromWord(a, n, lo);
        }
        int m = arenaTakeZeroedWords(a, n);
        long[] ma = a.taken;
        int lz = leadingZeros64(hi);
        if (lz != 0) {
            hi = (hi << lz) | (lo >>> (64 - lz));
            lo = lo << lz;
        }
        ma[m + n - 1] = hi;
        if (n >= 2) {
            ma[m + n - 2] = lo;
        }
        return new MultiWordFloat(ma, m, n, 64 * (2 - n) - lz, false);
    }

    /// negateFloat is Go's mpNeg.
    private static MultiWordFloat negateFloat(MultiWordFloat x) {
        return x.withNegative(!x.negative);
    }

    /// scaleByPowerOfTwo is Go's mpShift.
    private static MultiWordFloat scaleByPowerOfTwo(MultiWordFloat x, int k) {
        if (x.wordCount == 0) {
            return x;
        }
        return new MultiWordFloat(x.words, x.offset, x.wordCount, x.binaryExponent + k, x.negative);
    }

    // MARK: - Three words

    /// topThreeWordsOfProduct (Go's top3) sets z to the first 192 bits of w, the product of
    /// two three-word numbers whose top bits are set, and returns how far it shifted them up.
    private static int topThreeWordsOfProduct(long[] z, int zo, long[] w) {
        int s = (int) ((~w[5]) >>> 63);
        z[zo] = (w[3] << s) | shiftRightOrZero(w[2], 64 - s);
        z[zo + 1] = (w[4] << s) | shiftRightOrZero(w[3], 64 - s);
        z[zo + 2] = (w[5] << s) | shiftRightOrZero(w[4], 64 - s);
        return s;
    }

    /// multiplyThreeWords is Go's mulWords3: w = x * y, x and y three words at xo and yo.
    private static void multiplyThreeWords(long[] w, long[] x, int xo, long[] y, int yo) {
        long x0 = x[xo], x1 = x[xo + 1], x2 = x[xo + 2];
        long y0 = y[yo], y1 = y[yo + 1], y2 = y[yo + 2];
        long c;
        long s;
        long h0 = Math.unsignedMultiplyHigh(x0, y0), l0 = x0 * y0;
        long h1 = Math.unsignedMultiplyHigh(x0, y1), l1 = x0 * y1;
        long h2 = Math.unsignedMultiplyHigh(x0, y2), l2 = x0 * y2;
        long w0 = l0;
        long w1 = l1 + h0;
        c = carryOfSum(l1, h0, w1);
        long w2 = l2 + h1 + c;
        c = carryOfSum(l2, h1, w2);
        long w3 = h2 + c;

        h0 = Math.unsignedMultiplyHigh(x1, y0);
        l0 = x1 * y0;
        h1 = Math.unsignedMultiplyHigh(x1, y1);
        l1 = x1 * y1;
        h2 = Math.unsignedMultiplyHigh(x1, y2);
        l2 = x1 * y2;
        s = w1 + l0;
        c = carryOfSum(w1, l0, s);
        w1 = s;
        s = w2 + l1 + c;
        c = carryOfSum(w2, l1, s);
        w2 = s;
        s = w3 + l2 + c;
        c = carryOfSum(w3, l2, s);
        w3 = s;
        long w4 = c;
        s = w2 + h0;
        c = carryOfSum(w2, h0, s);
        w2 = s;
        s = w3 + h1 + c;
        c = carryOfSum(w3, h1, s);
        w3 = s;
        w4 += h2 + c;

        h0 = Math.unsignedMultiplyHigh(x2, y0);
        l0 = x2 * y0;
        h1 = Math.unsignedMultiplyHigh(x2, y1);
        l1 = x2 * y1;
        h2 = Math.unsignedMultiplyHigh(x2, y2);
        l2 = x2 * y2;
        s = w2 + l0;
        c = carryOfSum(w2, l0, s);
        w2 = s;
        s = w3 + l1 + c;
        c = carryOfSum(w3, l1, s);
        w3 = s;
        s = w4 + l2 + c;
        c = carryOfSum(w4, l2, s);
        w4 = s;
        long w5 = c;
        s = w3 + h0;
        c = carryOfSum(w3, h0, s);
        w3 = s;
        s = w4 + h1 + c;
        c = carryOfSum(w4, h1, s);
        w4 = s;
        w5 += h2 + c;

        w[0] = w0;
        w[1] = w1;
        w[2] = w2;
        w[3] = w3;
        w[4] = w4;
        w[5] = w5;
    }

    /// squareThreeWords is Go's sqrWords3: w = x * x, x three words at xo.
    private static void squareThreeWords(long[] w, long[] x, int xo) {
        long x0 = x[xo], x1 = x[xo + 1], x2 = x[xo + 2];
        long c;
        long h01 = Math.unsignedMultiplyHigh(x0, x1), c1 = x0 * x1;
        long h02 = Math.unsignedMultiplyHigh(x0, x2), l02 = x0 * x2;
        long h12 = Math.unsignedMultiplyHigh(x1, x2), l12 = x1 * x2;
        long c2 = h01 + l02;
        c = carryOfSum(h01, l02, c2);
        long c3 = h02 + l12 + c;
        c = carryOfSum(h02, l12, c3);
        long c4 = h12 + c;

        long h0 = Math.unsignedMultiplyHigh(x0, x0), w0 = x0 * x0;
        long h1 = Math.unsignedMultiplyHigh(x1, x1), l1 = x1 * x1;
        long h2 = Math.unsignedMultiplyHigh(x2, x2), l2 = x2 * x2;
        long a = c1 << 1;
        long w1 = a + h0;
        c = carryOfSum(a, h0, w1);
        a = (c2 << 1) | (c1 >>> 63);
        long w2 = a + l1 + c;
        c = carryOfSum(a, l1, w2);
        a = (c3 << 1) | (c2 >>> 63);
        long w3 = a + h1 + c;
        c = carryOfSum(a, h1, w3);
        a = (c4 << 1) | (c3 >>> 63);
        long w4 = a + l2 + c;
        c = carryOfSum(a, l2, w4);
        long w5 = (c4 >>> 63) + h2 + c;

        w[0] = w0;
        w[1] = w1;
        w[2] = w2;
        w[3] = w3;
        w[4] = w4;
        w[5] = w5;
    }

    /// powerOfThreeWords (Go's powWords3) sets r to b^u for u >= 1, b the three-word number
    /// (at bo) b * 2^bexp with its top bit set, and returns r's exponent.
    private static int powerOfThreeWords(long[] r, long[] b, int bo, int bexp, long u) {
        r[0] = b[bo];
        r[1] = b[bo + 1];
        r[2] = b[bo + 2];
        int exp = bexp;
        long[] w = new long[6];
        for (int i = bitLength64(u) - 2; i >= 0; i--) {
            squareThreeWords(w, r, 0);
            exp = 2 * exp + 3 * 64 - topThreeWordsOfProduct(r, 0, w);
            if (((u >>> i) & 1) != 0) {
                multiplyThreeWords(w, r, 0, b, bo);
                exp += bexp + 3 * 64 - topThreeWordsOfProduct(r, 0, w);
            }
        }
        return exp;
    }

    // MARK: - Arithmetic

    /// multiplyFloats is Go's mpMul.
    private static MultiWordFloat multiplyFloats(WordArena a, int n, MultiWordFloat x, MultiWordFloat y) {
        if (x.wordCount == 0 || y.wordCount == 0) {
            return MULTI_WORD_FLOAT_ZERO;
        }
        int r = arenaTakeWords(a, n);
        long[] ra = a.taken;
        if (n == 3 && x.wordCount <= 3 && y.wordCount <= 3) {
            long[] xs = new long[3];
            long[] ys = new long[3];
            long[] w = new long[6];
            for (int i = 0; i < x.wordCount; i++) {
                xs[3 - x.wordCount + i] = x.word(i);
            }
            for (int i = 0; i < y.wordCount; i++) {
                ys[3 - y.wordCount + i] = y.word(i);
            }
            multiplyThreeWords(w, xs, 0, ys, 0);
            int exp = x.binaryExponent + y.binaryExponent + 64 * (x.wordCount + y.wordCount - 3);
            int shift = topThreeWordsOfProduct(ra, r, w);
            return new MultiWordFloat(ra, r, 3, exp - shift, x.negative != y.negative);
        }
        int m = arenaCurrentMark(a);
        int lw = x.wordCount + y.wordCount;
        int w = arenaTakeZeroedWords(a, lw);
        long[] wa = a.taken;
        for (int i = 0; i < x.wordCount; i++) {
            long c = 0;
            long xi = x.word(i);
            for (int j = 0; j < y.wordCount; j++) {
                long yj = y.word(j);
                long hi = Math.unsignedMultiplyHigh(xi, yj);
                long lo = xi * yj;
                long t = wa[w + i + j];
                long s = lo + t;
                long c1 = carryOfSum(lo, t, s);
                long s2 = s + c;
                long c2 = carryOfSum(s, c, s2);
                wa[w + i + j] = s2;
                c = hi + c1 + c2;
            }
            wa[w + i + y.wordCount] = c;
        }
        MultiWordFloat z = normalizeIntoWords(ra, r, n, wa, w, lw, x.binaryExponent + y.binaryExponent,
                                              x.negative != y.negative);
        arenaReleaseToMark(a, m);
        return z;
    }

    /// multiplyFloatByWord is Go's mpMulWord.
    private static MultiWordFloat multiplyFloatByWord(WordArena a, int n, MultiWordFloat x, long w) {
        if (x.wordCount == 0 || w == 0) {
            return MULTI_WORD_FLOAT_ZERO;
        }
        int r = arenaTakeWords(a, n);
        long[] ra = a.taken;
        int m = arenaCurrentMark(a);
        int p = arenaTakeWords(a, x.wordCount + 1);
        long[] pa = a.taken;
        long c = 0;
        for (int i = 0; i < x.wordCount; i++) {
            long xi = x.word(i);
            long hi = Math.unsignedMultiplyHigh(xi, w);
            long lo = xi * w;
            long s = lo + c;
            long c1 = carryOfSum(lo, c, s);
            pa[p + i] = s;
            c = hi + c1;
        }
        pa[p + x.wordCount] = c;
        MultiWordFloat z = normalizeIntoWords(ra, r, n, pa, p, x.wordCount + 1, x.binaryExponent, x.negative);
        arenaReleaseToMark(a, m);
        return z;
    }

    /// divideBySmallWord (Go's divSmall) returns the quotient of hi*2^64 + lo by d, for hi <
    /// d < 2^32 (the remainder is remainderOfDivision(lo, quotient, d)).
    private static long divideBySmallWord(long hi, long lo, long d) {
        long t = (hi << 32) | (lo >>> 32);
        long qh = Long.divideUnsigned(t, d);
        long r = Long.remainderUnsigned(t, d);
        t = (r << 32) | (lo & 0xffffffffL);
        return (qh << 32) | Long.divideUnsigned(t, d);
    }

    /// divideFloatByPowerOfTen (the C's divideFloatByPowerOfTen) is divideFloatByWord(a, n,
    /// x, 10^k), k from 0 to 19, with reciprocal multiplies in place of the divides: the same
    /// quotient words.
    private static MultiWordFloat divideFloatByPowerOfTen(WordArena a, int n, MultiWordFloat x, int k) {
        if (x.wordCount == 0) {
            return MULTI_WORD_FLOAT_ZERO;
        }
        int r = arenaTakeWords(a, n);
        long[] ra = a.taken;
        int m = arenaCurrentMark(a);
        int kw = Math.max(n - x.wordCount, 0) + 1;
        int lq = x.wordCount + kw;
        int q = arenaTakeWords(a, lq);
        long[] qa = a.taken;
        long w = pow10_64(k), rem = 0;
        for (int i = x.wordCount - 1; i >= 0; i--) {
            long xi = x.word(i);
            long qi = udiv128Pow10(rem, xi, k);
            rem = remainderOfDivision(xi, qi, w);
            qa[q + i + kw] = qi;
        }
        for (int i = kw - 1; i >= 0; i--) {
            long qi = udiv128Pow10(rem, 0, k);
            rem = remainderOfDivision(0, qi, w);
            qa[q + i] = qi;
        }
        MultiWordFloat z = normalizeIntoWords(ra, r, n, qa, q, lq, x.binaryExponent - 64 * kw, x.negative);
        arenaReleaseToMark(a, m);
        return z;
    }

    /// divideFloatByWord is Go's mpDivWord.
    private static MultiWordFloat divideFloatByWord(WordArena a, int n, MultiWordFloat x, long w) {
        if (x.wordCount == 0) {
            return MULTI_WORD_FLOAT_ZERO;
        }
        int r = arenaTakeWords(a, n);
        long[] ra = a.taken;
        int m = arenaCurrentMark(a);
        int k = Math.max(n - x.wordCount, 0) + 1;
        int lq = x.wordCount + k;
        int q = arenaTakeWords(a, lq);
        long[] qa = a.taken;
        long rem = 0;
        if ((w >>> 32) == 0) {
            for (int i = x.wordCount - 1; i >= 0; i--) {
                long xi = x.word(i);
                long qi = divideBySmallWord(rem, xi, w);
                rem = remainderOfDivision(xi, qi, w);
                qa[q + i + k] = qi;
            }
            for (int i = k - 1; i >= 0; i--) {
                long qi = divideBySmallWord(rem, 0, w);
                rem = remainderOfDivision(0, qi, w);
                qa[q + i] = qi;
            }
        } else {
            for (int i = x.wordCount - 1; i >= 0; i--) {
                long xi = x.word(i);
                long qi = divide128By64(rem, xi, w);
                rem = remainderOfDivision(xi, qi, w);
                qa[q + i + k] = qi;
            }
            for (int i = k - 1; i >= 0; i--) {
                long qi = divide128By64(rem, 0, w);
                rem = remainderOfDivision(0, qi, w);
                qa[q + i] = qi;
            }
        }
        MultiWordFloat z = normalizeIntoWords(ra, r, n, qa, q, lq, x.binaryExponent - 64 * k, x.negative);
        arenaReleaseToMark(a, m);
        return z;
    }

    /// shiftWordsLeft (Go's shlWords) sets r (at ro), which is zero and long enough, to w (l
    /// words at wo) * 2^s.
    private static void shiftWordsLeft(long[] r, int ro, long[] w, int wo, int l, int s) {
        int ws = s / 64;
        int bs = s % 64;
        for (int i = 0; i < l; i++) {
            r[ro + i + ws] |= w[wo + i] << bs;
            if (bs != 0) {
                r[ro + i + ws + 1] = w[wo + i] >>> (64 - bs);
            }
        }
    }

    /// compareMagnitudes is Go's mpCmpAbs.
    private static int compareMagnitudes(MultiWordFloat x, MultiWordFloat y) {
        if (x.wordCount == 0 && y.wordCount == 0) {
            return 0;
        }
        if (x.wordCount == 0) {
            return -1;
        }
        if (y.wordCount == 0) {
            return 1;
        }
        if (binaryExponentAbove(x) != binaryExponentAbove(y)) {
            return (binaryExponentAbove(x) < binaryExponentAbove(y)) ? -1 : 1;
        }
        int i = x.wordCount - 1;
        int j = y.wordCount - 1;
        for (; i >= 0 && j >= 0; i--, j--) {
            if (x.word(i) != y.word(j)) {
                return isBelow(x.word(i), y.word(j)) ? -1 : 1;
            }
        }
        for (; i >= 0; i--) {
            if (x.word(i) != 0) {
                return 1;
            }
        }
        for (; j >= 0; j--) {
            if (y.word(j) != 0) {
                return -1;
            }
        }
        return 0;
    }

    /// addFloats is Go's mpAdd.
    private static MultiWordFloat addFloats(WordArena a, int n, MultiWordFloat x, MultiWordFloat y) {
        if (x.wordCount == 0) {
            return normalizeInArena(a, n, y);
        }
        if (y.wordCount == 0) {
            return normalizeInArena(a, n, x);
        }
        if (binaryExponentAbove(x) < binaryExponentAbove(y)) {
            MultiWordFloat t = x;
            x = y;
            y = t;
        }
        if (binaryExponentAbove(x) - binaryExponentAbove(y) > 64 * n + 64) {
            return normalizeInArena(a, n, x);
        }
        boolean sub = x.negative != y.negative;
        if (sub && compareMagnitudes(x, y) < 0) {
            MultiWordFloat t = x;
            x = y;
            y = t;
        }
        int r = arenaTakeWords(a, n);
        long[] ra = a.taken;
        int m = arenaCurrentMark(a);
        int e = Math.min(x.binaryExponent, y.binaryExponent);
        int sx = x.binaryExponent - e;
        int sy = y.binaryExponent - e;
        int l = Math.max(x.wordCount + sx / 64, y.wordCount + sy / 64) + 2;
        int p = arenaTakeZeroedWords(a, l);
        long[] pa = a.taken;
        shiftWordsLeft(pa, p, x.words, x.offset, x.wordCount, sx);
        int ws = sy / 64;
        int bs = sy % 64;
        long c = 0;
        long low = 0;
        int t = p + ws;
        for (int i = 0; i < y.wordCount; i++) {
            long w = y.word(i);
            long v = (w << bs) | low;
            low = 0;
            if (bs != 0) {
                low = w >>> (64 - bs);
            }
            long ti = pa[t + i];
            if (sub) {
                long d = ti - v - c;
                c = borrowOfDifference(ti, v, d);
                pa[t + i] = d;
            } else {
                long s = ti + v + c;
                c = carryOfSum(ti, v, s);
                pa[t + i] = s;
            }
        }
        for (int i = y.wordCount; (c | low) != 0; i++) {
            long ti = pa[t + i];
            if (sub) {
                long d = ti - low - c;
                c = borrowOfDifference(ti, low, d);
                pa[t + i] = d;
            } else {
                long s = ti + low + c;
                c = carryOfSum(ti, low, s);
                pa[t + i] = s;
            }
            low = 0;
        }
        MultiWordFloat z = normalizeIntoWords(ra, r, n, pa, p, l, e, x.negative);
        arenaReleaseToMark(a, m);
        return z;
    }

    /// subtractFloats is Go's mpSub.
    private static MultiWordFloat subtractFloats(WordArena a, int n, MultiWordFloat x, MultiWordFloat y) {
        return addFloats(a, n, x, negateFloat(y));
    }

    /// wordReciprocal (Go's reciprocal) returns floor((2^128-1)/d) - 2^64 for d with its top bit set.
    /// As in C: by Moller and Granlund's table seed and Newton steps, without the 128/64 divide.
    private static long wordReciprocal(long d) {
        return vReciprocal_64_64_mgNewton(d);
    }

    /// divideByReciprocal (Go's divRecip) returns the quotient of hi*2^64 + lo by d, whose
    /// top bit is set and whose reciprocal is inv, for hi < d (the remainder is
    /// remainderOfDivision(lo, quotient, d)).
    private static long divideByReciprocal(long hi, long lo, long d, long inv) {
        long q = Math.unsignedMultiplyHigh(inv, hi);
        long q0 = inv * hi;
        long s = q0 + lo;
        long c = carryOfSum(q0, lo, s);
        q0 = s;
        q = q + hi + c;
        q++;
        long r = lo - q * d;
        if (Long.compareUnsigned(r, q0) > 0) {
            q--;
            r += d;
        }
        if (Long.compareUnsigned(r, d) >= 0) {
            q++;
        }
        return q;
    }

    /// divideWords (Go's divWords) sets q (lq words at qo) to the quotient of the integer u
    /// (lu words at uo) by v (nv words at vo), whose top bit is set. The top word of u is
    /// zero, lq = lu - nv, and u is overwritten.
    private static void divideWords(long[] q, int qo, int lq, long[] u, int uo, long[] v, int vo, int nv) {
        long inv = wordReciprocal(v[vo + nv - 1]);
        if (nv == 1) {
            long r = 0;
            long v0 = v[vo];
            for (int i = lq - 1; i >= 0; i--) {
                long ui = u[uo + i];
                long qi = divideByReciprocal(r, ui, v0, inv);
                r = remainderOfDivision(ui, qi, v0);
                q[qo + i] = qi;
            }
            return;
        }
        long vn1 = v[vo + nv - 1];
        long vn2 = v[vo + nv - 2];
        for (int j = lq - 1; j >= 0; j--) {
            long qhat = ~0L;
            long ujn = u[uo + j + nv];
            if (isBelow(ujn, vn1)) {
                long ujn1 = u[uo + j + nv - 1];
                qhat = divideByReciprocal(ujn, ujn1, vn1, inv);
                long rhat = remainderOfDivision(ujn1, qhat, vn1);
                for (;;) {
                    long hi = Math.unsignedMultiplyHigh(qhat, vn2);
                    long lo = qhat * vn2;
                    if (isBelow(hi, rhat) || (hi == rhat && Long.compareUnsigned(lo, u[uo + j + nv - 2]) <= 0)) {
                        break;
                    }
                    qhat--;
                    rhat += vn1;
                    if (isBelow(rhat, vn1)) {
                        break;
                    }
                }
            }
            long borrow = 0;
            long carry = 0;
            for (int i = 0; i < nv; i++) {
                long vi = v[vo + i];
                long hi = Math.unsignedMultiplyHigh(qhat, vi);
                long lo = qhat * vi;
                long s = lo + carry;
                long c = carryOfSum(lo, carry, s);
                carry = hi + c;
                long ui = u[uo + j + i];
                long d = ui - s - borrow;
                borrow = borrowOfDifference(ui, s, d);
                u[uo + j + i] = d;
            }
            long ujnv = u[uo + j + nv];
            long d = ujnv - carry - borrow;
            borrow = borrowOfDifference(ujnv, carry, d);
            u[uo + j + nv] = d;
            if (borrow != 0) {
                qhat--;
                long c = 0;
                for (int i = 0; i < nv; i++) {
                    long ui = u[uo + j + i];
                    long vi = v[vo + i];
                    long s = ui + vi + c;
                    c = carryOfSum(ui, vi, s);
                    u[uo + j + i] = s;
                }
                u[uo + j + nv] += c;
            }
            q[qo + j] = qhat;
        }
    }

    /// divideFloats is Go's mpDiv.
    private static MultiWordFloat divideFloats(WordArena a, int n, MultiWordFloat x, MultiWordFloat y) {
        if (x.wordCount == 0) {
            return MULTI_WORD_FLOAT_ZERO;
        }
        int r = arenaTakeWords(a, n);
        long[] ra = a.taken;
        int m = arenaCurrentMark(a);
        int k = Math.max(n + 1 + y.wordCount - x.wordCount, 0);
        int lu = k + x.wordCount + 1;
        int u = arenaTakeZeroedWords(a, lu);
        long[] ua = a.taken;
        copyWords(ua, u + k, x.words, x.offset, x.wordCount);
        int lq = lu - y.wordCount;
        int q = arenaTakeWords(a, lq);
        long[] qa = a.taken;
        divideWords(qa, q, lq, ua, u, y.words, y.offset, y.wordCount);
        MultiWordFloat z = normalizeIntoWords(ra, r, n, qa, q, lq,
                                              x.binaryExponent - 64 * k - y.binaryExponent,
                                              x.negative != y.negative);
        arenaReleaseToMark(a, m);
        return z;
    }

    /// The most words divideWordStrings takes in its dividend or its divisor.
    static final int WORD_STRING_MAX_WORDS = 24;

    /// divideWordStrings sets quotient to floor(dividend / divisor), where both are
    /// unsigned integers stored as words, least significant first, and returns whether the
    /// remainder is nonzero. divisor's top word is not zero, divisorCount <= dividendCount
    /// <= WORD_STRING_MAX_WORDS, and quotient has room for dividendCount - divisorCount + 2
    /// words, the top ones zero.
    static boolean divideWordStrings(long[] quotient, long[] dividend, int dividendCount, long[] divisor,
                                     int divisorCount) {
        if (divisorCount == 1) {
            // One word: the reciprocal division (divideByReciprocal) on the divisor
            // shifted up to set its top bit, and the dividend shifted with it.
            int shift = leadingZeros64(divisor[0]);
            long normalized = divisor[0] << shift;
            long inverse = wordReciprocal(normalized);
            long remainder = (shift == 0) ? 0 : dividend[dividendCount - 1] >>> (64 - shift);
            for (int i = dividendCount - 1; i >= 0; i--) {
                long below = (i > 0) ? dividend[i - 1] : 0;
                long word = (shift == 0) ? dividend[i] : ((dividend[i] << shift) | (below >>> (64 - shift)));
                long qi = divideByReciprocal(remainder, word, normalized, inverse);
                remainder = remainderOfDivision(word, qi, normalized);
                quotient[i] = qi;
            }
            quotient[dividendCount] = 0;
            return remainder != 0;
        }
        // Knuth's algorithm D (divideWords) on the operands shifted so that the
        // divisor's top bit is set, with a zero word on top of the dividend.
        long[] shiftedDivisor = new long[WORD_STRING_MAX_WORDS];
        long[] shiftedDividend = new long[WORD_STRING_MAX_WORDS + 2];
        int shift = leadingZeros64(divisor[divisorCount - 1]);
        for (int i = divisorCount - 1; i >= 0; i--) {
            long below = (i > 0) ? divisor[i - 1] : 0;
            shiftedDivisor[i] = (shift == 0) ? divisor[i] : ((divisor[i] << shift) | (below >>> (64 - shift)));
        }
        for (int i = dividendCount; i >= 0; i--) {
            long word = (i < dividendCount) ? dividend[i] : 0;
            long below = (i > 0) ? dividend[i - 1] : 0;
            shiftedDividend[i] = (shift == 0) ? word : ((word << shift) | (below >>> (64 - shift)));
        }
        shiftedDividend[dividendCount + 1] = 0;
        int dividendWords = dividendCount + 2;
        divideWords(quotient, 0, dividendWords - divisorCount, shiftedDividend, 0, shiftedDivisor, 0, divisorCount);
        for (int i = 0; i < divisorCount; i++) {
            if (shiftedDividend[i] != 0) {
                return true;
            }
        }
        return false;
    }

    // MARK: - 128-bit integers

    /// An unsigned 128-bit integer (Go's bid.Uint128). Immutable.
    static value class UnsignedInt128 {
        final long lo;
        final long hi;

        UnsignedInt128(long hi, long lo) {
            this.lo = lo;
            this.hi = hi;
        }
    }

    private static final UnsignedInt128 UNSIGNED_ZERO = new UnsignedInt128(0, 0);
    private static final UnsignedInt128 UNSIGNED_ONE = new UnsignedInt128(0, 1);

    /// makeUnsigned128 is Go's u128.
    private static UnsignedInt128 makeUnsigned128(long hi, long lo) {
        if (hi == 0 && (lo == 0 || lo == 1)) {
            return (lo == 0) ? UNSIGNED_ZERO : UNSIGNED_ONE;
        }
        return new UnsignedInt128(hi, lo);
    }

    private static final UnsignedInt128[] POWERS_OF_TEN_128 = new UnsignedInt128[39];

    static {
        for (int k = 0; k <= 38; k++) {
            POWERS_OF_TEN_128[k] = new UnsignedInt128(pow10_128_dw1(k), pow10_128_dw0(k));
        }
    }

    /// powerOfTen128 (Go's pow10U) returns 10^k, for k in [0, 38].
    private static UnsignedInt128 powerOfTen128(int k) {
        return POWERS_OF_TEN_128[k];
    }

    /// compareUnsigned128 is Go's cmpU.
    private static int compareUnsigned128(UnsignedInt128 a, UnsignedInt128 b) {
        if (a.hi != b.hi) {
            return isBelow(a.hi, b.hi) ? -1 : 1;
        }
        if (a.lo != b.lo) {
            return isBelow(a.lo, b.lo) ? -1 : 1;
        }
        return 0;
    }

    /// isOneUnsigned128 is Go's isOneU.
    private static boolean isOneUnsigned128(UnsignedInt128 a) {
        return a.hi == 0 && a.lo == 1;
    }

    /// isZeroUnsigned128 is Go's isZeroU.
    private static boolean isZeroUnsigned128(UnsignedInt128 a) {
        return (a.hi | a.lo) == 0;
    }

    /// addUnsigned128 is Go's addU.
    private static UnsignedInt128 addUnsigned128(UnsignedInt128 a, UnsignedInt128 b) {
        long lo = a.lo + b.lo;
        long c = carryOfSum(a.lo, b.lo, lo);
        return makeUnsigned128(a.hi + b.hi + c, lo);
    }

    /// subtractUnsigned128 is Go's subU.
    private static UnsignedInt128 subtractUnsigned128(UnsignedInt128 a, UnsignedInt128 b) {
        long lo = a.lo - b.lo;
        long c = borrowOfDifference(a.lo, b.lo, lo);
        return makeUnsigned128(a.hi - b.hi - c, lo);
    }

    /// multiplyUnsigned128 (Go's mulU) returns a * b, which fits in 128 bits when
    /// productFitsUnsigned128(a, b) (the C's fits).
    private static UnsignedInt128 multiplyUnsigned128(UnsignedInt128 a, UnsignedInt128 b) {
        if (a.hi != 0 && b.hi != 0) {
            return UNSIGNED_ZERO;
        }
        long hi = Math.unsignedMultiplyHigh(a.lo, b.lo);
        long lo = a.lo * b.lo;
        hi += a.hi * b.lo;
        hi += a.lo * b.hi;
        return makeUnsigned128(hi, lo);
    }

    /// productFitsUnsigned128 is multiplyUnsigned128's fits: whether a * b fits in 128 bits.
    private static boolean productFitsUnsigned128(UnsignedInt128 a, UnsignedInt128 b) {
        if (a.hi != 0 && b.hi != 0) {
            return false;
        }
        long hi = Math.unsignedMultiplyHigh(a.lo, b.lo);
        long h1 = Math.unsignedMultiplyHigh(a.hi, b.lo);
        long l1 = a.hi * b.lo;
        long h2 = Math.unsignedMultiplyHigh(a.lo, b.hi);
        long l2 = a.lo * b.hi;
        long s1 = hi + l1;
        long c1 = carryOfSum(hi, l1, s1);
        long s2 = s1 + l2;
        long c2 = carryOfSum(s1, l2, s2);
        return (h1 | h2 | c1 | c2) == 0;
    }

    /// divideUnsigned128ByWord (Go's divWordU) returns the quotient of a by d (the remainder
    /// is remainderOfDivision(a.lo, quotient.lo, d)).
    private static UnsignedInt128 divideUnsigned128ByWord(UnsignedInt128 a, long d) {
        long hi = Long.divideUnsigned(a.hi, d);
        long r = Long.remainderUnsigned(a.hi, d);
        long lo = divide128By64(r, a.lo, d);
        return makeUnsigned128(hi, lo);
    }

    /// bitLengthUnsigned128 is Go's lenU.
    private static int bitLengthUnsigned128(UnsignedInt128 a) {
        if (a.hi != 0) {
            return 64 + bitLength64(a.hi);
        }
        return bitLength64(a.lo);
    }

    /// decimalDigitCount128 (Go's digitsU) returns the number of decimal digits of a, and 0 for zero.
    private static int decimalDigitCount128(UnsignedInt128 a) {
        int d = (bitLengthUnsigned128(a) * 1233) >> 12;
        if (d < 39 && compareUnsigned128(a, powerOfTen128(d)) >= 0) {
            d++;
        }
        return d;
    }

    /// A 128-bit integer and a count or an exponent: the C's value and int out-parameter.
    private value record CoefficientAndCount(UnsignedInt128 c, int count) {
    }

    /// stripTrailingZeros128 (Go's stripU) returns a nonzero a without its trailing
    /// decimal zeros, and how many there were.
    private static CoefficientAndCount stripTrailingZeros128(UnsignedInt128 a) {
        int n = 0;
        while ((a.lo & 1) == 0) {
            UnsignedInt128 q = divideUnsigned128ByWord(a, 10);
            if (remainderOfDivision(a.lo, q.lo, 10) != 0) {
                break;
            }
            a = q;
            n++;
        }
        return new CoefficientAndCount(a, n);
    }

    /// powerUnsigned128 (Go's powU) returns a^n, or null when it does not fit in 128 bits
    /// (the C's ok false). n is unsigned in the C; the callers pass at most 128.
    private static UnsignedInt128 powerUnsigned128(UnsignedInt128 a, int n) {
        long un = n & 0xffffffffL;
        long l = bitLengthUnsigned128(a);
        if (l > 1 && (un >= 128 || (l - 1) * un >= 128)) {
            return null;
        }
        UnsignedInt128 r = UNSIGNED_ONE;
        for (int i = bitLength64(un) - 1; i >= 0; i--) {
            if (!productFitsUnsigned128(r, r)) {
                return null;
            }
            r = multiplyUnsigned128(r, r);
            if (((un >>> i) & 1) != 0) {
                if (!productFitsUnsigned128(r, a)) {
                    return null;
                }
                r = multiplyUnsigned128(r, a);
            }
        }
        return r;
    }

    // MARK: - Decimals

    /// The kinds of an UnpackedDecimal, as Go's bid.Kind.
    static final int UNPACKED_FINITE = 0;
    static final int UNPACKED_INFINITY = 1;
    static final int UNPACKED_NAN = 2;

    /// An unpacked decimal (Go's dec): a finite one is (-1)^negative * coefficient *
    /// 10^exponent. Immutable.
    static value class UnpackedDecimal {
        final int kind;
        final boolean negative;
        final UnsignedInt128 coefficient;
        final int exponent;

        UnpackedDecimal(int kind, boolean negative, UnsignedInt128 coefficient, int exponent) {
            this.kind = kind;
            this.negative = negative;
            this.coefficient = coefficient;
            this.exponent = exponent;
        }
    }

    /// A value to be rounded (Go's result): for a finite one, (-1)^negative * (coefficient +
    /// f) * 10^exponent, with f zero unless sticky is set, and then strictly between 0 and 1.
    static value class UnroundedResult {
        final UnpackedDecimal value;
        final boolean sticky;

        UnroundedResult(UnpackedDecimal value, boolean sticky) {
            this.value = value;
            this.sticky = sticky;
        }
    }

    /// farExp is an exponent beyond every format's range in either direction.
    private static final int FAR_EXPONENT = 1 << 24;

    /// clampExponent is Go's clampExp.
    private static int clampExponent(long e) {
        return (int) Math.min(Math.max(e, -FAR_EXPONENT), FAR_EXPONENT);
    }

    /// multiplyExponent (Go's mulExp) returns e * n, limited to +-2*farExp.
    private static long multiplyExponent(int e, long n) {
        if (e == 0 || n == 0) {
            return 0;
        }
        if (n > FAR_EXPONENT || n < -FAR_EXPONENT) {
            if ((e < 0) != (n < 0)) {
                return -2L * FAR_EXPONENT;
            }
            return 2L * FAR_EXPONENT;
        }
        return (long) e * n;
    }

    private static final int DECIMAL128_DIGITS = 34; // decimal128's digits

    /// nanResult is Go's resNaN.
    private static UnroundedResult nanResult() {
        return new UnroundedResult(new UnpackedDecimal(UNPACKED_NAN, false, UNSIGNED_ZERO, 0), false);
    }

    /// infinityResult is Go's resInf.
    private static UnroundedResult infinityResult(boolean neg) {
        return new UnroundedResult(new UnpackedDecimal(UNPACKED_INFINITY, neg, UNSIGNED_ZERO, 0), false);
    }

    /// zeroResult is Go's resZero.
    private static UnroundedResult zeroResult(boolean neg, long e) {
        return new UnroundedResult(new UnpackedDecimal(UNPACKED_FINITE, neg, UNSIGNED_ZERO, clampExponent(e)), false);
    }

    /// oneResult is Go's resOne.
    private static UnroundedResult oneResult() {
        return new UnroundedResult(new UnpackedDecimal(UNPACKED_FINITE, false, UNSIGNED_ONE, 0), false);
    }

    /// exactResult (Go's exact) returns the result for the exact value (-1)^neg * c * 10^e,
    /// written with the exponent nearest to pref that the precision allows.
    private static UnroundedResult exactResult(boolean neg, UnsignedInt128 c, long e, long pref) {
        if (isZeroUnsigned128(c)) {
            return zeroResult(neg, pref);
        }
        long k = Math.min(e - pref, (long) (DECIMAL128_DIGITS - decimalDigitCount128(c)));
        if (k > 0) {
            c = multiplyUnsigned128(c, powerOfTen128((int) k));
            e -= k;
        }
        return new UnroundedResult(new UnpackedDecimal(UNPACKED_FINITE, neg, c, clampExponent(e)), false);
    }

    /// stripOperandTrailingZeros (Go's strip) returns x, finite and not zero, with no
    /// trailing zeros: the coefficient and the exponent.
    private static CoefficientAndCount stripOperandTrailingZeros(UnpackedDecimal x) {
        CoefficientAndCount s = stripTrailingZeros128(x.coefficient);
        return new CoefficientAndCount(s.c(), x.exponent + s.count());
    }

    /// isExactlyOne is Go's isOne.
    private static boolean isExactlyOne(UnsignedInt128 c, int e) {
        return isOneUnsigned128(c) && e == 0;
    }

    /// isBelowOne is Go's belowOne.
    private static boolean isBelowOne(UnsignedInt128 c, int e) {
        return decimalDigitCount128(c) + e <= 0;
    }

    /// isZeroOperand is Go's decIsZero.
    private static boolean isZeroOperand(UnpackedDecimal x) {
        return x.kind == UNPACKED_FINITE && isZeroUnsigned128(x.coefficient);
    }

    /// An exact power N * 10^exp (exactPower's out-parameters).
    private value record ExactPowerValue(UnsignedInt128 N, long exp) {
    }

    /// exactPower (Go's powExact) returns (c * 10^e)^n as N * 10^exp when that is a decimal
    /// of at most 38 digits, and null otherwise; c has no trailing zeros and n is not 0.
    private static ExactPowerValue exactPower(UnsignedInt128 c, int e, long n) {
        long exp = multiplyExponent(e, n);
        if (isOneUnsigned128(c)) {
            return new ExactPowerValue(c, exp);
        }
        if (n > 127 || n < -127) {
            return null;
        }
        if (n > 0) {
            UnsignedInt128 p = powerUnsigned128(c, (int) n);
            return (p == null) ? null : new ExactPowerValue(p, exp);
        }
        long m = -n;
        if ((c.hi == 0 && (c.lo & (c.lo - 1)) == 0) || (c.lo == 0 && (c.hi & (c.hi - 1)) == 0)) {
            // 1/2^a = 5^a / 10^a
            long a = (long) (bitLengthUnsigned128(c) - 1) * m;
            if (a > 55) {
                return null;
            }
            UnsignedInt128 p = powerUnsigned128(makeUnsigned128(0, 5), (int) a);
            return (p == null) ? null : new ExactPowerValue(p, exp - a);
        }
        // 1/5^b = 2^b / 10^b
        long b = 0;
        for (;;) {
            UnsignedInt128 q = divideUnsigned128ByWord(c, 5);
            if (remainderOfDivision(c.lo, q.lo, 5) != 0) {
                break;
            }
            c = q;
            b++;
        }
        if (!isOneUnsigned128(c) || b * m > 127) {
            return null;
        }
        b *= m;
        UnsignedInt128 p = (b >= 64) ? makeUnsigned128(1L << (b - 64), 0) : makeUnsigned128(0, 1L << b);
        return new ExactPowerValue(p, exp - b);
    }

    /// onePlusOperand (Go's onePlus) returns 1 + x as c * 10^e with c below 10^38 and no
    /// trailing zeros, if it can be written so, and null otherwise. x is finite, not zero
    /// and above -1.
    private static CoefficientAndCount onePlusOperand(UnpackedDecimal x) {
        CoefficientAndCount s = stripOperandTrailingZeros(x);
        UnsignedInt128 c = s.c();
        int e = s.count();
        if (e >= 0) {
            if (x.negative || e > 37) {
                return null;
            }
            UnsignedInt128 p = powerOfTen128(e);
            if (!productFitsUnsigned128(c, p)) {
                return null;
            }
            UnsignedInt128 v = multiplyUnsigned128(c, p);
            if (compareUnsigned128(v, powerOfTen128(38)) >= 0) {
                return null;
            }
            v = addUnsigned128(v, UNSIGNED_ONE);
            CoefficientAndCount t = stripTrailingZeros128(v);
            return (compareUnsigned128(t.c(), powerOfTen128(38)) < 0) ? t : null;
        }
        if (-e > 37) {
            return null;
        }
        UnsignedInt128 one = powerOfTen128(-e);
        c = x.negative ? subtractUnsigned128(one, c) : addUnsigned128(one, c);
        CoefficientAndCount t = stripTrailingZeros128(c);
        return new CoefficientAndCount(t.c(), e + t.count());
    }

    // MARK: - Constants

    private static final int LN2_BINARY_EXPONENT = -576;
    private static final int LN10_BINARY_EXPONENT = -574;
    private static final int LOG_CONSTANT_WORDS = 9;

    private static final int MAX_POWER_OF_TEN_RECIPROCAL = 38;

    /// powerOfTenReciprocal returns the first 192 bits of 10^-k (POWER_OF_TEN_RECIPROCALS).
    /// The functions here never write the words of an operand, so the constant tables can
    /// be operands.
    private static MultiWordFloat powerOfTenReciprocal(int k) {
        return new MultiWordFloat(POWER_OF_TEN_RECIPROCALS[k - 1], 0, 3,
                                  -(bitLengthUnsigned128(powerOfTen128(k)) + 191), false);
    }

    // MARK: - Powers of ten

    /// powerOfTenFloat is Go's mpPow10.
    private static MultiWordFloat powerOfTenFloat(WordArena a, int n, int e) {
        long u = (e < 0) ? -(long) e : (long) e;
        int m0 = arenaCurrentMark(a);
        if (u < 20) {
            if (e < 0) {
                return arenaReleaseKeeping(a, m0, divideFloatByPowerOfTen(a, n, floatFromWord(a, n, 1), (int) u));
            }
            return floatFromWord(a, n, pow10_64((int) u));
        }
        int slot = arenaTakeWords(a, n + 1);
        long[] slotWords = a.taken;
        MultiWordFloat r = oneIntoWords(slotWords, slot, n + 1);
        MultiWordFloat p = floatFromWord(a, n + 1, 10);
        for (int i = bitLength64(u) - 1; i >= 0; i--) {
            int m = arenaCurrentMark(a);
            MultiWordFloat t = multiplyFloats(a, n + 1, r, r);
            if (((u >>> i) & 1) != 0) {
                t = multiplyFloats(a, n + 1, t, p);
            }
            r = copyIntoSlot(slotWords, slot, t);
            arenaReleaseToMark(a, m);
        }
        if (e < 0) {
            return arenaReleaseKeeping(a, m0, divideFloats(a, n, floatFromWord(a, n + 1, 1), r));
        }
        return arenaReleaseKeeping(a, m0, normalizeInArena(a, n, r.withNegative(false)));
    }

    private static final int MAX_EXACT_POWER_OF_TEN = 76;

    /// exactPowerOfTenFloat is Go's mpPow10Exact.
    private static MultiWordFloat exactPowerOfTenFloat(WordArena a, int k) {
        if (k <= 38) {
            UnsignedInt128 p = powerOfTen128(k);
            if (p.hi == 0) {
                return floatFromWord(a, 1, p.lo);
            }
            return floatFromUnsigned128(a, 2, p.hi, p.lo);
        }
        UnsignedInt128 x = powerOfTen128(38);
        UnsignedInt128 y = powerOfTen128(k - 38);
        long[] w = new long[4];
        long c;
        long hi;
        long lo;
        long s;
        w[1] = Math.unsignedMultiplyHigh(x.lo, y.lo);
        w[0] = x.lo * y.lo;
        hi = Math.unsignedMultiplyHigh(x.hi, y.lo);
        lo = x.hi * y.lo;
        s = w[1] + lo;
        c = carryOfSum(w[1], lo, s);
        w[1] = s;
        w[2] = hi + c;
        hi = Math.unsignedMultiplyHigh(x.lo, y.hi);
        lo = x.lo * y.hi;
        s = w[1] + lo;
        c = carryOfSum(w[1], lo, s);
        w[1] = s;
        s = w[2] + hi + c;
        c = carryOfSum(w[2], hi, s);
        w[2] = s;
        w[3] = c;
        hi = Math.unsignedMultiplyHigh(x.hi, y.hi);
        lo = x.hi * y.hi;
        s = w[2] + lo;
        c = carryOfSum(w[2], lo, s);
        w[2] = s;
        w[3] += hi + c;
        int l = 4;
        while (w[l - 1] == 0) {
            l--;
        }
        int m = arenaTakeWords(a, l);
        return normalizeIntoWords(a.taken, m, l, w, 0, l, 0, false);
    }

    /// floatFromDecimal (Go's mpDec) returns (-1)^neg * c * 10^e to within four units in
    /// the last of n words.
    private static MultiWordFloat floatFromDecimal(WordArena a, int n, boolean neg, UnsignedInt128 c, int e) {
        if (e < 0 && -e <= MAX_POWER_OF_TEN_RECIPROCAL && n == 3) {
            // c in a store of its own, as the C does (it is not the arena's).
            WordArena t = new WordArena(new long[3], 3);
            MultiWordFloat v = multiplyFloats(a, n, floatFromUnsigned128(t, n, c.hi, c.lo), powerOfTenReciprocal(-e));
            return v.withNegative(neg);
        }
        int m = arenaCurrentMark(a);
        MultiWordFloat v = floatFromUnsigned128(a, n, c.hi, c.lo);
        if (e > 0 && e < 20) {
            v = multiplyFloatByWord(a, n, v, pow10_64(e));
        } else if (e < 0 && -e < 20) {
            v = divideFloatByPowerOfTen(a, n, v, -e);
        } else if (e > 0 && e <= MAX_EXACT_POWER_OF_TEN) {
            v = multiplyFloats(a, n, v, exactPowerOfTenFloat(a, e));
        } else if (e < 0 && -e <= MAX_EXACT_POWER_OF_TEN) {
            v = divideFloats(a, n, v, exactPowerOfTenFloat(a, -e));
        } else if (e != 0) {
            v = multiplyFloats(a, n, v, powerOfTenFloat(a, n, e));
        }
        return arenaReleaseKeeping(a, m, v.withNegative(neg));
    }

    /// scaleByPowerOfTen (Go's mpScale10) returns v * 10^-q to within four units in the
    /// last of n words.
    private static MultiWordFloat scaleByPowerOfTen(WordArena a, int n, MultiWordFloat v, int q) {
        if (q == 0) {
            return normalizeInArena(a, n, v);
        }
        if (q > 0 && q <= MAX_POWER_OF_TEN_RECIPROCAL && n == 3) {
            return multiplyFloats(a, n, v, powerOfTenReciprocal(q));
        }
        if (q < 0 && q >= -MAX_EXACT_POWER_OF_TEN) {
            // The exact power in a store of its own, as the C does.
            WordArena t = new WordArena(new long[4], 4);
            return multiplyFloats(a, n, v, exactPowerOfTenFloat(t, -q));
        }
        if (q > 0 && q <= MAX_EXACT_POWER_OF_TEN) {
            WordArena t = new WordArena(new long[4], 4);
            return divideFloats(a, n, v, exactPowerOfTenFloat(t, q));
        }
        int m = arenaCurrentMark(a);
        return arenaReleaseKeeping(a, m, multiplyFloats(a, n, v, powerOfTenFloat(a, n, -q)));
    }

    // MARK: - Powers, logarithms, the exponential

    // The outcomes of an evaluation other than a value (Go's ev* constants).
    private static final int EVALUATION_VALUE = 0;
    private static final int EVALUATION_JUST_ABOVE = 1;
    private static final int EVALUATION_JUST_BELOW = 2;
    private static final int EVALUATION_OVERFLOW = 3;
    private static final int EVALUATION_UNDERFLOW = 4;

    private static final int MAX_POWER_BY_SQUARING = 1 << 20;

    /// integerPower (Go's mpPowInt) returns b^k for a positive b and |k| <= 2^20, by
    /// repeated squaring. It sets a.outcome.
    private static MultiWordFloat integerPower(WordArena a, int n, MultiWordFloat b, long k) {
        long u = (k < 0) ? -k : k;
        boolean huge = false;
        boolean tiny = false;
        long t = binaryExponentAbove(b);
        if (t > 1) {
            huge = Long.compareUnsigned(u * (t - 1), 1L << 24) > 0;
        } else if (t < 0) {
            tiny = Long.compareUnsigned(u * -t, 1L << 24) > 0;
        }
        if ((huge && k > 0) || (tiny && k < 0)) {
            a.outcome = EVALUATION_OVERFLOW;
            return MULTI_WORD_FLOAT_ZERO;
        }
        if (huge || tiny) {
            a.outcome = EVALUATION_UNDERFLOW;
            return MULTI_WORD_FLOAT_ZERO;
        }
        a.outcome = EVALUATION_VALUE;
        int m0 = arenaCurrentMark(a);
        int slot = arenaTakeWords(a, n);
        long[] slotWords = a.taken;
        if (u == 0) {
            return oneIntoWords(slotWords, slot, n);
        }
        MultiWordFloat r;
        if (n == 3 && b.wordCount == 3) {
            long[] w = new long[3];
            int exp = powerOfThreeWords(w, b.words, b.offset, b.binaryExponent, u);
            slotWords[slot] = w[0];
            slotWords[slot + 1] = w[1];
            slotWords[slot + 2] = w[2];
            r = new MultiWordFloat(slotWords, slot, 3, exp, false);
        } else {
            r = normalizeIntoWords(slotWords, slot, n, b.words, b.offset, b.wordCount, b.binaryExponent, b.negative);
            for (int i = bitLength64(u) - 2; i >= 0 && !a.overflowed; i--) {
                int m = arenaCurrentMark(a);
                MultiWordFloat tt = multiplyFloats(a, n, r, r);
                if (((u >>> i) & 1) != 0) {
                    tt = multiplyFloats(a, n, tt, b);
                }
                r = copyIntoSlot(slotWords, slot, tt);
                arenaReleaseToMark(a, m);
            }
        }
        if (k < 0) {
            r = divideFloats(a, n, floatFromWord(a, n, 1), r);
        }
        return arenaReleaseKeeping(a, m0, r);
    }

    /// seriesTermWords is Go's termWords.
    private static int seriesTermWords(int n, int top) {
        return Math.min(Math.max((64 * n + top + 8 + bitLength64(n) + 63) / 64, 1), n);
    }

    /// truncateToTopWords (Go's mpTop) returns x truncated to its first k words, if it has more.
    private static MultiWordFloat truncateToTopWords(MultiWordFloat x, int k) {
        int d = x.wordCount - k;
        if (d > 0) {
            return new MultiWordFloat(x.words, x.offset + d, k, x.binaryExponent + 64 * d, x.negative);
        }
        return x;
    }

    /// multiplyFloatByInteger is Go's mpMulInt.
    private static MultiWordFloat multiplyFloatByInteger(WordArena a, int n, MultiWordFloat x, long k) {
        if (k < 0) {
            return negateFloat(multiplyFloatByWord(a, n, x, -k));
        }
        return multiplyFloatByWord(a, n, x, k);
    }

    /// twiceAtanh (Go's mpAtanh2) returns 2 atanh(z) = ln((1+z)/(1-z)), for |z| <= 1/2.
    private static MultiWordFloat twiceAtanh(WordArena a, int n, MultiWordFloat z) {
        if (z.wordCount == 0) {
            return MULTI_WORD_FLOAT_ZERO;
        }
        int m0 = arenaCurrentMark(a);
        MultiWordFloat w = multiplyFloats(a, n, z, z);
        int sumSlot = arenaTakeWords(a, n);
        long[] sumWords = a.taken;
        int pSlot = arenaTakeWords(a, n);
        long[] pWords = a.taken;
        MultiWordFloat sum = oneIntoWords(sumWords, sumSlot, n);
        MultiWordFloat p = copyIntoSlot(pWords, pSlot, sum);
        for (long k = 3; !a.overflowed; k += 2) {
            int m = arenaCurrentMark(a);
            int nk = seriesTermWords(n, binaryExponentAbove(p) + binaryExponentAbove(w));
            p = copyIntoSlot(pWords, pSlot,
                             multiplyFloats(a, nk, truncateToTopWords(p, nk), truncateToTopWords(w, nk)));
            if (p.wordCount == 0 || binaryExponentAbove(p) < -(64 * n + 2)) {
                break;
            }
            sum = copyIntoSlot(sumWords, sumSlot, addFloats(a, n, sum, divideFloatByWord(a, nk, p, k)));
            arenaReleaseToMark(a, m);
        }
        return arenaReleaseKeeping(a, m0, scaleByPowerOfTwo(multiplyFloats(a, n, z, sum), 1));
    }

    /// ln2BySeries is Go's mpLn2Series.
    private static MultiWordFloat ln2BySeries(WordArena a, int n) {
        int m = arenaCurrentMark(a);
        return arenaReleaseKeeping(a, m, twiceAtanh(a, n, divideFloatByWord(a, n, floatFromWord(a, n, 1), 3)));
    }

    /// ln2Float is Go's mpLn2.
    private static MultiWordFloat ln2Float(WordArena a, int n) {
        if (n <= LOG_CONSTANT_WORDS) {
            return new MultiWordFloat(MULTI_PRECISION_LN2_WORDS, LOG_CONSTANT_WORDS - n, n,
                                      LN2_BINARY_EXPONENT + 64 * (LOG_CONSTANT_WORDS - n), false);
        }
        return ln2BySeries(a, n);
    }

    /// ln10Float is Go's mpLn10.
    private static MultiWordFloat ln10Float(WordArena a, int n) {
        if (n <= LOG_CONSTANT_WORDS) {
            return new MultiWordFloat(MULTI_PRECISION_LN10_WORDS, LOG_CONSTANT_WORDS - n, n,
                                      LN10_BINARY_EXPONENT + 64 * (LOG_CONSTANT_WORDS - n), false);
        }
        int m = arenaCurrentMark(a);
        MultiWordFloat threeLn2 = multiplyFloatByWord(a, n, ln2BySeries(a, n), 3);
        MultiWordFloat atanhNinth = twiceAtanh(a, n, divideFloatByWord(a, n, floatFromWord(a, n, 1), 9));
        return arenaReleaseKeeping(a, m, addFloats(a, n, threeLn2, atanhNinth));
    }

    /// multiplyWordsTo128 is Go's mulWordU.
    private static UnsignedInt128 multiplyWordsTo128(long a, long b) {
        return makeUnsigned128(Math.unsignedMultiplyHigh(a, b), a * b);
    }

    /// naturalLog (Go's mpLn) returns ln(c * 10^e), for 0 < c < 10^38. The value must not be 1.
    private static MultiWordFloat naturalLog(WordArena a, int n, UnsignedInt128 c, int e) {
        int d = decimalDigitCount128(c) - 1;
        UnsignedInt128 p = powerOfTen128(d);
        if (compareUnsigned128(c, addUnsigned128(p, addUnsigned128(p, p))) >= 0) {
            d++;
        }
        p = powerOfTen128(d);
        int b = bitLengthUnsigned128(c) - bitLengthUnsigned128(p);
        int m0 = arenaCurrentMark(a);
        long tc = floatFromUnsigned128(a, 1, c.hi, c.lo).word(0);
        long tp = floatFromUnsigned128(a, 1, p.hi, p.lo).word(0);
        if (compareUnsigned128(multiplyWordsTo128(tc, 70), multiplyWordsTo128(tp, 99)) >= 0) {
            b++;
        } else if (compareUnsigned128(multiplyWordsTo128(tc, 99), multiplyWordsTo128(tp, 70)) < 0) {
            b--;
        }
        MultiWordFloat num = floatFromUnsigned128(a, n, c.hi, c.lo);
        MultiWordFloat den = floatFromUnsigned128(a, n, p.hi, p.lo);
        if (b < 0) {
            num = scaleByPowerOfTwo(num, -b);
        } else {
            den = scaleByPowerOfTwo(den, b);
        }
        MultiWordFloat difference = subtractFloats(a, n, num, den);
        MultiWordFloat z = divideFloats(a, n, difference, addFloats(a, n, num, den));
        MultiWordFloat v = twiceAtanh(a, n, z);
        if (b != 0) {
            v = addFloats(a, n, v, multiplyFloatByInteger(a, n, ln2Float(a, n), b));
        }
        if (e + d != 0) {
            v = addFloats(a, n, v, multiplyFloatByInteger(a, n, ln10Float(a, n), e + d));
        }
        return arenaReleaseKeeping(a, m0, v);
    }

    /// naturalLogOnePlus (Go's mpLn1p) returns ln(1+x) for a finite x above -1 and not zero.
    private static MultiWordFloat naturalLogOnePlus(WordArena a, int n, UnpackedDecimal x) {
        CoefficientAndCount onePlus = onePlusOperand(x);
        if (onePlus != null) {
            return naturalLog(a, n, onePlus.c(), onePlus.count());
        }
        int m = arenaCurrentMark(a);
        CoefficientAndCount s = stripOperandTrailingZeros(x);
        UnsignedInt128 c = s.c();
        int e = s.count();
        MultiWordFloat xf = floatFromDecimal(a, n, x.negative, c, e);
        MultiWordFloat two = floatFromWord(a, n, 2);
        if (e < 0) {
            return arenaReleaseKeeping(a, m, twiceAtanh(a, n, divideFloats(a, n, xf, addFloats(a, n, two, xf))));
        }
        MultiWordFloat inv = divideFloats(a, n, floatFromWord(a, n, 1), xf);
        MultiWordFloat lnX = naturalLog(a, n, c, e);
        MultiWordFloat rest = twiceAtanh(a, n, divideFloats(a, n, inv, addFloats(a, n, two, inv)));
        return arenaReleaseKeeping(a, m, addFloats(a, n, lnX, rest));
    }

    /// wordAtBit returns the 64 bits of x's words from bit p up.
    private static long wordAtBit(MultiWordFloat x, int p) {
        int i = p >> 6;
        int s = p & 63;
        long w = 0;
        if (i < x.wordCount) {
            w = x.word(i) >>> s;
        }
        if (s != 0 && i + 1 < x.wordCount) {
            w |= x.word(i + 1) << (64 - s);
        }
        return w;
    }

    /// The integer part of a MultiWordFloat (integerPartAndNearness's out-parameters).
    private value record IntegerPart(boolean fits, long hi, long lo, boolean near) {
    }

    private static final IntegerPart NO_INTEGER_PART = new IntegerPart(false, 0, 0, false);

    /// integerPartAndNearness (Go's mpFloor) returns the integer part of |x| as a 128-bit
    /// integer; near reports that the fraction is within 2^guard units of x's last bit of
    /// 0 or of 1. fits is false if the integer part does not fit or x has too few fraction
    /// bits.
    private static IntegerPart integerPartAndNearness(MultiWordFloat x, int guard) {
        int fracBits = -x.binaryExponent;
        if (x.wordCount == 0 || fracBits < guard + 2 || binaryExponentAbove(x) > 128) {
            return NO_INTEGER_PART;
        }
        boolean zeros = true;
        boolean ones = true;
        for (int p = guard; p < fracBits; p += 64) {
            long w = wordAtBit(x, p);
            int k = fracBits - p;
            if (k < 64) {
                w |= ~0L << k;
                if (w != ~0L) {
                    ones = false;
                }
                w &= ~(~0L << k);
                if (w != 0) {
                    zeros = false;
                }
                break;
            }
            if (w != 0) {
                zeros = false;
            }
            if (w != ~0L) {
                ones = false;
            }
        }
        return new IntegerPart(true, wordAtBit(x, fracBits + 64), wordAtBit(x, fracBits), zeros || ones);
    }

    /// exponentialOfSmall is Go's mpExpSmall.
    private static MultiWordFloat exponentialOfSmall(WordArena a, int n, MultiWordFloat r) {
        final int j = 12;
        int m0 = arenaCurrentMark(a);
        int sumSlot = arenaTakeWords(a, n);
        long[] sumWords = a.taken;
        int termSlot = arenaTakeWords(a, n);
        long[] termWords = a.taken;
        MultiWordFloat sum = oneIntoWords(sumWords, sumSlot, n);
        if (r.wordCount != 0) {
            r = scaleByPowerOfTwo(r, -j);
            int m = arenaCurrentMark(a);
            sum = copyIntoSlot(sumWords, sumSlot, addFloats(a, n, sum, r));
            arenaReleaseToMark(a, m);
            MultiWordFloat term = r;
            for (long i = 2; !a.overflowed; i++) {
                m = arenaCurrentMark(a);
                int ni = seriesTermWords(n, binaryExponentAbove(term) + binaryExponentAbove(r));
                MultiWordFloat product = multiplyFloats(a, ni, truncateToTopWords(term, ni), truncateToTopWords(r, ni));
                term = copyIntoSlot(termWords, termSlot, divideFloatByWord(a, ni, product, i));
                if (term.wordCount == 0 || binaryExponentAbove(term) < -(64 * n + 2)) {
                    break;
                }
                sum = copyIntoSlot(sumWords, sumSlot, addFloats(a, n, sum, term));
                arenaReleaseToMark(a, m);
            }
        }
        for (int i = 0; i < j; i++) {
            int m = arenaCurrentMark(a);
            sum = copyIntoSlot(sumWords, sumSlot, multiplyFloats(a, n, sum, sum));
            arenaReleaseToMark(a, m);
        }
        return arenaReleaseKeeping(a, m0, sum);
    }

    /// exponential (Go's mpExp) returns e^t, t not zero. It sets a.outcome.
    private static MultiWordFloat exponential(WordArena a, int n, MultiWordFloat t) {
        a.outcome = EVALUATION_VALUE;
        if (binaryExponentAbove(t) > 15) {
            a.outcome = t.negative ? EVALUATION_UNDERFLOW : EVALUATION_OVERFLOW;
            return MULTI_WORD_FLOAT_ZERO;
        }
        if (binaryExponentAbove(t) < -(64 * n - 50)) {
            a.outcome = t.negative ? EVALUATION_JUST_BELOW : EVALUATION_JUST_ABOVE;
            return MULTI_WORD_FLOAT_ZERO;
        }
        if (binaryExponentAbove(t) < -1) {
            return exponentialOfSmall(a, n, t);
        }
        int m = arenaCurrentMark(a);
        MultiWordFloat ln2 = ln2Float(a, n + 1);
        MultiWordFloat half = new MultiWordFloat(new long[] {1L << 63}, 0, 1, -64, t.negative);
        IntegerPart ip = integerPartAndNearness(addFloats(a, 2, divideFloats(a, 2, t, ln2), half), 0);
        long k = ip.lo();
        if (t.negative) {
            k = -k;
        }
        MultiWordFloat r = subtractFloats(a, n + 1, t, multiplyFloatByInteger(a, n + 1, ln2, k));
        return arenaReleaseKeeping(a, m, scaleByPowerOfTwo(exponentialOfSmall(a, n, normalizeInArena(a, n, r)), (int) k));
    }

    // MARK: - The digits

    private static final int GUARD_BITS = 44;
    private static final long LOG10_TWO = 330985980541L; // log10(2) * 2^40, truncated

    /// The first digits of a value (leadingDecimalDigits's out-parameters): c * 10^q, and ok.
    private value record LeadingDigits(UnsignedInt128 c, int q, boolean ok) {
    }

    /// leadingDecimalDigits (Go's mpDigits) returns the first k digits of v, which is
    /// positive: c with 10^(k-1) <= c < 10^k and c <= v/10^q < c+1. ok is false if an error
    /// of up to 2^GUARD_BITS units in the last place of v could change c.
    private static LeadingDigits leadingDecimalDigits(WordArena a, int n, MultiWordFloat v, int k) {
        int q = (int) (((long) (binaryExponentAbove(v) - 1) * LOG10_TWO) >> 40) - (k - 1);
        UnsignedInt128 c = UNSIGNED_ZERO;
        for (int attempt = 0; attempt < 4; attempt++) {
            int m = arenaCurrentMark(a);
            IntegerPart ip = integerPartAndNearness(scaleByPowerOfTen(a, n, v, q), GUARD_BITS);
            arenaReleaseToMark(a, m);
            c = makeUnsigned128(ip.hi(), ip.lo());
            if (!ip.fits() || compareUnsigned128(c, powerOfTen128(k)) >= 0) {
                q++;
            } else if (compareUnsigned128(c, powerOfTen128(k - 1)) < 0) {
                q--;
            } else {
                return new LeadingDigits(c, q, !ip.near());
            }
        }
        return new LeadingDigits(c, q, false);
    }

    // MARK: - Evaluation

    private static final int EVALUATE_POWER_BY_SQUARING = 0;
    private static final int EVALUATE_COMPOUND_OF_HUGE = 1;
    private static final int EVALUATE_POWER_BY_LOG = 2;
    private static final int EVALUATE_COMPOUND_BY_LOG = 3;
    private static final int EVALUATE_EXP = 4;            // Go's evalExp: e^(+-c * 10^e)
    private static final int EVALUATE_LOG = 5;            // Go's evalLog: |ln(c * 10^e)|
    private static final int EVALUATE_LOG10 = 6;          // Go's evalLog10: |log10(c * 10^e)|
    private static final int EVALUATE_ROOTN = 7;          // Go's evalRootn: the nth root of c * 10^e
    private static final int EVALUATE_POW = 8;            // Go's evalPow: (c * 10^e)^(+-c2 * 10^e2)
    private static final int EVALUATE_EXP10 = 9;          // not in Go: 10^(+-c * 10^e), as e^(x ln 10)
    private static final int EVALUATE_LOG_ONE_PLUS = 10;  // not in Go: |ln(1 + x)|, |log2(1 + x)| or |log10(1 + x)|
    private static final int EVALUATE_EXP_MINUS_ONE = 11; // not in Go: |e^x - 1|, |2^x - 1| or |10^x - 1|
    private static final int EVALUATE_EXP2 = 12;          // Go's evalExp with base 2: 2^(+-c * 10^e), as e^(x ln 2)
    private static final int EVALUATE_LOG2 = 13;          // Go's evalLog2: |log2(c * 10^e)|

    private static final UnpackedDecimal NO_NEAR = new UnpackedDecimal(UNPACKED_FINITE, false, UNSIGNED_ZERO, 0);

    /// A value for evaluateWithRisingPrecision to compute (Go's eval). The fields the C's
    /// initializers leave out are zero.
    private static final class Evaluation {
        int kind;
        UnsignedInt128 baseCoefficient = UNSIGNED_ZERO; // the base of a power, the operand of exp, log or rootn:
        int baseExponent;                 // baseCoefficient * 10^baseExponent, without trailing zeros
        long power;                       // the count of a power or a root
        UnpackedDecimal compoundOperand = NO_NEAR; // the operand of a compound or of ln(1 + x)
        int farBit;       // EVALUATE_COMPOUND_OF_HUGE (Go's evalCompoundFar): 2|n|/x is below 2^farBit
        boolean farExact; // EVALUATE_COMPOUND_OF_HUGE: x^n is a short decimal
        boolean negative; // the sign of exp's argument or of pow's y
        UnsignedInt128 exponentCoefficient = UNSIGNED_ZERO; // pow's |y| = exponentCoefficient * 10^exponentExponent
        int exponentExponent;
        int logBase;          // EVALUATE_LOG_ONE_PLUS and EVALUATE_EXP_MINUS_ONE: 0 (e), 2 or 10
        int operandBitsAbove; // EVALUATE_LOG_ONE_PLUS, EVALUATE_EXP_MINUS_ONE: |x| < 2^operandBitsAbove
        long tenPower;        // EVALUATE_LOG_ONE_PLUS, base 10: k > 0 when x = 10^k, else 0

        Evaluation(int kind) {
            this.kind = kind;
        }
    }

    /// unsignedToDouble is the C's (double) of a uint64_t: the nearest double, ties to even.
    static double unsignedToDouble(long w) {
        if (w >= 0) {
            return (double) w;
        }
        // Halve, keeping the lost bit as a sticky bit below the rounding position.
        return ((double) ((w >>> 1) | (w & 1))) * 2.0;
    }

    /// approximateFloat returns x as a double, from its top word: within a part in 2^52.
    private static double approximateFloat(MultiWordFloat x) {
        if (x.wordCount == 0) {
            return 0;
        }
        double v = Math.scalb(unsignedToDouble(x.word(x.wordCount - 1)), x.binaryExponent + 64 * (x.wordCount - 1));
        return x.negative ? -v : v;
    }

    /// expMinusOneValue returns |b^x - 1| (b is e, 2 or 10, by logBase) for the decimal x =
    /// (-1)^neg * c * 10^e, to within a relative 2^-(64n-30), or reports the outcomes that
    /// are not a value (in a.outcome). The subtraction loses as many bits as |b^x - 1| is
    /// below b^x, and |x| is at least 2^-(64n-50) here, so the exponential runs at up to n +
    /// 1 more words.
    private static MultiWordFloat expMinusOneValue(WordArena a, int n, Evaluation v) {
        MultiWordFloat t = floatFromDecimal(a, n, v.negative, v.baseCoefficient, v.baseExponent);
        if (v.logBase == 10) {
            t = multiplyFloats(a, n, t, ln10Float(a, n));
        } else if (v.logBase == 2) {
            t = multiplyFloats(a, n, t, ln2Float(a, n));
        }
        int top = binaryExponentAbove(t);
        if (top > 15) {
            if (t.negative) { // b^x < 2^-40000: 1 less a little
                a.outcome = EVALUATION_JUST_BELOW;
                return MULTI_WORD_FLOAT_ZERO;
            }
            a.outcome = EVALUATION_OVERFLOW;
            return MULTI_WORD_FLOAT_ZERO;
        }
        if (t.negative && -approximateFloat(t) > 0.6932 * (64 * n - 50) + 1) {
            // b^x = e^t is below 2^-(64n-50): |b^x - 1| is 1 less a little.
            a.outcome = EVALUATION_JUST_BELOW;
            return MULTI_WORD_FLOAT_ZERO;
        }
        if (top < -(64 * n - 31)) {
            // e^t - 1 = t (1 + t/2 + ...): t is within a relative 2^-(64n-31) of it (only 2^x - 1 and
            // 10^x - 1 come here; a tiny e^x - 1 is reported as x and a bit).
            return t.withNegative(false);
        }
        int m = n + ((top < 0) ? (-top + 2 + 63) / 64 : 0);
        if (m != n) {
            t = floatFromDecimal(a, m, v.negative, v.baseCoefficient, v.baseExponent);
            if (v.logBase == 10) {
                t = multiplyFloats(a, m, t, ln10Float(a, m));
            } else if (v.logBase == 2) {
                t = multiplyFloats(a, m, t, ln2Float(a, m));
            }
        }
        MultiWordFloat bx = exponential(a, m, t);
        if (a.outcome == EVALUATION_UNDERFLOW) {
            a.outcome = EVALUATION_JUST_BELOW;
        }
        if (a.outcome != EVALUATION_VALUE) {
            return MULTI_WORD_FLOAT_ZERO;
        }
        MultiWordFloat r = subtractFloats(a, m, bx, floatFromWord(a, m, 1));
        return normalizeInArena(a, n, r.withNegative(false));
    }

    /// runEvaluation is Go's evalRun. It sets a.outcome when the outcome is not a value.
    private static MultiWordFloat runEvaluation(Evaluation v, WordArena a, int n) {
        MultiWordFloat t;
        switch (v.kind) {
            case EVALUATE_POWER_BY_SQUARING:
                return integerPower(a, n, floatFromDecimal(a, n, false, v.baseCoefficient, v.baseExponent), v.power);
            case EVALUATE_COMPOUND_OF_HUGE:
                if (v.farBit >= -(64 * n - 50)) {
                    t = multiplyFloatByInteger(a, n, naturalLogOnePlus(a, n, v.compoundOperand), v.power);
                } else if (!v.farExact) {
                    t = multiplyFloatByInteger(a, n, naturalLog(a, n, v.baseCoefficient, v.baseExponent), v.power);
                } else {
                    a.outcome = (v.power < 0) ? EVALUATION_JUST_BELOW : EVALUATION_JUST_ABOVE;
                    return MULTI_WORD_FLOAT_ZERO;
                }
                break;
            case EVALUATE_POWER_BY_LOG:
                t = multiplyFloatByInteger(a, n, naturalLog(a, n, v.baseCoefficient, v.baseExponent), v.power);
                break;
            case EVALUATE_COMPOUND_BY_LOG:
                t = multiplyFloatByInteger(a, n, naturalLogOnePlus(a, n, v.compoundOperand), v.power);
                break;
            case EVALUATE_EXP:
                t = floatFromDecimal(a, n, v.negative, v.baseCoefficient, v.baseExponent);
                break;
            case EVALUATE_EXP10:
                t = multiplyFloats(a, n, floatFromDecimal(a, n, v.negative, v.baseCoefficient, v.baseExponent),
                                   ln10Float(a, n));
                break;
            case EVALUATE_EXP2:
                t = multiplyFloats(a, n, floatFromDecimal(a, n, v.negative, v.baseCoefficient, v.baseExponent),
                                   ln2Float(a, n));
                break;
            case EVALUATE_LOG:
            case EVALUATE_LOG2:
            case EVALUATE_LOG10: {
                MultiWordFloat r = naturalLog(a, n, v.baseCoefficient, v.baseExponent);
                if (v.kind == EVALUATE_LOG10) {
                    r = divideFloats(a, n, r, ln10Float(a, n));
                } else if (v.kind == EVALUATE_LOG2) {
                    r = divideFloats(a, n, r, ln2Float(a, n));
                }
                return r.withNegative(false);
            }
            case EVALUATE_ROOTN: {
                long u = (v.power < 0) ? -v.power : v.power;
                t = divideFloatByWord(a, n, naturalLog(a, n, v.baseCoefficient, v.baseExponent), u);
                t = t.withNegative(t.negative != (v.power < 0));
                break;
            }
            case EVALUATE_POW:
                t = multiplyFloats(a, n,
                                   floatFromDecimal(a, n, v.negative, v.exponentCoefficient, v.exponentExponent),
                                   naturalLog(a, n, v.baseCoefficient, v.baseExponent));
                break;
            case EVALUATE_LOG_ONE_PLUS: {
                if (v.logBase == 0 && v.operandBitsAbove < -(64 * n - 50)) {
                    // ln(1 + x) = x - x^2/2 + ...: |x| and a little less for x > 0, a little more for x < 0.
                    a.outcome = v.compoundOperand.negative ? EVALUATION_JUST_ABOVE : EVALUATION_JUST_BELOW;
                    return MULTI_WORD_FLOAT_ZERO;
                }
                if (v.tenPower * 3321 / 1000 > 64 * n - 50) {
                    // log10(1 + 10^k) = k + log10(1 + 10^-k): k and a little more, the little being below
                    // what n words show.
                    a.outcome = EVALUATION_JUST_ABOVE;
                    return MULTI_WORD_FLOAT_ZERO;
                }
                MultiWordFloat r = naturalLogOnePlus(a, n, v.compoundOperand);
                if (v.logBase == 2) {
                    r = divideFloats(a, n, r, ln2Float(a, n));
                } else if (v.logBase == 10) {
                    r = divideFloats(a, n, r, ln10Float(a, n));
                }
                return r.withNegative(false);
            }
            default: // EVALUATE_EXP_MINUS_ONE
                if (v.logBase == 0 && v.operandBitsAbove < -(64 * n - 50)) {
                    // e^x - 1 = x + x^2/2 + ...: |x| and a little more for x > 0, a little less for x < 0.
                    a.outcome = v.negative ? EVALUATION_JUST_BELOW : EVALUATION_JUST_ABOVE;
                    return MULTI_WORD_FLOAT_ZERO;
                }
                return expMinusOneValue(a, n, v);
        }
        return exponential(a, n, t);
    }

    private static final int FAR_BINARY_EXPONENT = 1 << 17;

    // The store of an evaluation. Go's first evaluation, at 3 words, uses up to 53 words of
    // it and a second, at 6, up to 101; each doubling about doubles that. An evaluation
    // runs at n words only if STORE_WORDS_PER_PRECISION_WORD * n + STORE_SLACK_WORDS fit,
    // which allows 3, 6, ..., 96 words: beyond Go's first two attempts (one value in 2^24
    // needs a second) by four doublings.
    private static final int EVALUATION_STORE_WORDS = 4096;
    private static final int STORE_WORDS_PER_PRECISION_WORD = 24;
    private static final int STORE_SLACK_WORDS = 128;

    /// The store an evaluation starts in: 128 words (1 KB), not the C's 4096 (32 KB), which
    /// the JVM would zero on every call. The passes at 3 and 6 words, which nearly every
    /// evaluation ends with, need at most 78 words in the test inputs. A pass that does not
    /// fit in it (rare) is run again in the full store, allocated then.
    private static final int SMALL_STORE_WORDS = 128;

    /// evaluateWithRisingPrecision (Go's ziv) returns the result for the positive, inexact
    /// value that v computes, with the sign neg (with scale 0): the first 37 digits of the
    /// value and sticky, once an evaluation is close enough to be sure of them.
    private static UnroundedResult evaluateWithRisingPrecision(boolean neg, UnpackedDecimal near, Evaluation v) {
        final int k = DECIMAL128_DIGITS + 3;
        if (isZeroUnsigned128(near.coefficient)) {
            near = new UnpackedDecimal(near.kind, near.negative, UNSIGNED_ONE, near.exponent);
        }
        WordArena a = new WordArena(new long[SMALL_STORE_WORDS], SMALL_STORE_WORDS);
        UnsignedInt128 lastCoefficient = UNSIGNED_ONE;
        int lastExponent = 0;
        int n = 3;
        while (true) {
            if (STORE_WORDS_PER_PRECISION_WORD * n + STORE_SLACK_WORDS > EVALUATION_STORE_WORDS) {
                // Go doubles on to 4096 words. A value that 96 words (6144 bits) cannot
                // separate from a number of 37 digits is one in about 2^6000; the last
                // digits found are used.
                return new UnroundedResult(new UnpackedDecimal(UNPACKED_FINITE, neg, lastCoefficient, lastExponent), true);
            }
            arenaReleaseToMark(a, 0);
            a.overflowed = false;
            a.outcome = EVALUATION_VALUE;
            MultiWordFloat x = runEvaluation(v, a, n);
            if (a.overflowed) {
                if (a.capacity < EVALUATION_STORE_WORDS) {
                    a = fullStoreArena(a); // the same precision, in the full store
                } else {
                    n *= 2; // the value is not used: try a precision that fits
                }
                continue;
            }
            int ev = a.outcome;
            if (ev == EVALUATION_VALUE) {
                int t = binaryExponentAbove(x);
                if (t > FAR_BINARY_EXPONENT) {
                    ev = EVALUATION_OVERFLOW;
                } else if (t < -FAR_BINARY_EXPONENT) {
                    ev = EVALUATION_UNDERFLOW;
                }
            }
            UnsignedInt128 c;
            int q;
            switch (ev) {
                case EVALUATION_JUST_ABOVE:
                case EVALUATION_JUST_BELOW: {
                    c = near.coefficient;
                    q = near.exponent;
                    int j = k - decimalDigitCount128(c);
                    if (j > 0) {
                        c = multiplyUnsigned128(c, powerOfTen128(j));
                        q -= j;
                    }
                    if (ev == EVALUATION_JUST_BELOW) {
                        c = subtractUnsigned128(c, UNSIGNED_ONE);
                    }
                    break;
                }
                case EVALUATION_OVERFLOW:
                    c = UNSIGNED_ONE;
                    q = FAR_EXPONENT;
                    break;
                case EVALUATION_UNDERFLOW:
                    c = UNSIGNED_ONE;
                    q = -FAR_EXPONENT;
                    break;
                default: {
                    LeadingDigits digits = leadingDecimalDigits(a, n, x, k);
                    if (a.overflowed) {
                        if (a.capacity < EVALUATION_STORE_WORDS) {
                            a = fullStoreArena(a);
                        } else {
                            n *= 2;
                        }
                        continue;
                    }
                    lastCoefficient = digits.c();
                    lastExponent = clampExponent(digits.q());
                    if (!digits.ok()) {
                        n *= 2;
                        continue;
                    }
                    c = digits.c();
                    q = digits.q();
                    break;
                }
            }
            return new UnroundedResult(new UnpackedDecimal(UNPACKED_FINITE, neg, c, clampExponent(q)), true);
        }
    }

    /// fullStoreArena returns an arena over the full store, the small arena a's spill if it
    /// allocated one.
    private static WordArena fullStoreArena(WordArena a) {
        long[] store = (a.fullStore != null) ? a.fullStore : new long[EVALUATION_STORE_WORDS];
        return new WordArena(store, EVALUATION_STORE_WORDS);
    }

    // MARK: - pown and compound

    /// multiPrecisionPown128 is Go's mp_pown128: pown(x, n) = x^n for decimal128, x the
    /// unpacked operand, not a NaN unless n is 0.
    static UnroundedResult multiPrecisionPown128(UnpackedDecimal x, long n) {
        boolean neg = x.negative && (n & 1) != 0;
        if (n == 0) {
            return oneResult();
        }
        if (isZeroOperand(x)) {
            if (n < 0) {
                return infinityResult(neg);
            }
            return zeroResult(neg, multiplyExponent(x.exponent, n));
        }
        if (x.kind == UNPACKED_INFINITY) {
            if (n < 0) {
                return zeroResult(neg, 0);
            }
            return infinityResult(neg);
        }
        CoefficientAndCount s = stripOperandTrailingZeros(x);
        ExactPowerValue p = exactPower(s.c(), s.count(), n);
        if (p != null) {
            return exactResult(neg, p.N(), p.exp(), multiplyExponent(x.exponent, n));
        }
        int op = (n <= MAX_POWER_BY_SQUARING && n >= -MAX_POWER_BY_SQUARING)
                 ? EVALUATE_POWER_BY_SQUARING
                 : EVALUATE_POWER_BY_LOG;
        Evaluation v = new Evaluation(op);
        v.baseCoefficient = s.c();
        v.baseExponent = s.count();
        v.power = n;
        return evaluateWithRisingPrecision(neg, NO_NEAR, v);
    }

    /// multiPrecisionCompound128 is Go's mp_compound128: compound(x, n) = (1+x)^n for
    /// decimal128, x the unpacked operand, not a NaN unless n is 0.
    static UnroundedResult multiPrecisionCompound128(UnpackedDecimal x, long n) {
        if (x.kind == UNPACKED_NAN) {
            return oneResult(); // n is 0
        }
        if (x.kind == UNPACKED_INFINITY) {
            if (x.negative) {
                return nanResult();
            }
            if (n == 0) {
                return oneResult();
            }
            if (n < 0) {
                return zeroResult(false, 0);
            }
            return infinityResult(false);
        }
        if (isZeroOperand(x) || n == 0) {
            if (x.negative && !isZeroOperand(x)) {
                CoefficientAndCount s = stripOperandTrailingZeros(x);
                if (!isBelowOne(s.c(), s.count()) && !isExactlyOne(s.c(), s.count())) {
                    return nanResult(); // x < -1, even for n = 0
                }
            }
            return oneResult();
        }
        CoefficientAndCount s = stripOperandTrailingZeros(x);
        UnsignedInt128 c = s.c();
        int e = s.count();
        if (x.negative && !isBelowOne(c, e)) {
            if (!isExactlyOne(c, e)) {
                return nanResult(); // x < -1
            }
            if (n < 0) {
                return infinityResult(false); // 0^n, a division by zero
            }
            // An exact zero: the preferred exponent floor(n * min(0, Q(x))) (IEEE
            // 754-2019 9.2.2). Go returns +0E+0 here; fixed there too.
            return zeroResult(false, multiplyExponent(Math.min(x.exponent, 0), n));
        }
        CoefficientAndCount b = onePlusOperand(x);
        boolean shortB = b != null;
        if (shortB) {
            ExactPowerValue p = exactPower(b.c(), b.count(), n);
            if (p != null) {
                return exactResult(false, p.N(), p.exp(), multiplyExponent(Math.min(x.exponent, 0), n));
            }
        }
        if (shortB && n <= MAX_POWER_BY_SQUARING && n >= -MAX_POWER_BY_SQUARING) {
            Evaluation v = new Evaluation(EVALUATE_POWER_BY_SQUARING);
            v.baseCoefficient = b.c();
            v.baseExponent = b.count();
            v.power = n;
            return evaluateWithRisingPrecision(false, NO_NEAR, v);
        }
        if (shortB || e < 0) {
            Evaluation v = new Evaluation(EVALUATE_COMPOUND_BY_LOG);
            v.power = n;
            v.compoundOperand = x;
            return evaluateWithRisingPrecision(false, NO_NEAR, v);
        }
        // x is 10^37 or more: the result is x^n, a little more or less of it. (When x^n is
        // not a short decimal, near is not used: the C's N and exp are then whatever
        // exactPower left in them.)
        ExactPowerValue p = exactPower(c, e, n);
        boolean exact = p != null;
        UnsignedInt128 N = exact ? p.N() : UNSIGNED_ZERO;
        long exp = exact ? p.exp() : multiplyExponent(e, n);
        long an = (n < 0) ? -n : n;
        int bit = bitLength64(an) + 1 - 3 * (decimalDigitCount128(c) - 1 + e);
        UnpackedDecimal near = new UnpackedDecimal(UNPACKED_FINITE, false, N, clampExponent(exp));
        Evaluation v = new Evaluation(EVALUATE_COMPOUND_OF_HUGE);
        v.baseCoefficient = c;
        v.baseExponent = e;
        v.power = n;
        v.compoundOperand = x;
        v.farBit = bit;
        v.farExact = exact;
        return evaluateWithRisingPrecision(false, near, v);
    }

    // MARK: - exp, exp10, log, log10, rootn and pow

    /// rootUnsigned128 (Go's rootU) returns the integer u with u^n == a, if there is one,
    /// and null otherwise, for n >= 1.
    private static UnsignedInt128 rootUnsigned128(UnsignedInt128 a, int n) {
        if (n == 1 || isOneUnsigned128(a)) {
            return a;
        }
        if (n >= 128) {
            return null; // 2^128 is too large already
        }
        // The root has at most ceil(128/n) bits; find it a bit at a time.
        UnsignedInt128 u = UNSIGNED_ZERO;
        for (int b = (127 / n + 1) - 1; b >= 0; b--) {
            UnsignedInt128 t = (b >= 64) ? makeUnsigned128(u.hi | (1L << (b - 64)), u.lo)
                                         : makeUnsigned128(u.hi, u.lo | (1L << b));
            UnsignedInt128 p = powerUnsigned128(t, n);
            if (p != null && compareUnsigned128(p, a) <= 0) {
                u = t;
            }
        }
        UnsignedInt128 p = powerUnsigned128(u, n);
        return (p != null && compareUnsigned128(p, a) == 0) ? u : null;
    }

    /// A quotient and whether the division was exact (divideUnsigned128ByPowerOfTen's results).
    private value record QuotientAndExactness(UnsignedInt128 quotient, boolean exact) {
    }

    /// divideUnsigned128ByPowerOfTen (Go's divPow10U) returns a / 10^k truncated, for k in
    /// [0, 38], and whether the division is exact.
    private static QuotientAndExactness divideUnsigned128ByPowerOfTen(UnsignedInt128 a, int k) {
        boolean exact = true;
        while (k > 0) {
            int j = Math.min(k, 19);
            long d = pow10_64(j);
            long qHi = udiv128Pow10(0, a.hi, j);
            UnsignedInt128 q = new UnsignedInt128(qHi, udiv128Pow10(a.hi - qHi * d, a.lo, j));
            exact = exact && remainderOfDivision(a.lo, q.lo, d) == 0;
            a = q;
            k -= j;
        }
        return new QuotientAndExactness(a, exact);
    }

    /// floorDivide (Go's floorDiv) returns the floor of a/b.
    private static long floorDivide(long a, long b) {
        long q = a / b;
        if (a % b != 0 && (a < 0) != (b < 0)) {
            q--;
        }
        return q;
    }

    /// operandBitsAbove returns a b with |c * 10^e| < 2^b for c not zero: for |x| below 1 it
    /// is at most a few bits above log2|x|.
    private static int operandBitsAbove(UnsignedInt128 c, int e) {
        long s = (long) decimalDigitCount128(c) + e; // |x| < 10^s
        if (s > 0) {
            return (int) Math.min(s * 4, FAR_EXPONENT);
        }
        return (int) Math.max(s * 332 / 100, -4L * FAR_EXPONENT) + 1; // 332/100 < log2(10)
    }

    /// multiPrecisionExp128 is Go's expDec, for a finite x other than zero.
    static UnroundedResult multiPrecisionExp128(UnpackedDecimal x) {
        CoefficientAndCount s = stripOperandTrailingZeros(x);
        Evaluation v = new Evaluation(EVALUATE_EXP);
        v.baseCoefficient = s.c();
        v.baseExponent = s.count();
        v.negative = x.negative;
        return evaluateWithRisingPrecision(false, NO_NEAR, v);
    }

    /// multiPrecisionExp10_128 returns 10^x, for a finite x other than zero with |x| < 10^6.
    /// Not in Go: an integer x gives 1 * 10^x exactly; any other x an irrational value.
    static UnroundedResult multiPrecisionExp10_128(UnpackedDecimal x) {
        CoefficientAndCount s = stripOperandTrailingZeros(x);
        int e = s.count();
        if (e >= 0) {
            long k = s.c().lo * powerOfTen128(e).lo; // below 10^6
            return exactResult(false, UNSIGNED_ONE, x.negative ? -k : k, x.negative ? -k : k);
        }
        Evaluation v = new Evaluation(EVALUATE_EXP10);
        v.baseCoefficient = s.c();
        v.baseExponent = e;
        v.negative = x.negative;
        return evaluateWithRisingPrecision(false, NO_NEAR, v);
    }

    /// multiPrecisionLog128 is Go's logDec: ln(x), or log10(x) when base10, for a finite x
    /// above zero.
    static UnroundedResult multiPrecisionLog128(UnpackedDecimal x, boolean base10) {
        CoefficientAndCount s = stripOperandTrailingZeros(x);
        UnsignedInt128 c = s.c();
        int e = s.count();
        if (isOneUnsigned128(c) && (base10 || e == 0)) {
            // The logarithm of 1 is 0, and log10 of 10^e is e. No other logarithm is rational.
            long a = (e < 0) ? -(long) e : e;
            return exactResult(e < 0, makeUnsigned128(0, a), 0, 0);
        }
        Evaluation v = new Evaluation(base10 ? EVALUATE_LOG10 : EVALUATE_LOG);
        v.baseCoefficient = c;
        v.baseExponent = e;
        return evaluateWithRisingPrecision(isBelowOne(c, e), NO_NEAR, v);
    }

    /// multiPrecisionExp2_128 returns 2^x, for a finite x that is not a whole number, with
    /// |x| < 10^6 (Go's expBaseDec with base 2, whose whole numbers are pown). 2^(p/q) for q > 1
    /// is irrational.
    static UnroundedResult multiPrecisionExp2_128(UnpackedDecimal x) {
        CoefficientAndCount s = stripOperandTrailingZeros(x);
        Evaluation v = new Evaluation(EVALUATE_EXP2);
        v.baseCoefficient = s.c();
        v.baseExponent = s.count();
        v.negative = x.negative;
        return evaluateWithRisingPrecision(false, NO_NEAR, v);
    }

    /// No power of two: powerOfTwoExponent's answer when c * 10^e is not 2^k.
    private static final int NOT_A_POWER_OF_TWO = Integer.MIN_VALUE;

    /// powerOfTwoExponent reports whether c * 10^e, c without trailing zeros, is 2^k: k when
    /// it is, and NOT_A_POWER_OF_TWO when it is not (the C's bool and *k).
    private static int powerOfTwoExponent(UnsignedInt128 c, int e) {
        if (e == 0 && (c.hi & (c.hi - ((c.lo == 0) ? 1 : 0))) == 0
            && ((c.hi == 0) ? (c.lo & (c.lo - 1)) == 0 : c.lo == 0)) {
            return bitLengthUnsigned128(c) - 1;
        }
        if (e < 0 && -e <= 55) { // 2^e = 5^-e * 10^e
            UnsignedInt128 p = powerUnsigned128(makeUnsigned128(0, 5), -e);
            if (p != null && compareUnsigned128(p, c) == 0) {
                return e;
            }
        }
        return NOT_A_POWER_OF_TWO;
    }

    /// multiPrecisionLog2_128 is Go's log2Dec, for a finite x above zero. Only a power of two,
    /// 2^k, has a rational log2, k.
    static UnroundedResult multiPrecisionLog2_128(UnpackedDecimal x) {
        CoefficientAndCount s = stripOperandTrailingZeros(x);
        UnsignedInt128 c = s.c();
        int e = s.count();
        int k = powerOfTwoExponent(c, e);
        if (k != NOT_A_POWER_OF_TWO) {
            long a = (k < 0) ? -(long) k : k;
            return exactResult(k < 0, makeUnsigned128(0, a), 0, 0);
        }
        Evaluation v = new Evaluation(EVALUATE_LOG2);
        v.baseCoefficient = c;
        v.baseExponent = e;
        return evaluateWithRisingPrecision(isBelowOne(c, e), NO_NEAR, v);
    }

    /// multiPrecisionLogOnePlus128 returns ln(1 + x), log2(1 + x) or log10(1 + x) (base 0, 2
    /// or 10), for a finite x above -1 and not zero. Not in Go. Only 1 + x = 2^k or 10^k
    /// gives a rational result, k; and 1 + x is then a short decimal.
    static UnroundedResult multiPrecisionLogOnePlus128(UnpackedDecimal x, int base) {
        if (base != 0) {
            CoefficientAndCount onePlus = onePlusOperand(x);
            if (onePlus != null) {
                UnsignedInt128 b = onePlus.c();
                int eb = onePlus.count();
                long k = 0;
                boolean exact = false;
                if (base == 10) {
                    exact = isOneUnsigned128(b); // 10^eb, eb not 0 as x is not 0
                    k = eb;
                } else if (eb == 0 && !isOneUnsigned128(b) && (b.hi & (b.hi - ((b.lo == 0) ? 1 : 0))) == 0
                           && ((b.hi == 0) ? (b.lo & (b.lo - 1)) == 0 : b.lo == 0)) {
                    exact = true; // 2^k, k > 0
                    k = bitLengthUnsigned128(b) - 1;
                } else if (eb < 0 && -eb <= 55) {
                    UnsignedInt128 p = powerUnsigned128(makeUnsigned128(0, 5), -eb);
                    exact = p != null && compareUnsigned128(p, b) == 0; // 5^-eb * 10^eb = 2^eb
                    k = eb;
                }
                if (exact) {
                    return exactResult(k < 0, makeUnsigned128(0, (k < 0) ? -k : k), 0, 0);
                }
            }
        }
        CoefficientAndCount s = stripOperandTrailingZeros(x);
        UnsignedInt128 c = s.c();
        int e = s.count();
        // The number a result just above or below is: x for a tiny x (base e), k for x = 10^k (base 10).
        UnpackedDecimal near = new UnpackedDecimal(UNPACKED_FINITE, false, c, e);
        long tenPower = 0;
        if (base == 10 && !x.negative && isOneUnsigned128(c) && e > 0) {
            tenPower = e;
            near = new UnpackedDecimal(UNPACKED_FINITE, false, makeUnsigned128(0, e), 0);
        }
        Evaluation v = new Evaluation(EVALUATE_LOG_ONE_PLUS);
        v.compoundOperand = x;
        v.logBase = base;
        v.operandBitsAbove = operandBitsAbove(c, e);
        v.tenPower = tenPower;
        return evaluateWithRisingPrecision(x.negative, near, v);
    }

    /// multiPrecisionExpMinusOne128 returns e^x - 1, 2^x - 1 or 10^x - 1 (base 0, 2 or 10),
    /// for a finite x other than zero with |x| < 10^6 (Go's expm1Dec). Only 2^k - 1 and
    /// 10^k - 1 for an integer k are rational.
    static UnroundedResult multiPrecisionExpMinusOne128(UnpackedDecimal x, int base) {
        boolean base10 = base == 10;
        CoefficientAndCount s = stripOperandTrailingZeros(x);
        UnsignedInt128 c = s.c();
        int e = s.count();
        if (base == 2 && e >= 0) {
            // 2^k - 1, k = +-c * 10^e below 10^6 in size: exact when short enough. For k > 0 it is
            // 2^k - 1, odd; for k < 0 it is -(1 - 2^k) = -(10^-k - 5^-k) * 10^k, ending in a 5.
            long k = c.lo * powerOfTen128(e).lo;
            if (!x.negative && k <= 127) {
                UnsignedInt128 p = (k >= 64) ? makeUnsigned128(1L << (k - 64), 0) : makeUnsigned128(0, 1L << k);
                return exactResult(false, subtractUnsigned128(p, UNSIGNED_ONE), 0, 0);
            }
            if (x.negative && k <= 38) {
                UnsignedInt128 five = powerUnsigned128(makeUnsigned128(0, 5), (int) k);
                return exactResult(true, subtractUnsigned128(powerOfTen128((int) k), five), -k, 0);
            }
        }
        if (base10 && e >= 0) {
            long k = c.lo * powerOfTen128(e).lo; // 0 < |k| < 10^6
            UnsignedInt128 nines = subtractUnsigned128(powerOfTen128((int) Math.min(k, 37)), UNSIGNED_ONE);
            if (x.negative) {
                // 10^-|k| - 1 = -(0.99...9, |k| nines)
                if (k <= 37) {
                    return exactResult(true, nines, -k, -k);
                }
                nines = subtractUnsigned128(powerOfTen128(37), UNSIGNED_ONE);
                return new UnroundedResult(new UnpackedDecimal(UNPACKED_FINITE, true, nines, -37), true);
            }
            if (k <= 37) {
                return exactResult(false, nines, 0, 0); // 99...9, k nines
            }
            return new UnroundedResult(new UnpackedDecimal(UNPACKED_FINITE, false, nines, clampExponent(k - 37)), true);
        }
        // The number a result just above or below is: x for a tiny x (base e), else 1 (b^x - 1 for a
        // large negative x is -1 and a little).
        UnpackedDecimal near = NO_NEAR;
        if (base == 0 && isBelowOne(c, e)) {
            near = new UnpackedDecimal(UNPACKED_FINITE, false, c, e);
        }
        Evaluation v = new Evaluation(EVALUATE_EXP_MINUS_ONE);
        v.baseCoefficient = c;
        v.baseExponent = e;
        v.negative = x.negative;
        v.logBase = base;
        v.operandBitsAbove = operandBitsAbove(c, e);
        return evaluateWithRisingPrecision(x.negative, near, v);
    }

    /// multiPrecisionRootn128 is Go's rootnDec, for a finite x other than zero, n not zero,
    /// and x above zero unless n is odd.
    static UnroundedResult multiPrecisionRootn128(UnpackedDecimal x, long n) {
        boolean neg = x.negative && (n & 1) != 0;
        CoefficientAndCount s = stripOperandTrailingZeros(x);
        UnsignedInt128 c = s.c();
        int e = s.count();
        long a = (n < 0) ? -n : n; // unsigned, as the C's
        if (e == 0 || (Long.compareUnsigned(a, FAR_EXPONENT) <= 0 && (long) e % a == 0)) {
            // The root is rational only if c is an nth power and the exponent a multiple of n: c
            // has no trailing zeros, so neither has an nth power it might be.
            UnsignedInt128 u = rootUnsigned128(c, (Long.compareUnsigned(a, 128) > 0) ? 128 : (int) a);
            if (u != null) {
                long sgn = (n < 0) ? -1 : 1;
                int q = (e != 0) ? e / (int) a : 0;
                ExactPowerValue p = exactPower(u, q, sgn);
                if (p != null) {
                    return exactResult(neg, p.N(), p.exp(), floorDivide(x.exponent, n));
                }
            }
        }
        Evaluation v = new Evaluation(EVALUATE_ROOTN);
        v.baseCoefficient = c;
        v.baseExponent = e;
        v.power = n;
        return evaluateWithRisingPrecision(neg, NO_NEAR, v);
    }

    /// multiPrecisionPreferredPowerExponent is floor(y * q), the preferred exponent of an exact
    /// pow(x, y) or powr(x, y) for q = Q(x) (IEEE 754-2019 9.2.2), for a finite y; beyond
    /// +-2^24 it is +-2^24 or so, past every exponent.
    static long multiPrecisionPreferredPowerExponent(UnpackedDecimal y, int q) {
        return preferredPowerExponent(y, q);
    }

    /// preferredPowerExponent (Go's prefPow) returns floor(y * q), the preferred exponent of
    /// an exact x^y where q is the exponent of x, limited to +-farExp.
    private static long preferredPowerExponent(UnpackedDecimal y, int q) {
        long a = q;
        boolean neg = y.negative != (a < 0);
        if (a < 0) {
            a = -a;
        }
        UnsignedInt128 aw = makeUnsigned128(0, a);
        boolean ok = productFitsUnsigned128(y.coefficient, aw);
        UnsignedInt128 m = multiplyUnsigned128(y.coefficient, aw);
        boolean exact = true;
        if (ok && isZeroUnsigned128(m)) {
            // 0
        } else if (!ok || (y.exponent > 0 && !isZeroUnsigned128(m)
                           && (y.exponent > 7 || m.hi != 0 || Long.compareUnsigned(m.lo, FAR_EXPONENT) >= 0))) {
            m = makeUnsigned128(0, FAR_EXPONENT);
        } else if (y.exponent > 0) {
            m = multiplyUnsigned128(m, powerOfTen128(y.exponent));
        } else if (y.exponent < -38) {
            exact = isZeroUnsigned128(m);
            m = UNSIGNED_ZERO;
        } else if (y.exponent < 0) {
            QuotientAndExactness d = divideUnsigned128ByPowerOfTen(m, -y.exponent);
            m = d.quotient();
            exact = d.exact();
        }
        long v = FAR_EXPONENT;
        if (m.hi == 0 && Long.compareUnsigned(m.lo, FAR_EXPONENT) < 0) {
            v = m.lo;
        }
        if (neg) {
            v = -v;
            if (!exact) {
                v--;
            }
        }
        return v;
    }

    /// multiPrecisionPow128 is Go's powDec, from the point where x is finite and not zero,
    /// positive unless y is an integer, and y is finite, not zero, and not an integer within
    /// +-2^62 (those go to pown, as in Go).
    static UnroundedResult multiPrecisionPow128(UnpackedDecimal x, UnpackedDecimal y) {
        CoefficientAndCount sx = stripOperandTrailingZeros(x);
        CoefficientAndCount sy = stripOperandTrailingZeros(y);
        UnsignedInt128 cx = sx.c();
        int ex = sx.count();
        UnsignedInt128 cy = sy.c();
        int ey = sy.count();
        boolean yInt = ey >= 0;
        boolean yOdd = ey == 0 && (cy.lo & 1) != 0;
        if (yInt && ey <= 18) {
            UnsignedInt128 tens = powerOfTen128(ey);
            if (productFitsUnsigned128(cy, tens)) {
                UnsignedInt128 v = multiplyUnsigned128(cy, tens);
                if (v.hi == 0 && Long.compareUnsigned(v.lo, 1L << 62) < 0) {
                    long yn = v.lo;
                    return multiPrecisionPown128(x, y.negative ? -yn : yn);
                }
            }
        }
        boolean neg = x.negative && yOdd;
        long pref = preferredPowerExponent(y, x.exponent);
        if (isOneUnsigned128(cx)) {
            // x is 10^ex, and x^y is 10^(ex * y): exact if that exponent is an integer, and
            // irrational if not.
            long a = (ex < 0) ? -(long) ex : ex;
            if (a == 0) {
                return exactResult(neg, UNSIGNED_ONE, 0, pref); // |x| is 1
            }
            UnsignedInt128 aw = makeUnsigned128(0, a);
            boolean ok = productFitsUnsigned128(cy, aw);
            UnsignedInt128 m = multiplyUnsigned128(cy, aw);
            if (ey > 0) {
                m = makeUnsigned128(0, FAR_EXPONENT);
                ok = true;
            } else if (ey < 0) {
                ok = ok && -ey <= 38;
                if (ok) {
                    QuotientAndExactness d = divideUnsigned128ByPowerOfTen(m, -ey);
                    m = d.quotient();
                    ok = d.exact();
                }
            }
            if (ok) {
                long exp = FAR_EXPONENT;
                if (m.hi == 0 && Long.compareUnsigned(m.lo, FAR_EXPONENT) < 0) {
                    exp = m.lo;
                }
                if ((ex < 0) != y.negative) {
                    exp = -exp;
                }
                return exactResult(neg, UNSIGNED_ONE, exp, pref);
            }
        } else if (!yInt) {
            // y is p/q in lowest terms with q > 1 a divisor of 10^-ey, and x^y is rational only if
            // x is the qth power of a rational: cx = u^q and q divides ex. Then x^y = (u *
            // 10^(ex/q))^p.
            int v5 = 0;
            for (UnsignedInt128 t = cy;; v5++) {
                UnsignedInt128 q = divideUnsigned128ByWord(t, 5);
                if (remainderOfDivision(t.lo, q.lo, 5) != 0) {
                    break;
                }
                t = q;
            }
            int v2 = (cy.lo != 0) ? Long.numberOfTrailingZeros(cy.lo) : 64 + Long.numberOfTrailingZeros(cy.hi);
            int a = (int) Math.max((long) -ey - v2, 0);
            int b = (int) Math.max((long) -ey - v5, 0);
            if (a <= 6 && b <= 2) {
                long q = 1L << a;
                for (int i = 0; i < b; i++) {
                    q *= 5;
                }
                UnsignedInt128 u = (q <= 127 && (long) ex % q == 0) ? rootUnsigned128(cx, (int) q) : null;
                if (u != null) {
                    // p = cy / (2^(-ey-a) * 5^(-ey-b)), an exact division.
                    UnsignedInt128 p = cy;
                    int s = -ey - a;
                    if (s >= 64) {
                        p = makeUnsigned128(0, p.hi >>> (s - 64));
                    } else if (s > 0) {
                        p = makeUnsigned128(p.hi >>> s, (p.lo >>> s) | (p.hi << (64 - s)));
                    }
                    for (int i = -ey - b; i > 0; i--) {
                        p = divideUnsigned128ByWord(p, 5);
                    }
                    if (p.hi == 0 && Long.compareUnsigned(p.lo, 1L << 31) <= 0) {
                        long pn = p.lo;
                        if (y.negative) {
                            pn = -pn;
                        }
                        ExactPowerValue ep = exactPower(u, (int) ((long) ex / q), pn);
                        if (ep != null) {
                            return exactResult(false, ep.N(), ep.exp(), pref);
                        }
                    }
                }
            }
        }
        Evaluation v = new Evaluation(EVALUATE_POW);
        v.baseCoefficient = cx;
        v.baseExponent = ex;
        v.negative = y.negative;
        v.exponentCoefficient = cy;
        v.exponentExponent = ey;
        return evaluateWithRisingPrecision(neg, NO_NEAR, v);
    }

    // MARK: - To and from decimal128

    /// unpackedFromD128 returns the finite or infinite x unpacked.
    static UnpackedDecimal unpackedFromD128(Decimal128 x) {
        boolean neg = d128_signFlag(x);
        if (d128_isInfinite(x)) {
            return new UnpackedDecimal(UNPACKED_INFINITY, neg, UNSIGNED_ZERO, 0);
        }
        U128 c = d128_u128(x);
        return new UnpackedDecimal(UNPACKED_FINITE, neg, makeUnsigned128(c.dw1, c.dw0), d128_qExp(x));
    }

    /// roundUnroundedResult_ctxnull rounds a finite r into decimal128 with the rounding
    /// direction, raising inexact, overflow and underflow as they apply. r carries 37 digits
    /// and sticky when inexact, so the rounding drops at least three digits and the fraction
    /// below the last only breaks a tie among them.
    static Decimal128 roundUnroundedResult_ctxnull(UnroundedResult r, int rounding, Context ctxnull) {
        U128 c = fromLoHi_128_64x64(r.value.coefficient.lo, r.value.coefficient.hi);
        return finalize_128_ctxnull(r.value.negative, r.value.exponent, c,
                                    r.sticky ? RESIDUE_LT_HALF : RESIDUE_EXACT, rounding, ctxnull);
    }
}
