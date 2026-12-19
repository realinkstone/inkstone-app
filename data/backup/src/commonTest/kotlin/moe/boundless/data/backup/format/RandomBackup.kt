package moe.boundless.data.backup.format

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.SavedRepo
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.backup.BackupCategory
import moe.boundless.core.model.backup.ImportedNumbers
import moe.boundless.core.model.backup.ReadMarkGroup
import moe.boundless.core.model.backup.TrackingLink
import moe.boundless.core.model.library.Category
import moe.boundless.core.model.library.CategorySortMode
import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.core.model.library.LibraryEntry
import moe.boundless.data.backup.json.RandomJson
import kotlin.random.Random

/** One random document: the parts a writer can write, each present or absent. */
internal class RandomDocument(
    val exportedAt: Long,
    val importSource: String?,
    val notes: List<String>,
    val stores: Map<String, JsonObject>?,
    val library: List<BackupLibraryRecord>?,
    val categories: List<BackupCategory>?,
    val history: List<HistoryRecord>?,
    val downloads: List<BackupDownload>?,
    val marks: List<ReadMarkGroup>?,
    val numbers: List<ImportedNumbers>?,
    val extensionIds: List<String>?,
    val repos: List<SavedRepo>?,
    val links: List<TrackingLink>?,
    val bankedMs: Long?,
)

/** Random records for the property tests, spanning null placement, six digit times and the extremes of Int and Long. */
internal class RandomBackup(
    private val random: Random,
) {
    private val json = RandomJson(random)

    fun text(maxLength: Int = 10): String = json.string(maxLength)

    private fun idText(): String = (text(8) + random.nextInt(1000)).replace("|", "!")

    private fun <T : Any> maybe(block: () -> T): T? = if (random.nextInt(4) == 0) null else block()

    fun time(): Long = random.nextLong(-30_000_000_000_000L, 253_402_300_799_999L)

    private fun int(): Int =
        when (random.nextInt(6)) {
            0 -> Int.MAX_VALUE
            1 -> Int.MIN_VALUE
            2 -> 0
            else -> random.nextInt(-100_000, 100_000)
        }

    private fun long(): Long =
        when (random.nextInt(6)) {
            0 -> Long.MAX_VALUE
            1 -> Long.MIN_VALUE
            2 -> 0L
            else -> random.nextLong(-1_000_000_000_000L, 1_000_000_000_000L)
        }

    fun double(): Double =
        when (random.nextInt(8)) {
            0 -> 0.0
            1 -> -0.0
            2 -> random.nextInt(-50, 50).toDouble()
            3 -> Double.MAX_VALUE
            4 -> Double.MIN_VALUE
            5 -> random.nextDouble() * 1e-9
            else -> random.nextDouble(-1000.0, 1000.0)
        }

    private fun <T> list(
        max: Int,
        block: () -> T,
    ): List<T> = List(random.nextInt(max + 1)) { block() }

    fun entry(): LibraryEntry =
        LibraryEntry(
            series = SeriesRef(idText(), text(12)),
            sourceLabel = text(),
            title = text(30),
            subtitle = maybe { text() },
            coverUrl = maybe { "https://example.org/" + text(6) },
            imageHeaders = maybe { list(3) { text(4) to text(8) }.toMap() },
            genres = list(4) { text(6) },
            contentRating = maybe { ContentRating.entries[random.nextInt(ContentRating.entries.size)] },
            status = maybe { text(6) },
            medium = null,
            knownChapterCount = maybe { int() },
            newChapterCount = int(),
            pinned = random.nextBoolean(),
            trackerScore = maybe { double() },
            latestChapterAtEpochMillis = maybe { time() },
            addedAtEpochMillis = time(),
            updatedAtEpochMillis = time(),
            categoryIds = LinkedHashSet(list(4) { text(10) }),
            lastCheckedAtEpochMillis = null,
        )

    fun library(): BackupLibraryRecord {
        val linked =
            maybe {
                JsonArray(
                    List(random.nextInt(1, 4)) {
                        JsonObject(
                            mapOf(
                                "extensionId" to JsonPrimitive(text()),
                                "mangaId" to JsonPrimitive(text()),
                                "sourceLabel" to JsonPrimitive(text()),
                            ),
                        )
                    },
                )
            }
        return BackupLibraryRecord(entry(), linked?.toString())
    }

    fun category(): BackupCategory =
        BackupCategory(
            category =
                Category(
                    id = text(36),
                    name = text(),
                    sortOrder = int(),
                    updatedAtEpochMillis = time(),
                    trackUpdates = random.nextBoolean(),
                    sortMode = CategorySortMode.entries[random.nextInt(CategorySortMode.entries.size)],
                    sortDescending = random.nextBoolean(),
                    showInLibrary = random.nextBoolean(),
                ),
            manualOrder = list(4) { text(12) },
            deleted = random.nextBoolean(),
        )

    fun history(): HistoryRecord =
        HistoryRecord(
            series = SeriesRef(idText(), text(12)),
            chapterId = if (random.nextInt(8) == 0) BackupHistory.NO_CHAPTER_ID else text(12),
            sourceLabel = text(),
            title = text(20),
            chapterLabel = text(),
            chapterIndex = int(),
            chapterNumber = maybe { double() },
            progressFraction = double(),
            timeReadMs = long(),
            isNovel = random.nextBoolean(),
            timestampEpochMillis = time(),
            updatedAtEpochMillis = time(),
            coverUrl = maybe { "https://example.org/" + text(6) },
        )

    fun link(): TrackingLink = TrackingLink(SeriesRef(idText(), text()), text(8), text(8))

    fun repo(): SavedRepo = SavedRepo(url = "https://example.org/" + text(8) + "/repo", name = text(8) + "x")

    fun download(): BackupDownload = BackupDownload(idText(), text(), text(), time())

    fun marks(): ReadMarkGroup = ReadMarkGroup(SeriesRef(idText(), "m" + text()), list(5) { text(6) })

    fun numbers(): ImportedNumbers = ImportedNumbers(SeriesRef(idText(), "m" + text()), list(5) { long() })

    fun stores(): Map<String, JsonObject> =
        list(3) { text(8) to (json.element(depth = 4) as? JsonObject ?: JsonObject(emptyMap())) }.toMap()

    fun document(
        minRecords: Int = 0,
        maxRecords: Int = 6,
    ): RandomDocument {
        fun <T> part(block: () -> T): List<T>? =
            if (minRecords == 0 &&
                random.nextInt(5) == 0
            ) {
                null
            } else {
                List(random.nextInt(minRecords, maxRecords + 1)) { block() }
            }
        return RandomDocument(
            exportedAt = time(),
            importSource = maybe { text(8) },
            notes = list(3) { text(20) },
            stores = if (random.nextInt(5) == 0) null else stores(),
            library = part(::library),
            categories = part(::category),
            history = part(::history),
            downloads = part(::download),
            marks = part(::marks),
            numbers = part(::numbers),
            extensionIds = part { text(10) },
            repos = part(::repo),
            links = part(::link),
            bankedMs = maybe { random.nextLong(0, Long.MAX_VALUE) },
        )
    }

    /** Some other JSON value than [not], to damage a field with. */
    fun otherValue(not: JsonElement?): JsonElement {
        val choices: List<JsonElement> =
            listOf(
                JsonPrimitive(5),
                JsonPrimitive("text"),
                JsonPrimitive(true),
                JsonPrimitive(1.5),
                JsonArray(listOf(JsonPrimitive(1))),
                JsonObject(emptyMap()),
            )
        return choices.filter { it != not }.random(random)
    }
}
