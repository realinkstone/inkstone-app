package moe.boundless.data.library.backup.history

import moe.boundless.core.model.backup.ImportedNumbers
import moe.boundless.core.model.backup.ReadMarkGroup
import moe.boundless.core.model.library.HistoryRecord
import kotlin.random.Random

/** A random file of the History section: a few dozen rows over a small key space, so files overlap and the cap is reached. */
internal class RandomFile(
    val history: List<HistoryRecord>,
    val marks: List<ReadMarkGroup>,
    val numbers: List<ImportedNumbers>,
    val bank: Long,
)

/** Seeded random data for the property tests, small enough that a cap of 8 is crossed often. */
internal class RandomHistory(
    private val seed: Int,
) {
    private val random = Random(seed)

    private fun source() = "ext${random.nextInt(SOURCES)}"

    private fun manga() = "m${random.nextInt(MANGA)}"

    private fun chapter() = "c${random.nextInt(CHAPTERS)}"

    /** Rows with every field random, ties in time allowed and a key sometimes repeated. */
    fun file(): RandomFile {
        val rows =
            List(random.nextInt(0, MAX_ROWS)) {
                val at = random.nextLong(1L, TIMES)
                row(
                    manga = manga(),
                    chapter = if (random.nextInt(MISSING_ONE_IN) == 0) NO_CHAPTER_ID else chapter(),
                    at = at,
                    source = source(),
                    time = random.nextLong(0L, TIME_READ),
                    cover = if (random.nextBoolean()) "cover${random.nextInt(CHAPTERS)}" else null,
                    index = random.nextInt(0, CHAPTERS),
                    label = "Label ${random.nextInt(CHAPTERS)}",
                    title = "Title ${random.nextInt(CHAPTERS)}",
                    number = if (random.nextBoolean()) random.nextInt(1, CHAPTERS).toDouble() else null,
                    progress = random.nextDouble(),
                    novel = random.nextBoolean(),
                    updated = at + random.nextLong(0L, UPDATE_LAG),
                )
            }
        val marks =
            List(random.nextInt(0, MAX_GROUPS)) {
                marks(manga(), *Array(random.nextInt(0, MAX_MARKS)) { "m${random.nextInt(MARK_IDS)}" }, source = source())
            }
        val numbers =
            List(random.nextInt(0, MAX_GROUPS)) {
                numbers(
                    manga(),
                    *LongArray(random.nextInt(0, MAX_MARKS)) { random.nextLong(1L, MARK_IDS.toLong()) * 500L },
                    source = source(),
                )
            }
        return RandomFile(rows, marks, numbers, bank = if (random.nextBoolean()) random.nextLong(0L, BANK) else 0L)
    }

    /**
     * Rows whose times are all different, taken from [times], and whose other fields depend on the key alone, so two files that
     * share a key differ only by time and the order they are restored in cannot show in any other field.
     */
    fun distinctRows(times: MutableList<Long>): List<HistoryRecord> =
        List(random.nextInt(0, MAX_ROWS)) {
            val source = source()
            val manga = manga()
            val chapter = chapter()
            val salt = "$source/$manga/$chapter".hashCode()
            val at = times.removeAt(times.lastIndex)
            row(
                manga = manga,
                chapter = chapter,
                at = at,
                source = source,
                time = (salt.toLong() and TIME_MASK),
                cover = "cover$salt",
                index = salt and INDEX_MASK,
                label = "Label $salt",
                title = "Title $salt",
                number = (salt and INDEX_MASK).toDouble(),
                progress = (salt and INDEX_MASK) / INDEX_SCALE,
                novel = salt % 2 == 0,
            )
        }

    /** The text that names the seed in a failure message. */
    override fun toString(): String = "seed $seed"

    private companion object {
        const val SOURCES = 3
        const val MANGA = 4
        const val CHAPTERS = 5
        const val MAX_ROWS = 30
        const val MAX_GROUPS = 4
        const val MAX_MARKS = 6
        const val MARK_IDS = 8
        const val TIMES = 60L
        const val TIME_READ = 1_000L
        const val UPDATE_LAG = 5L
        const val BANK = 2_000L
        const val MISSING_ONE_IN = 12
        const val TIME_MASK = 0x3FFL
        const val INDEX_MASK = 0xFF
        const val INDEX_SCALE = 255.0
    }
}
