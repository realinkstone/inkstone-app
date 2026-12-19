package moe.boundless.data.library.backup.history

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.backup.SectionPreview
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * What every `HistoryBackup` does, written once and run against the SQL port and against the fake that feature tests use, so
 * the fake is held to what the real port does (backup design 6.3 and 13).
 */
abstract class HistoryBackupContract {
    internal abstract fun newHarness(cap: Int = HistoryBackup.MAX_ROWS): HistoryHarness

    internal suspend fun <T> withBackup(
        cap: Int = HistoryBackup.MAX_ROWS,
        block: suspend (HistoryBackup) -> T,
    ): T {
        val harness = newHarness(cap)
        try {
            return block(harness.backup)
        } finally {
            harness.close()
        }
    }

    @Test
    fun `a missing row is inserted with no rating and counted`() =
        runTest {
            withBackup { backup ->
                val merge = backup.merge(sequenceOf(row("a", at = 10L, cover = "https://c/a.jpg", index = 4))).ok()

                assertEquals(1, merge.historyAdded)
                assertEquals(0, merge.unreadable)
                val stored = backup.exportedHistory().single()
                assertEquals(row("a", at = 10L, cover = "https://c/a.jpg", index = 4), stored)
                assertNull(stored.contentRating)
            }
        }

    @Test
    fun `a row without a chapter id is dropped and counted unreadable`() =
        runTest {
            withBackup { backup ->
                val merge = backup.merge(sequenceOf(row("a", chapter = NO_CHAPTER_ID), row("b"))).ok()

                assertEquals(1, merge.historyAdded)
                assertEquals(1, merge.unreadable)
                assertEquals(listOf("b"), backup.exportedHistory().map { it.series.mangaId })
            }
        }

    @Test
    fun `a present row is replaced only by a strictly newer one`() =
        runTest {
            withBackup { backup ->
                backup.merge(sequenceOf(row("a", at = 100L, title = "Local"))).ok()

                val older = backup.merge(sequenceOf(row("a", at = 99L, title = "Older"))).ok()
                val equal = backup.merge(sequenceOf(row("a", at = 100L, title = "Equal"))).ok()
                assertEquals(2, older.historyUnchanged + equal.historyUnchanged)
                assertEquals("Local", backup.exportedHistory().single().title)

                val newer = backup.merge(sequenceOf(row("a", at = 101L, title = "Newer"))).ok()
                assertEquals(1, newer.historyUpdated)
                assertEquals("Newer", backup.exportedHistory().single().title)
            }
        }

    @Test
    fun `a replaced row takes the file fields and keeps the local cover and chapter index`() =
        runTest {
            withBackup { backup ->
                backup.merge(sequenceOf(row("a", at = 100L, cover = "local.jpg", index = 7, label = "Old", number = 1.0))).ok()

                backup
                    .merge(
                        sequenceOf(
                            row(
                                "a",
                                at = 200L,
                                updated = 250L,
                                cover = "file.jpg",
                                index = 1,
                                label = "New label",
                                number = 2.5,
                                progress = 0.9,
                                novel = true,
                                title = "New title",
                            ),
                        ),
                    ).ok()

                val stored = backup.exportedHistory().single()
                assertEquals("local.jpg", stored.coverUrl)
                assertEquals(7, stored.chapterIndex)
                assertEquals("New label", stored.chapterLabel)
                assertEquals("New title", stored.title)
                assertEquals(2.5, stored.chapterNumber)
                assertEquals(0.9, stored.progressFraction)
                assertTrue(stored.isNovel)
                assertEquals(200L, stored.timestampEpochMillis)
                assertEquals(250L, stored.updatedAtEpochMillis)
            }
        }

    @Test
    fun `a replaced row keeps the larger reading time in both directions`() =
        runTest {
            withBackup { backup ->
                backup.merge(sequenceOf(row("a", at = 100L, time = 500L), row("b", at = 100L, time = 50L))).ok()

                backup.merge(sequenceOf(row("a", at = 200L, time = 40L), row("b", at = 200L, time = 900L))).ok()

                assertEquals(mapOf("a" to 500L, "b" to 900L), backup.exportedHistory().associate { it.series.mangaId to it.timeReadMs })
            }
        }

    @Test
    fun `a row repeated in the file behaves as present`() =
        runTest {
            withBackup { backup ->
                val merge =
                    backup
                        .merge(
                            sequenceOf(row("a", at = 10L, title = "First"), row("a", at = 20L, title = "Second"), row("a", at = 5L)),
                        ).ok()

                assertEquals(1, merge.historyAdded)
                assertEquals(1, merge.historyUpdated)
                assertEquals(1, merge.historyUnchanged)
                assertEquals("Second", backup.exportedHistory().single().title)
            }
        }

    @Test
    fun `all the records of a row that misses the cap are dropped`() =
        runTest {
            withBackup(cap = 1) { backup ->
                val merge =
                    backup
                        .merge(
                            sequenceOf(row("top", at = 100L), row("low", at = 1L), row("low", at = 2L), row("low", at = 2L)),
                        ).ok()

                assertEquals(1, merge.historyAdded)
                assertEquals(3, merge.historyDropped)
                assertEquals(0, merge.historyUpdated + merge.historyUnchanged)
            }
        }

    @Test
    fun `a progress outside zero to one and a negative time are clamped`() =
        runTest {
            withBackup { backup ->
                backup
                    .merge(
                        sequenceOf(row("a", progress = 1.7, time = -5L), row("b", progress = Double.NaN), row("c", progress = -0.2)),
                    ).ok()

                val stored = backup.exportedHistory().associateBy { it.series.mangaId }
                assertEquals(1.0, stored.getValue("a").progressFraction)
                assertEquals(0L, stored.getValue("a").timeReadMs)
                assertEquals(0.0, stored.getValue("b").progressFraction)
                assertEquals(0.0, stored.getValue("c").progressFraction)
            }
        }

    @Test
    fun `the bank becomes the larger of the local and the file value`() =
        runTest {
            withBackup { backup ->
                backup.merge(emptySequence(), bankedMs = 700L).ok()
                assertEquals(700L, backup.bankedMs().ok())

                backup.merge(emptySequence(), bankedMs = 300L).ok()
                assertEquals(700L, backup.bankedMs().ok())

                backup.merge(emptySequence(), bankedMs = 1_000L).ok()
                assertEquals(1_000L, backup.bankedMs().ok())

                backup.merge(emptySequence(), bankedMs = -50L).ok()
                assertEquals(1_000L, backup.bankedMs().ok())
            }
        }

    @Test
    fun `a local row pushed out by newer file rows is banked and a second restore changes nothing`() =
        runTest {
            withBackup { backup ->
                backup.merge(bulk(HistoryBackup.MAX_ROWS, firstAt = 1_000L, time = 10L).asSequence()).ok()
                val file = bulk(5, firstAt = 10_000L, time = 7L, prefix = "n")

                val first = backup.merge(file.asSequence()).ok()
                val afterFirst = backup.snapshot()

                assertEquals(5, first.historyAdded)
                assertEquals(0, first.historyDropped)
                assertEquals(HistoryBackup.MAX_ROWS, afterFirst.history.size)
                assertEquals(50L, afterFirst.bank)
                assertTrue(afterFirst.history.none { it.series.mangaId in setOf("m0", "m1", "m2", "m3", "m4") })
                assertTrue(afterFirst.history.take(5).all { it.series.mangaId.startsWith("n") })

                val second = backup.merge(file.asSequence()).ok()

                assertEquals(0, second.historyAdded + second.historyUpdated + second.historyDropped)
                assertEquals(5, second.historyUnchanged)
                assertEquals(afterFirst, backup.snapshot())
            }
        }

    @Test
    fun `a file row that misses the cap is dropped and not banked and a second restore changes nothing`() =
        runTest {
            withBackup { backup ->
                backup.merge(bulk(HistoryBackup.MAX_ROWS, firstAt = 5_000L, time = 10L).asSequence()).ok()
                val before = backup.snapshot()
                val file = bulk(5, firstAt = 1L, time = 7L, prefix = "n")

                val first = backup.merge(file.asSequence()).ok()

                assertEquals(0, first.historyAdded)
                assertEquals(5, first.historyDropped)
                assertEquals(before, backup.snapshot())

                val second = backup.merge(file.asSequence()).ok()

                assertEquals(5, second.historyDropped)
                assertEquals(before, backup.snapshot())
            }
        }

    @Test
    fun `the file bank is raised first and the time the cap banks comes on top`() =
        runTest {
            withBackup { backup ->
                backup.merge(bulk(HistoryBackup.MAX_ROWS, firstAt = 1_000L, time = 10L).asSequence()).ok()

                backup.merge(bulk(5, firstAt = 10_000L, prefix = "n").asSequence(), bankedMs = 1_000L).ok()
                assertEquals(1_050L, backup.bankedMs().ok())

                backup.merge(bulk(5, firstAt = 10_000L, prefix = "n").asSequence(), bankedMs = 1_000L).ok()
                assertEquals(1_050L, backup.bankedMs().ok())
            }
        }

    @Test
    fun `a small cap keeps the newest rows and breaks a tie by key`() =
        runTest {
            withBackup(cap = 3) { backup ->
                val merge =
                    backup
                        .merge(
                            sequenceOf(row("e", at = 5L), row("d", at = 5L), row("c", at = 9L), row("b", at = 5L), row("a", at = 1L)),
                        ).ok()

                assertEquals(listOf("c", "b", "d"), backup.exportedHistory().map { it.series.mangaId })
                assertEquals(3, merge.historyAdded)
                assertEquals(2, merge.historyDropped)
            }
        }

    @Test
    fun `read marks are a union and a mark already there is unchanged`() =
        runTest {
            withBackup { backup ->
                val first = backup.merge(emptySequence(), sequenceOf(marks("a", "c1", "c2"), marks("b", "c1"))).ok()
                val second = backup.merge(emptySequence(), sequenceOf(marks("a", "c2", "c3"))).ok()

                assertEquals(3, first.readMarksAdded)
                assertEquals(1, second.readMarksAdded)
                assertEquals(1, second.readMarksUnchanged)
                assertEquals(
                    listOf(marks("a", "c1", "c2", "c3"), marks("b", "c1")),
                    backup.exportedMarks(),
                )
            }
        }

    @Test
    fun `a title listed twice and a chapter listed twice count once`() =
        runTest {
            withBackup { backup ->
                val merge = backup.merge(emptySequence(), sequenceOf(marks("a", "c1", "c1"), marks("a", "c1", "c2"))).ok()

                assertEquals(2, merge.readMarksAdded)
                assertEquals(2, merge.readMarksUnchanged)
            }
        }

    @Test
    fun `a blank chapter id or title is unreadable`() =
        runTest {
            withBackup { backup ->
                val merge =
                    backup
                        .merge(
                            emptySequence(),
                            sequenceOf(marks("a", "", "c1"), marks("", "c1", "c2"), marks("b", "c1", source = "")),
                            sequenceOf(numbers("", 1_000L)),
                        ).ok()

                assertEquals(1, merge.readMarksAdded)
                assertEquals(1 + 2 + 1 + 1, merge.unreadable)
                assertEquals(listOf(marks("a", "c1")), backup.exportedMarks())
            }
        }

    @Test
    fun `imported numbers are a union`() =
        runTest {
            withBackup { backup ->
                val first = backup.merge(emptySequence(), importedNumbers = sequenceOf(numbers("a", 1_000L, 2_500L))).ok()
                val second =
                    backup
                        .merge(
                            emptySequence(),
                            importedNumbers = sequenceOf(numbers("a", 2_500L, 3_000L), numbers("b", 1_000L)),
                        ).ok()

                assertEquals(2, first.numbersAdded)
                assertEquals(2, second.numbersAdded)
                assertEquals(1, second.numbersUnchanged)
                assertEquals(listOf(numbers("a", 1_000L, 2_500L, 3_000L), numbers("b", 1_000L)), backup.exportedNumbers())
            }
        }

    @Test
    fun `a merge reports progress at the checkpoints and once at the end`() =
        runTest {
            withBackup { backup ->
                val seen = ArrayList<Int>()

                backup.merge(bulk(1_200, firstAt = 1L).asSequence(), onProgress = { seen += it }).ok()

                assertEquals(listOf(500, 1_000, 1_200), seen)
            }
        }

    @Test
    fun `progress counts history rows marks and numbers together`() =
        runTest {
            withBackup { backup ->
                val seen = ArrayList<Int>()
                val chapters = Array(600) { "c$it" }

                backup
                    .merge(
                        bulk(
                            450,
                            firstAt = 1L,
                        ).asSequence(),
                        sequenceOf(marks("a", *chapters)),
                        sequenceOf(numbers("a", 1_000L)),
                        onProgress = {
                            seen +=
                                it
                        },
                    ).ok()

                assertEquals(listOf(500, 1_000, 1_051), seen)
            }
        }

    @Test
    fun `a merge that is told to stop changes nothing`() =
        runTest {
            withBackup { backup ->
                backup.merge(sequenceOf(row("keep")), sequenceOf(marks("keep", "c1")), bankedMs = 5L).ok()
                val before = backup.snapshot()
                var asked = 0

                assertFailsWith<CancellationException> {
                    backup.merge(bulk(2_000, firstAt = 10L).asSequence(), sequenceOf(marks("z", "c1")), bankedMs = 99L, isActive = {
                        ++asked <
                            3
                    })
                }

                assertEquals(before, backup.snapshot())
            }
        }

    @Test
    fun `the preview counts what the merge then reports and writes nothing`() =
        runTest {
            withBackup(cap = 4) { backup ->
                backup.merge(bulk(4, firstAt = 100L).asSequence(), sequenceOf(marks("m0", "c1"))).ok()
                val file =
                    listOf(
                        row("m0", at = 500L),
                        row("m1", at = 100L),
                        row("new", at = 300L),
                        row("old", at = 1L),
                        row("x", chapter = NO_CHAPTER_ID),
                    )
                val readMarks = sequenceOf(marks("m0", "c1", "c2"), marks("q", "c9"))
                val before = backup.snapshot()

                val preview = backup.preview(file.asSequence(), readMarks, sequenceOf(numbers("m0", 1_000L))).ok()

                assertEquals(before, backup.snapshot())
                val merge =
                    backup
                        .merge(
                            file.asSequence(),
                            sequenceOf(marks("m0", "c1", "c2"), marks("q", "c9")),
                            sequenceOf(numbers("m0", 1_000L)),
                        ).ok()
                assertEquals(merge.asPreview(), preview)
                assertEquals(SectionPreview(toAdd = 1, toUpdate = 1, unchanged = 2, unreadable = 1, secondaryToAdd = 3), preview)
            }
        }

    @Test
    fun `a preview after a merge has nothing to add`() =
        runTest {
            withBackup(cap = 4) { backup ->
                val file = bulk(9, firstAt = 1L)
                backup.merge(file.asSequence(), sequenceOf(marks("a", "c1")), sequenceOf(numbers("a", 1_000L))).ok()

                val after = backup.preview(file.asSequence(), sequenceOf(marks("a", "c1")), sequenceOf(numbers("a", 1_000L))).ok()

                assertTrue(!after.hasChanges, after.toString())
                assertEquals(0, after.toAdd)
            }
        }

    @Test
    fun `export lists history newest first in pages of five hundred`() =
        runTest {
            withBackup { backup ->
                backup.merge(bulk(1_200, firstAt = 1L).asSequence()).ok()

                val pages = backup.historyPages()

                assertEquals(listOf(500, 500, 200), pages.map { it.size })
                val times = pages.flatten().map { it.timestampEpochMillis }
                assertEquals(times.sortedDescending(), times)
            }
        }

    @Test
    fun `export of read marks never splits a title and pages by one hundred titles`() =
        runTest {
            withBackup { backup ->
                val groups = List(250) { marks("t${it.toString().padStart(3, '0')}", "c3", "c1", "c2") }
                val big = Array(1_200) { "ch${it.toString().padStart(4, '0')}" }
                backup.merge(emptySequence(), (groups + marks("zz", *big)).asSequence()).ok()

                val pages = backup.markPages()

                assertEquals(listOf(100, 100, 51), pages.map { it.size })
                val exported = pages.flatten()
                assertEquals(251, exported.map { it.series }.toSet().size)
                assertEquals(listOf("c1", "c2", "c3"), exported.first().chapterIds)
                assertEquals(1_200, exported.last().chapterIds.size)
                assertEquals(big.toList(), exported.last().chapterIds)
            }
        }

    @Test
    fun `export of imported numbers is in key order`() =
        runTest {
            withBackup { backup ->
                backup.merge(emptySequence(), importedNumbers = sequenceOf(numbers("b", 3_000L, 1_000L), numbers("a", 2_000L))).ok()

                assertEquals(listOf(numbers("a", 2_000L), numbers("b", 1_000L, 3_000L)), backup.exportedNumbers())
            }
        }

    @Test
    fun `an empty state exports nothing and has no bank`() =
        runTest {
            withBackup { backup ->
                assertEquals(Snapshot(emptyList(), 0L, emptyList(), emptyList()), backup.snapshot())
                assertEquals(HistoryBackupCounts(0, 0, 0), backup.counts())
            }
        }

    @Test
    fun `counts say how much an export would write`() =
        runTest {
            withBackup { backup ->
                backup
                    .merge(
                        bulk(7, firstAt = 1L).asSequence(),
                        sequenceOf(marks("a", "c1", "c2"), marks("b", "c1")),
                        sequenceOf(numbers("a", 1_000L)),
                    ).ok()

                assertEquals(HistoryBackupCounts(history = 7, readMarks = 3, importedNumbers = 1), backup.counts())
            }
        }

    @Test
    fun `an export merged into a fresh state is the same state`() =
        runTest {
            withBackup { source ->
                source
                    .merge(
                        bulk(30, firstAt = 1L).asSequence(),
                        sequenceOf(marks("a", "c1", "c2"), marks("b", "c1")),
                        sequenceOf(numbers("a", 1_000L)),
                        bankedMs = 123L,
                    ).ok()
                val exported = source.snapshot()

                withBackup { target ->
                    target
                        .merge(
                            exported.history.asSequence(),
                            exported.marks.asSequence(),
                            exported.numbers.asSequence(),
                            exported.bank,
                        ).ok()

                    assertEquals(exported, target.snapshot())
                }
            }
        }
}
