package moe.boundless.data.backup.importers.rn

import moe.boundless.core.common.Outcome
import moe.boundless.data.backup.container.PlainContainer
import moe.boundless.data.backup.container.TempFiles
import moe.boundless.data.backup.format.BackupReader
import moe.boundless.data.backup.format.BackupWriter
import moe.boundless.data.backup.format.clockAt
import moe.boundless.data.backup.format.value
import moe.boundless.data.backup.importers.ImportInput
import moe.boundless.data.backup.importers.ImportReport
import moe.boundless.data.backup.importers.mihon.Converted
import okio.Buffer
import okio.FileSystem

/** The "now" of a conversion in tests. */
internal const val NOW: Long = 1_800_000_000_000L

internal fun entryJson(
    id: String = "m1",
    sourceId: String = "kunmanga",
    cover: String? = null,
    extra: String = "",
): String =
    """{"manga":{"sourceId":"$sourceId","id":"$id","title":"Title $id","coverURL":${cover?.let {
        "\"$it\""
    } ?: "null"},"tags":[]$extra},""" +
        """"addedAt":"2026-01-01T00:00:00Z","knownChapterIds":[]}"""

internal fun historyJson(
    id: String = "m1",
    at: String = "2026-02-01T00:00:00Z",
    manga: String = "",
    chapter: String = """"id":"c1"""",
    fraction: String = "0.5",
): String =
    """{"manga":{"sourceId":"kunmanga","id":"$id","title":"Title $id"$manga},""" +
        """"chapter":{"sourceId":"kunmanga","mangaId":"$id",$chapter},"lastReadAt":"$at","progressFraction":$fraction}"""

internal fun backupJson(
    entries: List<String> = emptyList(),
    history: List<String> = emptyList(),
    extra: String = "",
): String =
    """{"version":3,"exportedAt":"2026-04-01T10:00:00+00:00","library":{"entries":[${entries.joinToString(",")}]},""" +
        """"history":[${history.joinToString(",")}]$extra}"""

/** Converts the Boundless 2 file [json] with the importer into a temp file and hands over what came out. */
internal fun convertingRn(
    json: String,
    now: Long = NOW,
    maxBytes: Long = 64L * 1024 * 1024,
    block: (Converted) -> Unit,
) {
    TempFiles.use { files ->
        val target = files.file("converted.boundlessbk")
        val writer = BackupWriter.create(target, null, null).value()
        val report = ImportReport()
        val input = ImportInput(files.file("original.json"), { Outcome.Success(Buffer().writeUtf8(json)) })
        val outcome = RnImporter(clockAt(now), maxBytes).convert(input, writer, report)
        val reader =
            if (outcome is Outcome.Success) {
                writer.finish().value()
                BackupReader({ PlainContainer().open(target).value() })
            } else {
                writer.abort()
                null
            }
        val left = FileSystem.SYSTEM.list(files.dir).filter { it != target && it.name != "original.json" }
        block(Converted(outcome, report, reader, left.map { it.name }))
        reader?.close()
    }
}
