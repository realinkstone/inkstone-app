package moe.boundless.core.model.tracking

import moe.boundless.core.model.backup.TrackerNames
import moe.boundless.core.model.navigation.AppLink
import moe.boundless.core.model.navigation.AppLinkParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HardcoverModelTest {
    @Test
    fun `Hardcover has a stored name the backup and the server know`() {
        assertEquals("hardcover", TrackerId.Hardcover.storedName)
        assertEquals(TrackerId.Hardcover, TrackerId.of("hardcover"))
        assertTrue(TrackerNames.isKnown("hardcover"))
        assertTrue(TrackerId.entries.all { it.storedName in TrackerNames.all })
    }

    @Test
    fun `Hardcover holds five statuses and no rereading`() {
        assertEquals(
            listOf(
                LocalTrackStatus.Reading,
                LocalTrackStatus.Completed,
                LocalTrackStatus.PlanToRead,
                LocalTrackStatus.Dropped,
                LocalTrackStatus.OnHold,
            ),
            TrackerId.Hardcover.statuses,
        )
    }

    @Test
    fun `a rating is half stars and reads out of five`() {
        val format = TrackerScoreFormat.of(TrackerId.Hardcover)
        assertEquals((1..10).toList(), format.values)
        assertEquals("4.5/5", format.label(9))
        assertEquals("3/5", format.label(6))
        assertEquals("0.5/5", format.label(1))
        assertNull(format.label(0))
        assertNull(format.label(null))
        assertEquals(9.0, normalizeTrackerScore(9, TrackerId.Hardcover))
    }

    @Test
    fun `a linked book opens through its stable id address`() {
        assertEquals("https://hardcover.app/id/book/427578", TrackerLinks.mediaUrl(TrackerId.Hardcover, "427578"))
    }

    @Test
    fun `the redirect of a Hardcover sign in is read as a tracker callback`() {
        val link = AppLinkParser.parse("boundless://auth/hardcover?code=abc&state=xyz&iss=https%3A%2F%2Fapi.hardcover.app")
        val callback = assertIs<AppLink.TrackerCallback>(link)
        assertEquals("hardcover", callback.tracker)
        assertEquals("abc", callback.code)
        assertEquals("xyz", callback.state)
        assertEquals("https://api.hardcover.app", callback.issuer)
        assertFalse(AppLinkParser.parse("boundless://auth/nowhere?code=1") is AppLink.TrackerCallback)
    }
}
