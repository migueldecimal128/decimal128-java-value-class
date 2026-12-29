// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.print;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.nio.ByteOrder;

// A fixed 64-byte ASCII scratch buffer for the print routines (Swift's
// InlineArray<64, UInt8>). Indices are masked with ASCII_BCE (0x3F) at the
// call sites, exactly as in Swift. toString renders the low `length` bytes;
// the Swift Foundation String(decoding:as:UTF8) becomes new String(..US_ASCII).
// The array has 4 bytes past the 64 so that a 4-byte store at any masked index is
// provably in bounds; text never reaches them.
public final class AsciiBuffer {

    private static final VarHandle INT_LE =
        MethodHandles.byteArrayViewVarHandle(int[].class, ByteOrder.LITTLE_ENDIAN);

    final byte[] b = new byte[64 + 4];

    public void set(int i, int ch) {
        b[i] = (byte) ch;
    }

    public int get(int i) {
        return b[i] & 0xFF;
    }

    // Writes the 4 bytes of w to b[i..i+3], the low byte first (i masked by the caller).
    public void setQuad(int i, int w) {
        INT_LE.set(b, i, w);
    }

    public String str(int length) {
        return asciiString(b, 0, length);
    }

    // The String of the ASCII bytes b[off..off+len). The (ascii, hibyte, ...) constructor
    // is small enough to inline, unlike the Charset ones.
    @SuppressWarnings("deprecation")
    static String asciiString(byte[] b, int off, int len) {
        return new String(b, 0, off, len);
    }
}
