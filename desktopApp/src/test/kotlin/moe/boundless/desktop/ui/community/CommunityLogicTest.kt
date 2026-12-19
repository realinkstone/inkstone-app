package moe.boundless.desktop.ui.community

import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.SeriesRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CommunityLogicTest {
    @Test
    fun `a guild link names its slug in lower case and nothing else does`() {
        assertEquals("kaze-readers", CommunityLogic.guildSlugOf("boundless://guild/Kaze-Readers"))
        assertEquals("ember", CommunityLogic.guildSlugOf("https://boundless.moe/guild/ember/?ref=x"))
        assertEquals("ember", CommunityLogic.guildSlugOf("https://www.boundless.moe/guild/ember#top"))
        assertNull(CommunityLogic.guildSlugOf("boundless://downloads"))
        assertNull(CommunityLogic.guildSlugOf("boundless://guild/"))
        assertNull(CommunityLogic.guildSlugOf("boundless://guild/a b"))
    }

    @Test
    fun `a title is shared only when signed in and not a file or a restricted title`() {
        assertTrue(ShareLogic.canShare("s", signedIn = true, rating = null))
        assertFalse(ShareLogic.canShare("s", signedIn = false, rating = null))
        assertFalse(ShareLogic.canShare(ShareLogic.LOCAL_SOURCE, signedIn = true, rating = null))
        assertFalse(ShareLogic.canShare("s", signedIn = true, rating = ContentRating.Restricted))
    }

    @Test
    fun `a resume request is taken once and only while it is fresh`() {
        val series = SeriesRef("s", "m")
        ShareResume.request(series, now = 1_000L)
        assertTrue(ShareResume.take(series, now = 2_000L))
        assertFalse(ShareResume.take(series, now = 2_000L))
        ShareResume.request(series, now = 1_000L)
        assertFalse(ShareResume.take(series, now = 100_000L))
    }
}
