// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core;

import com.decimal128.java.Decimal128;

import static com.decimal128.java.internal.core.D128HashKey.d128_hash64;
import static com.decimal128.java.internal.core.D128HashKey.d128_hashKey;
import static com.decimal128.java.internal.core.D128Parse.d128_parse;
import static com.decimal128.java.internal.core.HashKey.HASHKEY_NEG;
import static com.decimal128.java.internal.core.HashKey.HASHKEY_POS;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

// Exercises Decimal128's equals/hashCode and the canonical hash key they are built
// on: values equal under isEqual are equal and hash equal (cohort members, both
// zeros), every NaN equals and hashes alike, d128_hash64 is a fixed function of the
// value, and the stripped key matches an independent reference across one- and
// two-word coefficients.
class TestHash {

    private static Decimal128 d(String s) {
        return d128_parse(s);
    }

    private static boolean sameKey(HashKey a, HashKey b) {
        return (a.coeffDw0 == b.coeffDw0) && (a.coeffDw1 == b.coeffDw1) && (a.exp == b.exp) && (a.tag == b.tag);
    }

    private static String show(HashKey k) {
        return "{" + k.coeffDw0 + " " + k.coeffDw1 + " " + k.exp + " " + k.tag + "}";
    }

    @Test
    void hashEqualValuesHashEqual() {
        String[][] groups = {
            {"1", "1.0", "1.00", "100E-2", "0.1E1", "1000000000000000000000000000000000E-33"},
            {"-1", "-1.000", "-10E-1"},
            {"0", "-0", "0E+10", "-0.000", "0E-6176", "-0E+6111"},
            {"Inf", "+Infinity"},
            {"-Inf"},
            {"NaN", "-NaN", "sNaN", "NaN123", "-sNaN7"},
            {"123456789012345678901234567890000", "12345678901234567890123456789E4", "1.2345678901234567890123456789E32"},
            {"10000000000000000000", "1E19", "1.0000000000000000000E19"},
            {"18446744073709551615"},
            {"18446744073709551620", "1844674407370955162E1"},
            {"9999999999999999999999999999999999"},
            {"9999999999999999999999999999999990", "999999999999999999999999999999999E1"},
            {"5E6144", "50E6143", "5000000000000000000000000000000000E6111"},
            {"1E-6176"},
        };
        List<HashKey> keys = new ArrayList<>();
        for (String[] g : groups) {
            Decimal128 first = d(g[0]);
            HashKey k0 = d128_hashKey(first);
            for (int i = 1; i < g.length; i++) {
                Decimal128 x = d(g[i]);
                if (!first.isNaN()) {
                    assertTrue(first.isEqual(x), "test premise: " + g[0] + " != " + g[i]);
                }
                assertTrue(sameKey(d128_hashKey(x), k0), "key " + g[i] + " != key " + g[0]);
                assertEquals(first, x, "equals " + g[i] + " != " + g[0]);
                assertEquals(first.hashCode(), x.hashCode(), "hash " + g[i] + " != hash " + g[0]);
            }
            for (HashKey k : keys) {
                assertFalse(sameKey(k, k0), "group " + g[0] + " shares a key with an earlier group");
            }
            keys.add(k0);
        }
    }

    // splitmix64: a deterministic generator, so a failure reproduces.
    private static long rngState = 20261128L;

    private static long rngNext() {
        rngState += 0x9E37_79B9_7F4A_7C15L;
        long z = rngState;
        z = (z ^ (z >>> 30)) * 0xBF58_476D_1CE4_E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D0_49BB_1331_11EBL;
        return z ^ (z >>> 31);
    }

    private static int rngIntn(int n) {
        return (int) Long.remainderUnsigned(rngNext(), n);
    }

    @Test
    void hashKeyMatchesReference() {
        rngState = 20261128L;
        for (int i = 0; i < 200_000; i++) {
            int n = 1 + rngIntn(34);
            int zeros = rngIntn(35 - n);
            StringBuilder sb = new StringBuilder();
            sb.append((char) ('1' + rngIntn(9)));
            for (int j = 1; j < n; j++) {
                sb.append((j == n - 1) ? (char) ('1' + rngIntn(9)) : (char) ('0' + rngIntn(10)));
            }
            String m = sb.toString();
            int exp = rngIntn(12000) - 6000;
            boolean neg = rngIntn(2) == 1;
            String sign = neg ? "-" : "";
            String text = sign + m + "0".repeat(zeros) + "E" + exp;
            HashKey k = d128_hashKey(d(text));
            // The reference coefficient: `m` parsed as an integer, which has no
            // trailing zeros to strip.
            Decimal128 ref = d(m);
            int wantTag = neg ? HASHKEY_NEG : HASHKEY_POS;
            if (!((k.coeffDw0 == Decimal128.d128_ubdLo64(ref)) && (k.coeffDw1 == Decimal128.d128_hi49(ref))
                    && (k.exp == exp + zeros) && (k.tag == wantTag))) {
                fail(text + ": key " + show(k) + ", want coeff " + m + " exp " + (exp + zeros));
            }
            // A different member of the same cohort has the same key.
            if (n + zeros < 34) {
                int shift = 1 + rngIntn(34 - n - zeros);
                String other = sign + m + "0".repeat(zeros + shift) + "E" + (exp - shift);
                if (!sameKey(d128_hashKey(d(other)), k)) {
                    fail(text + ": cohort member " + other + " has a different key");
                }
            }
        }
    }

    @Test
    void hashDistinguishesSignAndExponent() {
        String[][] pairs = {{"1", "-1"}, {"1", "10"}, {"Inf", "-Inf"}, {"Inf", "NaN"}, {"0", "NaN"}, {"1E-6176", "0"}};
        for (String[] p : pairs) {
            assertFalse(sameKey(d128_hashKey(d(p[0])), d128_hashKey(d(p[1]))), p[0] + " and " + p[1] + " have one key");
            assertNotEquals(d(p[0]), d(p[1]), p[0] + " equals " + p[1]);
            assertNotEquals(d(p[0]).hashCode(), d(p[1]).hashCode(), p[0] + " and " + p[1] + " hash alike");
        }
    }

    // d128_hash64 is unseeded: a fixed function of the value, the same in every run.
    // The pinned values are decimal128-c's, so the two ports hash alike.
    @Test
    void hash64IsFixed() {
        Object[][] pins = {
            {"1", 0x5AB6_3AD5_4535_5D6AL},
            {"-1", 0x65C1_4DD9_19AD_0E1FL},
            {"0", 0x0000_0000_0000_0000L},
            {"Inf", 0x3ABF_2A20_6506_83E7L},
            {"NaN", 0x4790_0468_A8F0_1875L},
            {"9999999999999999999999999999999999E-6176", 0x6207_159F_CDB5_1949L},
        };
        for (Object[] p : pins) {
            long h = d128_hash64(d((String) p[0]));
            assertEquals((long) (Long) p[1], h, p[0] + ": hash " + Long.toHexString(h));
        }
    }

    // d128_hash64 agrees with isEqual: cohort members, both zeros and every NaN hash
    // alike; a few values that differ hash apart.
    @Test
    void hash64AgreesWithEquality() {
        String[][] groups = {
            {"1", "1.00", "100E-2"},
            {"0", "-0", "0E+10"},
            {"NaN", "-NaN", "sNaN", "NaN123"},
            {"5E6144", "50E6143", "5000000000000000000000000000000000E6111"},
        };
        for (String[] g : groups) {
            long h0 = d128_hash64(d(g[0]));
            for (int i = 1; i < g.length; i++) {
                assertEquals(h0, d128_hash64(d(g[i])), "hash64(" + g[i] + ") != hash64(" + g[0] + ")");
            }
        }
        String[][] pairs = {{"1", "-1"}, {"1", "10"}, {"Inf", "-Inf"}, {"0", "1E-6176"}};
        for (String[] p : pairs) {
            assertNotEquals(d128_hash64(d(p[0])), d128_hash64(d(p[1])), p[0] + " and " + p[1] + " hash alike");
        }
    }

    // equals is key equality: reflexive even for NaN, so a hash set finds a NaN
    // again, while isEqual keeps IEEE semantics.
    @Test
    void equalsIsKeyEquality() {
        Decimal128 nan = d("NaN");
        assertFalse(nan.isEqual(nan));
        assertEquals(nan, nan);
        assertEquals(nan, d("-sNaN7"));
        assertNotEquals(d("1"), (Object) "1");
        Set<Decimal128> set = new HashSet<>();
        set.add(d("1.0"));
        set.add(d("1.00"));
        set.add(d("-0"));
        set.add(nan);
        set.add(d("sNaN"));
        assertEquals(3, set.size());
        assertTrue(set.contains(d("100E-2")));
        assertTrue(set.contains(d("0E+5")));
        assertTrue(set.contains(d("NaN")));
    }
}
