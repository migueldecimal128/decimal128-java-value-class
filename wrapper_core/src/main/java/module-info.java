// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

/**
 * The decimal128 library: an IEEE 754-2019 decimal128 floating-point type.
 *
 * <p>Only the public front door {@code com.decimal128.java} (the
 * {@link com.decimal128.java.Decimal128} value type and its companion enums,
 * context, and {@code Finance} facade) is exported. The {@code internal.*} engine
 * tiers — {@code core}, {@code math}, {@code print}, {@code interchange},
 * {@code finance}, {@code primitive} — are NOT exported, so the {@code d128_*}
 * engine functions are sealed from consumers by the compiler (no longer "internal
 * by convention only").
 *
 * <p>The {@code internal.primitive} layer (the {@code U128}/{@code U256} building
 * blocks) is folded into this module as another non-exported package, so it is
 * sealed just like the other tiers. A handful of {@code Decimal128}'s own public
 * engine members ({@code d128_u128}, {@code decimalFNZ_128}, …) name the
 * {@code U128} type; because that package is not exported, those members are
 * unusable by consumers — which is the intent. That is the one Java limit the merge
 * accepts: members of the exported {@code Decimal128} class cannot themselves be
 * sealed.
 */
@SuppressWarnings("module")
module com.decimal128.java {
    exports com.decimal128.java;
}
