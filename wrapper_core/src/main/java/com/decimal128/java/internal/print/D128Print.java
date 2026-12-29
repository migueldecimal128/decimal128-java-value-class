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
import static com.decimal128.java.internal.print.IntegerParsePrint.renderU128;
import static com.decimal128.java.internal.print.Ascii4Digits.ascii4Digits;
import static com.decimal128.java.internal.primitive.CalcBitLenDigitLen.digitLen_int_32;
import static com.decimal128.java.internal.primitive.CalcBitLenDigitLen.digitLen_int_128;
import static com.decimal128.java.internal.primitive.PrimitiveTables.pow10_128_dw0;
import static com.decimal128.java.internal.primitive.U128Arith.cmp_int_128x128;
import static com.decimal128.java.internal.primitive.U128Arith.isZero_bool_128;
import static com.decimal128.java.internal.primitive.Verify.verify;

import com.decimal128.java.internal.primitive.U128;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.nio.ByteOrder;
import java.util.Objects;

// decimal128 to-string formatting. `d128_format` is the boundary entry. Its style codes
// are the canonical package-boundary values, consistent with the Int-only Core
// boundary: FORMAT_AUTO, the GDAS to-scientific form (plain when the exponent is <= 0
// and the adjusted exponent is >= -6, scientific otherwise); FORMAT_EXPONENTIAL;
// FORMAT_ENGINEERING; FORMAT_COEFFICIENT_QEXP, the raw coefficient and qExp; and
// FORMAT_INTEL_LIBBID, the text of Intel libbid's bid128_to_string.
// `d128_formatInto` is the caller-buffer form of the same entry: it writes the same text
// as ASCII bytes into a byte array and returns the end index.
public final class D128Print {

    private D128Print() {
    }

    public static final int FORMAT_AUTO = 0;
    public static final int FORMAT_EXPONENTIAL = 1;
    public static final int FORMAT_ENGINEERING = 2;
    public static final int FORMAT_COEFFICIENT_QEXP = 3;
    // bid128_to_string's text: +123E-2, +Inf, +NaN, +SNaN
    public static final int FORMAT_INTEL_LIBBID = 4;

    // Renders `x` as text in `formatStyle`, one of the `FORMAT_*` styles. Only the 8-digit
    // path is here; every other value goes to stringifyDecimalGeneral.
    public static String d128_format(Decimal128 x, int formatStyle) {
        if ((formatStyle == FORMAT_AUTO || formatStyle == FORMAT_ENGINEERING) && d128_isFinite(x)) {
            U128 c = d128_u128(x);
            int qExp = d128_qExp(x);
            if (c.dw1 == 0 && Long.compareUnsigned(c.dw0, U64_1E8) < 0
                    && Integer.compareUnsigned(qExp - MIN_PLAIN_EXPONENT, -MIN_PLAIN_EXPONENT) <= 0) {
                int s = (d128_signFlag(x)) ? 1 : 0;
                // The String API's cached integers below 16: no allocation.
                if ((qExp | (int) (c.dw0 >>> SMALL_INTEGER_MAXX_POW2)) == 0) {
                    return SMALL_INTEGER_STRINGS[((s << SMALL_INTEGER_MAXX_POW2) + (int) c.dw0) & SMALL_INTEGER_BCE];
                }
                return stringifyDecimal8Digits(s, -qExp, c.dw0);
            }
        }
        return stringifyDecimalGeneral(x, formatStyle);
    }

    // Plain output of c < 10^8 with f = -qExp (0..6) digits after the point, after a sign
    // of length s (0 or 1). The arithmetic is in the small helpers above so that this
    // method stays under the JIT's inlining size (FreqInlineSize, 325 bytecode bytes).
    private static String stringifyDecimal8Digits(int s, int f, long c) {
        long w = ascii8Digits(c);
        int shown = shownDigits8(c, f);
        int total = shown + ((f + 7) >>> 3);
        long head = headWord8Digits(w, f, shown);

        byte[] b = new byte[EIGHT_DIGIT_BUF_LEN];
        b[0] = (byte) ascii_minus; // overwritten by the first digit unless the sign is set
        LONG_LE.set(b, s & 1, head);
        b[(s + total - 1) & 15] = (byte) (w >>> 56);
        return AsciiBuffer.asciiString(b, 0, s + total);
    }

    // d128_format's paths past the 8-digit one, in their own method, so that the 8-digit
    // path carries none of their code.
    private static String stringifyDecimalGeneral(Decimal128 x, int formatStyle) {
        if ((formatStyle == FORMAT_AUTO || formatStyle == FORMAT_ENGINEERING) && d128_isFinite(x)) {
            U128 c = d128_u128(x);
            if (c.dw1 == 0) {
                int qExp = d128_qExp(x);
                if (qExp == 0) {
                    return stringifyIntegerU64(d128_signFlag(x), c.dw0);
                }
                int n = digitLen_int_128(c.dw0, 0);
                int eExp = qExp + ((n == 0) ? 0 : n - 1);
                if (qExp < 0 && eExp >= MIN_PLAIN_EXPONENT) {
                    return stringifyDecimalU64(d128_signFlag(x), c.dw0, n, -qExp);
                }
            }
        }
        return stringifyDecimalFull(x, formatStyle);
    }

    // Room `d128_formatInto` needs at `off`. The longest text is 42 bytes; the fast-path
    // writers store whole 8-byte words up to off + LANE_BUF_LEN, and the 8-digit path
    // an 8-byte word and a byte up to off + 10.
    public static final int FORMAT_INTO_ROOM = 64;

    private static String stringifyDecimalFull(Decimal128 x, int formatStyle) {
        AsciiBuffer ascii = new AsciiBuffer();
        return ascii.str(renderDecimalFull(ascii, x, formatStyle));
    }

    // Writes the text of `x` in `formatStyle` as ASCII bytes into `dst` at `off` and returns
    // the end index (off + length). Needs FORMAT_INTO_ROOM bytes of room at `off`, and may
    // write scratch bytes past the end index inside that room. Writes no terminator. The
    // routing is `d128_format`'s: the 8-digit path here, then in renderDecimalGeneral
    // plain output with a 64-bit coefficient goes through the lane writers below, and
    // everything else copies the bytes of `d128_format`'s fallback text.
    public static int d128_formatInto(byte[] dst, int off, Decimal128 x, int formatStyle) {
        Objects.checkFromIndexSize(off, FORMAT_INTO_ROOM, dst.length);
        if ((formatStyle == FORMAT_AUTO || formatStyle == FORMAT_ENGINEERING) && d128_isFinite(x)) {
            U128 c = d128_u128(x);
            int qExp = d128_qExp(x);
            if (c.dw1 == 0 && Long.compareUnsigned(c.dw0, U64_1E8) < 0
                    && Integer.compareUnsigned(qExp - MIN_PLAIN_EXPONENT, -MIN_PLAIN_EXPONENT) <= 0) {
                int s = (d128_signFlag(x)) ? 1 : 0;
                return renderDecimal8Digits(dst, off, s, -qExp, c.dw0);
            }
        }
        return renderDecimalGeneral(dst, off, x, formatStyle);
    }

    // d128_formatInto's paths past the 8-digit one (dst checked by the caller).
    private static int renderDecimalGeneral(byte[] dst, int off, Decimal128 x, int formatStyle) {
        if ((formatStyle == FORMAT_AUTO || formatStyle == FORMAT_ENGINEERING) && d128_isFinite(x)) {
            U128 c = d128_u128(x);
            if (c.dw1 == 0) {
                int qExp = d128_qExp(x);
                if (qExp == 0) {
                    return renderIntegerU64(dst, off, d128_signFlag(x), c.dw0);
                }
                int n = digitLen_int_128(c.dw0, 0);
                int eExp = qExp + ((n == 0) ? 0 : n - 1);
                if (qExp < 0 && eExp >= MIN_PLAIN_EXPONENT) {
                    return renderDecimalU64(dst, off, d128_signFlag(x), c.dw0, n, -qExp);
                }
            }
        }
        AsciiBuffer ascii = new AsciiBuffer();
        int len = renderDecimalFull(ascii, x, formatStyle);
        System.arraycopy(ascii.b, 0, dst, off, len);
        return off + len;
    }

    // ---- 64-bit coefficient fast path ----
    //
    // Plain output (an integer, or digits with a decimal point and no exponent) of a
    // finite value whose coefficient fits in 64 bits (at most 20 digits). The coefficient
    // becomes up to three 8-digit lanes held in registers: l0 (top, at most 4 digits),
    // l1, l2 (low 8 digits), read as a 24-digit, zero-padded string of ASCII digits. A
    // lane is one long whose bytes are ASCII digits, first digit in the low byte. Any
    // 8-digit window of the digit string is a funnel shift across two lanes, so nothing
    // is read back from memory. Each String method allocates its own LANE_BUF_LEN-byte
    // array and writes it with 8-byte little-endian stores through a byte-array view
    // VarHandle. Every index is masked with & 31, and 31 + 8 = LANE_BUF_LEN, so the JIT
    // can prove each store in range (no bounds checks) because the allocation and the
    // stores are in one method. Stores may write past the bytes they own; only the first
    // `len` bytes become the String.
    //
    // The into-entry's writers (`renderIntegerU64`, `renderDecimalU64`) are the
    // same lane arithmetic and layouts with the caller's array and `off + (i & 31)` indices,
    // so they write only inside dst[off .. off + LANE_BUF_LEN). ascii8Digits and laneWindow
    // are shared; the routing condition (in both entries) and the store loops are kept
    // twice on purpose. One
    // writer called by both entries moves the stores out of the method that allocates the
    // String's array, and C2 then keeps or drops the bounds checks depending on whether it
    // inlines the writer, which depends on compile order (a writer that already has its own
    // compiled body is refused as "already compiled into a big method"). A change to one
    // writer's layout is made in its twin too.

    private static final VarHandle LONG_LE =
        MethodHandles.byteArrayViewVarHandle(long[].class, ByteOrder.LITTLE_ENDIAN);

    private static final int LANE_BUF_LEN = 39;
    private static final long LANE_ZERO_POINT_ZEROS = 0x3030303030302E30L; // "0.000000"
    private static final long M_U64_DIV_1E4_LANE = 0x346DC5D63886594BL;
    private static final long M_U64_DIV_1E8_LANE = 0xABCC77118461CEFDL;
    private static final long U64_1E8 = 100000000L; // 10^8

    // v < 1e8 -> its 8 decimal digits as one lane: v / 1e4 by multiply-high, then one
    // ASCII_4_DIGIT_TABLE entry for each half.
    private static long ascii8Digits(long v) {
        long hi = Math.unsignedMultiplyHigh(v, M_U64_DIV_1E4_LANE) >>> 11;
        return (long) ascii4Digits(hi) | ((long) ascii4Digits(v - hi * 10000) << 32);
    }

    // The 8 ASCII digits starting at position p (0..23) of the 24-digit string.
    private static long laneWindow(long l0, long l1, long l2, int p) {
        int k = p >> 3;
        int r = (p & 7) << 3;
        long a = (k == 0) ? l0 : ((k == 1) ? l1 : l2);
        long b = (k == 0) ? l1 : ((k == 1) ? l2 : 0);
        return (a >>> r) | ((b << (56 - r)) << 8);
    }

    private static int renderIntegerU64(byte[] b, int off, boolean sign, long u) {
        int s = (sign) ? 1 : 0;
        b[off] = (byte) ascii_minus;
        int n = Math.max(digitLen_int_128(u, 0), 1);
        long l0 = 0;
        long l1 = 0;
        long l2;
        if (Long.compareUnsigned(u, U64_1E8) < 0) {
            l2 = ascii8Digits(u);
        } else {
            long q1 = Math.unsignedMultiplyHigh(u, M_U64_DIV_1E8_LANE) >>> 26;
            l2 = ascii8Digits(u - q1 * U64_1E8);
            long q2 = Math.unsignedMultiplyHigh(q1, M_U64_DIV_1E8_LANE) >>> 26;
            l1 = ascii8Digits(q1 - q2 * U64_1E8);
            l0 = ascii8Digits(q2);
        }
        int p = 24 - n;
        int j = 0;
        while (j < n) {
            LONG_LE.set(b, off + ((s + j) & 31), laneWindow(l0, l1, l2, p + j));
            j += 8;
        }
        return off + s + n;
    }

    // The layouts of stringifyDecimalU64, into the caller's array.
    private static int renderDecimalU64(byte[] b, int off, boolean sign, long u, int n, int f) {
        int s = (sign) ? 1 : 0;
        b[off] = (byte) ascii_minus;
        long l0 = 0;
        long l1 = 0;
        long l2;
        if (Long.compareUnsigned(u, U64_1E8) < 0) {
            l2 = ascii8Digits(u);
        } else {
            long q1 = Math.unsignedMultiplyHigh(u, M_U64_DIV_1E8_LANE) >>> 26;
            l2 = ascii8Digits(u - q1 * U64_1E8);
            long q2 = Math.unsignedMultiplyHigh(q1, M_U64_DIV_1E8_LANE) >>> 26;
            l1 = ascii8Digits(q1 - q2 * U64_1E8);
            l0 = ascii8Digits(q2);
        }
        int p = 24 - n;
        if (n > f) {
            int ip = n - f;
            int j = 0;
            while (j < ip) {
                LONG_LE.set(b, off + ((s + j) & 31), laneWindow(l0, l1, l2, p + j));
                j += 8;
            }
            int at = s + ip;
            LONG_LE.set(b, off + (at & 31), (laneWindow(l0, l1, l2, p + ip - 1) & ~0xFFL) | ascii_dot);
            j = 8;
            while (j <= f) {
                LONG_LE.set(b, off + ((at + j) & 31), laneWindow(l0, l1, l2, p + ip - 1 + j));
                j += 8;
            }
            return off + s + n + 1;
        }
        int lead = 2 + (f - n);
        long first = (n == 0)
            ? LANE_ZERO_POINT_ZEROS
            : ((LANE_ZERO_POINT_ZEROS & (-1L >>> (64 - (lead << 3))))
                | (laneWindow(l0, l1, l2, p) << (lead << 3)));
        LONG_LE.set(b, off + (s & 31), first);
        int j = 8;
        while (j < 2 + f) {
            LONG_LE.set(b, off + ((s + j) & 31), laneWindow(l0, l1, l2, p + j - lead));
            j += 8;
        }
        return off + s + 2 + f;
    }

    // ---- 8-digit path: coefficient below 10^8, qExp from -6 to 0 ----
    //
    // Every style d128_format takes it for writes these values in plain notation: the
    // digits, with a point inside them or after "0." and zeros. No branch depends on the
    // value. ascii8Digits gives all eight digits as ASCII digits, zeros on the left, the
    // last in the top byte. The head of the output, its first bytes left-aligned, is the
    // lane shifted down past the digits not shown, with the digits after the point moved
    // up a byte. The result is at most nine bytes after the sign: one 8-byte store of the
    // head gives the first eight, and one byte store the last, which is always the last
    // digit (the lane's top byte, and the top byte of the right-aligned tail word). Both
    // writers have room past the text (the String's own array, and the into-entry's
    // FORMAT_INTO_ROOM contract), so the head's bytes past the result are scratch.
    // Exact-length stores (three bytes and three 4-byte words of head and tail) were
    // slower here: each store into the caller's array carries its own bounds check. The
    // masks on the offsets change no value; with them every index into the String's array
    // is provably inside EIGHT_DIGIT_BUF_LEN bytes. As with the lane writers, the String
    // writer and the into-writer are twins (the String's array is allocated where it is
    // written); a change to one is made in both.
    //
    // Not adopted from decimal128-c, after measurement (2026-12-21, M3 Pro, JDK 21,
    // medians over 15 JVMs):
    // - Its 16-digit integer path for integers from 10^8 to 10^16 (bcf1868): an extra
    //   test after the 8-digit path's test in both entries. Those integers got 13 to 33%
    //   faster, but C2 then made the 16-digit test d128_format's fall-through and moved
    //   the 8-digit path out of line: String "7" 1.77 -> 2.18 ns and "12345678" 8.15 ->
    //   8.59, slower on every JVM. With the test moved into stringifyDecimalGeneral
    //   instead, "7" was back to 1.77, but "576.28" was 11% slower and varied 1- to
    //   8-digit values 21% slower.
    // - Its overlapping-store 8-digit path (643d22b): the digits in one 8-byte store and the
    //   point with the digits after it in a second store that overlaps the first, in place
    //   of the head word and the last-digit byte. The into-entry got 6 to 15% faster, but
    //   String "576.28" was 6.7% slower, "-576.28" 5.5% and "12345678" 3.6%, a steady
    //   0.5 ns on every JVM. The cause is not confirmed; one guess is the String copy
    //   reading bytes just written by two overlapping stores.

    private static final int EIGHT_DIGIT_BUF_LEN = 16;

    // Digits shown for c < 10^8 with f digits after the point: the significant ones (1 for
    // zero), and zeros up to the units place when the point is to the left of them (0.05,
    // 0.00).
    private static int shownDigits8(long c, int f) {
        long c1 = c | 1;
        int t = (64 - Long.numberOfLeadingZeros(c1)) * 1233 >>> 12;
        int n = t + ((c1 >= pow10_128_dw0(t)) ? 1 : 0);
        return Math.max(n, f + 1);
    }

    // Head: the shown digits from the bottom byte, the point after the first shown - f of
    // them, the rest moved up.
    private static long headWord8Digits(long w, int f, int shown) {
        long pt = (long) ascii_dot * ((f + 7) >>> 3);
        long hw = w >>> (8 * (8 - shown));
        int before = shown - f;
        long lm = -1L >>> (64 - 8 * before);
        return (hw & lm) | ((hw & ~lm) << 8) | (pt << (8 * before));
    }

    // The layout of stringifyDecimal8Digits, into the caller's array; returns the end index.
    private static int renderDecimal8Digits(byte[] b, int off, int s, int f, long c) {
        long w = ascii8Digits(c);
        int shown = shownDigits8(c, f);
        int total = shown + ((f + 7) >>> 3);
        long head = headWord8Digits(w, f, shown);

        b[off] = (byte) ascii_minus;
        LONG_LE.set(b, off + (s & 1), head);
        b[off + ((s + total - 1) & 15)] = (byte) (w >>> 56);
        return off + s + total;
    }

    private static String stringifyIntegerU64(boolean sign, long u) {
        int s = (sign) ? 1 : 0;
        if (Long.compareUnsigned(u, SMALL_INTEGER_MAXX) < 0) {
            return SMALL_INTEGER_STRINGS[(s << SMALL_INTEGER_MAXX_POW2) + (int) u];
        }
        byte[] b = new byte[LANE_BUF_LEN];
        b[0] = (byte) ascii_minus;
        int n = Math.max(digitLen_int_128(u, 0), 1);
        long l0 = 0;
        long l1 = 0;
        long l2;
        if (Long.compareUnsigned(u, U64_1E8) < 0) {
            l2 = ascii8Digits(u);
        } else {
            long q1 = Math.unsignedMultiplyHigh(u, M_U64_DIV_1E8_LANE) >>> 26;
            l2 = ascii8Digits(u - q1 * U64_1E8);
            long q2 = Math.unsignedMultiplyHigh(q1, M_U64_DIV_1E8_LANE) >>> 26;
            l1 = ascii8Digits(q1 - q2 * U64_1E8);
            l0 = ascii8Digits(q2);
        }
        int p = 24 - n;
        int j = 0;
        while (j < n) {
            LONG_LE.set(b, (s + j) & 31, laneWindow(l0, l1, l2, p + j));
            j += 8;
        }
        return AsciiBuffer.asciiString(b, 0, s + n);
    }

    // n digits (0..20), f digits after the point (f - n <= 5; f <= 6 when n is 0).
    private static String stringifyDecimalU64(boolean sign, long u, int n, int f) {
        byte[] b = new byte[LANE_BUF_LEN];
        int s = (sign) ? 1 : 0;
        b[0] = (byte) ascii_minus;
        long l0 = 0;
        long l1 = 0;
        long l2;
        if (Long.compareUnsigned(u, U64_1E8) < 0) {
            l2 = ascii8Digits(u);
        } else {
            long q1 = Math.unsignedMultiplyHigh(u, M_U64_DIV_1E8_LANE) >>> 26;
            l2 = ascii8Digits(u - q1 * U64_1E8);
            long q2 = Math.unsignedMultiplyHigh(q1, M_U64_DIV_1E8_LANE) >>> 26;
            l1 = ascii8Digits(q1 - q2 * U64_1E8);
            l0 = ascii8Digits(q2);
        }
        int p = 24 - n;
        int len;
        if (n > f) {
            int ip = n - f;
            int j = 0;
            while (j < ip) {
                LONG_LE.set(b, (s + j) & 31, laneWindow(l0, l1, l2, p + j));
                j += 8;
            }
            // The fraction region ".fff" starts with the point: one word holds the point and
            // the first 7 fraction digits, so the point is not a separate byte store.
            int at = s + ip;
            LONG_LE.set(b, at & 31, (laneWindow(l0, l1, l2, p + ip - 1) & ~0xFFL) | ascii_dot);
            j = 8;
            while (j <= f) {
                LONG_LE.set(b, (at + j) & 31, laneWindow(l0, l1, l2, p + ip - 1 + j));
                j += 8;
            }
            len = s + n + 1;
        } else {
            // "0." + (f - n) zeros + n digits, built in registers so no store overlaps another.
            int lead = 2 + (f - n); // bytes before the first digit (2..7 when n > 0)
            long first = (n == 0)
                ? LANE_ZERO_POINT_ZEROS
                : ((LANE_ZERO_POINT_ZEROS & (-1L >>> (64 - (lead << 3))))
                    | (laneWindow(l0, l1, l2, p) << (lead << 3)));
            LONG_LE.set(b, s & 31, first);
            int j = 8;
            while (j < 2 + f) {
                LONG_LE.set(b, (s + j) & 31, laneWindow(l0, l1, l2, p + j - lead));
                j += 8;
            }
            len = s + 2 + f;
        }
        return AsciiBuffer.asciiString(b, 0, len);
    }

    // Writes the text of `x` into `ascii` and returns its length.
    private static int renderDecimalFull(AsciiBuffer ascii, Decimal128 x, int formatStyle) {
        // a minus sign is always written; routines overwrite it for non-negatives
        ascii.set(0, ascii_minus);
        if (d128_isFinite(x)) {
            return toFiniteString(ascii, d128_signFlag(x), d128_qExp(x), d128_u128(x), formatStyle);
        }
        if (formatStyle == FORMAT_INTEL_LIBBID) {
            return toIntelLibbidNonFinite(ascii, x);
        }
        return toNonFiniteString(ascii, x);
    }

    // Copies the literal `s` into `ascii`; returns its length.
    private static int copyLiteral(AsciiBuffer ascii, String s) {
        int n = s.length();
        int i = 0;
        while (i < n) {
            ascii.set(i & ASCII_BCE, s.charAt(i));
            i += 1;
        }
        return n;
    }

    // Canonical GDAS specials. Layout: [Inf+, Inf-, NaN+, NaN-, sNaN+, sNaN-]
    private static final String[] SPECIAL_VALUE_STRINGS = {
        "Infinity", "-Infinity", "NaN", "-NaN", "sNaN", "-sNaN",
    };

    // FORMAT_INTEL_LIBBID's non-finite values: a sign always, and no payload.
    private static final String[] INTEL_LIBBID_SPECIAL_STRINGS = {
        "+Inf", "-Inf", "+NaN", "-NaN", "+SNaN", "-SNaN",
    };

    private static int toNonFiniteString(AsciiBuffer ascii, Decimal128 x) {
        int signBit = d128_signBit(x);
        if (d128_isInfinite(x)) {
            return copyLiteral(ascii, SPECIAL_VALUE_STRINGS[signBit]);
        }
        int snanBit = (d128_isNotSignaling(x)) ? 0 : 1;
        int nanIndex = 2 + (snanBit << 1);
        String nanStr = SPECIAL_VALUE_STRINGS[nanIndex + signBit];
        U128 nanPayload = d128_nanPayload(x);
        if (isZero_bool_128(nanPayload.dw0, nanPayload.dw1)) {
            return copyLiteral(ascii, nanStr);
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

        renderU128(ascii, i, digitLen, nanPayload);
        return totalLen;
    }

    public static int toFiniteString(AsciiBuffer ascii, boolean sign, int qExp, U128 u128, int formatStyle) {
        int digitLen = digitLen_int_128(u128.dw0, u128.dw1);
        int eExp = qExp + ((digitLen == 0) ? 0 : digitLen - 1);
        if (formatStyle == FORMAT_COEFFICIENT_QEXP) {
            return toCoefficientQExpString(ascii, 0, sign, qExp, u128, digitLen);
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

    private static int toIntegerString(AsciiBuffer ascii, boolean sign, U128 u128) {
        long signBit = (sign) ? 1 : 0;
        if (cmp_int_128x128(u128.dw0, u128.dw1, SMALL_INTEGER_MAXX, 0) < 0) {
            long raw = (signBit << SMALL_INTEGER_MAXX_POW2) + u128.dw0;
            int i = (int) (raw & SMALL_INTEGER_BCE);
            return copyLiteral(ascii, SMALL_INTEGER_STRINGS[i]);
        }
        int digitLen = digitLen_int_128(u128.dw0, u128.dw1);
        int signLen = (int) signBit;
        if (sign) {
            ascii.set(0, ascii_minus);
        }
        renderU128(ascii, signLen, digitLen, u128);
        int totalLen = signLen + digitLen;
        return totalLen;
    }

    private static int toDecimalPointString(AsciiBuffer ascii, boolean sign, int qExp, U128 u128, int digitLen) {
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
            renderU128(ascii, signLen + leadingZeroCount + 1, digitLen, u128);
            return totalLen;
        }
        
        // leadingZeroCount == 0
        renderU128(ascii, signLen, digitLen, u128);
        int iDot = totalLen - digitsRightOfDecimal - 1;
        int i = totalLen - 1;
        while (i > iDot) {
            ascii.set(i & ASCII_BCE, ascii.get((i - 1) & ASCII_BCE));
            i -= 1;
        }
        ascii.set(iDot & ASCII_BCE, ascii_dot);
        return totalLen;
    }

    // Writes the n digits (1 to 4) of an exponent magnitude e < 10^4 to ascii[at..i+n-1]: one
    // ASCII_4_DIGIT_TABLE entry, its leading zeros shifted out, in one 4-byte store. The
    // store's last 4 - n bytes land past the digits; every caller writes the exponent last,
    // at the end of the string (the longest string is 42 bytes), so they are inside the
    // buffer and never read.
    private static void renderExponentDigits(AsciiBuffer ascii, int at, int e, int n) {
        verify("", () -> e < 10000 && n >= 1 && n <= 4);
        ascii.setQuad(at & ASCII_BCE, ascii4Digits(e) >>> (8 * (4 - n)));
    }

    private static int toExponentialString(AsciiBuffer ascii, boolean sign, int eExp, U128 u128, int digitLen) {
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
        renderU128(ascii, signLen + decimalPointLen, printedDigitLen, u128);
        if (decimalPointLen > 0) {
            ascii.set(signLen, ascii.get(signLen + 1));
            ascii.set(signLen + 1, ascii_dot);
        }
        int iE = signLen + decimalPointLen + printedDigitLen;
        ascii.set(iE, ascii_E);
        ascii.set(iE + 1, expSignByte);
        renderExponentDigits(ascii, totalLen - expDigitLen, eExpAbs, expDigitLen);
        return totalLen;
    }

    private static int toEngineeringString(AsciiBuffer ascii, boolean sign, int eExp, U128 u128, int digitLen) {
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

            renderU128(ascii, signLen + decimalPointLen, digitLen, u128);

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
            renderExponentDigits(ascii, i + 1 + expSignLen, adjustedExpAbs, expDigitLen);
        }
        return totalLen;
    }

    // The text starts at ascii[o] (o is 1 under FORMAT_INTEL_LIBBID's sign, else 0); returns
    // its length from there.
    private static int toCoefficientQExpString(AsciiBuffer ascii, int o, boolean sign, int qExp, U128 u128, int digitLen) {
        int signLen = (sign) ? 1 : 0;
        int qExpAbs = Math.abs(qExp);
        int printedDigitLen = Math.max(digitLen, 1);
        int expELen = 1;
        int expSignLen = 1;
        int expSignByte = (qExp < 0) ? ascii_minus : ascii_plus;
        int expDigitLen = Math.max(digitLen_int_32(qExpAbs), 1);
        int totalLen = signLen + printedDigitLen + expELen + expSignLen + expDigitLen;
        if (sign) {
            ascii.set(o, ascii_minus);
        }
        int i = o + signLen;
        renderU128(ascii, i, printedDigitLen, u128);
        i += printedDigitLen;
        ascii.set(i & ASCII_BCE, ascii_E);
        i += 1;
        ascii.set(i & ASCII_BCE, expSignByte);
        i += expSignLen;
        renderExponentDigits(ascii, i, qExpAbs, expDigitLen);
        i += expDigitLen;
        final int iFinal = i;
        final int endFinal = o + totalLen;
        verify("", () -> iFinal == endFinal);
        return totalLen;
    }

    // FORMAT_INTEL_LIBBID, the text of Intel libbid's bid128_to_string: the coefficient and
    // qExp form with a sign always, + or -.
    private static int toIntelLibbidString(AsciiBuffer ascii, boolean sign, int qExp, U128 u128, int digitLen) {
        ascii.set(0, (sign) ? ascii_minus : ascii_plus);
        return 1 + toCoefficientQExpString(ascii, 1, false, qExp, u128, digitLen);
    }

    // FORMAT_INTEL_LIBBID's infinities and NaNs: +Inf, -Inf, +NaN, -NaN, +SNaN, -SNaN. A NaN's
    // payload is not shown, as bid128_to_string does not show it.
    private static int toIntelLibbidNonFinite(AsciiBuffer ascii, Decimal128 x) {
        int signBit = d128_signBit(x);
        int index = (d128_isInfinite(x)) ? 0 : ((d128_isNotSignaling(x)) ? 2 : 4);
        return copyLiteral(ascii, INTEL_LIBBID_SPECIAL_STRINGS[index + signBit]);
    }
}
