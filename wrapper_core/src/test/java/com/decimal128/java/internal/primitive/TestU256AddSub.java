// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.primitive;

import static com.decimal128.java.internal.primitive.U256AddSub.add_256_128x128;
import static com.decimal128.java.internal.primitive.U256AddSub.add_256_256x128;
import static com.decimal128.java.internal.primitive.U256AddSub.add_256_256x256;
import static com.decimal128.java.internal.primitive.U256AddSub.add_256_256x64;
import static com.decimal128.java.internal.primitive.U256AddSub.sub_256_256x256;
import static com.decimal128.java.internal.primitive.U256AddSub.subAbs_d256swap_256x128;
import static com.decimal128.java.internal.primitive.U256AddSub.subAbs_d256swap_256x256;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigInteger;
import org.junit.jupiter.api.Test;

// U256 add/sub/subAbs conformance (PrimitiveLayer.md Section 4.2),
// cross-checked against BigInteger. Trapping ops are checked both for the
// in-range result and for the overflow/underflow abort.
class TestU256AddSub {

    private static final BigInteger MOD256 = BigInteger.ONE.shiftLeft(256);
    private static final long MAX = 0xFFFF_FFFF_FFFF_FFFFL;
    private static final long BIT63 = 0x8000_0000_0000_0000L;

    private static final U256[] S = {
            new U256(0L, 0L, 0L, 0L),
            new U256(1L, 0L, 0L, 0L),
            new U256(MAX, 0L, 0L, 0L),
            new U256(MAX, MAX, 0L, 0L),
            new U256(MAX, MAX, MAX, 0L),
            new U256(MAX, MAX, MAX, MAX),
            new U256(0x0123_4567_89AB_CDEFL, 0x89AB_CDEF_0123_4567L, 0xDEAD_BEEF_CAFE_BABEL, 1L),
            new U256(BIT63, BIT63, BIT63, BIT63),
    };

    private static BigInteger u(long x) {
        return new BigInteger(Long.toUnsignedString(x));
    }

    private static BigInteger bi(long dw0, long dw1, long dw2, long dw3) {
        return u(dw3).shiftLeft(192).or(u(dw2).shiftLeft(128)).or(u(dw1).shiftLeft(64)).or(u(dw0));
    }

    private static BigInteger bi(U256 v) {
        return bi(v.dw0, v.dw1, v.dw2, v.dw3);
    }

    private static BigInteger bi128(long dw0, long dw1) {
        return u(dw1).shiftLeft(64).or(u(dw0));
    }

    @Test
    void add_256x256_andOverflowTrap() {
        for (U256 x : S) {
            for (U256 y : S) {
                BigInteger expected = bi(x).add(bi(y));
                if (expected.compareTo(MOD256) < 0) {
                    assertEquals(expected,
                            bi(add_256_256x256(x.dw0, x.dw1, x.dw2, x.dw3,
                                    y.dw0, y.dw1, y.dw2, y.dw3)));
                } else {
                    assertThrows(AssertionError.class,
                            () -> add_256_256x256(x.dw0, x.dw1, x.dw2, x.dw3,
                                    y.dw0, y.dw1, y.dw2, y.dw3));
                }
            }
        }
    }

    @Test
    void add_256x128_andOverflowTrap() {
        for (U256 x : S) {
            for (U256 y : S) {
                BigInteger expected = bi(x).add(bi128(y.dw0, y.dw1));
                if (expected.compareTo(MOD256) < 0) {
                    assertEquals(expected,
                            bi(add_256_256x128(x.dw0, x.dw1, x.dw2, x.dw3, y.dw0, y.dw1)));
                } else {
                    assertThrows(AssertionError.class,
                            () -> add_256_256x128(x.dw0, x.dw1, x.dw2, x.dw3, y.dw0, y.dw1));
                }
            }
        }
    }

    @Test
    void add_256x64_andOverflowTrap() {
        long[] ys = {0L, 1L, MAX, BIT63};
        for (U256 x : S) {
            for (long y : ys) {
                BigInteger expected = bi(x).add(u(y));
                if (expected.compareTo(MOD256) < 0) {
                    assertEquals(expected, bi(add_256_256x64(x.dw0, x.dw1, x.dw2, x.dw3, y)));
                } else {
                    assertThrows(AssertionError.class,
                            () -> add_256_256x64(x.dw0, x.dw1, x.dw2, x.dw3, y));
                }
            }
        }
    }

    @Test
    void add_128x128_neverOverflows() {
        for (U256 x : S) {
            for (U256 y : S) {
                BigInteger expected = bi128(x.dw0, x.dw1).add(bi128(y.dw0, y.dw1));
                assertEquals(expected, bi(add_256_128x128(x.dw0, x.dw1, y.dw0, y.dw1)));
            }
        }
    }

    @Test
    void sub_256x256_andUnderflowTrap() {
        for (U256 x : S) {
            for (U256 y : S) {
                BigInteger bx = bi(x);
                BigInteger by = bi(y);
                if (bx.compareTo(by) >= 0) {
                    assertEquals(bx.subtract(by),
                            bi(sub_256_256x256(x.dw0, x.dw1, x.dw2, x.dw3,
                                    y.dw0, y.dw1, y.dw2, y.dw3)));
                } else {
                    assertThrows(AssertionError.class,
                            () -> sub_256_256x256(x.dw0, x.dw1, x.dw2, x.dw3,
                                    y.dw0, y.dw1, y.dw2, y.dw3));
                }
            }
        }
    }

    @Test
    void subAbs_256x256_absAndSwap() {
        for (U256 x : S) {
            for (U256 y : S) {
                BigInteger bx = bi(x);
                BigInteger by = bi(y);
                Diff256Swap d = subAbs_d256swap_256x256(x.dw0, x.dw1, x.dw2, x.dw3,
                        y.dw0, y.dw1, y.dw2, y.dw3);
                assertEquals(bx.subtract(by).abs(), bi(d.diffDw0, d.diffDw1, d.diffDw2, d.diffDw3));
                assertEquals(by.compareTo(bx) > 0, d.swap);
            }
        }
    }

    @Test
    void subAbs_256x128_absAndSwap() {
        for (U256 x : S) {
            for (U256 y : S) {
                BigInteger bx = bi(x);
                BigInteger by = bi128(y.dw0, y.dw1);
                Diff256Swap d = subAbs_d256swap_256x128(x.dw0, x.dw1, x.dw2, x.dw3, y.dw0, y.dw1);
                assertEquals(bx.subtract(by).abs(), bi(d.diffDw0, d.diffDw1, d.diffDw2, d.diffDw3));
                assertEquals(by.compareTo(bx) > 0, d.swap);
            }
        }
    }
}
