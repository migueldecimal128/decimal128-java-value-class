// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core;

import com.decimal128.java.Decimal128;

import static com.decimal128.java.internal.finance.BasicFinance.d128_cagr_tte;
import static com.decimal128.java.internal.finance.BasicFinance.d128_compoundInterest_tte;
import static com.decimal128.java.internal.finance.BasicFinance.d128_effectiveAnnualRate_tte;
import static com.decimal128.java.internal.finance.BasicFinance.d128_futureValueAnnuity_tte;
import static com.decimal128.java.internal.finance.BasicFinance.d128_futureValue_tte;
import static com.decimal128.java.internal.finance.BasicFinance.d128_irr_tte;
import static com.decimal128.java.internal.finance.BasicFinance.d128_mirr_tte;
import static com.decimal128.java.internal.finance.BasicFinance.d128_mortgagePayment_tte;
import static com.decimal128.java.internal.finance.BasicFinance.d128_npv_tte;
import static com.decimal128.java.internal.finance.BasicFinance.d128_presentValueAnnuity_tte;
import static com.decimal128.java.internal.finance.BasicFinance.d128_presentValue_tte;
import static com.decimal128.java.internal.finance.BasicFinance.d128_simpleInterest_tte;
import static com.decimal128.java.internal.finance.BasicFinance.d128_amortizationSchedule_tte;
import static com.decimal128.java.Decimal128.d128_isNaN;
import static com.decimal128.java.internal.core.D128ArithSub.d128_subtract_tte;
import static com.decimal128.java.internal.core.D128ArithCompare.d128_isLessEqual;
import static com.decimal128.java.internal.core.D128NonComputational.d128_abs;
import static com.decimal128.java.internal.core.D128Parse.d128_parse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.decimal128.java.internal.finance.BasicFinance;
import org.junit.jupiter.api.Test;

// Ported from the Kotlin-legacy TestFinance. Tolerance-based; the Core finance
// ops are byte-identical compositions of d128 arithmetic, so the results match
// the legacy expected values.
class TestFinance {

    private static Decimal128 dec(String s) {
        return d128_parse(s);
    }

    private static void check(String label, String expected, Decimal128 actual, String tol) {
        Decimal128 diff = d128_abs(d128_subtract_tte(actual, dec(expected)));
        assertTrue(d128_isLessEqual(diff, dec(tol)), label + ": expected " + expected);
    }

    @Test
    void finance() {
        Decimal128[] flows = { dec("-1000"), dec("400"), dec("500"), dec("400") };

        check("simpleInterest", "150", d128_simpleInterest_tte(dec("1000"), dec("0.05"), dec("3")), "1e-15");
        check("compoundInterest", "1628.894626777441406250", d128_compoundInterest_tte(dec("1000"), dec("0.05"), 10), "1e-15");
        check("effectiveAnnualRate", "0.12682503013196972066", d128_effectiveAnnualRate_tte(dec("0.12"), 12), "1e-15");

        check("mortgagePayment", "1199.10105030550478918292", d128_mortgagePayment_tte(dec("200000"), dec("0.005"), 360), "1e-15");
        check("mortgagePayment zero-rate", "1000", d128_mortgagePayment_tte(dec("12000"), dec("0"), 12), "1e-15");

        BasicFinance.AmortizationRow[] sched = d128_amortizationSchedule_tte(dec("200000"), dec("0.005"), 360);
        check("amort row1 interest", "1000", sched[0].interest(), "1e-10");
        check("amort final balance", "0", sched[sched.length - 1].balance(), "0.01");

        check("presentValueAnnuity", "10621.6936288139243718", d128_presentValueAnnuity_tte(dec("500"), dec("0.01"), 24), "1e-15");
        check("futureValueAnnuity", "7867.2209929367732338", d128_futureValueAnnuity_tte(dec("200"), dec("0.005"), 36), "1e-15");

        check("npv r=0.10", "77.38542449286250939143", d128_npv_tte(dec("0.10"), flows), "1e-15");
        check("npv r=0.20", "-87.96296296296296296296", d128_npv_tte(dec("0.20"), flows), "1e-15");

        Decimal128 irrResult = d128_irr_tte(flows, dec("0.1"), dec("1e-10"), 200);
        assertTrue(!d128_isNaN(irrResult), "IRR did not converge");
        check("irr", "0.14332259275356270085", irrResult, "1e-15");
        check("npv at irr", "0", d128_npv_tte(irrResult, flows), "1e-8");

        check("mirr", "0.13490286191516542854", d128_mirr_tte(flows, dec("0.10"), dec("0.12")), "1e-15");

        check("presentValue", "680.58319703375316322003", d128_presentValue_tte(dec("1000"), dec("0.08"), 5), "1e-15");
        check("futureValue", "751.8151294956800000", d128_futureValue_tte(dec("500"), dec("0.06"), 7), "1e-15");
        check("cagr", "0.07177346253629316421", d128_cagr_tte(dec("1000"), dec("2000"), 10), "1e-15");
    }
}
