package moe.boundless.data.backup.format

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import moe.boundless.core.model.backup.FlutterTime
import moe.boundless.data.backup.container.TempFiles
import moe.boundless.data.backup.json.JsonKind
import moe.boundless.data.backup.json.withSeed
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * The type signature check of backup 13: every record the writer produces has exactly the keys, in the order, and the JSON
 * kinds that the Dart `toJson` writes and `fromJson` reads, with `int` fields as integer literals (Dart's `as int` fails on
 * `120000.0`) and every time something `DateTime.tryParse` reads.
 */
class DartShapeTest {
    private class Field(
        val kinds: Set<JsonKind>,
        val integer: Boolean = false,
        val time: Boolean = false,
    )

    private val text = Field(setOf(JsonKind.String))
    private val nullableText = Field(setOf(JsonKind.String, JsonKind.Null))
    private val time = Field(setOf(JsonKind.String), time = true)
    private val nullableTime = Field(setOf(JsonKind.String, JsonKind.Null), time = true)
    private val flag = Field(setOf(JsonKind.Boolean))
    private val int = Field(setOf(JsonKind.Number), integer = true)
    private val nullableInt = Field(setOf(JsonKind.Number, JsonKind.Null), integer = true)
    private val number = Field(setOf(JsonKind.Number))
    private val nullableNumber = Field(setOf(JsonKind.Number, JsonKind.Null))
    private val list = Field(setOf(JsonKind.Array))

    // LibraryItem.toJson in the order the Dart file writes it.
    private val libraryShape: Map<String, Field> =
        linkedMapOf(
            "extensionId" to text,
            "mangaId" to text,
            "sourceLabel" to text,
            "title" to text,
            "subtitle" to nullableText,
            "coverUrl" to nullableText,
            "imageHeaders" to Field(setOf(JsonKind.Object, JsonKind.Null)),
            "genres" to list,
            "contentRating" to nullableText,
            "status" to nullableText,
            "knownChapterCount" to nullableInt,
            "newChapterCount" to int,
            "categoryIds" to list,
            "pinned" to flag,
            "linkedSources" to list,
            "trackerScore" to nullableNumber,
            "latestChapterAt" to nullableTime,
            "originalCoverUrl" to nullableText,
            "hasCustomCover" to flag,
            "addedAt" to time,
            "updatedAt" to time,
        )

    // Category.toJson.
    private val categoryShape: Map<String, Field> =
        linkedMapOf(
            "id" to text,
            "name" to text,
            "sortOrder" to int,
            "deleted" to flag,
            "updatedAt" to time,
            "trackUpdates" to flag,
            "sortMode" to text,
            "sortDescending" to flag,
            "showInLibrary" to flag,
            "manualOrder" to list,
        )

    // HistoryEntry.toJson.
    private val historyShape: Map<String, Field> =
        linkedMapOf(
            "extensionId" to text,
            "mangaId" to text,
            "sourceLabel" to text,
            "title" to text,
            "subtitle" to text,
            "chapterIndex" to int,
            "chapterId" to nullableText,
            "chapterNumber" to nullableNumber,
            "progressFraction" to number,
            "timeReadMs" to int,
            "isNovel" to flag,
            "timestamp" to time,
            "coverUrl" to nullableText,
            "updatedAt" to time,
        )

    private val linkShape: Map<String, Field> =
        linkedMapOf("extensionId" to text, "mangaId" to text, "tracker" to text, "trackerMediaId" to text)

    private val repoShape: Map<String, Field> = linkedMapOf("url" to text, "name" to text)

    private val downloadShape: Map<String, Field> =
        linkedMapOf("extensionId" to text, "mangaId" to text, "chapterId" to text, "downloadedAt" to time)

    private fun kindOf(element: JsonElement): JsonKind =
        when {
            element is JsonObject -> JsonKind.Object
            element is JsonArray -> JsonKind.Array
            element is JsonNull -> JsonKind.Null
            element is JsonPrimitive && element.isString -> JsonKind.String
            element is JsonPrimitive && (element.content == "true" || element.content == "false") -> JsonKind.Boolean
            else -> JsonKind.Number
        }

    private fun check(
        name: String,
        record: JsonElement,
        shape: Map<String, Field>,
        utc: Boolean = true,
    ) {
        assertTrue(record is JsonObject, "$name is an object")
        assertEquals(shape.keys.toList(), record.keys.toList(), "$name: the keys and their order")
        for ((key, field) in shape) {
            val value = record.getValue(key)
            val kind = kindOf(value)
            assertTrue(kind in field.kinds, "$name.$key is $kind, Dart reads ${field.kinds}")
            if (field.integer && value is JsonPrimitive && kind == JsonKind.Number) {
                assertTrue(Regex("-?[0-9]+").matches(value.content), "$name.$key must be an integer literal but is ${value.content}")
            }
            if (field.time && value is JsonPrimitive && kind == JsonKind.String) {
                assertNotNull(FlutterTime.parse(value.content) { 0L }, "$name.$key is a time Dart can read: ${value.content}")
                if (utc) assertTrue(value.content.endsWith("Z"), "$name.$key is UTC")
            }
        }
    }

    private fun checkTexts(
        name: String,
        value: JsonElement?,
    ) {
        assertTrue(value is JsonArray, "$name is a list")
        for (item in value) assertTrue(kindOf(item) == JsonKind.String, "$name holds text")
    }

    private fun checkLibraryNested(record: JsonObject) {
        checkTexts("genres", record["genres"])
        checkTexts("categoryIds", record["categoryIds"])
        val headers = record["imageHeaders"]
        if (headers is JsonObject) for ((_, v) in headers) assertEquals(JsonKind.String, kindOf(v), "imageHeaders holds text")
        for (linked in record["linkedSources"] as JsonArray) {
            check("linkedSource", linked, linkedMapOf("extensionId" to text, "mangaId" to text, "sourceLabel" to text))
        }
    }

    private fun checkDocument(documentText: String) {
        val doc = Json.parseToJsonElement(documentText) as JsonObject
        val version = doc.getValue("version") as JsonPrimitive
        assertEquals("1", version.content)
        assertEquals(JsonKind.String, kindOf(doc.getValue("exportedAt")))
        assertEquals(JsonKind.Object, kindOf(doc.getValue("stores")))
        for (record in doc.getValue("library") as JsonArray) {
            check("library", record, libraryShape)
            checkLibraryNested(record as JsonObject)
        }
        for (record in doc.getValue("categories") as JsonArray) {
            check("category", record, categoryShape)
            checkTexts("manualOrder", (record as JsonObject)["manualOrder"])
        }
        for (record in doc.getValue("history") as JsonArray) check("history", record, historyShape)
        for (record in doc.getValue("trackingLinks") as JsonArray) check("trackingLink", record, linkShape)
        for (record in doc.getValue("repos") as JsonArray) check("repo", record, repoShape)
        for (record in doc.getValue("downloads") as JsonArray) check("download", record, downloadShape)
        checkTexts("extensionIds", doc["extensionIds"])
        for ((_, ids) in doc.getValue("readChapters") as JsonObject) checkTexts("readChapters", ids)
        for ((_, numbers) in doc.getValue("readNumbers") as JsonObject) {
            for (n in numbers as JsonArray) {
                assertTrue(
                    Regex("-?[0-9]+").matches((n as JsonPrimitive).content),
                    "a read number is an integer",
                )
            }
        }
        val kmp = doc.getValue("boundlessKmp") as JsonObject
        assertEquals(listOf("format", "historyBankedMs"), kmp.keys.toList())
        assertTrue(kmp.values.all { Regex("[0-9]+").matches((it as JsonPrimitive).content) })
    }

    // The order the writer promises, with the Flutter keys in the order of 3.2 and the Kotlin and import keys placed as 5 says.
    private val topLevelOrder =
        listOf(
            "version",
            "exportedAt",
            "stores",
            "library",
            "categories",
            "history",
            "downloads",
            "readChapters",
            "readNumbers",
            "extensionIds",
            "repos",
            "trackingLinks",
            "boundlessKmp",
        )

    private fun write(
        target: okio.Path,
        gen: RandomBackup,
        count: Int,
    ) {
        val writer = BackupWriter.create(target, null, null).value()
        writer.header(gen.time()).value()
        writer.stores(gen.stores()).value()
        writer.library(generateSequence { gen.library() }.take(count)).value()
        writer.categories(generateSequence { gen.category() }.take(count)).value()
        writer.history(generateSequence { gen.history() }.take(count)).value()
        writer.downloads(generateSequence { gen.download() }.take(count)).value()
        writer.readChapters(generateSequence { gen.marks() }.take(count)).value()
        writer.readNumbers(generateSequence { gen.numbers() }.take(count)).value()
        writer.extensionIds(generateSequence { gen.text() }.take(count)).value()
        writer.repos(generateSequence { gen.repo() }.take(count)).value()
        writer.trackingLinks(generateSequence { gen.link() }.take(count)).value()
        writer.boundlessKmp(gen.time().coerceAtLeast(0)).value()
        writer.finish().value()
    }

    @Test
    fun theSampleRecordsHaveTheShapeDartReads() {
        TempFiles.use { files ->
            val target = files.file("sample.boundlessbk")
            val writer = BackupWriter.create(target, null, null).value()
            writer.header(at("2026-02-10T18:45:30.250Z")).value()
            writer.library(sequenceOf(Samples.library)).value()
            writer.categories(sequenceOf(Samples.category)).value()
            writer.history(sequenceOf(Samples.history)).value()
            writer.downloads(sequenceOf(Samples.download)).value()
            writer.readChapters(sequenceOf(Samples.marks)).value()
            writer.readNumbers(sequenceOf(Samples.numbers)).value()
            writer.extensionIds(sequenceOf("ext")).value()
            writer.repos(sequenceOf(Samples.repo)).value()
            writer.trackingLinks(sequenceOf(Samples.link)).value()
            writer.boundlessKmp(5L).value()
            writer.finish().value()
            val text = inflatedText(target)
            checkDocument(text)
            assertEquals(topLevelOrder, (Json.parseToJsonElement(text) as JsonObject).keys.toList())
        }
    }

    @Test
    fun randomRecordsHaveTheShapeDartReadsWhateverIsNull() {
        repeat(40) { iteration ->
            withSeed(31_000L + iteration) { random ->
                TempFiles.use { files ->
                    val target = files.file("random.boundlessbk")
                    write(target, RandomBackup(random), count = 12)
                    val text = inflatedText(target)
                    checkDocument(text)
                    assertEquals(topLevelOrder, (Json.parseToJsonElement(text) as JsonObject).keys.toList())
                }
            }
        }
    }

    @Test
    fun theProvisionalFlutterFileHasTheShapeTheWriterWrites() {
        val flutter = Json.parseToJsonElement(ProvisionalBackup.text) as JsonObject
        for (record in flutter.getValue("library") as JsonArray) check("flutter library", record, libraryShape, utc = false)
        for (record in flutter.getValue("categories") as JsonArray) check("flutter category", record, categoryShape, utc = false)
        for (record in flutter.getValue("trackingLinks") as JsonArray) check("flutter link", record, linkShape)
    }
}
