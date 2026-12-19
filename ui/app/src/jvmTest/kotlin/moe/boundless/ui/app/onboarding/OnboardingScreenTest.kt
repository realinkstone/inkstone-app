package moe.boundless.ui.app.onboarding

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import moe.boundless.feature.settings.appearance.AppearanceUiState
import moe.boundless.ui.app.settings.mint
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class OnboardingScreenTest {
    @Test
    fun `continue walks the pages and the last one finishes`() =
        runComposeUiTest {
            var finished = 0
            mint { OnboardingScreen(AppearanceUiState(), {}, { finished++ }, OnboardingPlatform(), animate = false) }
            onNodeWithTag(OnboardingTags.page(OnboardingStep.Welcome)).assertIsDisplayed()
            onNodeWithTag(OnboardingTags.CONTINUE).performClick()
            onNodeWithTag(OnboardingTags.page(OnboardingStep.Accent)).assertIsDisplayed()
            onNodeWithTag(OnboardingTags.CONTINUE).performClick()
            onNodeWithTag(OnboardingTags.page(OnboardingStep.Finish)).assertIsDisplayed()
            onNodeWithTag(OnboardingTags.SKIP).assertDoesNotExist()
            assertEquals(0, finished)
            onNodeWithTag(OnboardingTags.CONTINUE).performClick()
            assertEquals(1, finished)
        }

    @Test
    fun `skip finishes at once`() =
        runComposeUiTest {
            var finished = 0
            mint { OnboardingScreen(AppearanceUiState(), {}, { finished++ }, OnboardingPlatform(), animate = false) }
            onNodeWithTag(OnboardingTags.SKIP).performClick()
            assertEquals(1, finished)
        }
}
