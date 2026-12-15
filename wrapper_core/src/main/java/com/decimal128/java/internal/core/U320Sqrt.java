// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core;

import static com.decimal128.java.internal.primitive.Residue.RESIDUE_EXACT;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_GT_HALF;
import static com.decimal128.java.internal.primitive.Residue.RESIDUE_LT_HALF;
import static com.decimal128.java.internal.primitive.U320.cmp_int_320x320;
import static com.decimal128.java.internal.primitive.U320.sub_320_320x320;
import static com.decimal128.java.internal.primitive.U320Isqrt.isqrt_320;
import static com.decimal128.java.internal.primitive.U320Mul.mulPow10_320;
import static com.decimal128.java.internal.primitive.U320Mul.mul_320_192x192;
import static com.decimal128.java.internal.primitive.Verify.verify;

import com.decimal128.java.internal.primitive.U192;
import com.decimal128.java.internal.primitive.U320;

// Exact integer floor square root with a 48-digit root; nothing in the library uses it
// now (d128_sqrt uses U256Sqrt's sqrtFloorScaled). Scales the coefficient into a 95-96
// digit integer R whose exact floor root is 48 digits, then classifies the exact
// remainder. The root is the Newton isqrt_320 kernel (U320Isqrt).
public final class U320Sqrt {

    private U320Sqrt() {
    }

    public static value class SqrtFloor48 {
        public final int resultQExp;
        public final int residue;
        public final U320 s;

        SqrtFloor48(int resultQExp, U320 s, int residue) {
            this.resultQExp = resultQExp;
            this.s = s;
            this.residue = residue;
        }
    }

    // Scales the coefficient into a 95-96 digit integer R whose exact floor root
    // has 48 digits, then classifies the exact remainder. The root is the Newton
    // isqrt_320 kernel.
    public static SqrtFloor48 sqrtFloorScaled48(U192 coeff, int qExp, int digitLen) {
        verify("", () -> !coeff.isZero());
        int scaleUp = 96 - digitLen;
        if (((scaleUp - qExp) & 1) != 0) {
            scaleUp -= 1;   // keep (scaleUp − qExp) even
        }
        U320 r = mulPow10_320(coeff.dw0, coeff.dw1, coeff.dw2, 0L, 0L, scaleUp);

        U192 root = isqrt_320(r.dw0, r.dw1, r.dw2, r.dw3, r.dw4);   // exact: s² ≤ R < (s+1)²
        U320 s = new U320(root);
        U320 sq = mul_320_192x192(root.dw0, root.dw1, root.dw2, root.dw0, root.dw1, root.dw2);
        U320 rem = sub_320_320x320(r.dw0, r.dw1, r.dw2, r.dw3, r.dw4, sq.dw0, sq.dw1, sq.dw2, sq.dw3, sq.dw4);   // 0 ≤ rem ≤ 2s

        // rem == 0 → exact; rem ≤ s → below half; else above half. A HALF tie is
        // impossible: (s+½)² = s²+s+¼ and rem is an integer.
        int residue;
        if (rem.isZero()) {
            residue = RESIDUE_EXACT;
        } else if (cmp_int_320x320(rem.dw0, rem.dw1, rem.dw2, rem.dw3, rem.dw4, s.dw0, s.dw1, s.dw2, s.dw3, s.dw4) <= 0) {
            residue = RESIDUE_LT_HALF;
        } else {
            residue = RESIDUE_GT_HALF;
        }

        int resultQExp = (qExp - scaleUp) >> 1;   // (qExp − scaleUp) is even ⇒ exact
        return new SqrtFloor48(resultQExp, s, residue);
    }
}
