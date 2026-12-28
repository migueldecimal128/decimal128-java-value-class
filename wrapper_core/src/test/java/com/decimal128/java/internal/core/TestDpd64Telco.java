// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core;

import com.decimal128.java.Decimal128;

import static com.decimal128.java.Decimal128.d128_bitwiseEQ;
import static com.decimal128.java.Decimal128.decimalFNZ_64x64;
import static com.decimal128.java.internal.interchange.D128CodecDpd.d128_from_dpd64;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

// Telco corpus cross-check for the decimal64 (DPD) decoder d128_from_dpd64.
//
// The shared decimal128-resources submodule (mounted at <repo>/resources, whose
// absolute path the build hands us via the `resources.dir` system property) holds
// each telco call duration twice:
//   *.testr / *.1e6r : the duration as a big-endian dpd64 word (8 bytes each)
//   *.testb / *.1e6b : the SAME duration as a plain big-endian uint64 integer
// Every duration is 1..2641 with exponent 0, so decoding the dpd64 word must be
// bitwise-equal to the integer built as decimalFNZ(false, 0, integer). Only whole
// 8-byte records are read; the trailing partial byte in the 10-record files is
// ignored. The 1e6 case skips when its files are absent.
class TestDpd64Telco {

    private static final int RECLEN = 8;

    private static long readBeUint64(byte[] bytes, int off) {
        return ((long) (bytes[off] & 0xFF) << 56)
                | ((long) (bytes[off + 1] & 0xFF) << 48)
                | ((long) (bytes[off + 2] & 0xFF) << 40)
                | ((long) (bytes[off + 3] & 0xFF) << 32)
                | ((long) (bytes[off + 4] & 0xFF) << 24)
                | ((long) (bytes[off + 5] & 0xFF) << 16)
                | ((long) (bytes[off + 6] & 0xFF) << 8)
                | ((long) (bytes[off + 7] & 0xFF));
    }

    private static Path telcoDir() {
        String resourcesDir = System.getProperty("resources.dir", "resources");
        return Path.of(resourcesDir, "telco");
    }

    // Cross-checks every whole 8-byte record of `rName` (dpd64) against `bName`
    // (uint64 integer). Returns the number of records checked, or -1 if absent.
    private static int crossCheck(String rName, String bName) throws IOException {
        Path rPath = telcoDir().resolve(rName);
        Path bPath = telcoDir().resolve(bName);
        if (!Files.exists(rPath) || !Files.exists(bPath)) {
            return -1;
        }
        byte[] rBytes = Files.readAllBytes(rPath);
        byte[] bBytes = Files.readAllBytes(bPath);
        int records = Math.min(rBytes.length, bBytes.length) / RECLEN;
        for (int i = 0; i < records; i++) {
            int off = i * RECLEN;
            long dpd64 = readBeUint64(rBytes, off);
            long integer = readBeUint64(bBytes, off);
            Decimal128 decoded = d128_from_dpd64(dpd64);
            // The 1e6 telco corpus includes zero-duration records (dpd64 +0e0),
            // which decimalFNZ rejects; those decode to positive zero at exponent 0.
            Decimal128 expected =
                    (integer == 0) ? Decimal128.ZERO : decimalFNZ_64x64(false, 0, integer, 0);
            assertTrue(d128_bitwiseEQ(decoded, expected),
                    "telco dpd64 record " + i + " (" + rName + "): dpd64=0x"
                            + Long.toHexString(dpd64) + " int=" + integer);
        }
        return records;
    }

    @Test
    void telcoSmoke() throws IOException {
        int checked = crossCheck("telco.testr", "telco.testb");
        assumeTrue(checked >= 0, "telco.testr/telco.testb absent");
        assertTrue(checked >= 10, "expected >= 10 telco records, checked " + checked);
    }

    @Test
    void telcoOneMillion() throws IOException {
        int checked = crossCheck("expon180.1e6r", "expon180.1e6b");
        assumeTrue(checked >= 0, "expon180.1e6r/expon180.1e6b absent");
        assertTrue(checked >= 1_000_000, "expected 1e6 telco records, checked " + checked);
    }
}
