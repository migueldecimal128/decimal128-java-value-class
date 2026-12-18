// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core;

import com.decimal128.java.Decimal128;

import static com.decimal128.java.internal.core.BExpMinMax.calcBExpMax;
import static com.decimal128.java.internal.core.BExpMinMax.calcBExpMin;
import static com.decimal128.java.internal.core.Comparison754.CMP754_EQ;
import static com.decimal128.java.internal.core.Comparison754.CMP754_GT;
import static com.decimal128.java.internal.core.Comparison754.CMP754_LT;
import static com.decimal128.java.internal.core.Comparison754.CMP754_UNORDERED;
import static com.decimal128.java.internal.core.Comparison754.fromSignum;
import static com.decimal128.java.internal.core.Context.ctxSignalInvalidOperation_ctxnull;
import static com.decimal128.java.internal.core.Context.signalInvalidCompare_quiet;
import static com.decimal128.java.Decimal128.bothFinite;
import static com.decimal128.java.Decimal128.d128_isFNZ;
import static com.decimal128.java.Decimal128.d128_isINF;
import static com.decimal128.java.Decimal128.d128_isNAN;
import static com.decimal128.java.Decimal128.d128_isSNAN;
import static com.decimal128.java.Decimal128.d128_isZER;
import static com.decimal128.java.Decimal128.d128_qExp;
import static com.decimal128.java.Decimal128.d128_signFlag;
import static com.decimal128.java.Decimal128.d128_ubdHi64;
import static com.decimal128.java.Decimal128.d128_ubdLo64;
import static com.decimal128.java.Decimal128.d128_u128;
import static com.decimal128.java.internal.core.InvalidCause.NAN_OPERAND;
import static com.decimal128.java.internal.core.InvalidCause.SNAN_OPERAND;
import static com.decimal128.java.internal.primitive.CalcBitLenDigitLen.bitLen_int_128;
import static com.decimal128.java.internal.primitive.CalcBitLenDigitLen.digitLen_int_128_withBitLen;
import static com.decimal128.java.internal.primitive.MulPow10.mulPow10_128_128;
import static com.decimal128.java.internal.primitive.PrimitiveTables.pow10_128_dw0;
import static com.decimal128.java.internal.primitive.U128Arith.cmp_int_128x128;
import static com.decimal128.java.internal.primitive.Verify.verify;

import com.decimal128.java.internal.primitive.U128;

// IEEE 754-2019 Section 5.6.1 comparison: the quiet and signaling tri-state cores over
// Comparison754, the Int boundary shims (`d128_comparePartial`,
// `d128_comparePartialSignaling`), the FNZ magnitude compare `cmpMagFnzFnz` (shared
// with the other operations) with its binary-exponent bracket pre-check, and the
// Boolean comparison predicates, each in a quiet and a `_ctx` form. NaN operands yield
// UNORDERED; the quiet cores signal invalid only on sNaN, the signaling cores on any
// NaN.
public final class D128ArithCompare {

    private D128ArithCompare() {
    }

    // ----- IEEE 754 compare cores -----

    // IEEE 754 quiet compare core. NaN operands yield `.unordered`.
    // Signaling NaNs do not signal under `Quiet` (flags discarded).
    static int comparePartialQuiet754(Decimal128 x, Decimal128 y) {
        if (bothFinite(x, y)) {
            return compareFinFin(x, y);
        }
        if (d128_isNAN(x) || d128_isNAN(y)) {
            return CMP754_UNORDERED;
        }
        return compareNonFinite(x, y);
    }

    // IEEE 754 signaling compare core. Same as `comparePartialQuiet754` but signals
    // invalid on any NaN (quiet or signaling). Under `Quiet`, signaling is a no-op.
    static int comparePartialSignaling754(Decimal128 x, Decimal128 y) {
        if (bothFinite(x, y)) {
            return compareFinFin(x, y);
        }
        if (d128_isNAN(x) || d128_isNAN(y)) {
            signalInvalidCompare_quiet();
            return CMP754_UNORDERED;
        }
        return compareNonFinite(x, y);
    }

    // ----- One-word operands -----

    // Whether x and y are both finite with one-word coefficients: their high words hold
    // only the exponent and the sign. An infinity or a NaN has bits set there.
    static boolean bothOneWord(Decimal128 x, Decimal128 y) {
        return ((d128_ubdHi64(x) | d128_ubdHi64(y)) & ((1L << 49) - 1)) == 0;
    }

    // `compareOneWord` (Go's ubdCmpWord) returns -1, 0 or 1 as x is below, equal to or
    // above y, for x and y that pass `bothOneWord`. The coefficient of the operand with
    // the larger exponent is scaled by 10^gap, gap capped at 19 (a larger gap with a
    // nonzero coefficient decides by itself), and compared with the other after one
    // 64-by-64-bit multiply; the result is chosen without branches.
    static int compareOneWord(Decimal128 x, Decimal128 y) {
        long xHigh = d128_ubdHi64(x);
        long yHigh = d128_ubdHi64(y);
        long xCoefficient = d128_ubdLo64(x);
        long yCoefficient = d128_ubdLo64(y);
        // The sign that counts: a zero is not negative.
        long xNegative = (xHigh >>> 49) & ((xCoefficient | -xCoefficient) >>> 63) & 1;
        long yNegative = (yHigh >>> 49) & ((yCoefficient | -yCoefficient) >>> 63) & 1;
        long gap = (xHigh >> 50) - (yHigh >> 50);
        long swapped = gap >> 63; // all ones if x has the smaller exponent, and y is scaled
        long difference = (xCoefficient ^ yCoefficient) & swapped;
        long scaled = xCoefficient ^ difference;
        long other = yCoefficient ^ difference;
        long gapMagnitude = (gap ^ swapped) - swapped;
        long power = pow10_128_dw0((int) Math.min(gapMagnitude, 19));
        long high = Math.unsignedMultiplyHigh(scaled, power);
        long low = scaled * power;
        long far = ((19 - gapMagnitude) >>> 63) & ((scaled | -scaled) >>> 63);
        long below = Long.compareUnsigned(low, other) < 0 ? 1L : 0L;
        long above = Long.compareUnsigned(other, low) < 0 ? 1L : 0L;
        long beyond = ((high | -high) >>> 63) | far;
        long order = (above | beyond) - (below & ~beyond);
        order = (order ^ swapped) - swapped; // reversed if the operands were swapped
        order = (order ^ -xNegative) + xNegative; // reversed for a negative x
        long signOrder = yNegative - xNegative; // the order when the signs differ
        long signsDiffer = -(signOrder & 1);
        return (int) ((order & ~signsDiffer) | (signOrder & signsDiffer));
    }

    // -1, 0 or 1 for x and y whose high words are equal and hold no coefficient bits:
    // the same sign and exponent, one-word coefficients. The coefficients compare as
    // they are, reversed for a negative sign (two zeros of one sign are equal).
    static int compareSameHighWord(Decimal128 x, Decimal128 y) {
        int order = Long.compareUnsigned(d128_ubdLo64(x), d128_ubdLo64(y));
        int negative = (int) (d128_ubdHi64(x) >>> 49) & 1;
        return (order ^ -negative) + negative;
    }

    // Whether x and y have equal high words that hold no coefficient bits (the test of
    // d128_add_tte's inline entry): finite, one-word, the same sign and exponent.
    static boolean sameHighWordOneWord(Decimal128 x, Decimal128 y) {
        long xHigh = d128_ubdHi64(x);
        return ((xHigh ^ d128_ubdHi64(y)) | (xHigh << 15)) == 0;
    }

    // compareOneWordBySign's answer when a zero or the signs do not decide the order.
    private static final int NOT_BY_SIGN = 2;

    // For one-word x and y, the order when a zero or the signs decide it: a zero against
    // a zero is equal, a zero against a nonzero or a negative against a positive goes by
    // the signs. NOT_BY_SIGN when both are nonzero with one sign.
    static int compareOneWordBySign(Decimal128 x, Decimal128 y) {
        long xCoefficient = d128_ubdLo64(x);
        long yCoefficient = d128_ubdLo64(y);
        int xNegative = (int) (d128_ubdHi64(x) >>> 49) & 1;
        int yNegative = (int) (d128_ubdHi64(y) >>> 49) & 1;
        if (xCoefficient != 0 && yCoefficient != 0 && xNegative == yNegative) {
            return NOT_BY_SIGN;
        }
        // x's signed sense: -1, 0 or 1; the same for y; their difference's sign orders them.
        int xSense = (xCoefficient == 0) ? 0 : 1 - 2 * xNegative;
        int ySense = (yCoefficient == 0) ? 0 : 1 - 2 * yNegative;
        return Integer.compare(xSense, ySense);
    }

    // The quiet compare past the inline test: one-word operands by the branch-free path,
    // everything else by the general core. Meant to stay out of line, like
    // d128_add_slow_tte; Java cannot say so, and C2 decides.
    static int comparePartialQuiet754Slow(Decimal128 x, Decimal128 y) {
        if (bothOneWord(x, y)) {
            int order = compareOneWordBySign(x, y);
            if (order != NOT_BY_SIGN) {
                return fromSignum(order);
            }
            return fromSignum(compareOneWord(x, y));
        }
        return comparePartialQuiet754(x, y);
    }

    // The signaling compare past the inline test (a finite one-word pair signals
    // nothing).
    static int comparePartialSignaling754Slow(Decimal128 x, Decimal128 y) {
        if (bothOneWord(x, y)) {
            int order = compareOneWordBySign(x, y);
            if (order != NOT_BY_SIGN) {
                return fromSignum(order);
            }
            return fromSignum(compareOneWord(x, y));
        }
        return comparePartialSignaling754(x, y);
    }

    // The quiet core for the entries without a context: in the entry, the same sign and
    // exponent with one-word coefficients, then any other pair of one-word coefficients
    // (compareOneWord); every other pair goes to comparePartialQuiet754Slow. Taking the
    // second one-word case in the entry keeps a call off it (in decimal128-c it cost
    // POWER9 taxi_trips and tax_preparation time).
    static int comparePartialQuiet754WithWordPath(Decimal128 x, Decimal128 y) {
        if (sameHighWordOneWord(x, y)) {
            return fromSignum(compareSameHighWord(x, y));
        }
        if (bothOneWord(x, y)) {
            return fromSignum(compareOneWord(x, y));
        }
        return comparePartialQuiet754Slow(x, y);
    }

    // The signaling core for the entries without a context, as the quiet one.
    static int comparePartialSignaling754WithWordPath(Decimal128 x, Decimal128 y) {
        if (sameHighWordOneWord(x, y)) {
            return fromSignum(compareSameHighWord(x, y));
        }
        if (bothOneWord(x, y)) {
            return fromSignum(compareOneWord(x, y));
        }
        return comparePartialSignaling754Slow(x, y);
    }

    // ----- Public Int boundary -----

    // IEEE 754 quiet compare. Returns a `CMP754_*` code; NaN operands yield
    // `CMP754_UNORDERED`.
    public static int d128_comparePartial(Decimal128 x, Decimal128 y) {
        return comparePartialQuiet754WithWordPath(x, y);
    }

    // IEEE 754 signaling compare. As `d128_comparePartial`, but signals invalid on any
    // NaN. Returns a `CMP754_*` code.
    public static int d128_comparePartialSignaling(Decimal128 x, Decimal128 y) {
        return comparePartialSignaling754WithWordPath(x, y);
    }

    // ----- Magnitude compare (FNZ vs FNZ) -----

    // Magnitude compare of two finite-nonzero values: -1 / 0 / +1. Shared with the
    // add and subtract cores.
    public static int cmpMagFnzFnz(Decimal128 x, Decimal128 y) {
        verify("", () -> d128_isFNZ(x) && d128_isFNZ(y));
        int qDelta = d128_qExp(x) - d128_qExp(y);
        if (qDelta >= 34) { return 1; }
        if (qDelta <= -34) { return -1; }
        U128 xCoeff = d128_u128(x);
        U128 yCoeff = d128_u128(y);
        int xBitLen = bitLen_int_128(xCoeff.dw0, xCoeff.dw1);
        int yBitLen = bitLen_int_128(yCoeff.dw0, yCoeff.dw1);
        int xDigitLen = digitLen_int_128_withBitLen(xCoeff.dw0, xCoeff.dw1, xBitLen);
        int yDigitLen = digitLen_int_128_withBitLen(yCoeff.dw0, yCoeff.dw1, yBitLen);
        int cmpBExp = compareBExpMagnitudeFnzFnz(
            d128_qExp(x), xBitLen, xDigitLen,
            d128_qExp(y), yBitLen, yDigitLen);
        if (cmpBExp != 0) {
            return cmpBExp;
        }
        U128 xAligned = xCoeff;
        U128 yAligned = yCoeff;
        // |qDelta| is bounded by digitLen_max (34 for decimal128) because sciExps
        // match, so qDelta = digitLen_y - digitLen_x. The binary-bracket pre-check
        // makes typical qDelta small but doesn't tighten this worst-case bound.
        if (qDelta > 0) {
            xAligned = mulPow10_128_128(xAligned.dw0, xAligned.dw1, qDelta);
        } else if (qDelta < 0) {
            yAligned = mulPow10_128_128(yAligned.dw0, yAligned.dw1, -qDelta);
        }
        return cmp_int_128x128(xAligned.dw0, xAligned.dw1, yAligned.dw0, yAligned.dw1);
    }

    public static int compareBExpMagnitudeFnzFnz(
        int xQExp, int xBitLen, int xDigitLen,
        int yQExp, int yBitLen, int yDigitLen) {
        int xE = eExpFnz(xQExp, xDigitLen);
        int yE = eExpFnz(yQExp, yDigitLen);
        if (xE != yE) {
            return ((xE - yE) >> 31) | 1; // -1 or 1
        }
        if (calcBExpMin(xBitLen, xQExp) > calcBExpMax(yBitLen, yQExp)) {
            return 1;
        }
        if (calcBExpMax(xBitLen, xQExp) < calcBExpMin(yBitLen, yQExp)) {
            return -1;
        }
        return 0;
    }

    private static int eExpFnz(int qExp, int digitLen) {
        verify("", () -> digitLen > 0);
        return qExp + digitLen - 1;
    }

    // ----- Quiet Boolean predicates (11) -----

    public static boolean d128_isEqual(Decimal128 x, Decimal128 y) {
        return comparePartialQuiet754WithWordPath(x, y) == CMP754_EQ;
    }

    public static boolean d128_isNotEqual(Decimal128 x, Decimal128 y) {
        return comparePartialQuiet754WithWordPath(x, y) != CMP754_EQ;
    }

    public static boolean d128_isLess(Decimal128 x, Decimal128 y) {
        return comparePartialQuiet754WithWordPath(x, y) == CMP754_LT;
    }

    public static boolean d128_isLessEqual(Decimal128 x, Decimal128 y) {
        int r = comparePartialQuiet754WithWordPath(x, y);
        return r == CMP754_LT || r == CMP754_EQ;
    }

    public static boolean d128_isGreater(Decimal128 x, Decimal128 y) {
        return comparePartialQuiet754WithWordPath(x, y) == CMP754_GT;
    }

    public static boolean d128_isGreaterEqual(Decimal128 x, Decimal128 y) {
        int r = comparePartialQuiet754WithWordPath(x, y);
        return r == CMP754_GT || r == CMP754_EQ;
    }

    public static boolean d128_isUnordered(Decimal128 x, Decimal128 y) {
        return comparePartialQuiet754WithWordPath(x, y) == CMP754_UNORDERED;
    }

    public static boolean d128_isOrdered(Decimal128 x, Decimal128 y) {
        return comparePartialQuiet754WithWordPath(x, y) != CMP754_UNORDERED;
    }

    // `not(x > y)` -- true when `x <= y` or unordered. Distinct from
    // `isLessEqual` because NaN cases differ: this returns true on
    // unordered, the other false.
    public static boolean d128_isNotGreater(Decimal128 x, Decimal128 y) {
        return comparePartialQuiet754WithWordPath(x, y) != CMP754_GT;
    }

    // `not(x < y)` -- true when `x >= y` or unordered.
    public static boolean d128_isNotLess(Decimal128 x, Decimal128 y) {
        return comparePartialQuiet754WithWordPath(x, y) != CMP754_LT;
    }

    // True when `x > y` or unordered.
    public static boolean d128_isGreaterUnordered(Decimal128 x, Decimal128 y) {
        int r = comparePartialQuiet754WithWordPath(x, y);
        return r == CMP754_GT || r == CMP754_UNORDERED;
    }

    // True when `x < y` or unordered.
    public static boolean d128_isLessUnordered(Decimal128 x, Decimal128 y) {
        int r = comparePartialQuiet754WithWordPath(x, y);
        return r == CMP754_LT || r == CMP754_UNORDERED;
    }

    // ----- Signaling Boolean predicates (11) -----

    public static boolean d128_isEqualSignaling(Decimal128 x, Decimal128 y) {
        return comparePartialSignaling754WithWordPath(x, y) == CMP754_EQ;
    }

    public static boolean d128_isNotEqualSignaling(Decimal128 x, Decimal128 y) {
        return comparePartialSignaling754WithWordPath(x, y) != CMP754_EQ;
    }

    public static boolean d128_isLessSignaling(Decimal128 x, Decimal128 y) {
        return comparePartialSignaling754WithWordPath(x, y) == CMP754_LT;
    }

    public static boolean d128_isLessEqualSignaling(Decimal128 x, Decimal128 y) {
        int r = comparePartialSignaling754WithWordPath(x, y);
        return r == CMP754_LT || r == CMP754_EQ;
    }

    public static boolean d128_isGreaterSignaling(Decimal128 x, Decimal128 y) {
        return comparePartialSignaling754WithWordPath(x, y) == CMP754_GT;
    }

    public static boolean d128_isGreaterEqualSignaling(Decimal128 x, Decimal128 y) {
        int r = comparePartialSignaling754WithWordPath(x, y);
        return r == CMP754_GT || r == CMP754_EQ;
    }

    public static boolean d128_isUnorderedSignaling(Decimal128 x, Decimal128 y) {
        return comparePartialSignaling754WithWordPath(x, y) == CMP754_UNORDERED;
    }

    public static boolean d128_isOrderedSignaling(Decimal128 x, Decimal128 y) {
        return comparePartialSignaling754WithWordPath(x, y) != CMP754_UNORDERED;
    }

    public static boolean d128_isNotGreaterSignaling(Decimal128 x, Decimal128 y) {
        return comparePartialSignaling754WithWordPath(x, y) != CMP754_GT;
    }

    public static boolean d128_isNotLessSignaling(Decimal128 x, Decimal128 y) {
        return comparePartialSignaling754WithWordPath(x, y) != CMP754_LT;
    }

    public static boolean d128_isGreaterUnorderedSignaling(Decimal128 x, Decimal128 y) {
        int r = comparePartialSignaling754WithWordPath(x, y);
        return r == CMP754_GT || r == CMP754_UNORDERED;
    }

    public static boolean d128_isLessUnorderedSignaling(Decimal128 x, Decimal128 y) {
        int r = comparePartialSignaling754WithWordPath(x, y);
        return r == CMP754_LT || r == CMP754_UNORDERED;
    }

    private static int compareFinFin(Decimal128 x, Decimal128 y) {
        verify("", () -> bothFinite(x, y));
        if (d128_isZER(x)) {
            if (d128_isZER(y)) {
                return CMP754_EQ;
            }
            return (d128_signFlag(y)) ? CMP754_GT : CMP754_LT;
        }
        if (d128_isZER(y)) {
            return (d128_signFlag(x)) ? CMP754_LT : CMP754_GT;
        }
        // both FNZ
        boolean xSignFlag = d128_signFlag(x);
        if (xSignFlag != d128_signFlag(y)) {
            return (xSignFlag) ? CMP754_LT : CMP754_GT;
        }
        int cmpMag = cmpMagFnzFnz(x, y);
        if (cmpMag == 0) {
            return CMP754_EQ;
        }
        int signed = (xSignFlag) ? -cmpMag : cmpMag;
        return fromSignum(signed);
    }

    private static int compareNonFinite(Decimal128 x, Decimal128 y) {
        verify("", () -> !d128_isNAN(x) && !d128_isNAN(y));
        verify("", () -> d128_isINF(x) || d128_isINF(y));
        if (d128_isINF(x) && d128_isINF(y)) {
            if (d128_signFlag(x) == d128_signFlag(y)) {
                return CMP754_EQ;
            }
            return (d128_signFlag(x)) ? CMP754_LT : CMP754_GT;
        }
        if (d128_isINF(x)) {
            return (d128_signFlag(x)) ? CMP754_LT : CMP754_GT;
        }
        return (d128_signFlag(y)) ? CMP754_GT : CMP754_LT;
    }

    // ----- Context-aware compare cores -----

    static int comparePartialQuiet754_ctx(Decimal128 x, Decimal128 y, Context ctx) {
        if (bothFinite(x, y)) {
            return compareFinFin(x, y);
        }
        if (d128_isNAN(x) || d128_isNAN(y)) {
            if (d128_isSNAN(x) || d128_isSNAN(y)) {
                ctxSignalInvalidOperation_ctxnull(ctx, SNAN_OPERAND);
            }
            return CMP754_UNORDERED;
        }
        return compareNonFinite(x, y);
    }

    static int comparePartialSignaling754_ctx(Decimal128 x, Decimal128 y, Context ctx) {
        if (bothFinite(x, y)) {
            return compareFinFin(x, y);
        }
        if (d128_isNAN(x) || d128_isNAN(y)) {
            int cause = (d128_isSNAN(x) || d128_isSNAN(y)) ? SNAN_OPERAND : NAN_OPERAND;
            ctxSignalInvalidOperation_ctxnull(ctx, cause);
            return CMP754_UNORDERED;
        }
        return compareNonFinite(x, y);
    }

    public static int d128_comparePartial_ctx(Decimal128 x, Decimal128 y, Context ctx) {
        return comparePartialQuiet754_ctx(x, y, ctx);
    }

    public static int d128_comparePartialSignaling_ctx(Decimal128 x, Decimal128 y, Context ctx) {
        return comparePartialSignaling754_ctx(x, y, ctx);
    }

    // ----- Quiet Boolean predicates (ctx) -----

    public static boolean d128_isEqual_ctx(Decimal128 x, Decimal128 y, Context ctx) {
        return comparePartialQuiet754_ctx(x, y, ctx) == CMP754_EQ;
    }

    public static boolean d128_isNotEqual_ctx(Decimal128 x, Decimal128 y, Context ctx) {
        return comparePartialQuiet754_ctx(x, y, ctx) != CMP754_EQ;
    }

    public static boolean d128_isLess_ctx(Decimal128 x, Decimal128 y, Context ctx) {
        return comparePartialQuiet754_ctx(x, y, ctx) == CMP754_LT;
    }

    public static boolean d128_isLessEqual_ctx(Decimal128 x, Decimal128 y, Context ctx) {
        int r = comparePartialQuiet754_ctx(x, y, ctx);
        return r == CMP754_LT || r == CMP754_EQ;
    }

    public static boolean d128_isGreater_ctx(Decimal128 x, Decimal128 y, Context ctx) {
        return comparePartialQuiet754_ctx(x, y, ctx) == CMP754_GT;
    }

    public static boolean d128_isGreaterEqual_ctx(Decimal128 x, Decimal128 y, Context ctx) {
        int r = comparePartialQuiet754_ctx(x, y, ctx);
        return r == CMP754_GT || r == CMP754_EQ;
    }

    public static boolean d128_isUnordered_ctx(Decimal128 x, Decimal128 y, Context ctx) {
        return comparePartialQuiet754_ctx(x, y, ctx) == CMP754_UNORDERED;
    }

    public static boolean d128_isOrdered_ctx(Decimal128 x, Decimal128 y, Context ctx) {
        return comparePartialQuiet754_ctx(x, y, ctx) != CMP754_UNORDERED;
    }

    public static boolean d128_isNotGreater_ctx(Decimal128 x, Decimal128 y, Context ctx) {
        return comparePartialQuiet754_ctx(x, y, ctx) != CMP754_GT;
    }

    public static boolean d128_isNotLess_ctx(Decimal128 x, Decimal128 y, Context ctx) {
        return comparePartialQuiet754_ctx(x, y, ctx) != CMP754_LT;
    }

    public static boolean d128_isGreaterUnordered_ctx(Decimal128 x, Decimal128 y, Context ctx) {
        int r = comparePartialQuiet754_ctx(x, y, ctx);
        return r == CMP754_GT || r == CMP754_UNORDERED;
    }

    public static boolean d128_isLessUnordered_ctx(Decimal128 x, Decimal128 y, Context ctx) {
        int r = comparePartialQuiet754_ctx(x, y, ctx);
        return r == CMP754_LT || r == CMP754_UNORDERED;
    }

    // ----- Signaling Boolean predicates (ctx) -----

    public static boolean d128_isEqualSignaling_ctx(Decimal128 x, Decimal128 y, Context ctx) {
        return comparePartialSignaling754_ctx(x, y, ctx) == CMP754_EQ;
    }

    public static boolean d128_isNotEqualSignaling_ctx(Decimal128 x, Decimal128 y, Context ctx) {
        return comparePartialSignaling754_ctx(x, y, ctx) != CMP754_EQ;
    }

    public static boolean d128_isLessSignaling_ctx(Decimal128 x, Decimal128 y, Context ctx) {
        return comparePartialSignaling754_ctx(x, y, ctx) == CMP754_LT;
    }

    public static boolean d128_isLessEqualSignaling_ctx(Decimal128 x, Decimal128 y, Context ctx) {
        int r = comparePartialSignaling754_ctx(x, y, ctx);
        return r == CMP754_LT || r == CMP754_EQ;
    }

    public static boolean d128_isGreaterSignaling_ctx(Decimal128 x, Decimal128 y, Context ctx) {
        return comparePartialSignaling754_ctx(x, y, ctx) == CMP754_GT;
    }

    public static boolean d128_isGreaterEqualSignaling_ctx(Decimal128 x, Decimal128 y, Context ctx) {
        int r = comparePartialSignaling754_ctx(x, y, ctx);
        return r == CMP754_GT || r == CMP754_EQ;
    }

    public static boolean d128_isUnorderedSignaling_ctx(Decimal128 x, Decimal128 y, Context ctx) {
        return comparePartialSignaling754_ctx(x, y, ctx) == CMP754_UNORDERED;
    }

    public static boolean d128_isOrderedSignaling_ctx(Decimal128 x, Decimal128 y, Context ctx) {
        return comparePartialSignaling754_ctx(x, y, ctx) != CMP754_UNORDERED;
    }

    public static boolean d128_isNotGreaterSignaling_ctx(Decimal128 x, Decimal128 y, Context ctx) {
        return comparePartialSignaling754_ctx(x, y, ctx) != CMP754_GT;
    }

    public static boolean d128_isNotLessSignaling_ctx(Decimal128 x, Decimal128 y, Context ctx) {
        return comparePartialSignaling754_ctx(x, y, ctx) != CMP754_LT;
    }

    public static boolean d128_isGreaterUnorderedSignaling_ctx(Decimal128 x, Decimal128 y, Context ctx) {
        int r = comparePartialSignaling754_ctx(x, y, ctx);
        return r == CMP754_GT || r == CMP754_UNORDERED;
    }

    public static boolean d128_isLessUnorderedSignaling_ctx(Decimal128 x, Decimal128 y, Context ctx) {
        int r = comparePartialSignaling754_ctx(x, y, ctx);
        return r == CMP754_LT || r == CMP754_UNORDERED;
    }
}
