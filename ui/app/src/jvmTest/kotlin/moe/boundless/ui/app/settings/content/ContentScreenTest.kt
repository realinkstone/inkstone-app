package moe.boundless.ui.app.settings.content

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.filterToOne
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onChildren
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import moe.boundless.core.common.UserMessage
import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.feature.settings.ContentSection
import moe.boundless.feature.settings.SettingsEvent
import moe.boundless.feature.settings.SettingsUiState
import moe.boundless.ui.app.settings.Sent
import moe.boundless.ui.app.settings.assertSent
import moe.boundless.ui.app.settings.mint
import moe.boundless.ui.app.settings.tapBack
import moe.boundless.ui.app.settings.word
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class ContentScreenTest {
    private val unlocked =
        SettingsUiState(
            isLoaded = true,
            content = ContentSection(matureLocked = false, restrictedLocked = false, canShowAdultSources = true),
        )

    private fun androidx.compose.ui.test.ComposeUiTest.choose(
        rating: ContentRating,
        action: String,
    ) {
        onNodeWithTag(ContentTags.rating(rating.name)).performScrollTo()
        onNodeWithTag(ContentTags.rating(rating.name))
            .onChildren()
            .filterToOne(hasText(action, ignoreCase = true))
            .performClick()
    }

    @Test
    fun `a page still loading shows no rows`() =
        runComposeUiTest {
            mint { ContentScreen(SettingsUiState(), {}, {}, animate = false) }
            onNodeWithTag(ContentTags.SCREEN).assertIsDisplayed()
            word("Ratings").assertDoesNotExist()
            onNodeWithTag(ContentTags.ADULT_SOURCES).assertDoesNotExist()
        }

    @Test
    fun `the three ratings are drawn with their actions in force`() =
        runComposeUiTest {
            mint { ContentScreen(unlocked, {}, {}, animate = false) }
            for (rating in ContentRating.entries) onNodeWithTag(ContentTags.rating(rating.name)).performScrollTo().assertExists()
            onNodeWithTag(ContentTags.rating("Unknown")).onChildren().filterToOne(hasText("Show", ignoreCase = true)).assertIsSelected()
            onNodeWithTag(ContentTags.rating("Mature")).onChildren().filterToOne(hasText("Blur", ignoreCase = true)).assertIsSelected()
            onNodeWithTag(ContentTags.rating("Restricted")).onChildren().filterToOne(hasText("Hide", ignoreCase = true)).assertIsSelected()
        }

    @Test
    fun `an unlocked rating sends its action`() =
        runComposeUiTest {
            val sent = Sent<SettingsEvent>()
            mint { ContentScreen(unlocked, sent.send, {}, animate = false) }
            choose(ContentRating.Unknown, "Blur")
            choose(ContentRating.Mature, "Show")
            choose(ContentRating.Restricted, "Blur")
            assertSent(
                listOf(
                    SettingsEvent.SetRatingAction(ContentRating.Unknown, ContentAction.Blur),
                    SettingsEvent.SetRatingAction(ContentRating.Mature, ContentAction.Show),
                    SettingsEvent.SetRatingAction(ContentRating.Restricted, ContentAction.Blur),
                ),
                sent.all,
            )
        }

    @Test
    fun `locked ratings explain themselves and send nothing`() =
        runComposeUiTest {
            val sent = Sent<SettingsEvent>()
            val locked = unlocked.copy(content = ContentSection(matureLocked = true, restrictedLocked = true))
            mint { ContentScreen(locked, sent.send, {}, animate = false) }
            word("Mature titles stay hidden until you sign in. Sign in to change this.").performScrollTo().assertExists()
            choose(ContentRating.Mature, "Show")
            choose(ContentRating.Restricted, "Show")
            choose(ContentRating.Unknown, "Hide")
            assertSent(listOf<SettingsEvent>(SettingsEvent.SetRatingAction(ContentRating.Unknown, ContentAction.Hide)), sent.all)
        }

    @Test
    fun `the restricted switch sends its flip when allowed`() =
        runComposeUiTest {
            val sent = Sent<SettingsEvent>()
            mint { ContentScreen(unlocked, sent.send, {}, animate = false) }
            onNodeWithTag(ContentTags.ADULT_SOURCES).performScrollTo().performClick()
            assertSent(listOf<SettingsEvent>(SettingsEvent.SetShowAdultSources(true)), sent.all)
        }

    @Test
    fun `the restricted switch sends nothing when not allowed`() =
        runComposeUiTest {
            val sent = Sent<SettingsEvent>()
            mint { ContentScreen(unlocked.copy(content = ContentSection()), sent.send, {}, animate = false) }
            onNodeWithTag(ContentTags.ADULT_SOURCES).performScrollTo().performClick()
            assertTrue(sent.all.isEmpty())
        }

    @Test
    fun `a message shows`() =
        runComposeUiTest {
            mint { ContentScreen(unlocked.copy(message = UserMessage(7, "Saved it")), {}, {}, animate = false) }
            word("Saved it").assertExists()
        }

    @Test
    fun `back calls back`() =
        runComposeUiTest {
            var backs = 0
            mint { ContentScreen(unlocked, {}, { backs++ }, animate = false) }
            tapBack()
            assertEquals(1, backs)
        }
}
