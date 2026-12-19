package moe.boundless.data.library.backup.library

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.backup.BackupCategory
import moe.boundless.core.model.library.CategorySortMode
import moe.boundless.core.model.library.LibraryEntry
import moe.boundless.core.model.library.libraryKey
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The rooms a test of the library port is given: the port itself, a clock it can move and a way to let go. */
interface BackupHarness {
    val backup: LibraryBackup

    fun setNow(millis: Long)

    fun close()
}

/**
 * What every [LibraryBackup] does (backup design 6.3), asserted only through the contract: the real SQL port and the fake run
 * these same tests, so the fake cannot drift from the thing it stands for.
 */
abstract class LibraryBackupContract {
    protected abstract fun newHarness(): BackupHarness

    private lateinit var harness: BackupHarness
    protected val backup: LibraryBackup get() = harness.backup

    @BeforeTest
    fun open() {
        harness = newHarness()
        harness.setNow(NOW)
    }

    @AfterTest
    fun close() = harness.close()

    private suspend fun restore(
        categories: List<BackupCategory> = emptyList(),
        library: List<LibraryEntry> = emptyList(),
    ): LibraryMerge = backup.merge(categories, library.asSequence()).ok()

    private suspend fun shelfNames(): List<String> = backup.shelvesNow().map { it.category.name }

    private suspend fun titleOf(manga: String): LibraryEntry = backup.exported().single { it.series.mangaId == manga }

    // Shelves

    @Test
    fun `a shelf with the name of one here only maps its id and changes nothing`() =
        runTest {
            restore(listOf(shelf(uuid(1), "Reading", sortMode = CategorySortMode.Title, trackUpdates = false)))
            val before = backup.shelvesNow()

            val merge =
                restore(
                    listOf(shelf("old-id", "  reading ", 3, sortMode = CategorySortMode.DateAdded, showInLibrary = false)),
                    listOf(entry("a", shelves = setOf("old-id"))),
                )

            assertEquals(before, backup.shelvesNow())
            assertEquals(mapOf("old-id" to uuid(1)), merge.categoryRemap)
            assertEquals(0, merge.categoriesAdded)
            assertEquals(setOf(uuid(1)), titleOf("a").categoryIds)
        }

    @Test
    fun `a new shelf carries the options and the order of its file`() =
        runTest {
            restore(
                listOf(
                    shelf(
                        uuid(7),
                        "Reading",
                        manualOrder = listOf("ext:2", "ext:1"),
                        trackUpdates = false,
                        sortMode = CategorySortMode.ReadingProgress,
                        sortDescending = true,
                        showInLibrary = false,
                    ),
                ),
                listOf(entry("1", shelves = setOf(uuid(7))), entry("2", shelves = setOf(uuid(7)))),
            )

            val restored = backup.shelvesNow().single()

            assertEquals("Reading", restored.category.name)
            assertEquals(CategorySortMode.ReadingProgress, restored.category.sortMode)
            assertTrue(restored.category.sortDescending)
            assertTrue(!restored.category.showInLibrary)
            assertTrue(!restored.category.trackUpdates)
            assertEquals(listOf("ext:2", "ext:1"), restored.manualOrder)
        }

    @Test
    fun `a shelf with default options restores at the defaults`() =
        runTest {
            restore(listOf(shelf("x", "Legacy")))

            val restored = backup.shelvesNow().single().category

            assertEquals(CategorySortMode.LibraryDefault, restored.sortMode)
            assertTrue(restored.showInLibrary)
            assertTrue(restored.trackUpdates)
            assertTrue(!restored.sortDescending)
            assertEquals(emptyList(), backup.shelvesNow().single().manualOrder)
        }

    @Test
    fun `a shelf here keeps its own options and its own order`() =
        runTest {
            restore(
                listOf(shelf(uuid(1), "Reading", sortMode = CategorySortMode.Title, manualOrder = listOf("ext:1", "ext:2"))),
                listOf(entry("1", shelves = setOf(uuid(1))), entry("2", shelves = setOf(uuid(1)))),
            )

            restore(
                listOf(shelf("x", "reading", sortMode = CategorySortMode.DateAdded, manualOrder = listOf("ext:2", "ext:1"))),
                listOf(entry("1", shelves = setOf("x")), entry("2", shelves = setOf("x"))),
            )

            val kept = backup.shelvesNow().single()
            assertEquals(CategorySortMode.Title, kept.category.sortMode)
            assertEquals(listOf("ext:1", "ext:2"), kept.manualOrder)
        }

    @Test
    fun `a new shelf keeps the uuid of its file when nothing here has it`() =
        runTest {
            val merge = restore(listOf(shelf(uuid(42), "Action")))

            assertEquals(
                uuid(42),
                backup
                    .shelvesNow()
                    .single()
                    .category.id,
            )
            assertEquals(mapOf(uuid(42) to uuid(42)), merge.categoryRemap)
        }

    @Test
    fun `a new shelf with an id that is not a uuid gets a fresh uuid`() =
        runTest {
            val merge = restore(listOf(shelf("7", "Action"), shelf("not-a-uuid", "Drama")))

            val ids = backup.shelvesNow().map { it.category.id }
            assertTrue(ids.all(::isUuidShaped), ids.toString())
            assertEquals(2, ids.toSet().size)
            assertEquals(setOf("7", "not-a-uuid"), merge.categoryRemap.keys)
        }

    @Test
    fun `a new shelf whose uuid another shelf already has gets a fresh one`() =
        runTest {
            restore(listOf(shelf(uuid(1), "Action")))

            restore(listOf(shelf(uuid(1), "Drama")))

            val byName = backup.shelvesNow().associate { it.category.name to it.category.id }
            assertEquals(uuid(1), byName["Action"])
            assertNotEquals(uuid(1), byName["Drama"])
            assertTrue(isUuidShaped(byName.getValue("Drama")))
        }

    @Test
    fun `new shelves follow the shelves here in the order of the file sort order`() =
        runTest {
            restore(listOf(shelf(uuid(1), "A", 0), shelf(uuid(2), "B", 1)))

            restore(
                listOf(
                    shelf(uuid(3), "Z", 5),
                    shelf(uuid(4), "Y", 1),
                    shelf(uuid(5), "X", 1),
                    shelf(uuid(6), "a", 0),
                ),
            )

            val rail = backup.shelvesNow().map { it.category }
            assertEquals(listOf("A", "B", "Y", "X", "Z"), rail.map { it.name })
            assertEquals(listOf(0, 1, 2, 3, 4), rail.map { it.sortOrder })
        }

    @Test
    fun `a new shelf is made at the time of the restore`() =
        runTest {
            harness.setNow(9_000L)

            restore(listOf(shelf(uuid(1), "Action")))

            assertEquals(
                9_000L,
                backup
                    .shelvesNow()
                    .single()
                    .category.updatedAtEpochMillis,
            )
        }

    @Test
    fun `a name repeated in the file maps to the first shelf`() =
        runTest {
            val merge =
                restore(
                    listOf(
                        shelf(uuid(1), "Action", 0, sortMode = CategorySortMode.Title),
                        shelf(uuid(2), "ACTION ", 1, sortMode = CategorySortMode.DateAdded),
                    ),
                    listOf(entry("a", shelves = setOf(uuid(2)))),
                )

            val only = backup.shelvesNow().single().category
            assertEquals(uuid(1), only.id)
            assertEquals(CategorySortMode.Title, only.sortMode)
            assertEquals(mapOf(uuid(1) to uuid(1), uuid(2) to uuid(1)), merge.categoryRemap)
            assertEquals(1, merge.categoriesAdded)
            assertEquals(setOf(uuid(1)), titleOf("a").categoryIds)
        }

    @Test
    fun `a deleted shelf is dropped and its titles lose only that shelf`() =
        runTest {
            val merge =
                restore(
                    listOf(shelf(uuid(1), "Kept"), shelf(uuid(2), "Gone", deleted = true)),
                    listOf(entry("a", shelves = setOf(uuid(1), uuid(2)))),
                )

            assertEquals(listOf("Kept"), shelfNames())
            assertEquals(setOf(uuid(1)), titleOf("a").categoryIds)
            assertEquals(setOf(uuid(1)), merge.categoryRemap.keys)
        }

    @Test
    fun `a shelf without a name is unreadable and skipped`() =
        runTest {
            val merge = restore(listOf(shelf(uuid(1), "   "), shelf(uuid(2), "Fine")), listOf(entry("a", shelves = setOf(uuid(1)))))

            assertEquals(listOf("Fine"), shelfNames())
            assertEquals(1, merge.unreadable)
            assertEquals(emptySet(), titleOf("a").categoryIds)
        }

    @Test
    fun `a shelf the file never mentions is not a shelf of the title`() =
        runTest {
            restore(listOf(shelf(uuid(1), "Action")), listOf(entry("a", shelves = setOf(uuid(1), "unknown"))))

            assertEquals(setOf(uuid(1)), titleOf("a").categoryIds)
        }

    @Test
    fun `the order of a new shelf has its members only in the order of the list`() =
        runTest {
            restore(
                listOf(shelf(uuid(1), "Reading", manualOrder = listOf("ext:c", "ext:stranger", "ext:a", "ext:c", "ext:b", "nonsense"))),
                listOf(
                    entry("a", shelves = setOf(uuid(1))),
                    entry("b", shelves = setOf(uuid(1))),
                    entry("c", shelves = setOf(uuid(1))),
                    entry("d", shelves = setOf(uuid(1))),
                ),
            )

            assertEquals(listOf("ext:c", "ext:a", "ext:b"), backup.shelvesNow().single().manualOrder)
        }

    @Test
    fun `the order of a new shelf places a title that was here before`() =
        runTest {
            restore(library = listOf(entry("a"), entry("b")))

            restore(
                listOf(shelf(uuid(1), "Reading", manualOrder = listOf("ext:b", "ext:a"))),
                listOf(entry("a", shelves = setOf(uuid(1)))),
            )

            assertEquals(listOf("ext:a"), backup.shelvesNow().single().manualOrder)
            assertEquals(setOf(uuid(1)), titleOf("a").categoryIds)
            assertEquals(emptySet(), titleOf("b").categoryIds)
        }

    // Titles

    @Test
    fun `a missing title is inserted exactly as the file says`() =
        runTest {
            val file =
                entry(
                    "a",
                    shelves = setOf(uuid(1)),
                    added = 111L,
                    updated = 222L,
                    pinned = true,
                    medium = SourceMedium.Novel,
                    rating = ContentRating.Mature,
                    known = 42,
                    score = 8.5,
                    latest = 333L,
                    fresh = 3,
                    checked = 444L,
                )

            val merge = restore(listOf(shelf(uuid(1), "Action")), listOf(file))

            assertEquals(listOf(file), backup.exported())
            assertEquals(1, merge.titlesAdded)
        }

    @Test
    fun `the none of a file comes back as none`() =
        runTest {
            restore(library = listOf(entry("a")))

            val back = titleOf("a")

            assertNull(back.knownChapterCount)
            assertNull(back.trackerScore)
            assertNull(back.latestChapterAtEpochMillis)
            assertNull(back.lastCheckedAtEpochMillis)
            assertNull(back.medium)
            assertNull(back.contentRating)
        }

    @Test
    fun `a value a column cannot hold is stored as none`() =
        runTest {
            restore(library = listOf(entry("a", known = -5, score = -3.0, latest = -9L, fresh = -2, checked = -1L)))

            val back = titleOf("a")

            assertNull(back.knownChapterCount)
            assertNull(back.trackerScore)
            assertNull(back.latestChapterAtEpochMillis)
            assertNull(back.lastCheckedAtEpochMillis)
            assertEquals(0, back.newChapterCount)
        }

    @Test
    fun `a title here gains the shelves it lacks and never loses one`() =
        runTest {
            val mine = restore(listOf(shelf(uuid(1), "Mine")), listOf(entry("a", shelves = setOf(uuid(1)), title = "Local title")))
            assertEquals(1, mine.titlesAdded)

            val merge =
                restore(
                    listOf(shelf("theirs", "Theirs")),
                    listOf(entry("a", shelves = setOf("theirs"), title = "File title", added = 1L, pinned = true, known = 99)),
                )

            val back = titleOf("a")
            assertEquals(setOf(uuid(1), merge.categoryRemap.getValue("theirs")), back.categoryIds)
            assertEquals("Local title", back.title)
            assertEquals(100L, back.addedAtEpochMillis)
            assertTrue(!back.pinned)
            assertNull(back.knownChapterCount)
            assertEquals(1, merge.titlesUpdated)
            assertEquals(0, merge.titlesAdded)
        }

    @Test
    fun `a title that gains a shelf is updated at the time of the restore`() =
        runTest {
            restore(library = listOf(entry("a", updated = 200L)))
            harness.setNow(7_000L)

            restore(listOf(shelf(uuid(1), "New")), listOf(entry("a", shelves = setOf(uuid(1)))))

            assertEquals(7_000L, titleOf("a").updatedAtEpochMillis)
        }

    @Test
    fun `a title that gains nothing keeps its update time`() =
        runTest {
            restore(listOf(shelf(uuid(1), "Action")), listOf(entry("a", shelves = setOf(uuid(1)), updated = 200L)))
            harness.setNow(7_000L)

            val merge = restore(listOf(shelf("again", "action")), listOf(entry("a", shelves = setOf("again")), entry("b")))

            assertEquals(200L, titleOf("a").updatedAtEpochMillis)
            assertEquals(1, merge.titlesUnchanged)
            assertEquals(1, merge.titlesAdded)
        }

    @Test
    fun `a title repeated in the file behaves as one that is here`() =
        runTest {
            val merge =
                restore(
                    listOf(shelf(uuid(1), "One"), shelf(uuid(2), "Two")),
                    listOf(
                        entry("a", shelves = setOf(uuid(1)), title = "First"),
                        entry("a", shelves = setOf(uuid(1), uuid(2)), title = "Second"),
                        entry("a", shelves = setOf(uuid(2)), title = "Third"),
                    ),
                )

            val back = backup.exported().single()
            assertEquals("First", back.title)
            assertEquals(setOf(uuid(1), uuid(2)), back.categoryIds)
            assertEquals(1, merge.titlesAdded)
            assertEquals(1, merge.titlesUpdated)
            assertEquals(1, merge.titlesUnchanged)
        }

    @Test
    fun `a title with no id is unreadable and skipped`() =
        runTest {
            val merge = restore(library = listOf(entry("a"), entry(""), entry("b", source = "")))

            assertEquals(listOf("a"), backup.exported().map { it.series.mangaId })
            assertEquals(2, merge.unreadable)
            assertEquals(1, merge.titlesAdded)
        }

    @Test
    fun `a manga id with a colon is one title`() =
        runTest {
            restore(library = listOf(entry("series:42"), entry("series"), entry("42", source = "ext2")))

            assertEquals(
                listOf(SeriesRef("ext", "series"), SeriesRef("ext", "series:42"), SeriesRef("ext2", "42")),
                backup.exported().map { it.series },
            )
        }

    @Test
    fun `the titles of an imported file land on their shelf and a second import adds nothing`() =
        runTest {
            val shelves = listOf(shelf("1", "Isekai"))
            val library = listOf(entry("roleplayer", shelves = setOf("1"), known = 3), entry("other"))

            val first = restore(shelves, library)

            val made =
                backup
                    .shelvesNow()
                    .single()
                    .category.id
            assertEquals(2, first.titlesAdded)
            assertEquals(1, first.categoriesAdded)
            assertEquals(setOf(made), titleOf("roleplayer").categoryIds)
            assertEquals(emptySet(), titleOf("other").categoryIds)
            assertEquals(3, titleOf("roleplayer").knownChapterCount)
            val second = restore(shelves, library)
            assertEquals(0, second.titlesAdded)
            assertEquals(0, second.categoriesAdded)
            assertEquals(2, backup.exported().size)
        }

    // Merge as a whole

    @Test
    fun `a merge twice is a merge once`() =
        runTest {
            val shelves = listOf(shelf("s1", "One", 0, manualOrder = listOf("ext:2", "ext:1")), shelf(uuid(2), "Two", 1))
            val library = (1..5).map { entry(it.toString(), shelves = if (it % 2 == 0) setOf("s1", uuid(2)) else setOf("s1")) }
            restore(shelves, library)
            val once = backup.exported()
            val onceShelves = backup.shelvesNow()

            harness.setNow(NOW + 1)
            val again = restore(shelves, library)

            assertEquals(once, backup.exported())
            assertEquals(onceShelves, backup.shelvesNow())
            assertEquals(0, again.titlesAdded + again.titlesUpdated + again.categoriesAdded)
            assertEquals(5, again.titlesUnchanged)
        }

    @Test
    fun `an empty file changes nothing`() =
        runTest {
            val merge = restore()

            assertEquals(LibraryMerge(0, 0, 0, 0, 0, emptyMap()), merge)
            assertEquals(emptyList(), backup.exported())
            assertEquals(emptyList(), backup.shelvesNow())
        }

    @Test
    fun `progress is reported every five hundred records and once at the end`() =
        runTest {
            val seen = mutableListOf<Int>()

            backup.merge(emptyList(), (1..1_200).asSequence().map { entry(it.toString()) }, { seen += it }).ok()

            assertEquals(listOf(500, 1_000, 1_200), seen)
        }

    @Test
    fun `progress at an exact multiple is reported once`() =
        runTest {
            val seen = mutableListOf<Int>()

            backup.merge(emptyList(), (1..1_000).asSequence().map { entry(it.toString()) }, { seen += it }).ok()

            assertEquals(listOf(500, 1_000), seen)
        }

    @Test
    fun `a stop asked for rolls the whole merge back`() =
        runTest {
            restore(listOf(shelf(uuid(1), "Before")), listOf(entry("kept")))
            val before = backup.exported()
            val beforeShelves = backup.shelvesNow()
            var cancelled = false
            val library =
                (1..1_500).asSequence().map {
                    if (it == 600) cancelled = true
                    entry("n$it", shelves = setOf("s"))
                }

            assertFailsWith<CancellationException> {
                backup.merge(listOf(shelf("s", "Made")), library, isActive = { !cancelled })
            }

            assertEquals(before, backup.exported())
            assertEquals(beforeShelves, backup.shelvesNow())
        }

    @Test
    fun `a cancelled caller rolls the whole merge back`() =
        runTest {
            lateinit var running: Job
            var finished = false
            val library =
                (1..1_500).asSequence().map {
                    if (it == 600) running.cancel()
                    entry("n$it")
                }
            running =
                launch(Dispatchers.Default, start = CoroutineStart.LAZY) {
                    backup.merge(listOf(shelf("s", "Made")), library)
                    finished = true
                }
            running.start()

            running.join()

            assertTrue(running.isCancelled)
            assertTrue(!finished)
            assertEquals(emptyList(), backup.exported())
            assertEquals(emptyList(), backup.shelvesNow())
        }

    // Preview

    @Test
    fun `a preview counts what a merge then reports and writes nothing`() =
        runTest {
            restore(listOf(shelf(uuid(1), "Mine")), listOf(entry("a", shelves = setOf(uuid(1))), entry("b")))
            val shelves = listOf(shelf("x", "mine"), shelf("y", "Fresh"), shelf("z", " "))
            val library =
                listOf(
                    entry("a", shelves = setOf("x")),
                    entry("b", shelves = setOf("x", "y")),
                    entry("c", shelves = setOf("y")),
                    entry("c", shelves = setOf("x")),
                    entry(""),
                )
            val before = backup.exported()

            val preview = backup.preview(shelves, library.asSequence()).ok()

            assertEquals(before, backup.exported())
            assertEquals(1, backup.shelvesNow().size)
            val merge = backup.merge(shelves, library.asSequence()).ok()
            assertEquals(merge.asPreview(), preview)
            assertEquals(1, preview.toAdd)
            assertEquals(2, preview.toUpdate)
            assertEquals(1, preview.unchanged)
            assertEquals(2, preview.unreadable)
            assertEquals(1, preview.secondaryToAdd)
        }

    @Test
    fun `a preview after a merge has nothing left to add`() =
        runTest {
            val shelves = listOf(shelf("x", "One"), shelf("y", "Two"))
            val library = listOf(entry("a", shelves = setOf("x")), entry("b", shelves = setOf("x", "y")), entry("c"))
            restore(shelves, library)

            val preview = backup.preview(shelves, library.asSequence()).ok()

            assertTrue(!preview.hasChanges)
            assertEquals(3, preview.unchanged)
        }

    @Test
    fun `a preview of a file for an empty library adds everything`() =
        runTest {
            val preview =
                backup
                    .preview(listOf(shelf("x", "One")), sequenceOf(entry("a", shelves = setOf("x")), entry("b")))
                    .ok()

            assertEquals(2, preview.toAdd)
            assertEquals(1, preview.secondaryToAdd)
            assertTrue(preview.hasChanges)
        }

    // Export

    @Test
    fun `an empty library exports no page and no shelf`() =
        runTest {
            assertEquals(emptyList(), backup.exportedPages())
            assertEquals(emptyList(), backup.shelvesNow())
            assertEquals(LibraryBackupCounts(0, 0), backup.counts())
        }

    @Test
    fun `an export is pages of five hundred in key order each with its shelves`() =
        runTest {
            val library = (0 until 1_201).map { entry("m%04d".format(it), source = if (it % 2 == 0) "a" else "b", shelves = setOf("s")) }
            restore(listOf(shelf("s", "Only")), library)

            val pages = backup.exportedPages()

            assertEquals(listOf(500, 500, 201), pages.map { it.size })
            val keys = pages.flatten().map { libraryKey(it.series) }
            assertEquals(1_201, keys.toSet().size)
            assertEquals(pages.flatten().sortedWith(compareBy({ it.series.sourceId }, { it.series.mangaId })), pages.flatten())
            assertTrue(pages.flatten().all { it.categoryIds.size == 1 })
            assertEquals(LibraryBackupCounts(titles = 1_201, categories = 1), backup.counts())
        }

    @Test
    fun `an export restored into an empty library exports the same again`() =
        runTest {
            val shelves = listOf(shelf("s1", "One", 0, manualOrder = listOf("ext:3", "ext:1")), shelf("s2", "Two", 1))
            val library =
                (1..40).map {
                    entry(
                        it.toString(),
                        shelves =
                            buildSet {
                                if (it % 3 == 0 || it == 1) add("s1")
                                if (it % 5 == 0) add("s2")
                            },
                        medium = if (it % 2 == 0) SourceMedium.Comics else null,
                        known = it,
                        score = if (it % 4 == 0) it / 4.0 else null,
                    )
                }
            restore(shelves, library)
            val entries = backup.exported()
            val rail = backup.shelvesNow()

            val other = newHarness()
            try {
                other.backup.merge(rail, entries.asSequence()).ok()

                assertEquals(entries, other.backup.exported())
                assertEquals(
                    rail.map { it.category.name to it.manualOrder },
                    other.backup.shelvesNow().map {
                        it.category.name to
                            it.manualOrder
                    },
                )
                assertEquals(rail.map { it.category.id }, other.backup.shelvesNow().map { it.category.id })
            } finally {
                other.close()
            }
        }

    // Medium

    @Test
    fun `the medium fills titles that have none and leaves the others`() =
        runTest {
            restore(
                library =
                    listOf(
                        entry("a"),
                        entry("b", medium = SourceMedium.Comics),
                        entry("c", source = "other"),
                        entry("d", source = "other"),
                        entry("e", source = "third"),
                    ),
            )

            val filled =
                backup
                    .fillMedium(
                        mapOf(
                            "ext:a" to SourceMedium.Novel,
                            "ext:b" to SourceMedium.Novel,
                            "other" to SourceMedium.Both,
                            "other:c" to SourceMedium.Novel,
                            "missing:x" to SourceMedium.Novel,
                            "nosuch" to SourceMedium.Novel,
                        ),
                    ).ok()

            val byManga = backup.exported().associate { it.series.mangaId to it.medium }
            assertEquals(
                mapOf(
                    "a" to SourceMedium.Novel,
                    "b" to SourceMedium.Comics,
                    "c" to SourceMedium.Novel,
                    "d" to SourceMedium.Both,
                    "e" to null,
                ),
                byManga,
            )
            assertEquals(3, filled)
        }

    @Test
    fun `filling the medium does not move the update time`() =
        runTest {
            restore(library = listOf(entry("a", updated = 200L)))
            harness.setNow(9_000L)

            backup.fillMedium(mapOf("ext:a" to SourceMedium.Novel)).ok()

            assertEquals(200L, titleOf("a").updatedAtEpochMillis)
        }

    @Test
    fun `filling nothing fills nothing`() =
        runTest {
            assertEquals(0, backup.fillMedium(emptyMap()).ok())
        }

    protected companion object {
        const val NOW: Long = 5_000L
    }
}
