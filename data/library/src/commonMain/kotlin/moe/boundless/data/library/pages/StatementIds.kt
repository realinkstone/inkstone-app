package moe.boundless.data.library.pages

import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi

/**
 * Gives each distinct statement text its own integer, the identifier a driver caches the prepared statement under. A hash of
 * the text would let two texts share one and the driver would run the wrong statement, so the numbers are handed out in order
 * from a map. The map is copied on every new text, which happens a handful of times in the life of the app (a page text varies
 * by sort, direction, scope, filters and keyset form, not by value), and it stops growing at [capacity]: a text past that is
 * run without an identifier, which is correct and merely uncached.
 */
@OptIn(ExperimentalAtomicApi::class)
internal class StatementIds(
    private val capacity: Int = DEFAULT_CAPACITY,
) {
    private val table = AtomicReference<Map<String, Int>>(emptyMap())

    /** How many texts hold an identifier. */
    val size: Int get() = table.load().size

    /** The identifier of [sql], or null when the table is full. The same text always gets the same one. */
    fun of(sql: String): Int? {
        while (true) {
            val current = table.load()
            current[sql]?.let { return it }
            if (current.size >= capacity) return null
            val next = current + (sql to current.size)
            if (table.compareAndSet(current, next)) return current.size
        }
    }

    private companion object {
        const val DEFAULT_CAPACITY: Int = 512
    }
}
