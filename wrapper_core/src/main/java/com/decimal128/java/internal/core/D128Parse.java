// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core;

import com.decimal128.java.Decimal128;
import com.decimal128.java.internal.primitive.U320;

import static com.decimal128.java.internal.core.Context.ctxSignalInvalidOperation_ctxnull;
import static com.decimal128.java.Decimal128.D128_QNAN0;
import static com.decimal128.java.Decimal128.d128_infinity;
import static com.decimal128.java.Decimal128.d128_isNAN;
import static com.decimal128.java.Decimal128.d128_nan_64x64;
import static com.decimal128.java.internal.core.D128Constants.ascii_0;
import static com.decimal128.java.internal.core.D128Constants.ascii_9;
import static com.decimal128.java.internal.core.D128Constants.ascii_a;
import static com.decimal128.java.internal.core.D128Constants.ascii_dot;
import static com.decimal128.java.internal.core.D128Constants.ascii_e;
import static com.decimal128.java.internal.core.D128Constants.ascii_f;
import static com.decimal128.java.internal.core.D128Constants.ascii_i;
import static com.decimal128.java.internal.core.D128Constants.ascii_lParen;
import static com.decimal128.java.internal.core.D128Constants.ascii_minus;
import static com.decimal128.java.internal.core.D128Constants.ascii_n;
import static com.decimal128.java.internal.core.D128Constants.ascii_plus;
import static com.decimal128.java.internal.core.D128Constants.ascii_q;
import static com.decimal128.java.internal.core.D128Constants.ascii_rParen;
import static com.decimal128.java.internal.core.D128Constants.ascii_s;
import static com.decimal128.java.internal.core.D128Constants.ascii_t;
import static com.decimal128.java.internal.core.D128Constants.ascii_underbar;
import static com.decimal128.java.internal.core.D128Constants.ascii_y;
import static com.decimal128.java.internal.core.Finalize.finalize_128_ctxnull;
import static com.decimal128.java.internal.core.InvalidCause.PARSE_MALFORMED;
import static com.decimal128.java.internal.core.ParseStatus.DOUBLE_DOT;
import static com.decimal128.java.internal.core.ParseStatus.EMPTY_STRING;
import static com.decimal128.java.internal.core.ParseStatus.FAILURE_PARSING_INFINITY;
import static com.decimal128.java.internal.core.ParseStatus.FAILURE_PARSING_NAN;
import static com.decimal128.java.internal.core.ParseStatus.INVALID_FORMAT;
import static com.decimal128.java.internal.core.ParseStatus.INVALID_UNDERSCORE_LOCATION;
import static com.decimal128.java.internal.core.ParseStatus.NO_COEFFICIENT_DIGIT;
import static com.decimal128.java.internal.core.ParseStatus.NO_EXPONENT_DIGIT;
import static com.decimal128.java.internal.core.ParseStatus.SUCCESS;
import static com.decimal128.java.internal.core.ParseStatus.UNEXPECTED_CHAR;
import static com.decimal128.java.internal.core.Round.ROUND_TIES_TO_EVEN;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_EXACT;
import static com.decimal128.java.internal.primitive.Residue.residueFromDecimalDigit;
import static com.decimal128.java.internal.core.Residue.residueMerge;
import static com.decimal128.java.internal.primitive.Tier0.ushr_64_64;
import static com.decimal128.java.internal.primitive.U320.add_320_320x64;
import static com.decimal128.java.internal.primitive.U320Mul.mulPow10_320;
import static com.decimal128.java.internal.primitive.U128Arith.add_128_128x128;
import static com.decimal128.java.internal.primitive.U128Arith.mul_128_128x128;
import static com.decimal128.java.internal.primitive.MulPow10.mulPow10_128_128;
import static com.decimal128.java.internal.primitive.Verify.impossible;
import static com.decimal128.java.internal.primitive.Verify.verify;

import com.decimal128.java.internal.primitive.U128;
import java.nio.charset.StandardCharsets;
import static com.decimal128.java.internal.core.Round.ROUND_05_UP;
import static com.decimal128.java.internal.core.Round.ROUND_TOWARD_ZERO;
import static com.decimal128.java.internal.core.Round05Up.round05Up_finish_ctxnull;

// Parse a decimal128 (and the exact 48-digit D48, d48_parse) from text. Accepts an
// optional sign, a coefficient with an optional '.', an optional 'E'/'e' exponent, '_'
// digit separators, Inf / Infinity, and NaN / qNaN / sNaN with an optional decimal
// payload (words case-insensitive). `d128_parse_ctxnull` is the general body: on
// syntactic failure it returns null and signals invalidOperation on a non-null context.
// `d128_parseOrNaN` is best effort: a quiet NaN on failure, never null.
//
// Holder structs replace multiple return values: each packet fully describes its
// layer's output, so callers never carry loose locals alongside the status.
public final class D128Parse {

    private D128Parse() {
    }

    private value record D128ParseResult(int status, Decimal128 value) {
        static D128ParseResult success(Decimal128 value) {
            return new D128ParseResult(SUCCESS, value);
        }

        static D128ParseResult failure(int status) {
            return new D128ParseResult(status, D128_QNAN0);
        }
    }

    private value record FiniteParseResult(int status, boolean sign, int qExp, U128 coeff, int residue) {
        static FiniteParseResult failure(int status) {
            return new FiniteParseResult(status, false, 0, new U128(0, 0), RESIDUE_EXACT);
        }
    }

    // Parse a `Decimal128`, observing parse flags on `ctx` when non-nil. `ctx == nil`
    // means a quiet parse. Returns `nil` on syntactic failure.
    public static Decimal128 d128_parse_ctxnull(String s, Context ctxnull) {
        Txt txt = new Txt(s);
        D128ParseResult r = parseDec34_ctxnull(txt, ctxnull);
        if (r.status() == SUCCESS) {
            return r.value();
        }
        verify("", () -> d128_isNAN(r.value()));
        ctxSignalInvalidOperation_ctxnull(ctxnull, PARSE_MALFORMED);
        return null;
    }

    // Parse a `Decimal128` using the default decimal128 context (tiesToEven, no flag
    // sink). Returns `nil` on syntactic failure.
    public static Decimal128 d128_parse(String s) {
        return d128_parse_ctxnull(s, null);
    }

    // Parse a `Decimal128`, observing flags raised during parsing on `ctx`.
    public static Decimal128 d128_parse_ctx(String s, Context ctx) {
        return d128_parse_ctxnull(s, ctx);
    }

    // Parse, or return a quiet NaN on failure ("best effort", never `nil`).
    public static Decimal128 d128_parseOrNaN(String s) {
        Decimal128 r = d128_parse(s);
        return r != (null) ? r : D128_QNAN0;
    }

    // Parse a `D48` exactly: an optional sign, digits with at most one '.', an
    // optional exponent; at most 48 significant digits. Traps on malformed or
    // inexact input. A zero parses to D48_ZERO (no -0).
    public static D48 d48_parse(String s) {
        byte[] b = s.getBytes(StandardCharsets.US_ASCII);
        int i = 0;
        boolean sign = false;
        if ((i < b.length) && ((b[i] == ascii_plus) || (b[i] == ascii_minus))) {
            sign = b[i] == ascii_minus;
            i += 1;
        }
        U320 coeff = U320.ZERO;
        int sigDigits = 0;
        boolean anyDigit = false;
        int fracDigits = 0;
        boolean hasDot = false;
        while (i < b.length) {
            int ch = b[i] & 0xFF;
            if ((ch >= ascii_0) && (ch <= ascii_9)) {
                anyDigit = true;
                if (hasDot) {
                    fracDigits += 1;
                }
                if (!coeff.isZero() || (ch != ascii_0)) {
                    sigDigits += 1;
                }
                if (sigDigits > 48) {
                    throw impossible("D48 parse: more than 48 significant digits");
                }
                U320 t = mulPow10_320(coeff.dw0, coeff.dw1, coeff.dw2, coeff.dw3, coeff.dw4, 1);
                coeff = add_320_320x64(t.dw0, t.dw1, t.dw2, t.dw3, t.dw4, ch - ascii_0);
            } else if ((ch == ascii_dot) && !hasDot) {
                hasDot = true;
            } else {
                break;
            }
            i += 1;
        }
        if (!anyDigit) {
            throw impossible("D48 parse error");
        }
        int exp = 0;
        if ((i < b.length) && ((b[i] == 'e') || (b[i] == 'E'))) {
            i += 1;
            boolean expSign = false;
            if ((i < b.length) && ((b[i] == ascii_plus) || (b[i] == ascii_minus))) {
                expSign = b[i] == ascii_minus;
                i += 1;
            }
            int start = i;
            while ((i < b.length) && (b[i] >= ascii_0) && (b[i] <= ascii_9)) {
                exp = exp * 10 + (b[i] - ascii_0);
                if (exp > 1_000_000_000) {
                    throw impossible("D48 parse: exponent out of range");
                }
                i += 1;
            }
            if (i == start) {
                throw impossible("D48 parse error");
            }
            if (expSign) {
                exp = -exp;
            }
        }
        if (i != b.length) {
            throw impossible("D48 parse error");
        }
        if (coeff.isZero()) {
            return D48.D48_ZERO;   // the internal domain has no −0
        }
        return new D48(sign, exp - fracDigits, coeff.dw0, coeff.dw1, coeff.dw2);
    }

    private static final class Txt {
        final byte[] b;
        int i;

        Txt(String s) {
            this.b = s.getBytes(StandardCharsets.US_ASCII);
            this.i = 0;
        }

        int nextChar() {
            if (i >= b.length) {
                return 0;
            }
            int ch = b[i] & 0xFF;
            i += 1;
            return ch;
        }

        int nextCharLowercase() {
            if (i < b.length) {
                int ch = b[i] & 0xFF;
                i += 1;
                return ch | 0x20;
            } else {
                return 0;
            }
        }
    }

    private static D128ParseResult parseDec34_ctxnull(Txt txt, Context ctxnull) {
        int chFirst = txt.nextChar();
        int ch = chFirst;
        boolean sign = ch == ascii_minus;
        if (ch == ascii_plus || ch == ascii_minus) {
            ch = txt.nextChar();
        }
        if (ch >= ascii_0 && ch <= ascii_9 || ch == ascii_dot) {
            FiniteParseResult r = parseFiniteValueText(sign, ch, txt, 34);
            if (r.status() == SUCCESS) {
                int rounding = ctxnull != (null) ? ctxnull.round : ROUND_TIES_TO_EVEN;
                if (rounding == ROUND_05_UP) {
                    // Cold route: toward zero, then fix the last digit (Round05Up.java).
                    Context tz = new Context(ROUND_TOWARD_ZERO);
                    Decimal128 t = finalize_128_ctxnull(r.sign(), r.qExp(), r.coeff(), r.residue(),
                            ROUND_TOWARD_ZERO, tz);
                    return D128ParseResult.success(round05Up_finish_ctxnull(t, tz.flags, ctxnull));
                }
                Decimal128 value = finalize_128_ctxnull(r.sign(), r.qExp(), r.coeff(), r.residue(), rounding, ctxnull);
                return D128ParseResult.success(value);
            }
            return D128ParseResult.failure(r.status());
        }
        int chLower = ch | 0x20;
        if (chLower == ascii_i) {
            return parseInfinityText(sign, ch, txt);
        }
        if (chLower == ascii_n || chLower == ascii_s || chLower == ascii_q) {
            return parseNanText(sign, ch, txt);
        }
        if (chFirst == 0) {
            return D128ParseResult.failure(EMPTY_STRING);
        }
        return D128ParseResult.failure(INVALID_FORMAT);
    }

    private static final long infinityBytes =
        (long) ascii_i | ((long) ascii_n << 8) | ((long) ascii_f << 16) | ((long) ascii_i << 24)
        | ((long) ascii_n << 32) | ((long) ascii_i << 40) | ((long) ascii_t << 48) | ((long) ascii_y << 56);

    private static D128ParseResult parseInfinityText(boolean sign, int chFirst, Txt txt) {
        int ch = chFirst | 0x20;
        int chPrev = 0;
        int i = 0;
        while (i < 8) {
            int target = (int) (ushr_64_64(infinityBytes, i << 3) & 0x7F);
            if (ch != target) {
                if (ch == 0) {
                    break;
                } else {
                    return D128ParseResult.failure(FAILURE_PARSING_INFINITY);
                }
            }
            chPrev = ch;
            ch = txt.nextCharLowercase();
            i += 1;
        }
        if (ch != 0 || chPrev != ascii_f && chPrev != ascii_y) {
            return D128ParseResult.failure(FAILURE_PARSING_INFINITY);
        }
        return D128ParseResult.success(d128_infinity(sign));
    }

    // Parse `NaN`, `qNaN` or `sNaN` (case-insensitive) with an optional decimal
    // payload. The payload may be written bare (`NaN123`) or parenthesised
    // (`NaN(123)`); the two spellings produce bit-identical values.
    //
    // The parenthesised form is positional and balanced: the `(` must follow the
    // word immediately, at least one digit must appear, and the `)` must be the
    // last character of the input. So `NaN()`, `NaN(1`, `NaN(1]`, `NaN(1)2(3)`
    // and `NaN (1)` are all rejected, and `NaN[1]` / `NaN{1}` are not this form
    // at all. The payload alphabet stays decimal digits -- this is a
    // paren-tolerant spelling of our own payload syntax, not C `strtod`'s
    // `NAN(n-char-sequence)`, which reads letters and underscores too.
    //
    // Rendering never emits parentheses: `NaN(123)` prints back as `NaN123`.
    private static D128ParseResult parseNanText(boolean sign, int chFirst, Txt txt) {
        int ch = chFirst | 0x20;
        boolean hasS = ch == ascii_s;
        boolean hasQ = ch == ascii_q;
        if (hasS || hasQ) {
            ch = txt.nextCharLowercase();
        }
        if (ch != ascii_n || txt.nextCharLowercase() != ascii_a || txt.nextCharLowercase() != ascii_n) {
            return D128ParseResult.failure(FAILURE_PARSING_NAN);
        }
        long accumulator = 0L;
        long first19accumulator = 0L;
        int remainingDigitCount = 0;
        ch = txt.nextChar();
        boolean hasParen = ch == ascii_lParen;
        if (hasParen) {
            ch = txt.nextChar();
        }
        int payloadDigitCount = 0;
        // The loop stops ON the first non-digit rather than failing there, so the
        // terminating character is available to the balance check below.
        while (ch >= ascii_0 && ch <= ascii_9) {
            if (payloadDigitCount < 33) {
                int d = ch - ascii_0;
                if (payloadDigitCount < 19) {
                    accumulator = accumulator * 10L + d;
                } else if (payloadDigitCount == 19) {
                    first19accumulator = accumulator;
                    accumulator = d;
                    remainingDigitCount = 1;
                } else {
                    accumulator = accumulator * 10L + d;
                    remainingDigitCount += 1;
                }
            } else {
                accumulator = 0L;
                first19accumulator = 0L;
                remainingDigitCount = 0;
            }
            payloadDigitCount += 1;
            ch = txt.nextChar();
        }
        if (hasParen) {
            // at least one digit, and the ')' must be the last character of the input
            if (payloadDigitCount == 0 || ch != ascii_rParen || txt.nextChar() != 0) {
                return D128ParseResult.failure(FAILURE_PARSING_NAN);
            }
        } else if (ch != 0) {
            // unchanged: a bare payload runs to end of input
            return D128ParseResult.failure(FAILURE_PARSING_NAN);
        }
        U128 payload = new U128();
        if (first19accumulator == 0L) {
            payload.dw0 = accumulator;
            payload.dw1 = 0L;
        } else {
            mulPow10_128_128(payload, first19accumulator, 0L, remainingDigitCount);
            add_128_128x128(payload, payload.dw0, payload.dw1, accumulator, 0L);
        }
        return D128ParseResult.success(d128_nan_64x64(sign, hasS, payload.dw0, payload.dw1));
    }

    private static FiniteParseResult parseFiniteValueText(boolean sign, int chFirst, Txt txt, int maxDigitLen) {
        int residue = RESIDUE_EXACT;
        boolean hasCoefficientDigit = false;
        int significantDigitCount = 0;
        boolean hasDot = false;
        boolean expSign = false;

        int ch = chFirst;
        verify("", () -> chFirst != 0);

        int chPrev = 0; // for underbar checking

        int fractionalDigitCount = 0;
        int exp = 0;
        long accumulator = 0L;
        long first19accumulator = 0L;
        int remainingDigitCount = 0;

        while (ch >= ascii_0 && ch <= ascii_9 || ch == ascii_dot || ch == ascii_underbar) {
            if (ch >= ascii_0 && ch <= ascii_9) {
                int d = ch - ascii_0;
                hasCoefficientDigit = true;
                // count while flushing leading zeros
                significantDigitCount += (significantDigitCount + d == 0) ? 0 : 1;
                if (significantDigitCount < maxDigitLen + 1) {
                    if (significantDigitCount < 20) {
                        accumulator = accumulator * 10L + d;
                    } else if (significantDigitCount == 20) {
                        first19accumulator = accumulator;
                        accumulator = d;
                        remainingDigitCount = 1;
                    } else {
                        accumulator = accumulator * 10L + d;
                        remainingDigitCount += 1;
                    }
                } else if (significantDigitCount == maxDigitLen + 1) {
                    residue = residueFromDecimalDigit(d);
                } else {
                    residue = residueMerge(residue, residueFromDecimalDigit(d));
                }
                fractionalDigitCount += (hasDot) ? 1 : 0;
            } else if (ch == ascii_dot) {
                if (hasDot) {
                    return FiniteParseResult.failure(DOUBLE_DOT);
                }
                if (chPrev == ascii_underbar) {
                    return FiniteParseResult.failure(INVALID_UNDERSCORE_LOCATION);
                }
                hasDot = true;
            } else if (ch == ascii_underbar) {
                // valid only as digit separator
                if (chPrev < ascii_0 || chPrev > ascii_9) {
                    return FiniteParseResult.failure(INVALID_UNDERSCORE_LOCATION);
                }
            } else {
                throw impossible("cannot be here");
            }
            chPrev = ch;
            ch = txt.nextChar();
        }
        // finished with coefficient chars, if any
        if (!hasCoefficientDigit) {
            return FiniteParseResult.failure(NO_COEFFICIENT_DIGIT);
        }
        if (chPrev == ascii_underbar) {
            return FiniteParseResult.failure(INVALID_UNDERSCORE_LOCATION);
        }
        if ((ch | 0x20) == ascii_e) {
            // 'E' or 'e' found
            if (chPrev == ascii_underbar) {
                return FiniteParseResult.failure(INVALID_UNDERSCORE_LOCATION);
            }
            chPrev = ch;
            ch = txt.nextChar();
            if (ch == ascii_minus || ch == ascii_plus) {
                expSign = ch == ascii_minus;
                ch = txt.nextChar();
            }
            boolean hasExpDigit = false;
            long expSignificantDigitCount = 0;
            while (ch >= ascii_0 && ch <= ascii_9 || ch == ascii_underbar) {
                if (ch >= ascii_0 && ch <= ascii_9) {
                    hasExpDigit = true;
                    int eDigit = ch - ascii_0;
                    expSignificantDigitCount += ((expSignificantDigitCount | eDigit) == 0) ? 0 : 1;
                    exp = exp * 10 + (ch - ascii_0);
                } else {
                    if (chPrev < ascii_0 || chPrev > ascii_9) {
                        return FiniteParseResult.failure(INVALID_UNDERSCORE_LOCATION);
                    }
                }
                chPrev = ch;
                ch = txt.nextChar();
            }
            if (chPrev == ascii_underbar) {
                return FiniteParseResult.failure(INVALID_UNDERSCORE_LOCATION);
            }
            if (!hasExpDigit) {
                return FiniteParseResult.failure(NO_EXPONENT_DIGIT);
            }
            // clamp exp to 9999 once after the loop
            if (expSignificantDigitCount > 4) {
                exp = 9999;
            }
        }
        if (ch != 0) {
            return FiniteParseResult.failure(UNEXPECTED_CHAR);
        }

        int signedExp = (expSign) ? -exp : exp;
        int qExp = signedExp - fractionalDigitCount + Math.max(0, significantDigitCount - maxDigitLen);

        U128 coeff = new U128();
        if (first19accumulator == 0L) {
            coeff.dw0 = accumulator;
            coeff.dw1 = 0L;
        } else {
            mulPow10_128_128(coeff, first19accumulator, 0L, remainingDigitCount);
            add_128_128x128(coeff, coeff.dw0, coeff.dw1, accumulator, 0L);
        }

        return new FiniteParseResult(SUCCESS, sign, qExp, coeff, residue);
    }
}
