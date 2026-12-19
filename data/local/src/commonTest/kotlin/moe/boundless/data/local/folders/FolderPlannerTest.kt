package moe.boundless.data.local.folders

import moe.boundless.data.local.LocalMedium
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FolderPlannerTest {
    private fun file(
        path: String,
        size: Long = 10,
        mtime: Long = 100,
    ) = FolderEntry(path, size, mtime, isDir = false, ref = path)

    private fun plan(
        vararg entries: FolderEntry,
        existing: List<ExistingChapter> = emptyList(),
        incomplete: Set<String> = emptySet(),
        truncated: Boolean = false,
        skipped: Map<String, SkippedEntry> = emptyMap(),
        ignored: Set<String> = emptySet(),
        manual: Boolean = false,
        pictureBooks: Set<String> = emptySet(),
    ) = FolderPlanner.plan("f1", entries.toList(), existing, incomplete, truncated, skipped, ignored, manual, pictureBooks)

    @Test
    fun aBookAtTheTopIsItsOwnTitle() {
        val plan = plan(file("Solo.cbz"), file("Story_One.epub"))
        assertEquals(listOf("Solo", "Story One"), plan.series.map { it.title }.sorted())
        assertEquals(setOf(LocalMedium.Comics, LocalMedium.Novel), plan.series.map { it.medium }.toSet())
        assertEquals(2, plan.toAdd.size)
    }

    @Test
    fun aPictureEpubAtTheTopIsAComicTitleAndOtherEpubsStayNovels() {
        val plan = plan(file("Manga.epub"), file("Tale.epub"), pictureBooks = setOf("Manga.epub"))
        assertEquals(LocalMedium.Comics, plan.series.single { it.title == "Manga" }.medium)
        assertEquals(LocalMedium.Novel, plan.series.single { it.title == "Tale" }.medium)
    }

    @Test
    fun aPictureEpubInATopFolderJoinsTheComicsAndNoNovelsTitleIsMade() {
        val plan = plan(file("Series/ch1.cbz"), file("Series/Vol 2.epub"), pictureBooks = setOf("Series/Vol 2.epub"))
        val series = plan.series.single()
        assertEquals(LocalMedium.Comics, series.medium)
        assertEquals(listOf("Series/Vol 2.epub", "Series/ch1.cbz"), series.chapters.map { it.sourceKey }.sorted())
    }

    @Test
    fun aFolderOfPictureEpubsAloneIsOneComicTitle() {
        val plan =
            plan(file("Series/Vol 1.epub"), file("Series/Vol 2.epub"), pictureBooks = setOf("Series/Vol 1.epub", "Series/Vol 2.epub"))
        val series = plan.series.single()
        assertEquals("Series", series.title)
        assertEquals(LocalMedium.Comics, series.medium)
    }

    @Test
    fun aTopFolderIsATitleAndItsFilesAreChaptersInNaturalOrder() {
        val plan = plan(file("Series/ch10.cbz"), file("Series/ch2.cbz"), file("Series/ch1.cbz"))
        val series = plan.series.single()
        assertEquals("Series", series.title)
        assertEquals(listOf("Series/ch1.cbz", "Series/ch2.cbz", "Series/ch10.cbz"), series.chapters.map { it.sourceKey })
    }

    @Test
    fun aFolderOfPicturesIsOneChapterAndItsPagesAreInOrder() {
        val plan = plan(file("Series/Chapter 1/p2.jpg"), file("Series/Chapter 1/p1.jpg"), file("Series/Chapter 2/p1.jpg"))
        val chapters = plan.series.single().chapters
        assertEquals(listOf("Series/Chapter 1", "Series/Chapter 2"), chapters.map { it.sourceKey })
        assertTrue(chapters.all { it.isImageFolder })
        assertEquals(listOf("Series/Chapter 1/p1.jpg", "Series/Chapter 1/p2.jpg"), chapters.first().files.map { it.relPath })
    }

    @Test
    fun aCoverBesideTheChaptersIsTheSidecarNotAPage() {
        val plan = plan(file("Series/cover.jpg"), file("Series/ch1.cbz"))
        assertEquals(
            "Series/cover.jpg",
            plan.series
                .single()
                .sidecar
                ?.relPath,
        )
        assertEquals(
            1,
            plan.series
                .single()
                .chapters.size,
        )
    }

    @Test
    fun comicsAndNovelsInOneFolderAreTwoTitles() {
        val plan = plan(file("Mixed/a.cbz"), file("Mixed/b.epub"))
        assertEquals(setOf("Mixed", "Mixed (Novels)"), plan.series.map { it.title }.toSet())
    }

    @Test
    fun hiddenFilesNotesAndSystemFoldersAreIgnored() {
        val plan =
            plan(file(".hidden/a.cbz"), file("Series/Thumbs.db"), file("Series/__MACOSX/x.cbz"), file("README.md"), file("Series/ch1.cbz"))
        assertEquals(1, plan.series.size)
        assertEquals(
            listOf("Series/ch1.cbz"),
            plan.series
                .single()
                .chapters
                .map { it.sourceKey },
        )
    }

    @Test
    fun anIgnoredTitleIsNotPlannedAgain() {
        val id = FolderPlanner.seriesIdFor("f1", "Series", LocalMedium.Comics)
        val plan = plan(file("Series/ch1.cbz"), ignored = setOf(id))
        assertTrue(plan.series.isEmpty())
        assertTrue(plan.toAdd.isEmpty())
    }

    @Test
    fun theSameFileIsLeftAloneAndAChangedOneIsUpdated() {
        val entry = file("Series/ch1.cbz", size = 10, mtime = 100)
        val first = plan(entry)
        val chapter = first.toAdd.single()
        val same = ExistingChapter("c1", chapter.seriesId, chapter.sourceKey, chapter.fingerprint, missing = false)
        assertTrue(plan(entry, existing = listOf(same)).let { it.toAdd.isEmpty() && it.toUpdate.isEmpty() && it.toMarkMissing.isEmpty() })
        val changed = plan(file("Series/ch1.cbz", size = 11, mtime = 200), existing = listOf(same))
        assertEquals(1, changed.toUpdate.size)
        assertTrue(changed.toAdd.isEmpty())
    }

    @Test
    fun aFileThatIsGoneIsMarkedMissingAndComesBackRestored() {
        val here = plan(file("Series/ch1.cbz"), file("Series/ch2.cbz")).toAdd
        val existing = here.mapIndexed { i, c -> ExistingChapter("c$i", c.seriesId, c.sourceKey, c.fingerprint, false) }
        val gone = plan(file("Series/ch1.cbz"), existing = existing)
        assertEquals(listOf("Series/ch2.cbz"), gone.toMarkMissing.map { it.sourceKey })
        val back =
            plan(
                file("Series/ch1.cbz"),
                file("Series/ch2.cbz"),
                existing =
                    listOf(
                        existing[0],
                        ExistingChapter("c1", existing[1].seriesId, existing[1].sourceKey, existing[1].fingerprint, missing = true),
                    ),
            )
        assertEquals(listOf("c1"), back.toRestore.map { it.id })
        assertTrue(back.toMarkMissing.isEmpty())
    }

    @Test
    fun aRenamedFileKeepsItsChapterInsteadOfBecomingMissingAndNew() {
        val before = plan(file("Series/old.cbz", 10, 100)).toAdd.single()
        val existing = ExistingChapter("c1", before.seriesId, before.sourceKey, before.fingerprint, false)
        val after = plan(file("Series/new.cbz", 10, 100), existing = listOf(existing))
        assertEquals(1, after.toRekey.size)
        assertEquals(
            "Series/new.cbz",
            after.toRekey
                .single()
                .planned.sourceKey,
        )
        assertTrue(after.toAdd.isEmpty())
        assertTrue(after.toMarkMissing.isEmpty())
    }

    @Test
    fun anEmptyListingOfAFolderThatHadContentIsSuspectNotEverythingDeleted() {
        val existing = ExistingChapter("c1", "s", "Series/ch1.cbz", "10:100", false)
        val plan = plan(existing = listOf(existing))
        assertTrue(plan.listingSuspect)
        assertTrue(plan.toMarkMissing.isEmpty())
    }

    @Test
    fun aTruncatedListingOrAnUnlistedFolderProvesNothingAboutAbsence() {
        val existing = ExistingChapter("c1", "s", "Series/ch1.cbz", "10:100", false)
        assertTrue(plan(file("Other/a.cbz"), existing = listOf(existing), truncated = true).toMarkMissing.isEmpty())
        assertTrue(plan(file("Other/a.cbz"), existing = listOf(existing), incomplete = setOf("Series")).toMarkMissing.isEmpty())
        assertEquals(1, plan(file("Other/a.cbz"), existing = listOf(existing)).toMarkMissing.size)
    }

    @Test
    fun aFileThatFailedAtThisFingerprintIsNotTriedAgainUnlessAskedByHand() {
        val entry = file("Series/bad.cbz", 10, 100)
        val key = "Series/bad.cbz"
        val skipped = mapOf(key to SkippedEntry("10:100", "broken"))
        val auto = plan(entry, skipped = skipped)
        assertEquals(1, auto.skippedFailed.size)
        assertTrue(auto.toAdd.isEmpty())
        assertEquals(1, plan(entry, skipped = skipped, manual = true).toAdd.size)
        assertEquals(1, plan(file(key, 11, 100), skipped = skipped).toAdd.size)
    }

    @Test
    fun idsAreStableAndDifferByMediumAndTakenSet() {
        val comics = FolderPlanner.seriesIdFor("f1", "Series", LocalMedium.Comics)
        assertEquals(comics, FolderPlanner.seriesIdFor("f1", "Series", LocalMedium.Comics))
        assertNotEquals(comics, FolderPlanner.seriesIdFor("f1", "Series", LocalMedium.Novel))
        val first = FolderPlanner.chapterIdFor("a/b.cbz", emptySet())
        val second = FolderPlanner.chapterIdFor("a/b.cbz", setOf(first))
        assertEquals("$first-2", second)
        assertFalse(first.contains("-2"))
    }

    @Test
    fun aTitleWithNothingToReadHasNoSidecar() {
        assertNull(plan(file("Series/ch1.cbz")).series.single().sidecar)
    }
}
