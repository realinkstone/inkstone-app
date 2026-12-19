package moe.boundless.data.reader.backup

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.reader.MarkColor
import moe.boundless.core.model.reader.MarkStyle
import moe.boundless.core.model.reader.novel.MarkKind
import moe.boundless.core.model.reader.novel.NovelMark
import moe.boundless.core.model.reader.storedEnum
import moe.boundless.core.model.reader.storedName

/** What [NovelMarksBlob.parse] read: the marks it could use and how many entries it could not. */
public data class ParsedNovelMarks(
    /** The marks that could be read, in file order. */
    val records: List<NovelMarkRecord>,
    /** Entries that were not a usable mark, or sat under a title key that names no title. */
    val unreadable: Int,
)

/**
 * The `novel_marks_store_v1` blob of the Flutter app (the `toPersistedJson` of its `NovelMarksStore`): `titles` maps
 * `"extension|manga"` to a list of marks, and `removed` maps a mark id to the time it was removed. [removed] is ignored here.
 * Reading follows the Dart `NovelMark.fromJson`: a wrong typed field takes its default, an unknown name takes the default of its
 * enum, and a mark with no id or no chapter id is dropped.
 */
public object NovelMarksBlob {
    private const val TITLES = "titles"
    private const val SEPARATOR = '|'

    /**
     * The marks of [blob] in file order. A title key without a `|`, an entry that is not a mark and a mark whose id came before
     * count as unreadable.
     */
    public fun parse(blob: JsonObject): ParsedNovelMarks {
        val records = ArrayList<NovelMarkRecord>()
        val seen = HashSet<String>()
        var unreadable = 0
        val titles = blob[TITLES] as? JsonObject
        if (titles != null) {
            for ((key, value) in titles) {
                val list = value as? JsonArray
                if (list == null) {
                    unreadable++
                    continue
                }
                val series = seriesOf(key)
                for (item in list) {
                    val mark = if (series == null) null else markOf(item)
                    // The first mark of an id wins, as in the Flutter store, and a later one is skipped.
                    if (mark == null || series == null || !seen.add(mark.id)) unreadable++ else records += NovelMarkRecord(series, mark)
                }
            }
        }
        return ParsedNovelMarks(records, unreadable)
    }

    /** The blob an export writes for [marks]: `titles` only, titles in first seen order and marks in the order given. */
    public fun toBlob(marks: Sequence<NovelMarkRecord>): JsonObject {
        val titles = LinkedHashMap<String, MutableList<JsonElement>>()
        for (record in marks) {
            titles.getOrPut("${record.series.sourceId}$SEPARATOR${record.series.mangaId}") { ArrayList() } += jsonOf(record.mark)
        }
        return JsonObject(mapOf(TITLES to JsonObject(titles.mapValues { JsonArray(it.value) })))
    }

    private fun seriesOf(key: String): SeriesRef? {
        val at = key.indexOf(SEPARATOR)
        // The extension id has no bar and a manga id may, so the first bar splits.
        return if (at <= 0 || at == key.lastIndex) null else SeriesRef(key.substring(0, at), key.substring(at + 1))
    }

    private fun markOf(item: JsonElement): NovelMark? {
        val json = item as? JsonObject ?: return null
        val id = json.text("id")?.takeIf { it.isNotEmpty() } ?: return null
        val chapterId = json.text("chapterId") ?: return null
        return NovelMark(
            id = id,
            chapterId = chapterId,
            kind = storedEnum(json.text("kind"), MarkKind.Highlight),
            quote = json.text("quote").orEmpty(),
            prefix = json.text("prefix").orEmpty(),
            occurrence = json.whole("occurrence").coerceIn(0L, Int.MAX_VALUE.toLong()).toInt(),
            paragraph = json.whole("paragraph").coerceIn(0L, Int.MAX_VALUE.toLong()).toInt(),
            progress = json.number("progress")?.coerceIn(0.0, 1.0) ?: 0.0,
            color = storedEnum(json.text("color"), MarkColor.Yellow),
            style = storedEnum(json.text("style"), MarkStyle.Highlighter),
            note = json.text("note").orEmpty(),
            createdAtEpochMillis = json.whole("createdAt"),
            updatedAtEpochMillis = json.whole("updatedAt"),
        )
    }

    private fun jsonOf(mark: NovelMark): JsonObject =
        JsonObject(
            linkedMapOf(
                "id" to JsonPrimitive(mark.id),
                "chapterId" to JsonPrimitive(mark.chapterId),
                "kind" to JsonPrimitive(mark.kind.storedName),
                "quote" to JsonPrimitive(mark.quote),
                "prefix" to JsonPrimitive(mark.prefix),
                "occurrence" to JsonPrimitive(mark.occurrence),
                "paragraph" to JsonPrimitive(mark.paragraph),
                "progress" to JsonPrimitive(mark.progress),
                "color" to JsonPrimitive(mark.color.storedName),
                "style" to JsonPrimitive(mark.style.storedName),
                "note" to JsonPrimitive(mark.note),
                "createdAt" to JsonPrimitive(mark.createdAtEpochMillis),
                "updatedAt" to JsonPrimitive(mark.updatedAtEpochMillis),
            ),
        )

    private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

    // A number read as Dart reads `(x as num).toInt()`: a double loses its fraction, anything else is zero.
    private fun JsonObject.whole(key: String): Long {
        val value = (this[key] as? JsonPrimitive)?.takeIf { !it.isString } ?: return 0L
        return value.longOrNull ?: value.doubleOrNull?.takeIf { it.isFinite() }?.toLong() ?: 0L
    }

    private fun JsonObject.number(key: String): Double? = (this[key] as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull
}
