// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core;

import static com.decimal128.java.internal.primitive.DivPow10Barrett.divPow10_q128res_128_barrett;
import static com.decimal128.java.internal.primitive.DivPow10Barrett.divPow10_q256res_256_barrett;
import static com.decimal128.java.internal.primitive.DivPow10RecipMul128.divPow10_q128res_128_recipmul;
import static com.decimal128.java.internal.primitive.DivPow10RecipMul192.divPow10_q128res_192_recipmul;
import static com.decimal128.java.internal.primitive.DivPow10RecipMul256.divPow10_q128res_256_recipmul;
import static com.decimal128.java.internal.core.Residue.residueFromDecadeWithDigitLen_128;
import static com.decimal128.java.internal.core.Residue.residueFromDecadeWithDigitLen_256;
import static com.decimal128.java.internal.core.Residue.residueMerge;
import static com.decimal128.java.internal.primitive.CalcBitLenDigitLen.bitLen_int_256;
import static com.decimal128.java.internal.primitive.CalcBitLenDigitLen.digitLen_int_128;
import static com.decimal128.java.internal.primitive.CalcBitLenDigitLen.digitLen_int_256;
import static com.decimal128.java.internal.primitive.DivMagic.div1e1_q128res_128_magic;
import static com.decimal128.java.internal.primitive.PrimitiveTables.BARRETT_POW10_MAX;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_EXACT;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_LT_HALF;
import static com.decimal128.java.internal.primitive.U128Arith.isZero_bool_128;
import static com.decimal128.java.internal.primitive.Verify.impossible;
import static com.decimal128.java.internal.primitive.Verify.verify;

import com.decimal128.java.internal.primitive.Quot128Residue;
import com.decimal128.java.internal.primitive.Quot256Residue;
import com.decimal128.java.internal.primitive.Quot256ResidueBuf;
import com.decimal128.java.internal.primitive.U128;
import com.decimal128.java.internal.primitive.U256;

// The Core divPow10 dispatch: divide a 128- or 256-bit coefficient by 10^pow10,
// returning the quotient and a classified residue. pow10 == 1 uses the divide-by-10
// magic; otherwise a single reciprocal-multiply kernel serves the q128res reductions of
// 128-, 192- and 256-bit dividends (D45/D47/D52). The Barrett q256res chunk loop runs
// only when the quotient is wider than 128 bits (more than 34 digits).
public final class DivPow10 {

    private DivPow10() {
    }

    // x / 10^pow10 with the residue of the discarded digits. Tolerant entry point:
    // pow10 in 0...13000, in any relation to digitLen(x).
    public static Quot128Residue div_128_pow10_checked_q128res(U128 x, int pow10) {
        verify("", () -> pow10 >= 0 && pow10 <= 13000);
        if (pow10 == 0) {
            return new Quot128Residue(x, RESIDUE_EXACT);
        }
        int digitLen = digitLen_int_128(x.dw0, x.dw1);
        if (pow10 < digitLen) {
            return div_128_pow10_q128res(x, pow10);
        }
        int residue;
        if (pow10 > digitLen) {
            residue = (digitLen > 0) ? RESIDUE_LT_HALF : RESIDUE_EXACT;
        } else { // pow10 == digitLen
            residue = residueFromDecadeWithDigitLen_128(x.dw0, x.dw1, digitLen);
        }
        return new Quot128Residue(0, 0, residue);
    }

    // x / 10^pow10 with the residue of the discarded digits. Requires 1 <= pow10 <
    // digitLen(x).
    public static Quot128Residue div_128_pow10_q128res(U128 x, int pow10) {
        verify("", () -> pow10 >= 1 && pow10 < digitLen_int_128(x.dw0, x.dw1));
        // A single reciprocal-multiply kernel covers pow10 2..38 uniformly,
        // replacing the former barrett/direct/rrmp10 three-way split (a win or
        // break-even at every pow10 on both arm64 and x86, and it closes the
        // 37/38 gap the rrmp10 path could not reach). pow10 == 1 keeps the
        // divide-by-10 magic: divisor 10 collapses the residue to a single-digit
        // lookup, which the generic kernel cannot match at runtime pow10.
        if (pow10 == 1) {
            return div1e1_q128res_128_magic(x.dw0, x.dw1);
        }
        return divPow10_q128res_128_recipmul(x.dw0, x.dw1, pow10);
    }

    public static Quot256Residue div_256_pow10_checked_q256res(U256 x, int pow10) {
        // potential qExp range is larger for fma ... like (6000 + 6000) - -6000
        verify("", () -> pow10 >= 0 && pow10 <= 19000);
        if (pow10 == 0) {
            return new Quot256Residue(x, RESIDUE_EXACT);
        }
        int digitLen = digitLen_int_256(x.dw0, x.dw1, x.dw2, x.dw3);
        if (pow10 < digitLen) {
            // When the quotient fits 128 bits, use the single-shot recipmul
            // q128res kernel (as the finalize path does) instead of the
            // multi-chunk Barrett loop, then widen to Quot256Residue with a
            // zero high half.
            if (digitLen - pow10 <= 34) {
                Quot128Residue qr = div_256_pow10_q128res(x, pow10);
                return new Quot256Residue(qr.quotDw0, qr.quotDw1, 0, 0, qr.residue);
            }
            return div_256_pow10_q256res(x, pow10);
        }
        int residue;
        if (pow10 > digitLen) {
            residue = (digitLen > 0) ? RESIDUE_LT_HALF : RESIDUE_EXACT;
        } else { // pow10 == digitLen
            residue = residueFromDecadeWithDigitLen_256(x, digitLen);
        }
        return new Quot256Residue(U256.ZERO, residue);
    }

    // currently only used by AddWide
    public static Quot256Residue div_256_pow10_q256res(U256 x, int pow10) {
        int pow10Remaining = pow10;
        int totalResidue = RESIDUE_EXACT;
        // One reused fill-in buffer carries the running quotient + per-chunk
        // residue across the 1-6 Barrett chunks, so the loop allocates a single
        // buffer instead of a Quot256Residue and a U256 per chunk (Section 6.4).
        Quot256ResidueBuf buf = new Quot256ResidueBuf();
        buf.quotDw0 = x.dw0;
        buf.quotDw1 = x.dw1;
        buf.quotDw2 = x.dw2;
        buf.quotDw3 = x.dw3;
        while (pow10Remaining > 0 && !isZero_bool_128(buf.quotDw2, buf.quotDw3)) {
            int chunk = Math.min(pow10Remaining, BARRETT_POW10_MAX);
            divPow10_q256res_256_barrett(buf, buf.quotDw0, buf.quotDw1, buf.quotDw2, buf.quotDw3, chunk);
            totalResidue = residueMerge(buf.residue, totalResidue);
            pow10Remaining -= chunk;
        }
        while (pow10Remaining > 0) {
            verify("", () -> isZero_bool_128(buf.quotDw2, buf.quotDw3));
            int chunk = Math.min(pow10Remaining, BARRETT_POW10_MAX);
            divPow10_q128res_128_barrett(buf, buf.quotDw0, buf.quotDw1, chunk);
            totalResidue = residueMerge(buf.residue, totalResidue);
            pow10Remaining -= chunk;
        }
        return new Quot256Residue(buf.quotDw0, buf.quotDw1, buf.quotDw2, buf.quotDw3, totalResidue);
    }

    public static Quot128Residue div_256_pow10_q128res(U256 x, int pow10) {
        if (pow10 == 0) {
            if (!isZero_bool_128(x.dw2, x.dw3)) {
                throw impossible("div_256_pow10_q128res: pow10 == 0 quotient overflows U128");
            }
            return new Quot128Residue(x.dw0, x.dw1, RESIDUE_EXACT);
        }
        if (isZero_bool_128(x.dw2, x.dw3)) {
            return div_128_pow10_q128res(new U128(x.dw0, x.dw1), pow10);
        }
        // 3x3 fast path: when the stripped dividend A = x>>(pow10-1) fits 3 limbs
        // (A < 2^191) the reciprocal also fits 3 limbs, so the recip multiply is a
        // 192x192 comba -- 9 macs vs the 4x4's 16 (DivPow10RecipMul192WorkOrder.md).
        // aBits(A) = bitLen(x)-(pow10-1), so A < 2^191  <=>  bitLen(x) <= 190 + pow10.
        if (bitLen_int_256(x.dw0, x.dw1, x.dw2, x.dw3) <= 190 + pow10) {
            return divPow10_q128res_192_recipmul(x.dw0, x.dw1, x.dw2, x.dw3, pow10);
        }
        // A single reciprocal-multiply kernel (D47) covers the whole 256-bit-dividend
        // q128res range pow10 1..77, replacing the former barrett(<=13)/barrett-loop(>13)
        // split. It is flat in k where the barrett-loop grew with k, so it is a win
        // across the range (and retires the rrmp10-256 machinery). Mirrors the 128-bit
        // recipmul collapse (D45).
        return divPow10_q128res_256_recipmul(x.dw0, x.dw1, x.dw2, x.dw3, pow10);
    }
}
