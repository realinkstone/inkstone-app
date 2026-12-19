package moe.boundless.core.preferences.backup

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.backup.BackupSectionId
import moe.boundless.core.model.security.IncognitoRule
import moe.boundless.core.model.security.SafetyHideLevel
import moe.boundless.core.model.security.SafetySurface
import moe.boundless.core.model.security.TitleSafety
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** `source_safety_preferences_store_v1` against a blob the Flutter app writes. */
class SourceSafetyBlobTest {
    private val key = "source_safety_preferences_store_v1"
    private val dart =
        parse(
            """{"levels":{"discordPresence":"restricted","homeWidget":"off","updateNotifications":"matureAndRestricted",
            |"historyAndContinue":"matureAndRestricted","updatesFeed":"restricted"},"incognitoRule":"ask","incognitoMinLevel":"restricted",
            |"pauseTrackersWhileIncognito":true,"keepIncognitoAtLaunch":true,"hiddenSourceIds":["b","a"],
            |"hideMatureFromLibrary":false,"hideRestrictedFromLibrary":true}
            """.trimMargin(),
        )

    @Test
    fun `the adapter is filed with the content rating rules`() {
        assertEquals(BackupSectionId.ContentRatingRules, BlobHarness().blob(key).section)
    }

    @Test
    fun `a fresh store reads the defaults every level named`() =
        runTest {
            val read = BlobHarness().blob(key).read()!!
            assertEquals("never", read.str("incognitoRule"))
            assertEquals("mature", read.str("incognitoMinLevel"))
        }

    @Test
    fun `a Flutter blob applies field for field`() =
        runTest {
            val harness = BlobHarness()
            assertIs<Outcome.Success<Unit>>(harness.blob(key).write(dart))
            val settings = harness.safety.settings.first()
            assertEquals(SafetyHideLevel.Restricted, settings.levelFor(SafetySurface.DiscordPresence))
            assertEquals(SafetyHideLevel.MatureAndRestricted, settings.levelFor(SafetySurface.HistoryAndContinue))
            assertEquals(IncognitoRule.Ask, settings.incognitoRule)
            assertEquals(TitleSafety.Restricted, settings.incognitoMinLevel)
            assertTrue(settings.pauseTrackersWhileIncognito && settings.keepIncognitoAtLaunch && settings.hideRestrictedFromLibrary)
            assertEquals(setOf("a", "b"), settings.hiddenSourceIds)
        }

    @Test
    fun `the blob reads back what was written with the sources sorted`() =
        runTest {
            val harness = BlobHarness()
            harness.blob(key).write(dart)
            val read = harness.blob(key).read()!!
            assertEquals("ask", read.str("incognitoRule"))
            assertEquals(parse("""{"x":["a","b"]}""")["x"], parse("""{"x":${read["hiddenSourceIds"]}}""")["x"])
        }

    @Test
    fun `a minimum of safe in a file reads as the default and unknown fields ride along`() =
        runTest {
            val harness = BlobHarness()
            harness.blob(key).write(parse("""{"incognitoMinLevel":"safe","futureField":"x"}"""))
            assertEquals(
                TitleSafety.Mature,
                harness.safety.settings
                    .first()
                    .incognitoMinLevel,
            )
            assertEquals("x", harness.blob(key).read()!!.str("futureField"))
        }
}
