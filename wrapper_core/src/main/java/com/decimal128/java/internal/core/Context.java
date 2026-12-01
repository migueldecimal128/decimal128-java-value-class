// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core;

import com.decimal128.java.Decimal128;

import static com.decimal128.java.Decimal128.D128_NEG_INFINITY;
import static com.decimal128.java.Decimal128.D128_POS_INFINITY;
import static com.decimal128.java.Decimal128.D128_QNAN0;
import static com.decimal128.java.Decimal128.d128_isNAN;
import static com.decimal128.java.Decimal128.d128_isQNAN;
import static com.decimal128.java.Decimal128.d128_isSNAN;
import static com.decimal128.java.Decimal128.d128_quieted;
import static com.decimal128.java.internal.core.Exception754.EXC754_DIVISION_BY_ZERO;
import static com.decimal128.java.internal.core.Exception754.EXC754_INEXACT;
import static com.decimal128.java.internal.core.Exception754.EXC754_INVALID_OPERATION;
import static com.decimal128.java.internal.core.Exception754.EXC754_OVERFLOW;
import static com.decimal128.java.internal.core.Exception754.EXC754_UNDERFLOW;
import static com.decimal128.java.internal.core.Round.ROUND_TIES_TO_EVEN;
import static com.decimal128.java.internal.core.Round.ROUND_TOWARD_NEGATIVE;
import static com.decimal128.java.internal.primitive.Verify.verify;

import com.decimal128.java.internal.primitive.U128;

// Configuration and flag-accumulation context for decimal128 arithmetic. A Context
// carries a rounding direction that governs how inexact results are rounded, and a
// shared Flags sink that accumulates the IEEE 754 exception flags raised by operations
// performed through it. Operations without a context round ties-to-even and track no
// flags.
//
// Reference semantics: passing a context hands over a shared reference; a change to
// its rounding or its flags sink is visible to every holder. withRounding returns a new
// context that shares the same Flags sink, so a sequence of operations under different
// rounding modes accumulates every raised flag into one sink; withRoundingAndNewFlags
// starts a fresh sink.
//
// Concurrency: a context and its Flags are for use within a single task. To use
// contexts from several tasks, construct one per task and aggregate the flags at the
// end.
public final class Context {

    // The rounding direction (ROUND_ code) applied to inexact results.
    public int round;

    // Shared, mutable flag accumulator. Operations performed through this
    // context set bits in flags when they raise IEEE 754 exceptions. Contexts
    // derived via builder methods share the same Flags reference; mutations are
    // visible through any of them.
    public final Flags flags;

    // Scratchpad for zero-allocation intermediate calculations.
    public final U128[] scratch = new U128[] { new U128(), new U128(), new U128() };

    // Constructs a fresh context with IEEE 754 defaults: tiesToEven rounding and
    // an empty Flags sink.
    public Context() {
        this(ROUND_TIES_TO_EVEN);
    }

    public Context(int rounding) {
        this.round = rounding;
        this.flags = new Flags();
    }

    // Designated initializer for builder methods.
    public Context(int rounding, Flags flags) {
        this.round = rounding;
        this.flags = flags;
    }

    // IEEE 754 default context. Equivalent to `Context()`.
    public static Context ieee754() {
        return new Context();
    }

    // Returns a new context with the given rounding direction.
    // The returned context shares the same `flags` reference as `self`.
    public Context withRounding(int newRounding) {
        return new Context(newRounding, flags);
    }

    // Returns a new context with the given rounding direction and a fresh, empty
    // Flags sink.
    public Context withRoundingAndNewFlags(int newRounding) {
        return new Context(newRounding, new Flags());
    }

    // Whether the given exception flag is currently set.
    public boolean isSet(int exception) {
        return flags.isSet(exception);
    }

    // Convenience predicate for the overflow flag.
    public boolean isOverflow() {
        return isSet(EXC754_OVERFLOW);
    }

    // Convenience predicate for the underflow flag.
    public boolean isUnderflow() {
        return isSet(EXC754_UNDERFLOW);
    }

    // Canonical letter rendering of the signaled exceptions (see Flags).
    public String exceptionLetters() {
        return flags.exceptionLetters();
    }

    // The raised exception flags as the raw `Int` bit word, bit positions per
    // `Exception754` (`INVALID_OPERATION=0 ... INEXACT=4`). This is the Int-typed
    // boundary the wrapper reads to build its public `DecimalFlags` OptionSet
    // (CrossPlatformArchitecture.md Section 6.4); only the low 5 bits are ever set.
    public int exceptionFlagsInt() {
        return (int) flags.raw();
    }

    // ----- Core free functions (Context.swift top-level) -----

    // Whether this context's rounding direction is towardNegative.
    public static boolean isRoundTowardNegative(Context ctx) {
        return ctx.round == ROUND_TOWARD_NEGATIVE;
    }

    // The context-free counterpart of isRoundTowardNegative, used where no context
    // is threaded: always false (the default rounding is ties-to-even).
    public static boolean isRoundTowardNegative_quiet() {
        return false;
    }

    // ----- Signal family (Context.swift top-level; Decimal128-dependent) -----

    // Signals inexact and returns d.
    public static Decimal128 ctxSignalInexact_ctxnull(Context ctx, Decimal128 d) {
        ctx.flags.set(EXC754_INEXACT);
        return d;
    }

    // Signals overflow and inexact, and returns d.
    public static Decimal128 ctxSignalInexactOverflow_ctxnull(Context ctx, Decimal128 d) {
        ctx.flags.set(EXC754_OVERFLOW);
        ctx.flags.set(EXC754_INEXACT);
        return d;
    }

    public static Decimal128 ctxSignalInexactUnderflow_ctxnull(Context ctx, Decimal128 d) {
        ctx.flags.set(EXC754_UNDERFLOW);
        ctx.flags.set(EXC754_INEXACT);
        return d;
    }

    // Signals divisionByZero (when ctxnull is non-nil) and returns the infinity of
    // the given sign.
    public static Decimal128 ctxSignalDivByZero_ctxnull(Context ctxnull, boolean sign) {
        if (ctxnull != null) {
            ctxnull.flags.set(EXC754_DIVISION_BY_ZERO);
        }
        return (sign) ? D128_NEG_INFINITY : D128_POS_INFINITY;
    }

    // Signals invalidOperation (when ctxnull is non-nil) and returns result.
    public static Decimal128 ctxSignalInvalidOperation_ctxnull(Context ctxnull, int cause, Decimal128 result) {
        if (ctxnull != null) {
            ctxnull.flags.set(EXC754_INVALID_OPERATION);
        }
        return result;
    }

    // Swift default param result = D128_QNAN0.
    public static Decimal128 ctxSignalInvalidOperation_ctxnull(Context ctxnull, int cause) {
        return ctxSignalInvalidOperation_ctxnull(ctxnull, cause, D128_QNAN0);
    }

    // Returns nan quieted and signals invalidOperation (when ctxnull is non-nil).
    // The operand must be a NaN; callers pass one only when an operand was
    // signaling.
    public static Decimal128 ctxSignalSNanOperandFound_ctxnull(Context ctxnull, Decimal128 nan) {
        verify("", () -> d128_isNAN(nan));
        Decimal128 quietedNaN = (d128_isSNAN(nan)) ? d128_quieted(nan) : nan;
        if (ctxnull != null) {
            ctxnull.flags.set(EXC754_INVALID_OPERATION);
        }
        return quietedNaN;
    }

    // Selects and propagates the NaN of a two-operand operation: x's, unless only
    // y is a NaN or only y is signaling. If either operand is signaling, the
    // result is quieted and invalidOperation is signaled.
    public static Decimal128 ctxNanOperand2_ctxnull(Context ctxnull, Decimal128 x, Decimal128 y) {
        verify("", () -> d128_isNAN(x) || d128_isNAN(y));
        boolean takeY = !d128_isNAN(x) || (d128_isSNAN(y) && !d128_isSNAN(x));
        Decimal128 theNaN = (takeY) ? y : x;
        verify("", () -> d128_isNAN(theNaN));
        boolean isSignaling = d128_isSNAN(x) || d128_isSNAN(y);
        if (!isSignaling) {
            return theNaN;
        }
        return ctxSignalSNanOperandFound_ctxnull(ctxnull, theNaN);
    }

    // Propagates a single NaN operand: a quiet NaN unchanged; a signaling NaN
    // quieted, with invalidOperation signaled.
    public static Decimal128 ctxNanOperand1_ctxnull(Context ctxnull, Decimal128 x) {
        verify("", () -> d128_isNAN(x));
        if (d128_isQNAN(x)) {
            return x;
        }
        return ctxSignalSNanOperandFound_ctxnull(ctxnull, x);
    }

    // ----- Quiet variants (no context, no flag side effects) -----

    public static Decimal128 signalDivByZero_quiet(boolean resultSign) {
        return (resultSign) ? D128_NEG_INFINITY : D128_POS_INFINITY;
    }

    public static Decimal128 signalInexactOverflow_quiet(Decimal128 dec) {
        return dec;
    }

    public static Decimal128 signalInexactUnderflow_quiet(Decimal128 dec) {
        return dec;
    }

    public static void signalInvalidCompare_quiet() {
    }

    public static Decimal128 signalSNanOperandFound_quiet(Decimal128 theNaN) {
        verify("", () -> d128_isNAN(theNaN));
        return d128_quieted(theNaN);
    }
}
