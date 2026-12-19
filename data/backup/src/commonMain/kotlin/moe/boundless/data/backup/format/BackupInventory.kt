package moe.boundless.data.backup.format

import moe.boundless.core.model.backup.BackupContents
import moe.boundless.data.backup.importers.ImportContainerKind
import moe.boundless.data.backup.importers.ImportProbe
import moe.boundless.data.backup.json.JsonKind

/**
 * What one skipping pass over a payload found (backup 7.2): the sections with content, the store keys, the envelope and
 * the shape facts a foreign importer claims by. The pass builds no records, so it is cheap, and it reads the whole file,
 * so a damaged or hostile file fails here and not half way through a restore.
 */
public class BackupInventory internal constructor(
    /** Which payload keys hold records and how many, and which stores exist. */
    public val contents: BackupContents,
    /** The `version` when it is an integer literal that fits an Int, else null. */
    public val version: Int?,
    /** The `version` as a sentence prints it: `1`, `99`, `null` for a missing one. */
    public val versionText: String,
    /** The kind of each top level key, last occurrence winning. */
    public val topLevelKinds: Map<String, JsonKind>,
    /** The `exportedAt` text, or null when missing or not text. */
    public val exportedAtText: String?,
    /** The `importSource` text of a converted file, or null. */
    public val importSource: String?,
    /** The `importNotes` of a converted file. */
    public val notes: List<String>,
    /** The `boundlessKmp.format` of a file this app wrote, or null. */
    public val kmpFormat: Int?,
    /** The `boundlessKmp.historyBankedMs`, 0 when the file has none. */
    public val historyBankedMs: Long,
    internal val firstHistoryKinds: Map<String, JsonKind>,
    internal val firstLibraryKinds: Map<String, JsonKind>,
    // The position of the last member of each key among the top level members: a duplicate key is read as Dart reads it,
    // the last one winning, so a section pass reads only that member.
    internal val lastMemberIndex: Map<String, Int>,
) {
    /** What every registered importer is shown of this file; the opener builds it for the container it found. */
    public fun probe(container: ImportContainerKind = ImportContainerKind.Json): ImportProbe =
        ImportProbe(
            container = container,
            topLevelKinds = topLevelKinds,
            version = version,
            firstHistoryKinds = firstHistoryKinds,
            firstLibraryKinds = firstLibraryKinds,
        )
}
