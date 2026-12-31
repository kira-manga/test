package com.ukkera.pos.types

/**
 * Returns a defensively copied, read-only [List] whose backing storage cannot be mutated
 * even through a JVM `MutableList` cast.
 */
public fun <T> frozenList(items: List<T>): List<T> = when {
    items.isEmpty() -> emptyList()
    items is FrozenListWrapper<T> -> items
    else -> FrozenListWrapper(items.toList())
}

/**
 * Overload for arbitrary [Iterable] inputs such as [Set] or [Collection].
 */
public fun <T> frozenList(items: Iterable<T>): List<T> {
    if (items is List<T>) return frozenList(items)
    val copy = items.toList()
    return if (copy.isEmpty()) emptyList() else FrozenListWrapper(copy)
}

private class FrozenListWrapper<T>(private val entries: List<T>) : AbstractList<T>() {
    override val size: Int get() = entries.size
    override fun get(index: Int): T = entries[index]
}
