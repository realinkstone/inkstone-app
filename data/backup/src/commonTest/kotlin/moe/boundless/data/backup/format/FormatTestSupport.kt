package moe.boundless.data.backup.format

import kotlinx.datetime.TimeZone
import kotlinx.datetime.UtcOffset
import kotlinx.datetime.asTimeZone
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.backup.FlutterTime
import okio.Buffer
import kotlin.test.fail
import kotlin.time.Clock
import kotlin.time.Instant

/** A zone two hours ahead of UTC all year, so a time without a zone has a known meaning. */
internal val TEST_ZONE: TimeZone = UtcOffset(hours = 2).asTimeZone()

/** The "now" a missing time falls back to in tests. */
internal const val TEST_NOW: Long = 1_800_000_000_000L

internal fun clockAt(epochMillis: Long): Clock =
    object : Clock {
        override fun now(): Instant = Instant.fromEpochMilliseconds(epochMillis)
    }

/** A reader over [text], opened afresh for each pass. */
internal fun readerOf(
    text: String,
    zone: TimeZone = TEST_ZONE,
    now: Long = TEST_NOW,
    gauge: NodeGauge? = null,
): BackupReader = BackupReader({ Buffer().writeUtf8(text) }, zone, clockAt(now), gauge)

/** Epoch milliseconds of [text], which must carry its own zone. */
internal fun at(text: String): Long = FlutterTime.parse(text) { error("needs a zone: $text") }?.epochMillis ?: fail("unreadable time $text")

internal fun <T> Outcome<T>.value(): T =
    when (this) {
        is Outcome.Success -> value
        is Outcome.Failure -> fail("expected success but got ${error.message}")
    }

internal fun Outcome<*>.failureMessage(): String =
    when (this) {
        is Outcome.Success -> fail("expected a failure but got $value")
        is Outcome.Failure -> error.message
    }

internal fun <T> Outcome<Sequence<T>>.all(): List<T> = value().toList()

/** A payload with the given members after `"version": 1`. */
internal fun payload(vararg members: String): String = "{\"version\": 1" + members.joinToString("") { ", $it" } + "}"

/** A library record with every required text; [extra] members are added after them. */
internal fun libraryRecord(
    id: String = "m1",
    extra: String = "",
): String =
    """{"extensionId": "ext", "mangaId": "$id", "sourceLabel": "Ext", "title": "Title $id"${if (extra.isEmpty()) "" else ", $extra"}}"""

internal fun historyRecord(
    chapter: String? = "\"c1\"",
    extra: String = "",
): String =
    """{"extensionId": "ext", "mangaId": "m1", "sourceLabel": "Ext", "title": "T", "subtitle": "Ch"""" +
        """, "chapterId": $chapter${if (extra.isEmpty()) "" else ", $extra"}}"""
