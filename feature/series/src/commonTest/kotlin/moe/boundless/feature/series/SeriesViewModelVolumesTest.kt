package moe.boundless.feature.series

import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceChapter
import moe.boundless.data.library.ReadOrigin
import moe.boundless.data.testing.FakeSourceClient
import moe.boundless.data.testing.testChapter
import moe.boundless.data.testing.testManga
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The Chapters and Volumes switch of a title whose source lists a volumes edition as a series of its own. */
class SeriesViewModelVolumesTest {
    private val volumesId = "$MANGA_ID~volumes"
    private val volumesRef = SeriesRef(SOURCE_ID, volumesId)
    private val withVolumes = testManga(mangaId = MANGA_ID, title = "A Series", volumesId = volumesId)
    private val volumes: List<SourceChapter> =
        List(
            3,
        ) {
            testChapter(
                id = "v${it + 1}",
                name = "Volume ${it + 1}",
                number = (it + 1).toDouble(),
                scanlator = "${(it + 1) * 9} chapters",
            )
        }

    private fun FakeSourceClient.serveVolumes(list: () -> Outcome<List<SourceChapter>> = { Outcome.Success(volumes) }) {
        val chapters = chaptersHandler
        chaptersHandler = { id -> if (id == volumesId) list() else chapters(id) }
    }

    @Test
    fun `a title with no volumes shows no switch`() =
        runSeriesTest {
            assertNull(state.volumes)
        }

    @Test
    fun `a title with volumes offers the switch on Chapters and loads nothing until Volumes is chosen`() =
        runSeriesTest(details = withVolumes, prepare = { serveVolumes() }) {
            val offered = assertNotNull(state.volumes)
            assertFalse(offered.isShowing)
            assertTrue(offered.rows.isEmpty())
            assertFalse(fake.chaptersCalls.contains(volumesId))
        }

    @Test
    fun `choosing Volumes loads the volumes in the order of the chapter list and leaves the chapters alone`() =
        runSeriesTest(details = withVolumes, prepare = { serveVolumes() }) {
            val chaptersBefore = state.chapters

            send(SeriesEvent.SetShowVolumes(true))

            val shown = assertNotNull(state.volumes)
            assertTrue(shown.isShowing)
            assertEquals(3, shown.total)
            assertEquals(listOf("v3", "v2", "v1"), shown.rows.map { it.id })
            assertEquals("Volume 3", shown.rows.first().title)
            assertEquals("27 chapters", shown.rows.first().scanlator)
            assertEquals(chaptersBefore, state.chapters)
        }

    @Test
    fun `going back to Chapters keeps the loaded volumes`() =
        runSeriesTest(details = withVolumes, prepare = { serveVolumes() }) {
            send(SeriesEvent.SetShowVolumes(true))
            val loads = fake.chaptersCalls.count { it == volumesId }

            send(SeriesEvent.SetShowVolumes(false))
            send(SeriesEvent.SetShowVolumes(true))

            assertFalse(assertNotNull(state.volumes).rows.isEmpty())
            assertEquals(loads, fake.chaptersCalls.count { it == volumesId })
        }

    @Test
    fun `a volume reads under the volumes' own id and the open request carries it`() =
        runSeriesTest(details = withVolumes, prepare = { serveVolumes() }) {
            send(SeriesEvent.SetShowVolumes(true))

            send(SeriesEvent.OpenVolume("v2"))

            val request = assertNotNull(state.navRequest)
            assertEquals(SeriesDestination.OpenChapter(ChapterRef(volumesRef, "v2")), request.destination)
        }

    @Test
    fun `a volume the list does not hold opens nothing`() =
        runSeriesTest(details = withVolumes, prepare = { serveVolumes() }) {
            send(SeriesEvent.SetShowVolumes(true))

            send(SeriesEvent.OpenVolume("v9"))

            assertNull(state.navRequest)
        }

    @Test
    fun `the read marks of a volume come from the volumes' series and not the chapters`() =
        runSeriesTest(details = withVolumes, prepare = { serveVolumes() }) {
            readMarks.markRead(volumesRef, listOf("v1"), ReadOrigin.Manual)
            readMarks.markRead(SERIES, listOf("c1"), ReadOrigin.Manual)
            send(SeriesEvent.SetShowVolumes(true))

            assertEquals(listOf(false, false, true), state.volumes?.rows?.map { it.isRead })
            assertTrue(
                state.chapters.rows
                    .first { it.id == "c1" }
                    .isRead,
            )
        }

    @Test
    fun `volumes that fail to load say so and load again on retry`() =
        runSeriesTest(details = withVolumes) {
            var failing = true
            fake.serveVolumes { if (failing) Outcome.Failure(AppError.Network("offline")) else Outcome.Success(volumes) }

            send(SeriesEvent.SetShowVolumes(true))
            assertTrue(assertNotNull(state.volumes).failed)

            failing = false
            send(SeriesEvent.RetryVolumes)

            assertFalse(assertNotNull(state.volumes).failed)
            assertEquals(3, state.volumes?.rows?.size)
        }

    @Test
    fun `a pull to refresh over the volumes loads them again`() =
        runSeriesTest(details = withVolumes, prepare = { serveVolumes() }) {
            send(SeriesEvent.SetShowVolumes(true))
            val loads = fake.chaptersCalls.count { it == volumesId }

            send(SeriesEvent.Refresh)

            assertEquals(loads + 1, fake.chaptersCalls.count { it == volumesId })
        }

    @Test
    fun `a title that loses its volumes drops back to the chapters`() =
        runSeriesTest(details = withVolumes, prepare = { serveVolumes() }) {
            send(SeriesEvent.SetShowVolumes(true))
            fake.detailsHandler = { Outcome.Success(testManga(mangaId = MANGA_ID, title = "A Series")) }

            send(SeriesEvent.Refresh)

            assertNull(state.volumes)
        }
}
