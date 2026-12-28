// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core.rosetta;

import static com.decimal128.java.Decimal128.D128_QNAN0;
import static com.decimal128.java.Decimal128.D128_SNAN0;
import static com.decimal128.java.internal.core.D128Parse.d128_parse;
import static com.decimal128.java.internal.core.D128Parse.d128_parseOrNaN;
import static com.decimal128.java.internal.core.D128Parse.d128_parse_ctx;
import static com.decimal128.java.internal.core.CodecHexParse.dpd128ParseDecTestHex;
import static com.decimal128.java.internal.interchange.D128CodecDpd.d128_from_dpd128;
import static com.decimal128.java.internal.primitive.Verify.demand;

import com.decimal128.java.internal.core.Context;
import com.decimal128.java.Decimal128;
import com.decimal128.java.internal.primitive.U128;

//
// Rosetta — the dialect (Rosetta.md §5).
//
// Operand and result strings are kept verbatim in a RosettaCase; decoding them
// to Decimal128 is deferred to run time because each suite encodes them differently.
// This is the only place the per-source operand/result *encoding* still differs;
// everything downstream (dispatch, comparison) is uniform.
//
final class RosettaDialect {

    private RosettaDialect() {
    }

    /// Decode an operand string to Decimal128 for `source`. For dectest the live `ctx`
    /// is passed to the string parser so parse-time flags accumulate exactly as
    /// the operation would see them; intel/fptest decode flag-free.
    static Decimal128 decodeOperand(String s, Source source, Context ctx) {
        switch (source) {
            case FPTEST:
            case CAIRO:
                return decodeFptest(s);
            case INTEL:
                return IntelCase.parseBid128(s);
            case DECTEST: {
                if (RosettaText.hasPrefix(s, "#")) {
                    return decodeDPD(s);
                }
                Decimal128 d = d128_parse_ctx(s, ctx);
                return d != null ? d : D128_QNAN0;
            }
            case NATIVE:
                return decodeNative(s);
            default:
                throw new IllegalStateException("unreachable source");
        }
    }

    /// Decode an *expected* result string to Decimal128. dectest parses on a throwaway
    /// context so the expected value's own parse-time flags never pollute the
    /// operation's flag check.
    static Decimal128 decodeExpectedDec(String s, Source source) {
        switch (source) {
            case FPTEST:
            case CAIRO:
                return decodeFptest(s);
            case INTEL:
                return IntelCase.parseBid128(s);
            case DECTEST: {
                if (RosettaText.hasPrefix(s, "#")) {
                    return decodeDPD(s);
                }
                Decimal128 d = d128_parse_ctx(s, new Context());
                return d != null ? d : D128_QNAN0;
            }
            case NATIVE:
                return decodeNative(s);
            default:
                throw new IllegalStateException("unreachable source");
        }
    }

    /// Decode a native operand/result. All encodings are available — Q/S for the
    /// payload-0 NaNs, #DPD or [hex] BID for exact bit patterns, otherwise a
    /// decimal string. A malformed string is a loud authoring error.
    private static Decimal128 decodeNative(String s) {
        if (s.equals("Q")) {
            return D128_QNAN0;
        }
        if (s.equals("S")) {
            return D128_SNAN0;
        }
        if (RosettaText.hasPrefix(s, "#")) {
            return decodeDPD(s);
        }
        if (RosettaText.hasPrefix(s, "[")) {
            return IntelCase.parseBid128(s);
        }
        Decimal128 d = d128_parse(s);
        demand("native: malformed operand/result '" + s + "'", d != null);
        return d;
    }

    private static Decimal128 decodeFptest(String s) {
        if (s.equals("Q")) {
            return D128_QNAN0;
        }
        if (s.equals("S")) {
            return D128_SNAN0;
        }
        return d128_parseOrNaN(s);
    }

    private static Decimal128 decodeDPD(String s) {
        U128 dpd = dpd128ParseDecTestHex(s);
        demand("could not parse DPD: " + s, dpd != null);
        return d128_from_dpd128(dpd);
    }
}
