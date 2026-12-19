package moe.boundless.data.comments

import kotlin.math.roundToLong

private val MarkedNumber =
    Regex("(?:^|[^a-z])(?:ch(?:apter|ap)?|ep(?:isode)?)s?\\.?\\s*[:#]?\\s*(\\d+(?:\\.\\d+)?)", RegexOption.IGNORE_CASE)
private val BareNumber = Regex("^#?\\s*(\\d+(?:\\.\\d+)?)$")
private const val HUNDRED = 100.0

/** The chapter numbers the server keeps and how a chapter reads in a label (the Flutter `chapter_numbers.dart`). */
public object ChapterNumbers {
    /** Chapter numbers the server stores: finite, at least 0, below this. */
    public const val MAX: Int = 100000

    /** The server's rule, rounded to 2 decimals, or null if it would store null. */
    public fun normalize(value: Double?): Double? {
        if (value == null || value.isNaN() || value.isInfinite() || value < 0 || value >= MAX) return null
        return (value * HUNDRED).roundToLong() / HUNDRED
    }

    /** The first chapter number in a label, null for "Vol. 3" or "Prologue". */
    public fun parse(label: String?): Double? {
        val text = label?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val match = MarkedNumber.find(text) ?: BareNumber.find(text) ?: return null
        return normalize(match.groupValues[1].toDoubleOrNull())
    }

    /** "12" or "12.5", the way a chapter reads in "Ch. 12.5". */
    public fun format(value: Double): String {
        val rounded = (value * HUNDRED).roundToLong() / HUNDRED
        if (rounded == rounded.toLong().toDouble()) return rounded.toLong().toString()
        val text = twoDecimals(rounded)
        return if (text.endsWith("0")) text.dropLast(1) else text
    }

    /** "Ch. 12", how a chapter reads in a posted label and in a blurred comment. */
    public fun labelOf(number: Double): String = "Ch. ${normalize(number)?.let(::format) ?: number}"

    /** Equal at the 2 decimals the server keeps. */
    public fun same(
        a: Double,
        b: Double,
    ): Boolean = (a * HUNDRED).roundToLong() == (b * HUNDRED).roundToLong()

    /** [a] is later than [b] at the 2 decimals the server keeps. */
    public fun after(
        a: Double,
        b: Double,
    ): Boolean = (a * HUNDRED).roundToLong() > (b * HUNDRED).roundToLong()

    private fun twoDecimals(value: Double): String {
        val cents = kotlin.math.abs((value * HUNDRED).roundToLong())
        val sign = if (value < 0) "-" else ""
        return "$sign${cents / 100}.${(cents % 100).toString().padStart(2, '0')}"
    }
}
