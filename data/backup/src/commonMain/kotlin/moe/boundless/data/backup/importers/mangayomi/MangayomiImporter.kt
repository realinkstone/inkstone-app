package moe.boundless.data.backup.importers.mangayomi

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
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
import moe.boundless.data.backup.importers.library.strings
import moe.boundless.data.backup.importers.library.text
import moe.boundless.data.backup.importers.library.time
import moe.boundless.data.backup.importers.mihon.ForeignText
import okio.FileSystem
import okio.IOException
import okio.Path.Companion.toPath
import okio.buffer
import okio.openZip
import okio.use
import kotlin.time.Clock

/**
 * A Mangayomi backup: a zip holding one `.db` file of JSON with `manga`, `chapters`, `categories` and `history` lists. Only
 * favourites are read, as Mangayomi's own restore does. Its sources are its own extensions, so titles are filed under
 * `mangayomi-<source>` and Library Migration moves them to an Inkstone extension.
 */
internal class MangayomiImporter(
    private val fileSystem: FileSystem = FileSystem.SYSTEM,
    private val clock: Clock = Clock.System,
) : ForeignImporter {
    override val origin: BackupOrigin = BackupOrigin.Mangayomi

    override fun claims(probe: ImportProbe): Boolean =
        probe.container == ImportContainerKind.Zip && probe.zipEntries.any { it.endsWith(".db") }

    override fun convert(
        input: ImportInput,
        out: BackupWriter,
        report: ImportReport,
    ): Outcome<Unit> {
        val now = clock.now().toEpochMilliseconds()
        val root =
            try {
                val zip = fileSystem.openZip(input.path)
                try {
                    val entry = zip.listRecursively("/".toPath()).firstOrNull { it.name.endsWith(".db") }
                    val size = entry?.let { zip.metadataOrNull(it)?.size } ?: 0L
                    if (entry == null || size > MAX_BYTES) {
                        null
                    } else {
                        zip.source(entry).buffer().use { Json.parseToJsonElement(it.readUtf8()) as? JsonObject }
                    }
                } finally {
                    zip.close()
                }
            } catch (e: IOException) {
                null
            } catch (e: IllegalArgumentException) {
                null
            } ?: return Outcome.Failure(AppError.InvalidInput("This Mangayomi backup could not be read."))
        input.ensureActive()
        val shelfNames =
            root
                .list("categories")
                .mapNotNull { c ->
                    c.text("id")?.let { it to (c.text("name") ?: return@mapNotNull null) }
                }.toMap()
        val chaptersOf = root.list("chapters").groupBy { it.text("mangaId") }
        val readAt = HashMap<String, Long>()
        for (h in root.list("history")) {
            val chapter = h.text("chapterId") ?: continue
            val at = h.time("date") ?: continue
            readAt[chapter] = maxOf(at, readAt[chapter] ?: 0L)
        }
        val titles =
            root.list("manga").filter { it.flag("favorite") }.mapNotNull { m ->
                val link = m.text("link") ?: return@mapNotNull null
                val source = m.text("source") ?: return@mapNotNull null
                val lang = m.text("lang")
                val sourceKey = (source + (lang?.let { "-$it" } ?: "")).lowercase().replace(Regex("[^a-z0-9]+"), "_")
                val kind = m.text("itemType") ?: m.text("isManga")
                PlainTitle(
                    series = SeriesRef(sourceId = "mangayomi-$sourceKey", mangaId = ForeignText.keyPart(link)),
                    sourceLabel = source,
                    title = m.text("name") ?: link,
                    cover = m.text("imageUrl"),
                    genres = m.strings("genre"),
                    status = m.text("status")?.takeIf { it.any(Char::isLetter) }?.replaceFirstChar { it.uppercase() },
                    medium = if (kind == "2") SourceMedium.Novel else null,
                    addedAt = m.time("dateAdded"),
                    shelves = m.strings("categories").mapNotNull { shelfNames[it] },
                    chapters =
                        chaptersOf[m.text("id")].orEmpty().mapNotNull { c ->
                            val url = c.text("url") ?: return@mapNotNull null
                            val read = c.flag("isRead")
                            val at = c.text("id")?.let { readAt[it] }
                            if (!read && at == null) return@mapNotNull null
                            PlainChapter(id = url, number = numberIn(c.text("name")), name = c.text("name"), read = read, readAt = at)
                        },
                )
            }
        val left = root.list("manga").count { !it.flag("favorite") }
        if (left > 0) report.note("$left titles that were not in the Mangayomi library were left out.")
        return PlainLibrary.write(APP_NAME, titles, out, report, now)
    }

    // Mangayomi keeps no chapter number, only the name: "Chapter 12.5", "Ch. 3", "Episode 7".
    private fun numberIn(name: String?): Double? =
        name?.let {
            Regex("""(?i)(?:ch(?:apter)?|ep(?:isode)?)\.?\s*(\d+(?:\.\d+)?)""")
                .find(it)
                ?.groupValues
                ?.get(1)
                ?.toDoubleOrNull()
        }

    private companion object {
        const val APP_NAME = "Mangayomi"
        const val MAX_BYTES = 256L * 1024 * 1024
    }
}
