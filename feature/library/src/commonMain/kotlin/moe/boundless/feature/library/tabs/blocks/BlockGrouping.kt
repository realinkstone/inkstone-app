package moe.boundless.feature.library.tabs.blocks

import kotlinx.datetime.LocalDate
import kotlinx.datetime.isoDayNumber

internal val WEEKDAY_NAMES = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")

internal val TITLE_KEYS = setOf("genre", "kind", "status", "source", "author")
internal val READ_KEYS = setOf("day", "weekday", "time", "hour", "month", "title") + TITLE_KEYS

private val TIMES_OF_DAY = listOf("Night", "Morning", "Afternoon", "Evening")

/** The part of the day an hour belongs to: night to 5, morning to 11, afternoon to 17, evening after. */
internal fun timeOfDay(hour: Int): Int =
    when {
        hour < 6 -> 0
        hour < 12 -> 1
        hour < 18 -> 2
        else -> 3
    }

/** What a title is counted under when titles are grouped, which for genres is each of its genres. A title with no genre or author is left out of those. */
private fun keysOf(
    title: BlockTitle,
    by: String,
): List<String> =
    when (by) {
        "genre" -> title.genres
        "kind" -> listOf(title.kind)
        "status" -> listOf(title.status)
        "source" -> listOf(title.source)
        "author" -> listOfNotNull(title.author.takeIf { it.isNotBlank() })
        else -> listOf(title.name)
    }

private fun ranked(counts: Map<String, Int>): List<Point> =
    counts.entries.sortedByDescending { it.value }.map { Point(it.key, it.value.toDouble()) }

/** How many titles fall under each genre, kind, status, source or author, the most first. */
internal fun groupTitles(
    titles: List<BlockTitle>,
    by: String,
): List<Point> {
    val counts = LinkedHashMap<String, Int>()
    for (title in titles) for (key in keysOf(title, by)) counts[key] = (counts[key] ?: 0) + 1
    return ranked(counts)
}

/**
 * How many chapters were read on each day, weekday, time of day, hour or month, or for each title, genre, kind or source. Days, hours and
 * months come in order with the empty ones between so a line over them keeps its shape; the others put the most first.
 */
internal fun groupReads(
    context: BlockContext,
    reads: List<ReadEvent>,
    by: String,
): List<Point> =
    when (by) {
        "day" -> {
            val counts = reads.groupingBy { context.dayOf(it.at) }.eachCount()
            if (counts.isEmpty()) {
                emptyList()
            } else {
                (counts.keys.min()..context.today.coerceAtLeast(counts.keys.max())).map { day ->
                    val date = LocalDate.fromEpochDays(day)
                    Point("${date.month.ordinal + 1}/${date.day}", (counts[day] ?: 0).toDouble())
                }
            }
        }

        "weekday" -> {
            val counts = reads.groupingBy { weekdayIndex(context.dayOf(it.at)) }.eachCount()
            (0..6).map { Point("${it + 1}", (counts[it] ?: 0).toDouble(), WEEKDAY_NAMES[it]) }
        }

        "time" -> {
            val counts = reads.groupingBy { timeOfDay(context.hourOf(it.at)) }.eachCount()
            TIMES_OF_DAY.indices.map { Point(TIMES_OF_DAY[it], (counts[it] ?: 0).toDouble()) }
        }

        "hour" -> {
            val counts = reads.groupingBy { context.hourOf(it.at) }.eachCount()
            (0..23).map { Point("$it", (counts[it] ?: 0).toDouble()) }
        }

        "month" -> {
            val counts =
                reads
                    .groupingBy {
                        LocalDate.fromEpochDays(context.dayOf(it.at)).let { date -> date.year * 12 + date.month.ordinal }
                    }.eachCount()
            if (counts.isEmpty()) {
                emptyList()
            } else {
                (counts.keys.min()..counts.keys.max()).map { Point("${it / 12}/${it % 12 + 1}", (counts[it] ?: 0).toDouble()) }
            }
        }

        else -> {
            val counts = LinkedHashMap<String, Int>()
            for (read in reads) {
                val title = context.titleByKey[read.titleKey] ?: continue
                for (key in keysOf(title, by)) counts[key] = (counts[key] ?: 0) + 1
            }
            ranked(counts)
        }
    }

/** Monday is 0. The first of January 1970 was a Thursday. */
internal fun weekdayIndex(day: Int): Int = LocalDate.fromEpochDays(day).dayOfWeek.isoDayNumber - 1
