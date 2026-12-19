package moe.boundless.feature.library.tabs.blocks

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToLong

/** A chapter that was read: the title it belongs to and when, in epoch milliseconds. */
public data class ReadEvent(
    val titleKey: String,
    val at: Long,
)

/** A title of the library as a block script sees it. */
public data class BlockTitle(
    val key: String,
    val name: String,
    val author: String = "",
    val kind: String = "Manga",
    val status: String = "Unknown",
    val genres: List<String> = emptyList(),
    val source: String = "",
    val unread: Int = 0,
    val favorite: Boolean = false,
    val rating: Double = 0.0,
    val chapters: Int = 0,
    val addedAt: Long = 0L,
    val lastReadAt: Long = 0L,
)

/** One labelled number of a series, such as a genre and how many titles have it. */
public data class Point(
    val label: String,
    val value: Double,
    /** What a label the app names, such as a weekday, is called in English, so a screen can show its own words for the label. */
    val name: String? = null,
)

/** A value on a wire. */
public sealed interface Value {
    public data class Num(
        val value: Double,
    ) : Value

    public data class Txt(
        val value: String,
    ) : Value

    public data class Flag(
        val value: Boolean,
    ) : Value

    public data class Titles(
        val items: List<BlockTitle>,
    ) : Value

    public data class Reads(
        val items: List<ReadEvent>,
    ) : Value

    public data class Series(
        val points: List<Point>,
    ) : Value
}

/** The value as a number: a list counts its items and a series adds up its values. */
public fun Value.asNumber(): Double =
    when (this) {
        is Value.Num -> value
        is Value.Flag -> if (value) 1.0 else 0.0
        is Value.Txt -> value.trim().replace(',', '.').toDoubleOrNull() ?: throw ScriptError(Problem.NotNumber, value)
        is Value.Titles -> items.size.toDouble()
        is Value.Reads -> items.size.toDouble()
        is Value.Series -> points.sumOf { it.value }
    }

public fun Value.asText(): String =
    when (this) {
        is Value.Num -> numberText(value)
        is Value.Txt -> value
        is Value.Flag -> value.toString()
        is Value.Titles -> items.joinToString(", ") { it.name }
        is Value.Reads -> items.size.toString()
        is Value.Series -> points.joinToString(", ") { "${it.label} ${numberText(it.value)}" }
    }

public fun Value.asBool(): Boolean =
    when (this) {
        is Value.Flag -> value
        is Value.Num -> value != 0.0
        is Value.Txt -> value.isNotBlank() && value != "false"
        is Value.Titles -> items.isNotEmpty()
        is Value.Reads -> items.isNotEmpty()
        is Value.Series -> points.isNotEmpty()
    }

/** How many items a list holds, for a value that is one. */
public fun Value.size(): Int =
    when (this) {
        is Value.Titles -> items.size
        is Value.Reads -> items.size
        is Value.Series -> points.size
        is Value.Txt -> value.length
        else -> throw ScriptError(Problem.NeedList)
    }

/** A number as people write it: whole numbers without decimals, and others with up to [digits] (two by default). */
public fun numberText(
    value: Double,
    digits: Int = 2,
): String {
    if (value.isNaN()) return "n/a"
    if (value.isInfinite()) return if (value > 0) "∞" else "-∞"
    var scale = 1.0
    repeat(digits.coerceIn(0, 6)) { scale *= 10 }
    val rounded = (value * scale).roundToLong() / scale
    if (rounded == floor(rounded) && abs(rounded) < 1e15) return rounded.toLong().toString()
    return rounded.toString()
}

/** A number rounded to a step of one over [scale], with halves going up as people round, where Kotlin takes them to the even neighbour. */
internal fun halfUp(
    value: Double,
    scale: Double,
): Double = floor(value * scale + 0.5) / scale
