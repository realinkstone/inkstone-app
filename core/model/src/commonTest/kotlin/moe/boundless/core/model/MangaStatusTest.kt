package moe.boundless.core.model

import kotlin.test.Test
import kotlin.test.assertEquals

class MangaStatusTest {
    @Test
    fun `the common spellings are read`() {
        assertEquals(MangaStatus.Ongoing, parseMangaStatus("Ongoing"))
        assertEquals(MangaStatus.Completed, parseMangaStatus("completed"))
        assertEquals(MangaStatus.Completed, parseMangaStatus("Complete"))
        assertEquals(MangaStatus.Completed, parseMangaStatus("FINISHED"))
        assertEquals(MangaStatus.Hiatus, parseMangaStatus("On Hiatus"))
        assertEquals(MangaStatus.Cancelled, parseMangaStatus("Canceled"))
        assertEquals(MangaStatus.Cancelled, parseMangaStatus("dropped"))
    }

    @Test
    fun `an unknown or missing status is unknown`() {
        assertEquals(MangaStatus.Unknown, parseMangaStatus(null))
        assertEquals(MangaStatus.Unknown, parseMangaStatus(""))
        assertEquals(MangaStatus.Unknown, parseMangaStatus("Releasing"))
    }

    @Test
    fun `a bare completed flag marks a title completed`() {
        assertEquals(MangaStatus.Completed, parseMangaStatus(null, fallbackCompleted = true))
        assertEquals(MangaStatus.Completed, parseMangaStatus("Releasing", fallbackCompleted = true))
    }

    @Test
    fun `the status text wins over the flag`() {
        assertEquals(MangaStatus.Hiatus, parseMangaStatus("Hiatus", fallbackCompleted = true))
        assertEquals(MangaStatus.Ongoing, parseMangaStatus("Ongoing", fallbackCompleted = true))
    }

    private val now = 1_800_000_000_000L
    private val day = 24L * 60 * 60 * 1000

    @Test
    fun `a tracker that says hiatus overrides a source that says ongoing or nothing`() {
        assertEquals(MangaStatus.Hiatus, effectiveStatus(MangaStatus.Ongoing, MangaStatus.Hiatus, now - 90 * day, now))
        assertEquals(MangaStatus.Hiatus, effectiveStatus(MangaStatus.Unknown, MangaStatus.Hiatus, null, now))
        assertEquals(MangaStatus.Cancelled, effectiveStatus(MangaStatus.Ongoing, MangaStatus.Cancelled, null, now))
    }

    @Test
    fun `a chapter from the last weeks means the tracker is behind and the source stands`() {
        assertEquals(MangaStatus.Ongoing, effectiveStatus(MangaStatus.Ongoing, MangaStatus.Hiatus, now - 10 * day, now))
        assertEquals(MangaStatus.Unknown, effectiveStatus(MangaStatus.Unknown, MangaStatus.Hiatus, now - 10 * day, now))
    }

    @Test
    fun `a source that says completed or cancelled is final`() {
        assertEquals(MangaStatus.Completed, effectiveStatus(MangaStatus.Completed, MangaStatus.Hiatus, null, now))
        assertEquals(MangaStatus.Cancelled, effectiveStatus(MangaStatus.Cancelled, MangaStatus.Ongoing, null, now))
    }

    @Test
    fun `an unknown status takes the tracker's word and a tracker that knows nothing changes nothing`() {
        assertEquals(MangaStatus.Completed, effectiveStatus(MangaStatus.Unknown, MangaStatus.Completed))
        assertEquals(MangaStatus.Ongoing, effectiveStatus(MangaStatus.Unknown, MangaStatus.Ongoing))
        assertEquals(MangaStatus.Ongoing, effectiveStatus(MangaStatus.Ongoing, MangaStatus.Unknown))
        assertEquals(MangaStatus.Ongoing, effectiveStatus(MangaStatus.Ongoing, MangaStatus.Completed))
    }

    @Test
    fun `with no tracker answer the library shows the source word`() {
        assertEquals(MangaStatus.Ongoing, libraryStatus(MangaStatus.Ongoing, MangaStatus.Unknown, now, now))
        assertEquals(MangaStatus.Ongoing, libraryStatus(MangaStatus.Ongoing, MangaStatus.Hiatus, now - 90 * day, null))
    }

    @Test
    fun `the library takes a stalled tracker word when no chapter is near the answer`() {
        assertEquals(MangaStatus.Hiatus, libraryStatus(MangaStatus.Ongoing, MangaStatus.Hiatus, now - 90 * day, now))
        assertEquals(MangaStatus.Hiatus, libraryStatus(MangaStatus.Ongoing, MangaStatus.Hiatus, 0L, now))
        assertEquals(MangaStatus.Cancelled, libraryStatus(MangaStatus.Hiatus, MangaStatus.Cancelled, now - 90 * day, now))
    }

    @Test
    fun `a chapter in the weeks before the answer keeps the source word in the library`() {
        assertEquals(MangaStatus.Ongoing, libraryStatus(MangaStatus.Ongoing, MangaStatus.Hiatus, now - 10 * day, now))
    }

    @Test
    fun `a chapter after the answer keeps the source word however old the answer is`() {
        assertEquals(MangaStatus.Ongoing, libraryStatus(MangaStatus.Ongoing, MangaStatus.Hiatus, now, now - 200 * day))
    }

    @Test
    fun `the library status is the word the series page shows when the tracker answered`() {
        for (source in MangaStatus.entries) {
            for (tracker in MangaStatus.entries) {
                for (latest in listOf(0L, now - 90 * day, now - 10 * day)) {
                    val page = effectiveStatus(source, tracker, latest.takeIf { it > 0L }, now)
                    assertEquals(page, libraryStatus(source, tracker, latest, now), "$source $tracker $latest")
                }
            }
        }
    }
}
