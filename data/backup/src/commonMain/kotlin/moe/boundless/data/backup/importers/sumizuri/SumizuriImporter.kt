package moe.boundless.data.backup.importers.sumizuri

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.flatMap
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.backup.BackupOrigin
import moe.boundless.data.backup.format.BackupWriter
import moe.boundless.data.backup.importers.ForeignImporter
import moe.boundless.data.backup.importers.ImportContainerKind
import moe.boundless.data.backup.importers.ImportInput
import moe.boundless.data.backup.importers.ImportProbe
import moe.boundless.data.backup.importers.ImportReport
import moe.boundless.data.backup.importers.library.PlainChapter
import moe.boundless.data.backup.importers.library.PlainLibrary
import moe.boundless.data.backup.importers.library.PlainTitle
import moe.boundless.data.backup.importers.library.flag
import moe.boundless.data.backup.importers.library.list
import moe.boundless.data.backup.importers.library.number
import moe.boundless.data.backup.importers.library.strings
import moe.boundless.data.backup.importers.library.text
import moe.boundless.data.backup.importers.library.time
import moe.boundless.data.backup.importers.mihon.ForeignText
import moe.boundless.data.backup.json.JsonKind
import okio.IOException
import okio.use
import kotlin.time.Clock

/**
 * A Sumizuri backup (`.sumizuribackup`, version 2 from the Flutter app or 3 from the Kotlin one), after any packing is
 * undone. Sumizuri runs the same extensions as Inkstone, keyed by the same manifest id, so a title lands on the installed
 * extension of that id and opens at once. Read: titles in the library, shelves by name, read chapters with their times.
 * Not read: Sumizuri's settings, logins and extension settings, which mean nothing here.
 */
internal class SumizuriImporter(
    private val clock: Clock = Clock.System,
) : ForeignImporter {
    override val origin: BackupOrigin = BackupOrigin.Sumizuri

    override fun claims(probe: ImportProbe): Boolean =
        probe.container == ImportContainerKind.Json &&
            probe.kindOf("libraryEntries") == JsonKind.Array &&
            probe.kindOf("backupVersion") == JsonKind.Number

    override fun convert(
        input: ImportInput,
        out: BackupWriter,
        report: ImportReport,
    ): Outcome<Unit> {
        val now = clock.now().toEpochMilliseconds()
        return input.open().flatMap { source ->
            val root =
                try {
                    source.use { Json.parseToJsonElement(it.readUtf8()) as? JsonObject }
                } catch (e: IOException) {
                    null
                } catch (e: IllegalArgumentException) {
                    null
                } ?: return@flatMap Outcome.Failure(AppError.InvalidInput("This Sumizuri backup could not be read."))
            input.ensureActive()
            val titles = root.list("libraryEntries").mapNotNull { titleOf(it) }
            val dropped = root.list("libraryEntries").size - titles.size
            if (dropped > 0) report.note("$dropped titles had no source or address and were left out.")
            PlainLibrary.write(APP_NAME, titles, out, report, now)
        }
    }

    private fun titleOf(e: JsonObject): PlainTitle? {
        if (e.text("inLibrary") == "false") return null
        val id = e.text("externalId") ?: return null
        val sourceId =
            e.text("sourceId") ?: e.text("sourceName")?.let { "sumizuri-" + it.lowercase().replace(Regex("[^a-z0-9]+"), "_") }
                ?: return null
        val sittings = HashMap<String, Long>()
        for (s in e.list("sessions")) {
            val url = s.text("url") ?: continue
            val at = s.time("readAt") ?: continue
            sittings[url] = maxOf(at, sittings[url] ?: 0L)
        }
        return PlainTitle(
            series = SeriesRef(sourceId = sourceId, mangaId = ForeignText.keyPart(id)),
            sourceLabel = e.text("sourceName") ?: sourceId,
            title = e.text("title") ?: id,
            cover = e.text("coverUrl"),
            genres = e.strings("genres"),
            status = e.text("status")?.replaceFirstChar { it.uppercase() },
            medium = if (e.text("mediaType")?.lowercase()?.contains("novel") == true) SourceMedium.Novel else null,
            addedAt = e.time("addedAt"),
            shelves = e.strings("categoryNames"),
            chapters =
                e.list("chapters").mapNotNull { c ->
                    val url = c.text("url") ?: return@mapNotNull null
                    val read = c.flag("consumed")
                    if (!read && !c.flag("bookmarked") && (c.number("progressPosition") ?: 0.0) <= 0.0) return@mapNotNull null
                    PlainChapter(
                        id = url,
                        number = c.number("number")?.takeIf { it >= 0 },
                        name = c.text("title"),
                        read = read,
                        readAt = if (read) c.time("consumedAt") ?: sittings[url] else sittings[url],
                    )
                },
        )
    }

    private companion object {
        const val APP_NAME = "Sumizuri"
    }
}
