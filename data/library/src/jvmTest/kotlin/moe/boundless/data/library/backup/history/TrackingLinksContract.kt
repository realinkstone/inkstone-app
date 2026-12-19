package moe.boundless.data.library.backup.history

import app.cash.turbine.test
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.backup.SectionPreview
import moe.boundless.core.model.backup.TrackerNames
import moe.boundless.core.model.backup.TrackingLink
import moe.boundless.core.testing.InMemoryErrorLog
import moe.boundless.data.library.FixedClock
import moe.boundless.data.library.LibraryDb
import moe.boundless.data.testing.FakeTrackingLinks
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

internal fun link(
    manga: String,
    tracker: String = TrackerNames.ANILIST,
    media: String = "100",
    source: String = "ext",
): TrackingLink = TrackingLink(SeriesRef(source, manga), tracker, media)

/** The port the contract is written against, over a fresh state. */
internal interface LinksHarness {
    val links: TrackingLinks

    fun close()
}

internal class SqlLinksHarness : LinksHarness {
    val db = LibraryDb()
    val clock = FixedClock(5_000L)
    val log = InMemoryErrorLog()
    private val dispatchers =
        object : DispatcherProvider {
            override val io = Dispatchers.Default
            override val default = Dispatchers.Default
            override val main = Dispatchers.Default
        }
    override val links: TrackingLinks = SqlTrackingLinks(db.database, dispatchers, log, clock)

    override fun close() = db.close()
}

internal class FakeLinksHarness : LinksHarness {
    override val links: TrackingLinks = FakeTrackingLinks()

    override fun close() = Unit
}

internal suspend fun TrackingLinks.exported(): List<TrackingLink> =
    export().toList().flatMap {
        assertIs<Outcome.Success<List<TrackingLink>>>(it).value
    }

/** What every `TrackingLinks` does, run against the SQL port and the fake (backup design 6.3). */
abstract class TrackingLinksContract {
    internal abstract fun newHarness(): LinksHarness

    private suspend fun <T> withLinks(block: suspend (TrackingLinks) -> T): T {
        val harness = newHarness()
        try {
            return block(harness.links)
        } finally {
            harness.close()
        }
    }

    @Test
    fun `a missing link is inserted and counted`() =
        runTest {
            withLinks { links ->
                val merge = links.merge(sequenceOf(link("a"), link("a", TrackerNames.MAL, "7"), link("b"))).ok()

                assertEquals(TrackingMerge(added = 3, kept = 0, unreadable = 0), merge)
                assertEquals(listOf("anilist", "mal"), links.forTitle(SeriesRef("ext", "a")).ok().map { it.tracker })
            }
        }

    @Test
    fun `a present link is kept even when the file names another media id`() =
        runTest {
            withLinks { links ->
                links.merge(sequenceOf(link("a", media = "first"))).ok()

                val merge = links.merge(sequenceOf(link("a", media = "second"))).ok()

                assertEquals(TrackingMerge(added = 0, kept = 1, unreadable = 0), merge)
                assertEquals(
                    "first",
                    links
                        .forTitle(SeriesRef("ext", "a"))
                        .ok()
                        .single()
                        .trackerMediaId,
                )
            }
        }

    @Test
    fun `a link repeated in the file behaves as present and the first one wins`() =
        runTest {
            withLinks { links ->
                val merge = links.merge(sequenceOf(link("a", media = "one"), link("a", media = "two"))).ok()

                assertEquals(TrackingMerge(added = 1, kept = 1, unreadable = 0), merge)
                assertEquals("one", links.exported().single().trackerMediaId)
            }
        }

    @Test
    fun `an unknown tracker name and an empty id are counted unreadable and skipped`() =
        runTest {
            withLinks { links ->
                val merge =
                    links
                        .merge(
                            sequenceOf(
                                link("a", tracker = "myanimelist"),
                                link("b", media = ""),
                                link("", tracker = TrackerNames.KITSU),
                                link("c", source = ""),
                                link("ok", tracker = TrackerNames.MANGABAKA),
                            ),
                        ).ok()

                assertEquals(TrackingMerge(added = 1, kept = 0, unreadable = 4), merge)
                assertEquals(listOf(link("ok", TrackerNames.MANGABAKA)), links.exported())
            }
        }

    @Test
    fun `every tracker name the files use is stored`() =
        runTest {
            withLinks { links ->
                val merge = links.merge(TrackerNames.all.map { link("a", it) }.asSequence()).ok()

                assertEquals(TrackerNames.all.size, merge.added)
            }
        }

    @Test
    fun `the linked titles list each title once`() =
        runTest {
            withLinks { links ->
                links.merge(sequenceOf(link("a"), link("a", TrackerNames.MAL), link("b", source = "other"))).ok()

                assertEquals(setOf(SeriesRef("ext", "a"), SeriesRef("other", "b")), links.linkedTitles().ok())
            }
        }

    @Test
    fun `export lists links in key order in pages of five hundred`() =
        runTest {
            withLinks { links ->
                val all = List(1_200) { link("m${it.toString().padStart(4, '0')}") }
                links.merge(all.shuffled(Random(1)).asSequence()).ok()

                val pages = links.export().toList().map { assertIs<Outcome.Success<List<TrackingLink>>>(it).value }

                assertEquals(listOf(500, 500, 200), pages.map { it.size })
                assertEquals(all, pages.flatten())
                assertEquals(1_200, links.count())
            }
        }

    @Test
    fun `an empty state exports nothing`() =
        runTest {
            withLinks { links ->
                assertEquals(emptyList(), links.export().toList())
                assertEquals(0, links.count())
                assertEquals(emptySet(), links.linkedTitles().ok())
            }
        }

    @Test
    fun `an export merged into a fresh state is the same state`() =
        runTest {
            withLinks { source ->
                source.merge(sequenceOf(link("a"), link("a", TrackerNames.KITSU, "9"), link("b", source = "x"))).ok()
                val exported = source.exported()

                withLinks { target ->
                    target.merge(exported.asSequence()).ok()

                    assertEquals(exported, target.exported())
                }
            }
        }

    @Test
    fun `the preview counts what the merge then reports and writes nothing`() =
        runTest {
            withLinks { links ->
                links.merge(sequenceOf(link("a"))).ok()
                val file = listOf(link("a", media = "x"), link("b"), link("b", media = "y"), link("c", tracker = "nope"))
                val before = links.exported()

                val preview = links.preview(file.asSequence()).ok()

                assertEquals(before, links.exported())
                assertEquals(SectionPreview(toAdd = 1, unchanged = 2, unreadable = 1), preview)
                assertEquals(links.merge(file.asSequence()).ok().asPreview(), preview)
                assertTrue(!links.preview(file.asSequence()).ok().hasChanges)
            }
        }

    @Test
    fun `a merge reports progress at the checkpoints and once at the end`() =
        runTest {
            withLinks { links ->
                val seen = ArrayList<Int>()

                links.merge(List(1_200) { link("m$it") }.asSequence(), onProgress = { seen += it }).ok()

                assertEquals(listOf(500, 1_000, 1_200), seen)
            }
        }

    @Test
    fun `a merge that is told to stop changes nothing`() =
        runTest {
            withLinks { links ->
                links.merge(sequenceOf(link("keep"))).ok()
                var asked = 0

                assertFailsWith<CancellationException> {
                    links.merge(List(1_200) { link("m$it") }.asSequence(), isActive = { ++asked < 3 })
                }

                assertEquals(listOf(link("keep")), links.exported())
            }
        }

    @Test
    fun `observing gives the links now and again after a merge`() =
        runTest {
            withLinks { links ->
                links.merge(sequenceOf(link("a"))).ok()

                links.observe().test {
                    assertEquals(listOf(link("a")), awaitItem())
                    links.merge(sequenceOf(link("b"))).ok()
                    assertEquals(listOf(link("a"), link("b")), awaitItem())
                    cancelAndIgnoreRemainingEvents()
                }
            }
        }

    @Test
    fun `random files restored twice equal once and the preview matches the merge`() =
        runTest {
            for (seed in 0 until ITERATIONS) {
                val context = "seed $seed"
                val random = Random(seed)
                val base = randomLinks(random)
                val file = randomLinks(random)
                withLinks { links ->
                    links.merge(base.asSequence()).ok()
                    val before = links.exported()
                    val preview = links.preview(file.asSequence()).ok()
                    assertEquals(before, links.exported(), context)

                    val merge = links.merge(file.asSequence()).ok()
                    val once = links.exported()

                    assertEquals(merge.asPreview(), preview, context)
                    assertEquals(file.size, merge.added + merge.kept + merge.unreadable, context)
                    assertTrue(!links.preview(file.asSequence()).ok().hasChanges, context)
                    assertEquals(0, links.merge(file.asSequence()).ok().added, context)
                    assertEquals(once, links.exported(), context)
                    assertTrue(before.all { it in once }, context)
                }
            }
        }

    private fun randomLinks(random: Random): List<TrackingLink> =
        List(random.nextInt(0, MAX_LINKS)) {
            link(
                manga = "m${random.nextInt(MANGA)}",
                tracker = if (random.nextInt(UNKNOWN_ONE_IN) == 0) "unknown" else TrackerNames.all[random.nextInt(2)],
                media = "id${random.nextInt(MEDIA)}",
                source = "ext${random.nextInt(2)}",
            )
        }

    private companion object {
        const val ITERATIONS = 200
        const val MAX_LINKS = 14
        const val MANGA = 4
        const val MEDIA = 3
        const val UNKNOWN_ONE_IN = 9
    }
}

class SqlTrackingLinksContractTest : TrackingLinksContract() {
    override fun newHarness(): LinksHarness = SqlLinksHarness()
}
