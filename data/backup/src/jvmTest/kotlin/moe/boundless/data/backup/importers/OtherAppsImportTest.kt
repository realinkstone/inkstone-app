package moe.boundless.data.backup.importers

import moe.boundless.core.common.Outcome
import moe.boundless.core.model.backup.BackupOrigin
import moe.boundless.data.backup.importers.mangayomi.MangayomiImporter
import moe.boundless.data.backup.importers.mihon.MihonImporter
import moe.boundless.data.backup.importers.paperback.PaperbackImporter
import moe.boundless.data.backup.importers.sumizuri.SumizuriImporter
import moe.boundless.data.backup.open.BackupOpener
import moe.boundless.data.backup.open.OpenResult
import moe.boundless.data.backup.open.OpenedBackup
import okio.Path
import okio.Path.Companion.toOkioPath
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

/** Backups of Sumizuri and Mangayomi, written the way those apps write them, opened through the real opener. */
class OtherAppsImportTest {
    private val dir = Files.createTempDirectory("other-apps").toOkioPath()
    private val opener = BackupOpener(listOf(MihonImporter(), PaperbackImporter(), SumizuriImporter(), MangayomiImporter()), null)

    private val sumizuriJson =
        """
        {"backupVersion":3,"createdAt":1766000000000,"contents":[],
         "categories":[{"name":"Reading","sortOrder":0}],
         "libraryEntries":[
          {"title":"Solo Leveling","externalId":"solo-leveling","sourceId":"mangafire","sourceName":"MangaFire","coverUrl":"https://x/c.jpg",
           "mediaType":"manga","favorite":true,"inLibrary":true,"addedAt":1765000000000,"categoryNames":["Reading"],"genres":["Action"],
           "chapters":[
            {"url":"/read/1","number":1,"title":"Chapter 1","consumed":true,"consumedAt":1765100000000},
            {"url":"/read/2","number":2,"title":"Chapter 2","consumed":false,"progressPosition":0.4},
            {"url":"/read/3","number":3,"title":"Chapter 3","consumed":false}
           ]},
          {"title":"Gone","externalId":"gone","sourceId":"x","inLibrary":false,"chapters":[]}
         ]}
        """.trimIndent()

    private fun write(
        name: String,
        bytes: ByteArray,
    ): Path = dir.resolve(name).also { Files.write(it.toNioPath(), bytes) }

    private fun open(file: Path): OpenedBackup {
        val result = opener.open(file, null, dir.resolve("work-${file.name}"))
        val opened = (result as? Outcome.Success)?.value as? OpenResult.Opened ?: fail("not opened: $result")
        return opened.backup
    }

    private fun <T> Outcome<T>.get(): T = (this as? Outcome.Success)?.value ?: fail("failed: $this")

    @Test
    fun plainSumizuriBackupLandsOnTheSameExtension() {
        open(write("a.sumizuribackup", sumizuriJson.encodeToByteArray())).use { b ->
            assertEquals(BackupOrigin.Sumizuri, b.origin)
            val library =
                b
                    .reader()
                    .library()
                    .get()
                    .toList()
            assertEquals(1, library.size)
            val entry = library.single().entry
            assertEquals("mangafire", entry.series.sourceId)
            assertEquals("solo-leveling", entry.series.mangaId)
            assertEquals(1, entry.categoryIds.size)
            assertEquals(
                listOf("Reading"),
                b
                    .reader()
                    .categories()
                    .get()
                    .map { it.category.name },
            )
            assertEquals(
                listOf("/read/1"),
                b
                    .reader()
                    .readMarks()
                    .get()
                    .single()
                    .chapterIds,
            )
            val history =
                b
                    .reader()
                    .history()
                    .get()
                    .toList()
            assertEquals(1, history.size)
            assertEquals(1765100000000, history.single().timestampEpochMillis)
        }
    }

    @Test
    fun packedAndCompressedSumizuriBackupOpens() {
        val packed = ByteArrayOutputStream()
        packed.write("SUMIZURI".encodeToByteArray())
        packed.write(byteArrayOf(1, 1, 0))
        DeflaterOutputStream(packed, Deflater(9, false)).use { it.write(sumizuriJson.encodeToByteArray()) }
        open(write("b.sumizuribackup", packed.toByteArray())).use { b ->
            assertEquals(BackupOrigin.Sumizuri, b.origin)
            assertEquals(
                1,
                b
                    .reader()
                    .library()
                    .get()
                    .count(),
            )
        }
    }

    @Test
    fun lockedSumizuriBackupSaysHowToMakeOneThatOpens() {
        val result =
            opener.open(
                write("c.sumizuribackup", "SUMIZURI".encodeToByteArray() + byteArrayOf(1, 1, 1, 0, 0)),
                null,
                dir.resolve("work-c"),
            )
        assertTrue(result is Outcome.Failure && result.error.message.contains("without a password"), "$result")
    }

    @Test
    fun mangayomiZipKeepsFavouritesReadChaptersAndShelves() {
        val db =
            """
            {"categories":[{"id":4,"name":"Weekly","forItemType":0}],
             "manga":[
              {"id":1,"name":"One Piece","link":"/manga/one-piece","imageUrl":"https://x/o.jpg","source":"MangaDex","lang":"en",
               "favorite":true,"categories":[4],"itemType":0,"genre":["Adventure"],"dateAdded":"1765000000000"},
              {"id":2,"name":"Browsed only","link":"/manga/b","source":"MangaDex","favorite":false,"itemType":0}
             ],
             "chapters":[
              {"id":10,"mangaId":1,"name":"Chapter 1","url":"/c/1","isRead":true},
              {"id":11,"mangaId":1,"name":"Chapter 2","url":"/c/2","isRead":false}
             ],
             "history":[{"mangaId":1,"chapterId":10,"date":"1765200000000"}]}
            """.trimIndent()
        val zip = ByteArrayOutputStream()
        ZipOutputStream(zip).use {
            it.putNextEntry(ZipEntry("mangayomi_2026.db"))
            it.write(db.encodeToByteArray())
            it.closeEntry()
        }
        open(write("d.backup", zip.toByteArray())).use { b ->
            assertEquals(BackupOrigin.Mangayomi, b.origin)
            val entry =
                b
                    .reader()
                    .library()
                    .get()
                    .single()
                    .entry
            assertEquals("mangayomi-mangadex_en", entry.series.sourceId)
            assertEquals(
                listOf("Weekly"),
                b
                    .reader()
                    .categories()
                    .get()
                    .map { it.category.name },
            )
            assertEquals(
                listOf("/c/1"),
                b
                    .reader()
                    .readMarks()
                    .get()
                    .single()
                    .chapterIds,
            )
            assertEquals(
                1765200000000,
                b
                    .reader()
                    .history()
                    .get()
                    .single()
                    .timestampEpochMillis,
            )
        }
    }
}
