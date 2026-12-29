// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.print;

import com.decimal128.java.Decimal128;

import static com.decimal128.java.Decimal128.d128_isFinite;
import static com.decimal128.java.Decimal128.d128_isInfinite;
import static com.decimal128.java.Decimal128.d128_isNotSignaling;
import static com.decimal128.java.Decimal128.d128_nanPayload;
import static com.decimal128.java.Decimal128.d128_qExp;
import static com.decimal128.java.Decimal128.d128_signBit;
import static com.decimal128.java.Decimal128.d128_signFlag;
import static com.decimal128.java.Decimal128.d128_u128;
import static com.decimal128.java.internal.core.D128Constants.ascii_E;
import static com.decimal128.java.internal.core.D128Constants.ascii_N;
import static com.decimal128.java.internal.core.D128Constants.ascii_a;
import static com.decimal128.java.internal.core.D128Constants.ascii_dot;
import static com.decimal128.java.internal.core.D128Constants.ascii_minus;
import static com.decimal128.java.internal.core.D128Constants.ascii_plus;
import static com.decimal128.java.internal.core.D128Constants.ascii_s;
import static com.decimal128.java.internal.core.D128Constants.ascii_0;
import static com.decimal128.java.internal.print.IntegerParsePrint.ASCII_BCE;
import static com.decimal128.java.internal.print.IntegerParsePrint.renderTailDigitsBeforeIndex;
import static com.decimal128.java.internal.print.IntegerParsePrint.u128ToASCII;
import static com.decimal128.java.internal.print.IntegerParsePrint.u64ToASCII;
import static com.decimal128.java.internal.print.IntegerParsePrint.uIntToASCII;
import static com.decimal128.java.internal.primitive.CalcBitLenDigitLen.digitLen_int_32;
import static com.decimal128.java.internal.primitive.CalcBitLenDigitLen.digitLen_int_128;
import static com.decimal128.java.internal.primitive.U128Arith.cmp_int_128x128;
import static com.decimal128.java.internal.primitive.U128Arith.isZero_bool_128;
import static com.decimal128.java.internal.primitive.Verify.verify;

import com.decimal128.java.internal.primitive.U128;

// decimal128 to-string formatting. `d128_format` is the boundary entry. Its style codes
// are the canonical package-boundary values, consistent with the Int-only Core
// boundary: FORMAT_AUTO, the GDAS to-scientific form (plain when the exponent is <= 0
// and the adjusted exponent is >= -6, scientific otherwise); FORMAT_EXPONENTIAL;
// FORMAT_ENGINEERING; FORMAT_COEFFICIENT_QEXP, the raw coefficient and qExp; and
// FORMAT_INTEL_LIBBID, the text of Intel libbid's bid128_to_string.
public final class D128Print {

    private D128Print() {
    }

    public static final int FORMAT_AUTO = 0;
    public static final int FORMAT_EXPONENTIAL = 1;
    public static final int FORMAT_ENGINEERING = 2;
    public static final int FORMAT_COEFFICIENT_QEXP = 3;
    // bid128_to_string's text: +123E-2, +Inf, +NaN, +SNaN
    public static final int FORMAT_INTEL_LIBBID = 4;

    // Renders `x` as text in `formatStyle`, one of the `FORMAT_*` styles.
    public static String d128_format(Decimal128 x, int formatStyle) {
        return d128ToString(x, formatStyle);
    }

    private static String d128ToString(Decimal128 x, int formatStyle) {
        AsciiBuffer ascii = new AsciiBuffer();
        // a minus sign is always written; routines overwrite it for non-negatives
        ascii.set(0, ascii_minus);
        if (d128_isFinite(x)) {
            return toFiniteString(ascii, d128_signFlag(x), d128_qExp(x), d128_u128(x), formatStyle);
        }
        if (formatStyle == FORMAT_INTEL_LIBBID) {
            return toIntelLibbidNonFinite(x);
        }
        return toNonFiniteString(ascii, x);
    }

    // Canonical GDAS specials. Layout: [Inf+, Inf-, NaN+, NaN-, sNaN+, sNaN-]
    private static final String[] SPECIAL_VALUE_STRINGS = {
        "Infinity", "-Infinity", "NaN", "-NaN", "sNaN", "-sNaN",
    };

    // FORMAT_INTEL_LIBBID's non-finite values: a sign always, and no payload.
    private static final String[] INTEL_LIBBID_SPECIAL_STRINGS = {
        "+Inf", "-Inf", "+NaN", "-NaN", "+SNaN", "-SNaN",
    };

    private static String toNonFiniteString(AsciiBuffer ascii, Decimal128 x) {
        int signBit = d128_signBit(x);
        if (d128_isInfinite(x)) {
            return SPECIAL_VALUE_STRINGS[signBit];
        }
        int snanBit = (d128_isNotSignaling(x)) ? 0 : 1;
        int nanIndex = 2 + (snanBit << 1);
        String nanStr = SPECIAL_VALUE_STRINGS[nanIndex + signBit];
        U128 nanPayload = d128_nanPayload(x);
        if (isZero_bool_128(nanPayload.dw0, nanPayload.dw1)) {
            return nanStr;
        }

        int nanPrefLen = snanBit == (1) ? 4 : 3;
        int prefLen = signBit + nanPrefLen;
        int digitLen = digitLen_int_128(nanPayload.dw0, nanPayload.dw1);
        int totalLen = prefLen + digitLen;

        if (signBit == 1) {
            ascii.set(0, ascii_minus);
        }
        int i = signBit;
        if (snanBit == 1) {
            ascii.set(i & ASCII_BCE, ascii_s);
            i += 1;
        }
        ascii.set(i & ASCII_BCE, ascii_N);
        i += 1;
        ascii.set(i & ASCII_BCE, ascii_a);
        i += 1;
        ascii.set(i & ASCII_BCE, ascii_N);
        i += 1;

        u128ToASCII(digitLen, nanPayload, ascii, i);
        return ascii.str(totalLen);
    }

    public static String toFiniteString(AsciiBuffer ascii, boolean sign, int qExp, U128 u128, int formatStyle) {
        int digitLen = digitLen_int_128(u128.dw0, u128.dw1);
        int eExp = qExp + ((digitLen == 0) ? 0 : digitLen - 1);
        if (formatStyle == FORMAT_COEFFICIENT_QEXP) {
            return toCoefficientQExpString(ascii, sign, qExp, u128, digitLen);
        }
        if (formatStyle == FORMAT_INTEL_LIBBID) {
            return toIntelLibbidString(ascii, sign, qExp, u128, digitLen);
        }
        if (formatStyle != FORMAT_EXPONENTIAL) {
            if (qExp == 0) {
                return toIntegerString(ascii, sign, u128);
            }
            if (qExp < 0 && eExp >= MIN_PLAIN_EXPONENT) {
                return toDecimalPointString(ascii, sign, qExp, u128, digitLen);
            }
            if (formatStyle == FORMAT_ENGINEERING) {
                return toEngineeringString(ascii, sign, eExp, u128, digitLen);
            }
        }
        return toExponentialString(ascii, sign, eExp, u128, digitLen);
    }

    private static final int MIN_PLAIN_EXPONENT = -6;

    private static final String[] SMALL_INTEGER_STRINGS = {
        "0", "1", "2", "3", "4", "5", "6", "7",
        "8", "9", "10", "11", "12", "13", "14", "15",
        "-0", "-1", "-2", "-3", "-4", "-5", "-6", "-7",
        "-8", "-9", "-10", "-11", "-12", "-13", "-14", "-15",
    };
    private static final int SMALL_INTEGER_MAXX_POW2 = 4;
    private static final long SMALL_INTEGER_MAXX = 1L << SMALL_INTEGER_MAXX_POW2;
    private static final int SMALL_INTEGER_BCE = (1 << (SMALL_INTEGER_MAXX_POW2 + 1)) - 1;

    private static String toIntegerString(AsciiBuffer ascii, boolean sign, U128 u128) {
        long signBit = (sign) ? 1 : 0;
        if (cmp_int_128x128(u128.dw0, u128.dw1, SMALL_INTEGER_MAXX, 0) < 0) {
            long raw = (signBit << SMALL_INTEGER_MAXX_POW2) + u128.dw0;
            int i = (int) (raw & SMALL_INTEGER_BCE);
            return SMALL_INTEGER_STRINGS[i];
        }
        int digitLen = digitLen_int_128(u128.dw0, u128.dw1);
        int signLen = (int) signBit;
        if (sign) {
            ascii.set(0, ascii_minus);
        }
        u128ToASCII(digitLen, u128, ascii, signLen);
        int totalLen = signLen + digitLen;
        return ascii.str(totalLen);
    }

    private static String toDecimalPointString(AsciiBuffer ascii, boolean sign, int qExp, U128 u128, int digitLen) {
        int digitsRightOfDecimal = -qExp;
        int leadingZeroCount = Math.max(1 + digitsRightOfDecimal - digitLen, 0);
        int signLen = (sign) ? 1 : 0;
        int decimalPointLen = 1;
        int totalLen = signLen + leadingZeroCount + decimalPointLen + digitLen;
        if (sign) {
            ascii.set(0, ascii_minus);
        }
        
        if (leadingZeroCount > 0) {
            ascii.set(signLen & ASCII_BCE, ascii_0);
            ascii.set((signLen + 1) & ASCII_BCE, ascii_dot);
            int idx = signLen + 2;
            while (idx < signLen + leadingZeroCount + 1) {
                ascii.set(idx & ASCII_BCE, ascii_0);
                idx += 1;
            }
            u128ToASCII(digitLen, u128, ascii, signLen + leadingZeroCount + 1);
            return ascii.str(totalLen);
        }
        
        // leadingZeroCount == 0
        u128ToASCII(digitLen, u128, ascii, signLen);
        int iDot = totalLen - digitsRightOfDecimal - 1;
        int i = totalLen - 1;
        while (i > iDot) {
            ascii.set(i & ASCII_BCE, ascii.get((i - 1) & ASCII_BCE));
            i -= 1;
        }
        ascii.set(iDot & ASCII_BCE, ascii_dot);
        return ascii.str(totalLen);
    }

    private static String toExponentialString(AsciiBuffer ascii, boolean sign, int eExp, U128 u128, int digitLen) {
        int eExpMask = eExp >> 31;
        int eExpAbs = (eExp ^ eExpMask) - eExpMask;
        int signLen = (sign) ? 1 : 0;
        int decimalPointLen = (digitLen > 1) ? 1 : 0;
        int printedDigitLen = Math.max(digitLen, 1);
        int expELen = 1;
        int expSignLen = 1; // '+' or '-' always written
        int expSignByte = (eExp < 0) ? ascii_minus : ascii_plus;
        int expDigitLen = Math.max(digitLen_int_32(eExpAbs), 1);
        int totalLen = signLen + decimalPointLen + printedDigitLen + expELen + expSignLen + expDigitLen;
        if (sign) {
            ascii.set(0, ascii_minus);
        }
        u128ToASCII(printedDigitLen, u128, ascii, signLen + decimalPointLen);
        if (decimalPointLen > 0) {
            ascii.set(signLen, ascii.get(signLen + 1));
            ascii.set(signLen + 1, ascii_dot);
        }
        int iE = signLen + decimalPointLen + printedDigitLen;
        ascii.set(iE, ascii_E);
        ascii.set(iE + 1, expSignByte);
        renderTailDigitsBeforeIndex(ascii, totalLen, expDigitLen, eExpAbs);
        return ascii.str(totalLen);
    }

    private static String toEngineeringString(AsciiBuffer ascii, boolean sign, int eExp, U128 u128, int digitLen) {
        int signLen = (sign) ? 1 : 0;

        boolean isZero = digitLen == 0;
        int zerExpAdjustment = 0;
        int fnzExpAdjustment = 0;
        if (isZero) {
            zerExpAdjustment = (3 - ((eExp % 3) + 3) % 3) % 3;
        } else {
            fnzExpAdjustment = ((eExp >= 0) ? eExp : ((eExp % 3) + 3)) % 3;
        }
        int adjustedExp = eExp + zerExpAdjustment - fnzExpAdjustment;

        int adjustedExpMask = adjustedExp >> 31;
        int adjustedExpAbs = (adjustedExp ^ adjustedExpMask) - adjustedExpMask;
        int expSign = (adjustedExp < 0) ? ascii_minus : ascii_plus;
        int expSignLen = 1;
        int expDigitLen = Math.max(digitLen_int_32(adjustedExpAbs), 1);
        int i;
        if (isZero) {
            i = signLen + 1 + ((zerExpAdjustment == 0) ? 0 : 1 + zerExpAdjustment);
        } else {
            int leftOfRadixPointCount = 1 + fnzExpAdjustment;
            int decimalPointLen = (digitLen > leftOfRadixPointCount) ? 1 : 0;
            int expAlignZeroCount = Math.min(Math.max(0, 1 + fnzExpAdjustment - digitLen), 2);
            i = signLen + decimalPointLen + digitLen + expAlignZeroCount;
        }

        int totalLen = i + ((adjustedExp == 0) ? 0 : 1 + expSignLen + expDigitLen);

        if (sign) {
            ascii.set(0, ascii_minus);
        }
        if (isZero) {
            ascii.set(signLen & ASCII_BCE, ascii_0);
            if (zerExpAdjustment > 0) {
                ascii.set((signLen + 1) & ASCII_BCE, ascii_dot);
                ascii.set((signLen + 2) & ASCII_BCE, ascii_0);
                if (zerExpAdjustment > 1) {
                    ascii.set((signLen + 3) & ASCII_BCE, ascii_0);
                }
            }
        } else {
            int leftOfRadixPointCount = 1 + fnzExpAdjustment;
            int decimalPointLen = (digitLen > leftOfRadixPointCount) ? 1 : 0;
            int expAlignZeroCount = Math.min(Math.max(0, 1 + fnzExpAdjustment - digitLen), 2);

            u128ToASCII(digitLen, u128, ascii, signLen + decimalPointLen);

            if (expAlignZeroCount >= 1) {
                int startZeroIdx = signLen + decimalPointLen + digitLen;
                if (expAlignZeroCount > 1) {
                    ascii.set(startZeroIdx & ASCII_BCE, ascii_0);
                    ascii.set((startZeroIdx + 1) & ASCII_BCE, ascii_0);
                } else {
                    ascii.set(startZeroIdx & ASCII_BCE, ascii_0);
                }
            } else if (digitLen > leftOfRadixPointCount) {
                int j = 0;
                while (j < leftOfRadixPointCount) {
                    ascii.set((signLen + j) & ASCII_BCE, ascii.get(signLen + j + 1));
                    j += 1;
                }
                ascii.set((signLen + leftOfRadixPointCount) & ASCII_BCE, ascii_dot);
            }
        }

        if (adjustedExp != 0) {
            ascii.set(i & ASCII_BCE, ascii_E);
            ascii.set((i + 1) & ASCII_BCE, expSign);
            uIntToASCII(ascii, i + 1 + expSignLen, expDigitLen, adjustedExpAbs);
        }
        return ascii.str(totalLen);
    }

    private static String toCoefficientQExpString(AsciiBuffer ascii, boolean sign, int qExp, U128 u128, int digitLen) {
        int signLen = (sign) ? 1 : 0;
        int qExpAbs = Math.abs(qExp);
        int printedDigitLen = Math.max(digitLen, 1);
        int expELen = 1;
        int expSignLen = 1;
        int expSignByte = (qExp < 0) ? ascii_minus : ascii_plus;
        int expDigitLen = Math.max(digitLen_int_32(qExpAbs), 1);
        int totalLen = signLen + printedDigitLen + expELen + expSignLen + expDigitLen;
        if (sign) {
            ascii.set(0, ascii_minus);
        }
        int i = signLen;
        u128ToASCII(printedDigitLen, u128, ascii, signLen);
        i += printedDigitLen;
        ascii.set(i & ASCII_BCE, ascii_E);
        i += 1;
        ascii.set(i & ASCII_BCE, expSignByte);
        i += expSignLen;
        u64ToASCII(ascii, i, expDigitLen, qExpAbs);
        i += expDigitLen;
        final int iFinal = i;
        final int totalLenFinal = totalLen;
        verify("", () -> iFinal == totalLenFinal);
        return ascii.str(totalLen);
    }

    // FORMAT_INTEL_LIBBID, the text of Intel libbid's bid128_to_string: the coefficient and
    // qExp form with a sign always, + or -.
    private static String toIntelLibbidString(AsciiBuffer ascii, boolean sign, int qExp, U128 u128, int digitLen) {
        String signText = (sign) ? "-" : "+";
        return signText + toCoefficientQExpString(ascii, false, qExp, u128, digitLen);
    }

    // FORMAT_INTEL_LIBBID's infinities and NaNs: +Inf, -Inf, +NaN, -NaN, +SNaN, -SNaN. A NaN's
    // payload is not shown, as bid128_to_string does not show it.
    private static String toIntelLibbidNonFinite(Decimal128 x) {
        int signBit = d128_signBit(x);
        int index = (d128_isInfinite(x)) ? 0 : ((d128_isNotSignaling(x)) ? 2 : 4);
        return INTEL_LIBBID_SPECIAL_STRINGS[index + signBit];
    }
}
