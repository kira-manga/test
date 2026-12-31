package com.ukkera.pos.types

private val POW10_TABLE: LongArray = longArrayOf(
    1L,
    10L,
    100L,
    1_000L,
    10_000L,
    100_000L,
    1_000_000L,
    10_000_000L,
    100_000_000L,
    1_000_000_000L,
    10_000_000_000L,
    100_000_000_000L,
    1_000_000_000_000L,
    10_000_000_000_000L,
    100_000_000_000_000L,
    1_000_000_000_000_000L,
    10_000_000_000_000_000L,
    100_000_000_000_000_000L,
    1_000_000_000_000_000_000L,
)

/** Overflow-safe addition for nonnegative [Long] quantities or minor currency units. */
public fun checkedAddNonNegative(a: Long, b: Long): Long? {
    if (a < 0L || b < 0L || a > Long.MAX_VALUE - b) return null
    return a + b
}

/** Underflow-safe subtraction for nonnegative [Long] quantities or minor currency units. */
public fun checkedSubNonNegative(a: Long, b: Long): Long? {
    if (a < 0L || b < 0L || a < b) return null
    return a - b
}

/** Overflow-safe signed [Long] addition. */
public fun checkedAddSigned(a: Long, b: Long): Long? {
    val r = a + b
    return if (((a xor r) and (b xor r)) < 0L) null else r
}

/** Overflow-safe signed [Long] subtraction. */
public fun checkedSubSigned(a: Long, b: Long): Long? {
    val r = a - b
    return if (((a xor b) and (a xor r)) < 0L) null else r
}

/** Exact integer power of ten (`10^scale`) for scales `0..18`. */
public fun pow10(scale: Int): Long {
    require(scale in POW10_TABLE.indices) { "Scale $scale out of Long pow10 range 0..18" }
    return POW10_TABLE[scale]
}
