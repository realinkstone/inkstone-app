package moe.boundless.ui.app.settings.languages

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import moe.boundless.ui.app.settings.mint
import moe.boundless.ui.app.settings.tapBack
import moe.boundless.ui.app.settings.word
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class LanguagesScreenTest {
    private val options = listOf(LanguageOption("en", "English"), LanguageOption("ar", "Arabic"), LanguageOption("fr", "French"))

    @Test
    fun `every language is a row and the chosen one is marked`() =
        runComposeUiTest {
            mint { LanguagesScreen(options, "ar", {}, {}, animate = false) }
            onNodeWithTag(LanguagesTags.SCREEN).assertIsDisplayed()
            for (option in options) onNodeWithTag(LanguagesTags.language(option.id)).assertExists()
            onNodeWithTag(LanguagesTags.language("ar")).assertIsSelected()
        }

    @Test
    fun `a pick is sent and takes hold at once`() =
        runComposeUiTest {
            val picked = mutableListOf<String>()
            mint { LanguagesScreen(options, "en", { picked += it }, {}, animate = false) }
            onNodeWithTag(LanguagesTags.language("fr")).performScrollTo().performClick()
            assertEquals(listOf("fr"), picked)
            onNodeWithTag(LanguagesTags.language("fr")).assertIsSelected()
        }

    @Test
    fun `the note says source names stay`() =
        runComposeUiTest {
            mint { LanguagesScreen(options, "en", {}, {}, animate = false) }
            word("Names of titles, chapters and anything a source writes stay as the source wrote them.").assertExists()
        }

    @Test
    fun `back calls back`() =
        runComposeUiTest {
            var backs = 0
            mint { LanguagesScreen(options, "en", {}, { backs++ }, animate = false) }
            tapBack()
            assertEquals(1, backs)
        }
}
