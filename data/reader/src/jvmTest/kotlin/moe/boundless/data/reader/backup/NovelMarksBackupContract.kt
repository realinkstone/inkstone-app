package moe.boundless.data.reader.backup

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.backup.SectionPreview
import moe.boundless.core.model.reader.MarkColor
import moe.boundless.core.model.reader.novel.MarkKind
import moe.boundless.core.model.reader.novel.NovelMark
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs

internal fun record(
    id: String,
    series: SeriesRef = SeriesRef("ext", "book"),
    updatedAt: Long = 1_000,
    note: String = "",
    chapter: String = "c1",
    createdAt: Long = 500,
): NovelMarkRecord =
    NovelMarkRecord(
        series,
        NovelMark(
            id = id,
            chapterId = chapter,
            kind = if (note.isEmpty()) MarkKind.Highlight else MarkKind.Note,
            quote = "quote $id",
            prefix = "before ",
            occurrence = 1,
            paragraph = 2,
            progress = 0.25,
            color = MarkColor.Green,
            note = note,
            createdAtEpochMillis = createdAt,
            updatedAtEpochMillis = updatedAt,
        ),
    )

internal fun <T> Outcome<T>.ok(): T = (assertIs<Outcome.Success<T>>(this)).value

internal suspend fun NovelMarksBackup.exported(): List<NovelMarkRecord> = export().ok().toList()

/** The port the contract is written against, over a fresh state. */
internal interface MarksHarness {
    val backup: NovelMarksBackup

    fun close()
}

/** The behavior every [NovelMarksBackup] has, the SQL port and the fake feature tests use alike (backup design 6.3). */
abstract class NovelMarksBackupContract {
    internal abstract fun newHarness(): MarksHarness

    private suspend fun withBackup(block: suspend (NovelMarksBackup) -> Unit) {
        val harness = newHarness()
        try {
            block(harness.backup)
        } finally {
            harness.close()
        }
    }

    @Test
    fun `an empty store exports nothing`() =
        runTest {
            withBackup { backup ->
                assertEquals(0, backup.count())
                assertEquals(emptyList(), backup.exported())
            }
        }

    @Test
    fun `a merge inserts the marks and an export lists them in key order`() =
        runTest {
            withBackup { backup ->
                val b = SeriesRef("ext", "b")
                val a2 = SeriesRef("ext2", "a")
                val file = listOf(record("z", b), record("a", SeriesRef("ext", "a")), record("m", a2), record("c", b))

                val merge = backup.merge(file.asSequence()).ok()

                assertEquals(NovelMarksMerge(added = 4, updated = 0, kept = 0, unreadable = 0), merge)
                assertEquals(4, backup.count())
                assertEquals(
                    listOf("a", "c", "z", "m"),
                    backup.exported().map { it.mark.id },
                )
                assertEquals(file.toSet(), backup.exported().toSet())
            }
        }

    @Test
    fun `a mark with a larger update time replaces the one here and stays in its title`() =
        runTest {
            withBackup { backup ->
                backup.merge(sequenceOf(record("m", SeriesRef("ext", "mine"), updatedAt = 1_000, note = "old", chapter = "c1"))).ok()

                val theirs = record("m", SeriesRef("ext", "theirs"), updatedAt = 2_000, note = "new", chapter = "c9", createdAt = 7)

                val merge = backup.merge(sequenceOf(theirs)).ok()

                assertEquals(NovelMarksMerge(added = 0, updated = 1, kept = 0, unreadable = 0), merge)
                val only = backup.exported().single()
                assertEquals(SeriesRef("ext", "mine"), only.series)
                assertEquals("new", only.mark.note)
                assertEquals("c9", only.mark.chapterId)
                assertEquals(7, only.mark.createdAtEpochMillis)
                assertEquals(2_000, only.mark.updatedAtEpochMillis)
            }
        }

    @Test
    fun `a mark with the same or an older update time is kept as it is`() =
        runTest {
            withBackup { backup ->
                backup.merge(sequenceOf(record("m", updatedAt = 1_000, note = "mine"))).ok()

                val same = backup.merge(sequenceOf(record("m", updatedAt = 1_000, note = "same"))).ok()
                val older = backup.merge(sequenceOf(record("m", updatedAt = 10, note = "older"))).ok()

                assertEquals(NovelMarksMerge(added = 0, updated = 0, kept = 1, unreadable = 0), same)
                assertEquals(NovelMarksMerge(added = 0, updated = 0, kept = 1, unreadable = 0), older)
                assertEquals(
                    "mine",
                    backup
                        .exported()
                        .single()
                        .mark.note,
                )
            }
        }

    @Test
    fun `a mark repeated in the file behaves as one that is already here`() =
        runTest {
            withBackup { backup ->
                val file = sequenceOf(record("m", note = "first", updatedAt = 1), record("m", note = "second", updatedAt = 9))

                val merge = backup.merge(file).ok()

                assertEquals(NovelMarksMerge(added = 1, updated = 0, kept = 1, unreadable = 0), merge)
                assertEquals(
                    "first",
                    backup
                        .exported()
                        .single()
                        .mark.note,
                )
            }
        }

    @Test
    fun `two files merge to the same marks in either order`() =
        runTest {
            val first = listOf(record("m1", updatedAt = 5, note = "A1"), record("m2", updatedAt = 1, note = "A2"))
            val second =
                listOf(record("m1", updatedAt = 3, note = "B1"), record("m2", updatedAt = 9, note = "B2"), record("m3", updatedAt = 4))
            var oneWay = emptyList<NovelMarkRecord>()
            withBackup { backup ->
                backup.merge(first.asSequence()).ok()
                backup.merge(second.asSequence()).ok()
                oneWay = backup.exported()
            }
            withBackup { backup ->
                backup.merge(second.asSequence()).ok()
                backup.merge(first.asSequence()).ok()

                assertEquals(oneWay, backup.exported())
            }
            assertEquals(listOf("A1", "B2", ""), oneWay.map { it.mark.note })
        }

    @Test
    fun `restoring the same file twice changes nothing`() =
        runTest {
            withBackup { backup ->
                val file = List(30) { record("m$it", SeriesRef("ext", "book${it % 3}"), updatedAt = it.toLong()) }
                backup.merge(file.asSequence()).ok()
                val once = backup.exported()

                val again = backup.merge(file.asSequence()).ok()

                assertEquals(NovelMarksMerge(added = 0, updated = 0, kept = 30, unreadable = 0), again)
                assertEquals(once, backup.exported())
            }
        }

    @Test
    fun `a preview counts what the merge then does and writes nothing`() =
        runTest {
            withBackup { backup ->
                backup.merge(sequenceOf(record("here", updatedAt = 100), record("old", updatedAt = 100))).ok()
                val before = backup.exported()
                val file =
                    listOf(
                        record("here", updatedAt = 100),
                        record("old", updatedAt = 200),
                        record("new"),
                        record("new"),
                        record("", updatedAt = 1),
                    )

                val preview = backup.preview(file.asSequence()).ok()

                assertEquals(SectionPreview(toAdd = 1, toUpdate = 1, unchanged = 2, unreadable = 1), preview)
                assertEquals(before, backup.exported())
                val merge = backup.merge(file.asSequence()).ok()
                assertEquals(merge.asPreview(), preview)
                assertEquals(SectionPreview(unchanged = 4, unreadable = 1), backup.preview(file.asSequence()).ok())
            }
        }

    @Test
    fun `a mark with no id or no title is skipped`() =
        runTest {
            withBackup { backup ->
                val file = listOf(record(""), record("a", SeriesRef("", "book")), record("b", SeriesRef("ext", "")), record("ok"))

                val merge = backup.merge(file.asSequence()).ok()

                assertEquals(NovelMarksMerge(added = 1, updated = 0, kept = 0, unreadable = 3), merge)
                assertEquals(listOf("ok"), backup.exported().map { it.mark.id })
            }
        }

    @Test
    fun `text is cut to the limits the reader keeps`() =
        runTest {
            withBackup { backup ->
                val long = record("m", note = "n".repeat(NovelMark.NOTE_MAX + 50))
                val odd = long.copy(mark = long.mark.copy(occurrence = -4, paragraph = -1, progress = 7.5))

                backup.merge(sequenceOf(odd)).ok()

                val stored = backup.exported().single().mark
                assertEquals(NovelMark.NOTE_MAX, stored.note.length)
                assertEquals(0, stored.occurrence)
                assertEquals(0, stored.paragraph)
                assertEquals(1.0, stored.progress)
            }
        }

    @Test
    fun `a title that is full takes no more marks`() =
        runTest {
            withBackup { backup ->
                val full = List(NovelMark.MAX_PER_TITLE) { record("m$it") }
                assertEquals(NovelMark.MAX_PER_TITLE, backup.merge(full.asSequence()).ok().added)

                val file = listOf(record("extra"), record("m1", updatedAt = 9_999), record("other", SeriesRef("ext", "other")))
                val merge = backup.merge(file.asSequence()).ok()

                assertEquals(NovelMarksMerge(added = 1, updated = 1, kept = 0, unreadable = 1), merge)
                assertEquals(NovelMark.MAX_PER_TITLE + 1, backup.count())
            }
        }

    @Test
    fun `progress is reported every checkpoint and at the end`() =
        runTest {
            withBackup { backup ->
                val reported = mutableListOf<Int>()

                backup.merge(List(1_200) { record("m$it") }.asSequence(), onProgress = { reported += it }).ok()

                assertEquals(listOf(500, 1_000, 1_200), reported)
            }
        }

    @Test
    fun `a stopped merge leaves the marks as they were`() =
        runTest {
            withBackup { backup ->
                backup.merge(sequenceOf(record("keep"))).ok()
                var asked = 0

                assertFailsWith<CancellationException> {
                    backup.merge(List(1_200) { record("m$it") }.asSequence(), isActive = { ++asked < 3 })
                }

                assertEquals(listOf("keep"), backup.exported().map { it.mark.id })
            }
        }

    @Test
    fun `an export of more than a page lists every mark once in order`() =
        runTest {
            withBackup { backup ->
                val file = List(1_300) { record("m${it.toString().padStart(4, '0')}", SeriesRef("ext", "book${it % 7}")) }
                backup.merge(file.asSequence()).ok()

                val exported = backup.exported()

                assertEquals(1_300, exported.size)
                assertEquals(1_300, backup.count())
                assertEquals(file.toSet(), exported.toSet())
                assertEquals(exported.sortedWith(compareBy({ it.series.sourceId }, { it.series.mangaId }, { it.mark.id })), exported)
            }
        }

    @Test
    fun `random files restored twice equal once and the preview matches the merge`() =
        runTest {
            for (seed in 0 until ITERATIONS) {
                val random = Random(seed)
                val base = randomMarks(random)
                val file = randomMarks(random)
                withBackup { backup ->
                    backup.merge(base.asSequence()).ok()
                    val before = backup.exported()
                    val preview = backup.preview(file.asSequence()).ok()
                    assertEquals(before, backup.exported(), "seed $seed")

                    val merge = backup.merge(file.asSequence()).ok()
                    val once = backup.exported()

                    assertEquals(merge.asPreview(), preview, "seed $seed")
                    val again = backup.merge(file.asSequence()).ok()
                    assertEquals(NovelMarksMerge(0, 0, file.size - merge.unreadable, merge.unreadable), again, "seed $seed")
                    assertEquals(once, backup.exported(), "seed $seed")
                }
            }
        }

    @Test
    fun `random files merge to the same marks in either order`() =
        runTest {
            for (seed in 0 until ITERATIONS) {
                val random = Random(seed + 10_000)
                val first = randomMarks(random)
                val second = randomMarks(random)
                // Marks with equal times and different content can legitimately differ by order, so every time is distinct.
                val distinct =
                    (first + second).mapIndexed { index, it -> it.copy(mark = it.mark.copy(updatedAtEpochMillis = index.toLong() + 1)) }
                val a = distinct.take(first.size)
                val b = distinct.drop(first.size)
                var oneWay = emptyList<NovelMarkRecord>()
                withBackup { backup ->
                    backup.merge(a.asSequence()).ok()
                    backup.merge(b.asSequence()).ok()
                    oneWay = backup.exported()
                }
                withBackup { backup ->
                    backup.merge(b.asSequence()).ok()
                    backup.merge(a.asSequence()).ok()

                    val timed = { marks: List<NovelMarkRecord> -> marks.map { it.mark.id to it.mark.updatedAtEpochMillis }.toSet() }
                    assertEquals(timed(oneWay), timed(backup.exported()), "seed $seed")
                }
            }
        }

    private fun randomMarks(random: Random): List<NovelMarkRecord> =
        List(random.nextInt(0, 25)) {
            val id = if (random.nextInt(12) == 0) "" else "m${random.nextInt(0, 18)}"
            record(
                id = id,
                series = SeriesRef("ext${random.nextInt(0, 2)}", "book${random.nextInt(0, 3)}"),
                updatedAt = random.nextLong(0, 40),
                note = if (random.nextBoolean()) "note ${random.nextInt(0, 99)}" else "",
            )
        }

    private companion object {
        const val ITERATIONS = 60
    }
}
