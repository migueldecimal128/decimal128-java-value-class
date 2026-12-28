// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java;

import static com.decimal128.java.internal.finance.BasicFinance.d128_amortizationSchedule_tte;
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
import static com.decimal128.java.Decimal128.d128_isNaN;

import java.util.List;
import java.util.Optional;

/** Financial calculations built on {@code Decimal128} (IEEE 754-2019 decimal128). */
public final class Finance {

    private Finance() {
    }

    private static final Decimal128 DEFAULT_GUESS = Decimal128.parse("0.1");
    private static final Decimal128 DEFAULT_TOLERANCE = Decimal128.parse("1e-10");
    private static final int DEFAULT_MAX_ITER = 200;

    /**
     * One row in an amortization schedule.
     *
     * @param period The 1-based payment period.
     * @param payment The fixed payment made this period.
     * @param interest The interest portion of this period's payment.
     * @param principalPaid The principal portion of this period's payment.
     * @param balance The remaining balance after this period's payment.
     */
    public value record AmortizationRow(int period, Decimal128 payment, Decimal128 interest, Decimal128 principalPaid, Decimal128 balance) {
    }

    private static Decimal128[] cores(List<Decimal128> cashFlows) {
        Decimal128[] out = new Decimal128[cashFlows.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = cashFlows.get(i);
        }
        return out;
    }

    /** Simple interest earned over {@code periods} periods: principal * rate * periods. */
    public static Decimal128 simpleInterest(Decimal128 principal, Decimal128 rate, Decimal128 periods) {
        return d128_simpleInterest_tte(principal, rate, periods);
    }

    /** Future value with compound interest: principal * (1 + rate)^numPeriods. */
    public static Decimal128 compoundInterest(Decimal128 principal, Decimal128 rate, int numPeriods) {
        return d128_compoundInterest_tte(principal, rate, numPeriods);
    }

    /** Effective annual rate: (1 + nominalRate / timesPerYear)^timesPerYear - 1. */
    public static Decimal128 effectiveAnnualRate(Decimal128 nominalRate, int timesPerYear) {
        return d128_effectiveAnnualRate_tte(nominalRate, timesPerYear);
    }

    /**
     * Fixed-rate mortgage / annuity payment. {@code periodicRate} = 0 -&gt; principal /
     * numPayments.
     */
    public static Decimal128 mortgagePayment(Decimal128 principal, Decimal128 periodicRate, int numPayments) {
        return d128_mortgagePayment_tte(principal, periodicRate, numPayments);
    }

    /** Full amortization schedule -- one {@code AmortizationRow} per payment period. */
    public static List<AmortizationRow> amortizationSchedule(Decimal128 principal, Decimal128 periodicRate, int numPayments) {
        var core = d128_amortizationSchedule_tte(principal, periodicRate, numPayments);
        AmortizationRow[] rows = new AmortizationRow[core.length];
        for (int i = 0; i < core.length; i++) {
            var r = core[i];
            rows[i] = new AmortizationRow(r.period(), r.payment(), r.interest(),
                    r.principalPaid(), r.balance());
        }
        return List.of(rows);
    }

    /**
     * Present value of an ordinary annuity. {@code periodicRate} = 0 -&gt; payment * numPeriods.
     */
    public static Decimal128 presentValueAnnuity(Decimal128 payment, Decimal128 periodicRate, int numPeriods) {
        return d128_presentValueAnnuity_tte(payment, periodicRate, numPeriods);
    }

    /**
     * Future value of an ordinary annuity. {@code periodicRate} = 0 -&gt; payment * numPeriods.
     */
    public static Decimal128 futureValueAnnuity(Decimal128 payment, Decimal128 periodicRate, int numPeriods) {
        return d128_futureValueAnnuity_tte(payment, periodicRate, numPeriods);
    }

    /** Present value of a single future cash flow: futureValue / (1+rate)^numPeriods. */
    public static Decimal128 presentValue(Decimal128 futureValue, Decimal128 rate, int numPeriods) {
        return d128_presentValue_tte(futureValue, rate, numPeriods);
    }

    /** Future value of a single present cash flow: presentValue * (1+rate)^numPeriods. */
    public static Decimal128 futureValue(Decimal128 presentValue, Decimal128 rate, int numPeriods) {
        return d128_futureValue_tte(presentValue, rate, numPeriods);
    }

    /**
     * Compound annual growth rate: (futureValue/presentValue)^(1/numPeriods) - 1. {@code
     * presentValue} and {@code futureValue} must be positive.
     */
    public static Decimal128 cagr(Decimal128 presentValue, Decimal128 futureValue, int numPeriods) {
        return d128_cagr_tte(presentValue, futureValue, numPeriods);
    }

    /**
     * Net present value of {@code cashFlows} discounted at {@code rate}. {@code cashFlows[0]} is
     * the immediate (t = 0, undiscounted) flow.
     */
    public static Decimal128 npv(Decimal128 rate, List<Decimal128> cashFlows) {
        return d128_npv_tte(rate, cores(cashFlows));
    }

    /**
     * Internal rate of return -- the rate making NPV(cashFlows) = 0, via Newton-Raphson,
     * with default guess 0.1, tolerance 1e-10, and 200 iterations. Needs at least 2 cash flows.
     *
     * @return the rate, or empty if it does not converge.
     */
    public static Optional<Decimal128> irr(List<Decimal128> cashFlows) {
        return irr(cashFlows, DEFAULT_GUESS, DEFAULT_TOLERANCE, DEFAULT_MAX_ITER);
    }

    /**
     * Internal rate of return -- the rate making NPV(cashFlows) = 0, via Newton-Raphson. Returns an
     * empty {@code Optional} if it does not converge. Needs &gt;= 2 cash flows.
     *
     * @return the rate, or empty if it does not converge.
     */
    public static Optional<Decimal128> irr(List<Decimal128> cashFlows, Decimal128 guess, Decimal128 tolerance, int maxIter) {
        Decimal128 result = d128_irr_tte(cores(cashFlows), guess, tolerance, maxIter);
        return (d128_isNaN(result)) ? Optional.empty() : Optional.of(result);
    }

    /**
     * Modified IRR -- positive flows reinvested at {@code reinvestRate}, negative flows discounted
     * at {@code financeRate}. Needs at least one negative cash flow.
     */
    public static Decimal128 mirr(List<Decimal128> cashFlows, Decimal128 financeRate, Decimal128 reinvestRate) {
        return d128_mirr_tte(cores(cashFlows), financeRate, reinvestRate);
    }
}
