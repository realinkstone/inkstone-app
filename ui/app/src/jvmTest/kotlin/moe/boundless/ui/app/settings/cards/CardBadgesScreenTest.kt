package moe.boundless.ui.app.settings.cards

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import moe.boundless.core.model.library.LibraryBadges
import moe.boundless.core.model.library.PosterBadgeCorner
import moe.boundless.core.model.library.PosterBadgeKind
import moe.boundless.feature.settings.cards.CardBadgesEvent
import moe.boundless.feature.settings.cards.CardBadgesUiState
import moe.boundless.ui.app.settings.Sent
import moe.boundless.ui.app.settings.assertSent
import moe.boundless.ui.app.settings.mint
import moe.boundless.ui.app.settings.tap
import moe.boundless.ui.app.settings.tapBack
import moe.boundless.ui.app.settings.word
import moe.boundless.ui.app.settings.wordAt
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class CardBadgesScreenTest {
    private val loaded = CardBadgesUiState(isLoaded = true)

    @Test
    fun `a page still loading shows no rows`() =
        runComposeUiTest {
            mint { CardBadgesScreen(CardBadgesUiState(), {}, {}, animate = false) }
            onNodeWithTag(CardBadgesTags.SCREEN).assertIsDisplayed()
            word("Show on covers").assertDoesNotExist()
        }

    @Test
    fun `the switches follow the order of the kinds`() =
        runComposeUiTest {
            val sent = Sent<CardBadgesEvent>()
            mint { CardBadgesScreen(loaded, sent.send, {}, animate = false) }
            val rows =
                listOf(
                    "Content rating" to PosterBadgeKind.ContentRating,
                    "Reading status" to PosterBadgeKind.ReadingStatus,
                    "New chapters" to PosterBadgeKind.NewChapters,
                    "Unread count" to PosterBadgeKind.UnreadCount,
                    "Downloaded count" to PosterBadgeKind.DownloadedCount,
                    "Tracker score" to PosterBadgeKind.TrackerScore,
                    "Source name" to PosterBadgeKind.Source,
                    "In Library on Browse and Search" to PosterBadgeKind.InLibrary,
                )
            for ((name, _) in rows) wordAt(name, 0).performScrollTo().performClick()
            val badges = LibraryBadges()
            assertSent(rows.map { (_, kind) -> CardBadgesEvent.SetBadge(kind, !badges.isOn(kind)) }, sent.all)
        }

    @Test
    fun `pinned has no switch but the notes show`() =
        runComposeUiTest {
            mint { CardBadgesScreen(loaded, {}, {}, animate = false) }
            word("The score from your tracker, when a title has one.").performScrollTo().assertExists()
            word("The name of the source a Library title comes from.").assertExists()
            word("Marks Browse and Search covers you already saved.").assertExists()
        }

    @Test
    fun `a corner choice sends the kind and the corner`() =
        runComposeUiTest {
            val sent = Sent<CardBadgesEvent>()
            mint { CardBadgesScreen(loaded, sent.send, {}, animate = false) }
            // Second corner row is Reading status.
            wordAt("Bottom right", 1).performScrollTo().performClick()
            assertSent(
                listOf<CardBadgesEvent>(CardBadgesEvent.SetCorner(PosterBadgeKind.ReadingStatus, PosterBadgeCorner.BottomRight)),
                sent.all,
            )
        }

    @Test
    fun `reset corners shows only once a corner is custom`() =
        runComposeUiTest {
            mint { CardBadgesScreen(loaded, {}, {}, animate = false) }
            onNodeWithTag(CardBadgesTags.RESET).assertDoesNotExist()
        }

    @Test
    fun `reset corners sends its event`() =
        runComposeUiTest {
            val sent = Sent<CardBadgesEvent>()
            val custom = loaded.copy(badges = LibraryBadges(corners = mapOf(PosterBadgeKind.Source to PosterBadgeCorner.TopRight)))
            mint { CardBadgesScreen(custom, sent.send, {}, animate = false) }
            onNodeWithTag(CardBadgesTags.RESET).performScrollTo().performClick()
            assertSent(listOf<CardBadgesEvent>(CardBadgesEvent.ResetCorners), sent.all)
        }

    @Test
    fun `the extra info switch sends its flip`() =
        runComposeUiTest {
            val sent = Sent<CardBadgesEvent>()
            mint { CardBadgesScreen(loaded, sent.send, {}, animate = false) }
            tap("Show extra info on cards")
            assertSent(listOf<CardBadgesEvent>(CardBadgesEvent.SetExtraInfo(true)), sent.all)
        }

    @Test
    fun `back calls back`() =
        runComposeUiTest {
            var backs = 0
            mint { CardBadgesScreen(loaded, {}, { backs++ }, animate = false) }
            tapBack()
            assertEquals(1, backs)
        }
}
