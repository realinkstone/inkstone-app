package moe.boundless.ui.app.sources

import moe.boundless.core.model.SourceContentRating
import moe.boundless.core.model.SourceMedium
import moe.boundless.feature.sources.MediumFilter
import moe.boundless.feature.sources.home.InstalledSourceItem
import moe.boundless.feature.sources.home.LaunchReportItem
import moe.boundless.feature.sources.home.RepoItem
import moe.boundless.feature.sources.home.SourcesHomeEvent
import moe.boundless.feature.sources.home.SourcesHomeUiState
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.srcs_filter_all
import moe.boundless.ui.app.resources.srcs_filter_comics
import moe.boundless.ui.app.resources.srcs_filter_novels
import moe.boundless.ui.app.resources.srcs_medium_both
import moe.boundless.ui.app.resources.srcs_medium_comic
import moe.boundless.ui.app.resources.srcs_medium_novel
import moe.boundless.ui.app.resources.srcs_override_default
import moe.boundless.ui.app.resources.srcs_override_unrestricted
import moe.boundless.ui.app.resources.srcs_rating_mature
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SourcesKitTest {
    private fun item(id: String) =
        InstalledSourceItem(id, id, "1.0.0", "en", SourceMedium.Comics, SourceContentRating.Safe, null, false, true, false, true, true)

    @Test
    fun `each rating says its own word`() {
        assertEquals(Res.string.srcs_rating_mature, SourceContentRating.Mature.labelRes())
        val choice: SourceContentRating? = null
        assertEquals(Res.string.srcs_override_default, choice.overrideLabelRes())
        assertEquals(Res.string.srcs_override_unrestricted, SourceContentRating.Restricted.overrideLabelRes())
    }

    @Test
    fun `the rating row offers Default then Safe then Mature then Unrestricted`() {
        assertEquals(
            listOf(null, SourceContentRating.Safe, SourceContentRating.Mature, SourceContentRating.Restricted),
            RatingChoices,
        )
    }

    @Test
    fun `each medium filter and each listing kind says its own word`() {
        assertEquals(Res.string.srcs_filter_all, MediumFilter.All.labelRes())
        assertEquals(Res.string.srcs_filter_comics, MediumFilter.Comics.labelRes())
        assertEquals(Res.string.srcs_filter_novels, MediumFilter.Novels.labelRes())
        assertEquals(Res.string.srcs_medium_comic, SourceMedium.Comics.labelRes())
        assertEquals(Res.string.srcs_medium_novel, SourceMedium.Novel.labelRes())
        assertEquals(Res.string.srcs_medium_both, SourceMedium.Both.labelRes())
    }

    @Test
    fun `hosts are joined into one line`() {
        assertEquals("a.example, b.example", hostsLine(listOf("a.example", "b.example")))
        assertEquals("", hostsLine(emptyList()))
    }

    @Test
    fun `the tags are the names tests and the benchmark use`() {
        assertEquals("sources_list", SourcesTags.LIST)
        assertEquals("add_repo_field", SourcesTags.ADD_FIELD)
        assertEquals("repo_terms_confirm", SourcesTags.TERMS_CONFIRM)
        assertEquals("repo_terms_check_2", SourcesTags.terms(2))
        assertEquals("catalog_list", SourcesTags.CATALOG_LIST)
        assertEquals("install_a", SourcesTags.install("a"))
        assertEquals("srcs_filter_catalog_novels", SourcesTags.filter(CATALOG_FILTER, MediumFilter.Novels))
    }

    @Test
    fun `the add field sits after the filter the sources and the repositories`() {
        val state = SourcesHomeUiState(installed = listOf(item("a"), item("b")), repos = listOf(RepoItem("u", "n")), isLoaded = true)

        // headline, filter, head, two sources, check row, head, one repository
        assertEquals(8, addRepoIndex(state))
        assertEquals(9, addRepoIndex(state.copy(launchReport = LaunchReportItem(1, emptyList()))))
    }

    @Test
    fun `an empty installed list still holds one row so the add field moves by one`() {
        assertEquals(6, addRepoIndex(SourcesHomeUiState(isLoaded = true)))
    }

    @Test
    fun `a link asks for the terms and never accepts them`() {
        val events = sourcesPrefillEvents("https://boundless.moe/repo")!!

        assertEquals(listOf(SourcesHomeEvent.AddRepoUrlChanged("https://boundless.moe/repo"), SourcesHomeEvent.AddRepo), events)
        assertNull(sourcesPrefillEvents("  "))
        assertNull(sourcesPrefillEvents(null))
    }
}
