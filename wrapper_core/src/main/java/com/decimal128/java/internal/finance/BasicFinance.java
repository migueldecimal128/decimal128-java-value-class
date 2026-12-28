// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.finance;

import com.decimal128.java.Decimal128;

import static com.decimal128.java.Decimal128.D128_QNAN0;
import static com.decimal128.java.Decimal128.D128_ZERO;
import static com.decimal128.java.Decimal128.d128_fromInt64;
import static com.decimal128.java.Decimal128.d128_isZero;
import static com.decimal128.java.internal.core.D128ArithAdd.d128_add_tte;
import static com.decimal128.java.internal.core.D128ArithSub.d128_subtract_tte;
import static com.decimal128.java.internal.core.D128ArithCompare.d128_isGreater;
import static com.decimal128.java.internal.core.D128ArithCompare.d128_isLess;
import static com.decimal128.java.internal.core.D128ArithDiv.d128_divide_tte;
import static com.decimal128.java.internal.core.D128ArithMul.d128_multiply_tte;
import static com.decimal128.java.internal.math.D128Compound.d128_compound_tte;
import static com.decimal128.java.internal.core.D128NonComputational.d128_abs;
import static com.decimal128.java.internal.core.D128NonComputational.d128_negate;
import static com.decimal128.java.internal.core.D128Parse.d128_parse;
import static com.decimal128.java.internal.math.D128Rootn.d128_rootn_tte;
import static com.decimal128.java.internal.primitive.Verify.demand;
import static com.decimal128.java.internal.primitive.Verify.verify;

// Financial functions built on the decimal128 Core ops. They live in Core (not the
// wrapper) so every platform shares one byte-identical implementation. These are
// compositions of the IEEE primitives, not IEEE operations themselves, so they expose
// no rounding/flag ladder -- a single ties-to-even (_tte) form each. compound(x, n) is
// (1+x)^n (d128_compound); rootn is the integer root.
public final class BasicFinance {

    private BasicFinance() {
    }

    private static final Decimal128 FIN_ONE = d128_fromInt64(1);
    private static final Decimal128 FIN_ZERO = D128_ZERO;
    private static final Decimal128 FIN_HALF_CENT = d128_parse("0.005");

    public value record AmortizationRow(int period, Decimal128 payment, Decimal128 interest, Decimal128 principalPaid, Decimal128 balance) {
    }

    // Simple interest earned over `periods` periods: principal * rate * periods.
    public static Decimal128 d128_simpleInterest_tte(Decimal128 principal, Decimal128 rate, Decimal128 periods) {
        return d128_multiply_tte(d128_multiply_tte(principal, rate), periods);
    }

    // Future value with compound interest: principal * (1 + rate)^numPeriods.
    public static Decimal128 d128_compoundInterest_tte(Decimal128 principal, Decimal128 rate, int numPeriods) {
        return d128_multiply_tte(principal, d128_compound_tte(rate, numPeriods));
    }

    // Effective annual rate: (1 + nominalRate / timesPerYear)^timesPerYear - 1.
    public static Decimal128 d128_effectiveAnnualRate_tte(Decimal128 nominalRate, int timesPerYear) {
        Decimal128 perPeriod = d128_divide_tte(nominalRate, d128_fromInt64(timesPerYear));
        return d128_subtract_tte(d128_compound_tte(perPeriod, timesPerYear), FIN_ONE);
    }

    // Fixed-rate mortgage / annuity payment: PV * r * (1+r)^n / ((1+r)^n - 1).
    // r = 0 -> PV / n (interest-free loan).
    public static Decimal128 d128_mortgagePayment_tte(Decimal128 principal, Decimal128 periodicRate, int numPayments) {
        if (d128_isZero(periodicRate)) {
            return d128_divide_tte(principal, d128_fromInt64(numPayments));
        }
        Decimal128 factor = d128_compound_tte(periodicRate, numPayments); // (1+r)^n
        Decimal128 num = d128_multiply_tte(d128_multiply_tte(principal, periodicRate), factor);
        Decimal128 denom = d128_subtract_tte(factor, FIN_ONE);
        return d128_divide_tte(num, denom);
    }

    // Full amortization schedule -- one `AmortizationRow` per payment period. The
    // final balance is clamped to exactly zero when its magnitude is below half a
    // cent (fixed-payment rounding artifact).
    public static AmortizationRow[] d128_amortizationSchedule_tte(Decimal128 principal, Decimal128 periodicRate, int numPayments) {
        demand("amortizationSchedule: numPayments exceeds 100000", numPayments <= 100_000);
        Decimal128 payment = d128_mortgagePayment_tte(principal, periodicRate, numPayments);
        AmortizationRow[] rows = new AmortizationRow[Math.max(0, numPayments)];
        Decimal128 balance = principal;
        int p = 1;
        while (p <= numPayments) {
            Decimal128 interest = d128_multiply_tte(balance, periodicRate);
            Decimal128 principalPaid = d128_subtract_tte(payment, interest);
            balance = d128_subtract_tte(balance, principalPaid);
            if (p == numPayments && d128_isLess(d128_abs(balance), FIN_HALF_CENT)) {
                balance = FIN_ZERO;
            }
            rows[p - 1] = new AmortizationRow(p, payment, interest, principalPaid, balance);
            p += 1;
        }
        return rows;
    }

    // Present value of an ordinary annuity: PMT * (1 - (1+r)^-n) / r. r = 0 -> PMT * n.
    public static Decimal128 d128_presentValueAnnuity_tte(Decimal128 payment, Decimal128 periodicRate, int numPeriods) {
        if (d128_isZero(periodicRate)) {
            return d128_multiply_tte(payment, d128_fromInt64(numPeriods));
        }
        Decimal128 discount = d128_divide_tte(FIN_ONE, d128_compound_tte(periodicRate, numPeriods));
        Decimal128 oneMinus = d128_subtract_tte(FIN_ONE, discount);
        return d128_divide_tte(d128_multiply_tte(payment, oneMinus), periodicRate);
    }

    // Future value of an ordinary annuity: PMT * ((1+r)^n - 1) / r. r = 0 -> PMT * n.
    public static Decimal128 d128_futureValueAnnuity_tte(Decimal128 payment, Decimal128 periodicRate, int numPeriods) {
        if (d128_isZero(periodicRate)) {
            return d128_multiply_tte(payment, d128_fromInt64(numPeriods));
        }
        Decimal128 growth = d128_subtract_tte(d128_compound_tte(periodicRate, numPeriods), FIN_ONE);
        return d128_divide_tte(d128_multiply_tte(payment, growth), periodicRate);
    }

    // Present value of a single future cash flow: FV / (1+r)^n.
    public static Decimal128 d128_presentValue_tte(Decimal128 futureValue, Decimal128 rate, int numPeriods) {
        return d128_divide_tte(futureValue, d128_compound_tte(rate, numPeriods));
    }

    // Future value of a single present cash flow: PV * (1+r)^n.
    public static Decimal128 d128_futureValue_tte(Decimal128 presentValue, Decimal128 rate, int numPeriods) {
        return d128_multiply_tte(presentValue, d128_compound_tte(rate, numPeriods));
    }

    // Compound annual growth rate: (FV/PV)^(1/n) - 1. PV and FV must be positive.
    public static Decimal128 d128_cagr_tte(Decimal128 presentValue, Decimal128 futureValue, int numPeriods) {
        verify("cagr: presentValue must be positive", () -> d128_isGreater(presentValue, FIN_ZERO));
        verify("cagr: futureValue must be positive", () -> d128_isGreater(futureValue, FIN_ZERO));
        Decimal128 ratio = d128_divide_tte(futureValue, presentValue);
        return d128_subtract_tte(d128_rootn_tte(ratio, numPeriods), FIN_ONE);
    }

    // Net present value of `cashFlows` discounted at `rate`. `cashFlows[0]` is the
    // immediate (t = 0, undiscounted) flow. NPV = sum CF_t / (1+rate)^t.
    public static Decimal128 d128_npv_tte(Decimal128 rate, Decimal128[] cashFlows) {
        Decimal128 result = FIN_ZERO;
        int t = 0;
        while (t < cashFlows.length) {
            Decimal128 factor = d128_compound_tte(rate, t); // (1+rate)^t
            result = d128_add_tte(result, d128_divide_tte(cashFlows[t], factor));
            t += 1;
        }
        return result;
    }

    // Internal rate of return -- the rate making NPV(cashFlows) = 0, via
    // Newton-Raphson with the analytic derivative. Returns NaN if the derivative
    // vanishes or it fails to converge within `maxIter`. Needs >= 2 cash flows.
    public static Decimal128 d128_irr_tte(Decimal128[] cashFlows, Decimal128 guess, Decimal128 tolerance, int maxIter) {
        verify("irr: need at least 2 cash flows", () -> cashFlows.length >= 2);
        Decimal128 rate = guess;
        int iter = 0;
        while (iter < maxIter) {
            Decimal128 npvVal = FIN_ZERO;
            Decimal128 npvDeriv = FIN_ZERO;
            Decimal128 divisor = FIN_ONE;
            Decimal128 onePlusR = d128_add_tte(FIN_ONE, rate);
            int t = 0;
            while (t < cashFlows.length) {
                Decimal128 cf = cashFlows[t];
                npvVal = d128_add_tte(npvVal, d128_divide_tte(cf, divisor));
                if (t > 0) {
                    // derivative term: -t * CF_t / (divisor * (1+r))
                    Decimal128 cfT = d128_multiply_tte(cf, d128_fromInt64(t));
                    Decimal128 denom = d128_multiply_tte(divisor, onePlusR);
                    npvDeriv = d128_subtract_tte(npvDeriv, d128_divide_tte(cfT, denom));
                }
                divisor = d128_multiply_tte(divisor, onePlusR);
                t += 1;
            }
            if (d128_isZero(npvDeriv)) {
                return D128_QNAN0;
            }
            Decimal128 step = d128_divide_tte(npvVal, npvDeriv);
            rate = d128_subtract_tte(rate, step);
            if (d128_isLess(d128_abs(step), tolerance)) {
                return rate;
            }
            iter += 1;
        }
        return D128_QNAN0; // did not converge
    }

    // Modified IRR -- positive flows reinvested at `reinvestRate`, negative flows
    // discounted at `financeRate`: (FV_pos / |PV_neg|)^(1/(n-1)) - 1. Needs at
    // least one negative cash flow.
    public static Decimal128 d128_mirr_tte(Decimal128[] cashFlows, Decimal128 financeRate, Decimal128 reinvestRate) {
        int n = cashFlows.length;
        Decimal128 pvNeg = FIN_ZERO;
        Decimal128 fvPos = FIN_ZERO;
        int t = 0;
        while (t < n) {
            Decimal128 cf = cashFlows[t];
            if (d128_isLess(cf, FIN_ZERO)) {
                pvNeg = d128_add_tte(pvNeg, d128_divide_tte(cf, d128_compound_tte(financeRate, t)));
            } else if (d128_isGreater(cf, FIN_ZERO)) {
                fvPos = d128_add_tte(fvPos, d128_multiply_tte(cf, d128_compound_tte(reinvestRate, n - 1 - t)));
            }
            t += 1;
        }
        final Decimal128 pvNegFinal = pvNeg;
        verify("mirr: no negative cash flows found", () -> !d128_isZero(pvNegFinal));
        Decimal128 ratio = d128_divide_tte(fvPos, d128_negate(pvNeg));
        return d128_subtract_tte(d128_rootn_tte(ratio, n - 1), FIN_ONE);
    }
}
