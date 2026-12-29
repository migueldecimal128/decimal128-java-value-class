// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.print;

import static com.decimal128.java.internal.core.D128Constants.ascii_0;
import static com.decimal128.java.internal.primitive.Tier0.hi32_64;
import static com.decimal128.java.internal.primitive.Tier0.umulHi_64_64x64;
import static com.decimal128.java.internal.primitive.Tier0.ushr_64_64;
import static com.decimal128.java.internal.primitive.Verify.verify;

import com.decimal128.java.internal.primitive.U128;

// Integer-to-ASCII rendering for the print routines: 64- and 128-bit magnitudes via
// reciprocal-multiply digit extraction, 8 digits at a time, then the tail. Print-only,
// despite the name. The magic constants divide by powers of 10; dwords are signed
// long, and sign-bit-set constants are written from the unsigned value they
// represent.
//
// In Java: renders into an AsciiBuffer.
public final class IntegerParsePrint {

    private IntegerParsePrint() {
    }

    static final int ASCII_BCE = 0x3F;

    // Magic constants for division by powers of 10 (unsigned bit patterns).
    private static final long M_U32_DIV_1E1 = 0xCCCCCCCDL;
    private static final int S_U32_DIV_1E1 = 35;
    private static final long M_U32_DIV_1E2 = 0x51EB851FL;
    private static final int S_U32_DIV_1E2 = 37;
    private static final long M_U64_DIV_1E4 = 0x346DC5D63886594BL;
    private static final int S_U64_DIV_1E4_HI = 11;
    private static final long M_U64_DIV_1E8 = 0xABCC77118461CEFDL;
    private static final int S_U64_DIV_1E8_HI = 26;
    private static final long DIVISOR_1E8 = 100_000_000L;

    public static void uIntToASCII(AsciiBuffer ascii, int off, int digitPrintCount, int u) {
        verify("", () -> u >= 0);
        u64ToASCII(ascii, off, digitPrintCount, u);
    }

    // Render the low `digitPrintCount` decimal digits of `value` into `ascii`
    // starting at `off`. Returns `digitPrintCount`.
    public static void u64ToASCII(AsciiBuffer ascii, int off, int digitPrintCount, long value) {
        int digitsRemaining = digitPrintCount;
        int ich = off + digitsRemaining;
        long t = value;
        while (digitsRemaining >= 8) {
            long q = ushr_64_64(umulHi_64_64x64(t, M_U64_DIV_1E8), S_U64_DIV_1E8_HI);
            long r = t - (q * DIVISOR_1E8);
            t = q;
            render8DigitsBeforeIndex(ascii, ich, r);
            ich -= 8;
            digitsRemaining -= 8;
        }
        if (digitsRemaining > 0) {
            renderTailDigitsBeforeIndex(ascii, ich, digitsRemaining, t);
        }
    }

    // Render the low `digitPrintCount` decimal digits of `value` into `ascii`
    // starting at `off`. Returns `digitPrintCount`.
    public static void u128ToASCII(int digitPrintCount, U128 value, AsciiBuffer ascii, int off) {
        long hi = value.dw1;
        long lo = value.dw0;
        int ich = off + digitPrintCount;
        int remainingDigitCount = digitPrintCount;

        long mask32 = 0xFFFF_FFFFL;

        while (hi != 0) {
            // Schoolbook division of (hi, lo) by 1e8, 8 decimal digits at a time.
            long q2 = ushr_64_64(umulHi_64_64x64(hi, M_U64_DIV_1E8), S_U64_DIV_1E8_HI);
            long r2 = hi - (q2 * DIVISOR_1E8);
            long s2 = (r2 << 32) | hi32_64(lo);
            long q1 = ushr_64_64(umulHi_64_64x64(s2, M_U64_DIV_1E8), S_U64_DIV_1E8_HI);
            long r1 = s2 - (q1 * DIVISOR_1E8);
            long s1 = (r1 << 32) | (lo & mask32);
            long q0 = ushr_64_64(umulHi_64_64x64(s1, M_U64_DIV_1E8), S_U64_DIV_1E8_HI);
            long r0 = s1 - (q0 * DIVISOR_1E8);

            lo = (q1 << 32) + q0;
            hi = q2;
            render8DigitsBeforeIndex(ascii, ich, r0);
            ich -= 8;
            remainingDigitCount -= 8;
        }
        while (remainingDigitCount >= 8) {
            long q = ushr_64_64(umulHi_64_64x64(lo, M_U64_DIV_1E8), S_U64_DIV_1E8_HI);
            long r = lo - (q * DIVISOR_1E8);
            lo = q;
            render8DigitsBeforeIndex(ascii, ich, r);
            ich -= 8;
            remainingDigitCount -= 8;
        }
        if (remainingDigitCount > 0) {
            renderTailDigitsBeforeIndex(ascii, ich, remainingDigitCount, lo);
        }
    }

    private static void render8DigitsBeforeIndex(AsciiBuffer ascii, int offMaxx, long dw) {
        long abcd = ushr_64_64(umulHi_64_64x64(dw, M_U64_DIV_1E4), S_U64_DIV_1E4_HI);
        long efgh = dw - (abcd * 10000);

        long ab = ushr_64_64(abcd * M_U32_DIV_1E2, S_U32_DIV_1E2);
        long cd = abcd - (ab * 100);

        long ef = ushr_64_64(efgh * M_U32_DIV_1E2, S_U32_DIV_1E2);
        long gh = efgh - (ef * 100);

        long a = ushr_64_64(ab * M_U32_DIV_1E1, S_U32_DIV_1E1);
        long b = ab - (a * 10);

        long c = ushr_64_64(cd * M_U32_DIV_1E1, S_U32_DIV_1E1);
        long d = cd - (c * 10);

        long e = ushr_64_64(ef * M_U32_DIV_1E1, S_U32_DIV_1E1);
        long f = ef - (e * 10);

        long g = ushr_64_64(gh * M_U32_DIV_1E1, S_U32_DIV_1E1);
        long h = gh - (g * 10);

        int zero = ascii_0;
        ascii.set((offMaxx - 8) & ASCII_BCE, (int) a + zero);
        ascii.set((offMaxx - 7) & ASCII_BCE, (int) b + zero);
        ascii.set((offMaxx - 6) & ASCII_BCE, (int) c + zero);
        ascii.set((offMaxx - 5) & ASCII_BCE, (int) d + zero);
        ascii.set((offMaxx - 4) & ASCII_BCE, (int) e + zero);
        ascii.set((offMaxx - 3) & ASCII_BCE, (int) f + zero);
        ascii.set((offMaxx - 2) & ASCII_BCE, (int) g + zero);
        ascii.set((offMaxx - 1) & ASCII_BCE, (int) h + zero);
    }

    public static void renderTailDigitsBeforeIndex(AsciiBuffer ascii, int offMaxx, int renderDigitCount, long value) {
        long t = value;
        int remainingDigitCount = renderDigitCount;
        int ib = offMaxx;
        int zero = ascii_0;

        while (remainingDigitCount >= 4) {
            long t0 = ushr_64_64(umulHi_64_64x64(t, M_U64_DIV_1E4), S_U64_DIV_1E4_HI);
            long abcd = t - (t0 * 10000);
            t = t0;
            long ab = ushr_64_64(abcd * M_U32_DIV_1E2, S_U32_DIV_1E2);
            long cd = abcd - (ab * 100);
            long a = ushr_64_64(ab * M_U32_DIV_1E1, S_U32_DIV_1E1);
            long b = ab - (a * 10);
            long c = ushr_64_64(cd * M_U32_DIV_1E1, S_U32_DIV_1E1);
            long d = cd - (c * 10);
            ascii.set((ib - 4) & ASCII_BCE, (int) a + zero);
            ascii.set((ib - 3) & ASCII_BCE, (int) b + zero);
            ascii.set((ib - 2) & ASCII_BCE, (int) c + zero);
            ascii.set((ib - 1) & ASCII_BCE, (int) d + zero);
            ib -= 4;
            remainingDigitCount -= 4;
        }
        while (remainingDigitCount > 0) {
            long divTen = ushr_64_64(t * 0xCCCCCCCDL, 35);
            long digit = t - (divTen * 10);
            ib -= 1;
            ascii.set(ib & ASCII_BCE, zero + (int) digit);
            t = divTen;
            remainingDigitCount -= 1;
        }
    }
}
