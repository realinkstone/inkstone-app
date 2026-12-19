package moe.boundless.data.tracking

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Every browser sign in sends an unguessable state, so a redirect someone else opened cannot be told from the reader's. */
class AuthorizeStateTest {
    private fun challenges() =
        listOf(
            AniListTracker(scripted(200 to "{}"), AGENT, CountingRandom()).authorize(),
            MalTracker(scripted(200 to "{}"), AGENT, CountingRandom()).authorize(),
            ShikimoriTracker(scripted(200 to "{}"), AGENT, CountingRandom()).authorize(),
            BangumiTracker(scripted(200 to "{}"), AGENT, CountingRandom()).authorize(),
        )

    @Test
    fun `AniList MyAnimeList Shikimori and Bangumi put a state in the address and in the challenge`() {
        for (challenge in challenges()) {
            val state = assertNotNull(challenge.state)
            assertEquals(32, state.length)
            assertTrue(challenge.url.contains("state=$state"), challenge.url)
        }
    }

    @Test
    fun `two sign ins do not share a state`() {
        val random = CountingRandom()
        val tracker = AniListTracker(scripted(200 to "{}"), AGENT, random)

        assertNotEquals(tracker.authorize().state, tracker.authorize().state)
    }
}
