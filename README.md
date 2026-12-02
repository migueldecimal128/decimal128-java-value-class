# decimal128-java-value-class

IEEE 754-2019 decimal128 arithmetic for Java, with `Decimal128` as a Valhalla value class
(JEP 401). An experimental sibling of `decimal128-java`, built on the JDK 28 early-access
build (`openjdk-28-ea+26`).

## Requirements

- JDK 28 (early-access build `28-ea+26` or later). Gradle selects it as toolchain 28.
- `--enable-preview` on every compile and run. The build passes it for you; programs that use
  the library must pass it to `java` as well. Class files run only on JDK 28 with preview enabled.

## `Decimal128` is a value class

`Decimal128` has no identity. Two consequences for callers:

**`==` compares representation.** It is true only when both operands hold the same 128 bits,
and it cannot be overridden. Three equalities apply:

| Operation | Meaning |
|---|---|
| `x.isEqual(y)` | IEEE 754 equality: NaN ≠ NaN, `+0` = `−0`, `1.0` = `1.00` |
| `x.equals(y)` / `hashCode` | key equality: IEEE equality, except every NaN equals every NaN |
| `x == y` | same 128 bits: `1.0` ≠ `1.00`, `+0` ≠ `−0`, NaNs equal only with the same sign, signaling bit and payload |

**Identity operations are unavailable.** `synchronized (x)` does not compile, and
`System.identityHashCode`, weak references and `IdentityHashMap` keying are not meaningful.

## Performance notes

Results passed and returned between methods are kept in registers: no allocation, even
across calls the JIT does not inline. A `Decimal128` stored in an array or field is not
flattened in JDK 28 ea+26; it is a 32-byte heap box (an identity class would be 24 bytes; both
with JDK 28's default compact object headers).
