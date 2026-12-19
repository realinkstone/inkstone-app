package moe.boundless.desktop.ui.search

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import moe.boundless.core.model.search.SearchMatchScope
import moe.boundless.core.model.search.SearchSettings
import moe.boundless.desktop.ui.shot
import moe.boundless.feature.search.SearchUiState
import moe.boundless.ui.app.search.SearchTags
import kotlin.test.Test

/** The shared Mint Search screen drawn from fixtures at phone size and on a wide window, into `build/ui-shots`, to be looked at. */
@OptIn(ExperimentalTestApi::class)
class MintSearchShotTest {
    private val phone = Size(402f, 760f)
    private val wide = Size(1000f, 720f)
    private val fixtures = MintSearchFixtures

    private fun ComposeUiTest.show(
        state: SearchUiState,
        name: String,
        act: ComposeUiTest.() -> Unit = {},
    ) {
        setContent { SearchUnderTest(state, library = FakeLibrary(), copy = {}) }
        waitForIdle()
        act()
        waitForIdle()
        shot(name)
    }

    @Test
    fun `the tab as it opens`() = runSkikoComposeUiTest(phone) { show(fixtures.idle(), "mint-search-idle") }

    @Test
    fun `the saved searches`() = runSkikoComposeUiTest(phone) { show(fixtures.recent(), "mint-search-recent") }

    @Test
    fun `a title typed and not searched yet`() =
        runSkikoComposeUiTest(phone) {
            show(fixtures.idle(), "mint-search-typed") { onNodeWithTag(SearchTags.FIELD).performTextInput("tower") }
        }

    @Test
    fun `every source is out`() = runSkikoComposeUiTest(phone) { show(fixtures.searching(), "mint-search-searching") }

    @Test
    fun `one source answered and the other is out`() = runSkikoComposeUiTest(phone) { show(fixtures.partial(), "mint-search-partial") }

    @Test
    fun `the results of two sources`() = runSkikoComposeUiTest(phone) { show(fixtures.results(), "mint-search-results") }

    @Test
    fun `a source that failed while the rest answered`() =
        runSkikoComposeUiTest(phone) { show(fixtures.oneFailed(), "mint-search-failed-one") }

    @Test
    fun `saved titles that match`() =
        runSkikoComposeUiTest(phone) {
            show(fixtures.results().copy(librarySuggestions = listOf(fixtures.suggestion())), "mint-search-suggestions")
        }

    @Test
    fun `every source failed`() = runSkikoComposeUiTest(phone) { show(fixtures.allFailed(), "mint-search-failed-all") }

    @Test
    fun `nothing matched`() = runSkikoComposeUiTest(phone) { show(fixtures.noResults(), "mint-search-no-results") }

    @Test
    fun `no source installed`() = runSkikoComposeUiTest(phone) { show(fixtures.noSources(), "mint-search-no-sources") }

    @Test
    fun `every source switched off`() = runSkikoComposeUiTest(phone) { show(fixtures.nothingToSearch(), "mint-search-nothing-to-search") }

    @Test
    fun `the options with one narrowing the search`() =
        runSkikoComposeUiTest(phone) {
            val narrowed = SearchSettings(matchScope = SearchMatchScope.Tag)
            show(fixtures.results().copy(options = fixtures.options.copy(settings = narrowed)), "mint-search-options") {
                onNodeWithTag(SearchTags.OPTIONS).performClick()
            }
        }

    @Test
    fun `the results on a wide window with the sources beside them`() =
        runSkikoComposeUiTest(wide) { show(fixtures.mixed(), "mint-search-wide") }

    @Test
    fun `the saved searches beside the invitation on a wide window`() =
        runSkikoComposeUiTest(wide) { show(fixtures.recent(), "mint-search-wide-recent") }
}
