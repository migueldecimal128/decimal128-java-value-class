// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.print;

import java.nio.charset.StandardCharsets;

// A fixed 64-byte ASCII scratch buffer for the print routines (Swift's
// InlineArray<64, UInt8>). Indices are masked with ASCII_BCE (0x3F) at the
// call sites, exactly as in Swift. toString renders the low `length` bytes;
// the Swift Foundation String(decoding:as:UTF8) becomes new String(..US_ASCII).
public final class AsciiBuffer {

    final byte[] b = new byte[64];

    public void set(int i, int ch) {
        b[i] = (byte) ch;
    }

    public int get(int i) {
        return b[i] & 0xFF;
    }

    public String str(int length) {
        return new String(b, 0, length, StandardCharsets.US_ASCII);
    }
}
