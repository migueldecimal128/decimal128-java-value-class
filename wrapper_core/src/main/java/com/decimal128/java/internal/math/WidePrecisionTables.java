// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.math;

// Constants of the wide-precision kernel, 12 words, least significant first, the top bit of the
// last word set: decimal128-c's WidePrecisionTables.h, from decimal128-c-libbid 648b420
// src/bid_wide_tables.h (make_wide_tables.py). No caller writes an element.
final class WidePrecisionTables {

    private WidePrecisionTables() {
    }

    // ln 2, 768 fraction bits
    static final long[] WIDE_LN2 = {
        0x256fa0ec7657f74bL, 0xb9ea9bc3b136603bL, 0x1acbda11317c387eL, 0x3e96ca16224ae8c5L,
        0x27573b291169b825L, 0xed2eae35c1382144L, 0x559552fb4afa1b10L, 0xe7b876206debac98L,
        0x8a0d175b8baafa2bL, 0x40f343267298b62dL, 0xc9e3b39803f2f6afL, 0xb17217f7d1cf79abL};
}
