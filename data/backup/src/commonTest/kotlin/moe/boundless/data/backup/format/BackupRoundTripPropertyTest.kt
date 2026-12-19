package moe.boundless.data.backup.format

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import moe.boundless.core.common.Outcome
import moe.boundless.data.backup.container.PlainContainer
import moe.boundless.data.backup.container.TempFiles
import moe.boundless.data.backup.json.JsonWriter
import moe.boundless.data.backup.json.withSeed
import okio.Buffer
import okio.Path
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Properties 2 and 9 of backup 13: writer then reader is the identity, and damaged files never throw. */
class BackupRoundTripPropertyTest {
    private fun write(
        doc: RandomDocument,
        target: Path,
        cipher: TestCipher?,
        password: String?,
    ) {
        val writer = BackupWriter.create(target, cipher, password).value()
        writer.header(doc.exportedAt, doc.importSource, doc.notes).value()
        doc.stores?.let { writer.stores(it).value() }
        doc.library?.let { writer.library(it.asSequence()).value() }
        doc.categories?.let { writer.categories(it.asSequence()).value() }
        doc.history?.let { writer.history(it.asSequence()).value() }
        doc.downloads?.let { writer.downloads(it.asSequence()).value() }
        doc.marks?.let { writer.readChapters(it.asSequence()).value() }
        doc.numbers?.let { writer.readNumbers(it.asSequence()).value() }
        doc.extensionIds?.let { writer.extensionIds(it.asSequence()).value() }
        doc.repos?.let { writer.repos(it.asSequence()).value() }
        doc.links?.let { writer.trackingLinks(it.asSequence()).value() }
        doc.bankedMs?.let { writer.boundlessKmp(it).value() }
        writer.finish().value()
    }

    private fun readerOver(file: Path): BackupReader = BackupReader({ PlainContainer().open(file).value() })

    @Test
    fun writerThenReaderIsTheIdentityOnRandomDocuments() {
        repeat(ITERATIONS) { iteration ->
            withSeed(BASE_SEED + iteration) { random ->
                val doc = RandomBackup(random).document()
                TempFiles.use { files ->
                    val target = files.file("random.boundlessbk")
                    val password = if (random.nextInt(4) == 0) "pw" + random.nextInt(100) else null
                    val cipher = TestCipher()
                    write(doc, target, if (password == null) null else cipher, password)
                    val readable =
                        if (password == null) {
                            target
                        } else {
                            files.file("opened.gz").also { cipher.open(target, it, password).value() }
                        }
                    val reader = readerOver(readable)
                    val header = reader.header().value()
                    assertEquals(doc.exportedAt, header.exportedAtEpochMillis)
                    assertEquals(doc.importSource, header.importSource)
                    assertEquals(if (doc.bankedMs == null) null else 1, header.kmpFormat)
                    assertEquals(doc.notes, reader.inventory().value().notes)
                    assertEquals(doc.stores ?: emptyMap(), reader.stores().value())
                    assertEquals(doc.library ?: emptyList(), reader.library().all())
                    assertEquals(doc.categories ?: emptyList(), reader.categories().value())
                    assertEquals(doc.history ?: emptyList(), reader.history().all())
                    assertEquals(doc.downloads?.size ?: 0, reader.downloadCount().value())
                    assertEquals(doc.marks ?: emptyList(), reader.readMarks().all())
                    assertEquals(doc.numbers ?: emptyList(), reader.importedNumbers().all())
                    assertEquals(doc.extensionIds ?: emptyList(), reader.extensionIds().value())
                    assertEquals(doc.repos ?: emptyList(), reader.repos().value())
                    assertEquals(doc.links ?: emptyList(), reader.trackingLinks().all())
                    assertEquals(doc.bankedMs ?: 0L, reader.historyBankedMs().value())
                    assertEquals(0, reader.report.totalSkipped, reader.report.skippedRecords.toString())
                }
            }
        }
    }

    @Test
    fun damagedRecordsAreCountedAndTheOthersStillRead() {
        repeat(ITERATIONS) { iteration ->
            withSeed(BASE_SEED + 10_000 + iteration) { random ->
                val generator = RandomBackup(random)
                val doc = generator.document(minRecords = 3, maxRecords = 8)
                TempFiles.use { files ->
                    val target = files.file("random.boundlessbk")
                    write(doc, target, null, null)
                    val tree = Json.parseToJsonElement(inflatedText(target)) as JsonObject
                    val damaged = HashMap<String, MutableSet<Int>>()
                    val mutated = LinkedHashMap<String, JsonElement>(tree)
                    for (section in listOf("library", "categories", "history", "trackingLinks")) {
                        val records = (tree.getValue(section) as JsonArray).toMutableList()
                        val hit = damaged.getOrPut(section) { HashSet() }
                        for (index in records.indices) {
                            if (random.nextInt(3) != 0) continue
                            hit.add(index)
                            records[index] = damage(random, generator, records[index])
                        }
                        mutated[section] = JsonArray(records)
                    }
                    // toString would leave a lone surrogate raw, which UTF-8 cannot hold; the writer escapes it.
                    val damagedText = Buffer().also { JsonWriter(it).element(JsonObject(mutated)) }.readUtf8()
                    val reader = readerOf(damagedText)

                    fun <T> check(
                        section: String,
                        originals: List<T>,
                        read: List<T>,
                    ) {
                        val skipped = reader.report.skipped(section)
                        assertEquals(originals.size, read.size + skipped, "$section: every record is read or counted")
                        val untouched = originals.filterIndexed { index, _ -> index !in damaged.getValue(section) }
                        var from = 0
                        for (record in untouched) {
                            val at = read.subList(from, read.size).indexOf(record)
                            assertTrue(at >= 0, "$section: an undamaged record was lost or moved")
                            from += at + 1
                        }
                        if (skipped > 0) assertTrue(reader.report.firstProblem(section) != null)
                    }
                    check("library", doc.library.orEmpty(), reader.library().all())
                    check("categories", doc.categories.orEmpty(), reader.categories().value())
                    check("history", doc.history.orEmpty(), reader.history().all())
                    check("trackingLinks", doc.links.orEmpty(), reader.trackingLinks().all())
                    assertEquals(null, reader.report.failure("library"))
                }
            }
        }
    }

    @Test
    fun aTruncatedOrFlippedFileNeverThrows() {
        repeat(ITERATIONS) { iteration ->
            withSeed(BASE_SEED + 20_000 + iteration) { random ->
                val doc = RandomBackup(random).document(minRecords = 1, maxRecords = 4)
                TempFiles.use { files ->
                    val target = files.file("random.boundlessbk")
                    write(doc, target, null, null)
                    val text = inflatedText(target)
                    repeat(3) {
                        val cut = random.nextInt(0, text.length)
                        val failure = readerOf(text.substring(0, cut)).inventory()
                        assertIs<Outcome.Failure>(failure, "a text cut at $cut of ${text.length}")
                    }
                    val bytes = files.read(target)
                    repeat(3) {
                        val cut = random.nextInt(0, bytes.size)
                        val truncated = files.write("cut-$it.gz", bytes.copyOfRange(0, cut))
                        assertIs<Outcome.Failure>(readAll(truncated), "a gzip file cut at $cut of ${bytes.size}")
                    }
                    repeat(3) {
                        val flipped = bytes.copyOf()
                        flipped[random.nextInt(flipped.size)] = random.nextInt(256).toByte()
                        // Flipping may leave a readable file; the property is only that nothing throws.
                        readAll(files.write("flip-$it.gz", flipped))
                    }
                }
            }
        }
    }

    // Opens [file] and runs every pass over it, returning the first failure.
    private fun readAll(file: Path): Outcome<*> {
        val opened = PlainContainer().open(file)
        if (opened is Outcome.Failure) return opened
        val reader = BackupReader({ PlainContainer().open(file).value() })
        val inventory = reader.inventory()
        if (inventory is Outcome.Failure) return inventory
        reader.header()
        reader.stores()
        reader.library().let { if (it is Outcome.Success) it.value.count() }
        reader.history().let { if (it is Outcome.Success) it.value.count() }
        reader.categories()
        reader.readMarks().let { if (it is Outcome.Success) it.value.count() }
        reader.trackingLinks().let { if (it is Outcome.Success) it.value.count() }
        return inventory
    }

    // One of the damages of backup 13: drop a field, change a type, null a required text, or replace the record.
    private fun damage(
        random: Random,
        generator: RandomBackup,
        record: JsonElement,
    ): JsonElement {
        if (record !is JsonObject) return generator.otherValue(record)
        val keys = record.keys.toList()
        val key = keys[random.nextInt(keys.size)]
        return when (random.nextInt(4)) {
            0 -> JsonObject(record.filterKeys { it != key })
            1 -> JsonObject(record + (key to generator.otherValue(record[key])))
            2 -> JsonObject(record + (REQUIRED[random.nextInt(REQUIRED.size)] to JsonNull))
            else -> generator.otherValue(record)
        }
    }

    private companion object {
        const val ITERATIONS = 200
        const val BASE_SEED = 20_261_019L
        val REQUIRED = listOf("extensionId", "mangaId", "sourceLabel", "title", "id", "name", "tracker", "trackerMediaId")
    }
}
