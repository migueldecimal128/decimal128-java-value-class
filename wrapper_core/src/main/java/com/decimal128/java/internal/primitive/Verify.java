// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.primitive;

import java.util.function.BooleanSupplier;

// The three internal assertion contracts (CrossPlatformArchitecture.md Section 9),
// identical in behavior across every port and spelled in each language's idiom:
//   - verify -- compile-gated state assertion (Section 9.1): checked only in a verify
//     build, compiled to nothing otherwise.
//   - demand -- production runtime guard (Section 9.2): always evaluated; routes
//     through impossible on failure.
//   - impossible -- unconditional abort for unreachable code (Section 9.3); it does
//     not return.
// The empty string "" is the legal way to omit a message (the regime prohibits
// defaulting it).
//
// In Java: verify takes a BooleanSupplier lambda gated on a static final boolean, so the
// JIT folds the whole call away in production. Sanctioned divergence #7: Swift spells
// non-return as -> Never; Java spells it as a throw. impossible always throws but is
// declared to return AssertionError, so a value-returning site can write
// throw impossible(msg) and satisfy definite-return analysis. Java supplies the source
// location through the AssertionError stack trace rather than as parameters.
public final class Verify {

    private Verify() {
    }

    // Development default is `true` (assertions armed), matching the Kotlin port.
    // Benchmark/production runs flip this to `false` so the JIT eliminates every
    // verify body (kept final for that folding) — e.g. the swept/BenchMain harnesses
    // measure with it off, per their headers.
    public static final boolean VERIFY_ENABLED = true;

    // Compile-gated state assertion (CrossPlatformArchitecture.md Section 9.1):
    // the condition is evaluated and checked only in a verify build; otherwise
    // this is a no-op and the condition is never evaluated. An empty msg renders
    // as "verify failed".
    public static void verify(String msg, BooleanSupplier cond) {
        if (VERIFY_ENABLED) {
            if (!cond.getAsBoolean()) {
                impossible((msg.isEmpty()) ? "verify failed" : msg);
            }
        }
    }

    // Production runtime guard (CrossPlatformArchitecture.md Section 9.2): always
    // evaluated; aborts through impossible when cond is false. Message first,
    // condition second. An empty msg renders as "demand failed".
    public static void demand(String msg, boolean cond) {
        if (!cond) {
            impossible((msg.isEmpty()) ? "demand failed" : msg);
        }
    }

    // Unconditional abort marking unreachable code (CrossPlatformArchitecture.md
    // Section 9.3); never returns.
    public static AssertionError impossible(String msg) {
        throw new AssertionError((msg.isEmpty()) ? "impossible" : msg);
    }
}
