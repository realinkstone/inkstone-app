package moe.boundless.ui.app.sources

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import moe.boundless.core.model.SourceContentRating
import moe.boundless.core.model.SourceMedium
import moe.boundless.feature.sources.MediumFilter
import moe.boundless.feature.sources.catalog.CatalogPhase
import moe.boundless.feature.sources.catalog.ListingInstallStatus
import moe.boundless.feature.sources.catalog.ListingRow
import moe.boundless.feature.sources.catalog.RepoCatalogEvent
import moe.boundless.feature.sources.catalog.RepoCatalogUiState
import moe.boundless.feature.sources.home.InstalledSourceItem
import moe.boundless.feature.sources.home.PendingRepoItem
import moe.boundless.feature.sources.home.RepoItem
import moe.boundless.feature.sources.home.SourcesHomeEvent
import moe.boundless.feature.sources.home.SourcesHomeUiState
import moe.boundless.feature.sources.settings.SettingsFieldUi
import moe.boundless.feature.sources.settings.SettingsGroupUi
import moe.boundless.feature.sources.settings.SettingsPhase
import moe.boundless.feature.sources.settings.SourceHeaderUi
import moe.boundless.feature.sources.settings.SourceSettingsEvent
import moe.boundless.feature.sources.settings.SourceSettingsUiState
import moe.boundless.ui.app.settings.Sent
import moe.boundless.ui.app.settings.mint
import moe.boundless.ui.app.settings.word
import kotlin.test.Test
import kotlin.test.assertEquals

/** The Sources pages, drawn by the shared Mint screens. */
@OptIn(ExperimentalTestApi::class)
class SourcesPagesTest {
    private fun source(
        id: String,
        medium: SourceMedium = SourceMedium.Comics,
    ) = InstalledSourceItem(
        id = id,
        name = "Source $id",
        version = "1.0.0",
        language = "en",
        medium = medium,
        rating = SourceContentRating.Safe,
        icon = null,
        pinned = false,
        enabled = true,
        checkingUpdate = false,
        canMoveUp = true,
        canMoveDown = true,
    )

    private val home =
        SourcesHomeUiState(
            installed = listOf(source("a"), source("b")),
            installedCount = 2,
            repos = listOf(RepoItem("https://r.example/repo", "Repo")),
            isLoaded = true,
        )

    @Test
    fun `sources lists the installed sources and the repositories`() =
        runComposeUiTest {
            mint { SourcesScreen(home, {}, {}, animate = false) }
            onNodeWithTag(SourcesTags.PAGE).assertIsDisplayed()
            onNodeWithTag(SourcesTags.source("a")).assertExists()
            onNodeWithTag(SourcesTags.source("b")).assertExists()
            onNodeWithTag(SourcesTags.repo("https://r.example/repo")).assertExists()
        }

    @Test
    fun `sources opens a source and a repository`() =
        runComposeUiTest {
            val sent = Sent<SourcesHomeEvent>()
            mint { SourcesScreen(home, sent.send, {}, animate = false) }
            onNodeWithTag(SourcesTags.source("a")).performClick()
            onNodeWithTag(SourcesTags.repo("https://r.example/repo")).performScrollTo().performClick()
            assertEquals(
                listOf<SourcesHomeEvent>(SourcesHomeEvent.OpenSettings("a"), SourcesHomeEvent.OpenRepo("https://r.example/repo")),
                sent.all,
            )
        }

    @Test
    fun `sources filters by kind`() =
        runComposeUiTest {
            val sent = Sent<SourcesHomeEvent>()
            mint { SourcesScreen(home, sent.send, {}, animate = false) }
            onNodeWithTag(SourcesTags.filter(SOURCES_FILTER, MediumFilter.Novels)).performClick()
            assertEquals(listOf<SourcesHomeEvent>(SourcesHomeEvent.MediumFilterChanged(MediumFilter.Novels)), sent.all)
        }

    @Test
    fun `sources says none match when a filter hides every source`() =
        runComposeUiTest {
            val sent = Sent<SourcesHomeEvent>()
            val state = home.copy(installed = emptyList(), mediumFilter = MediumFilter.Novels)
            mint { SourcesScreen(state, sent.send, {}, animate = false) }
            word("No novel sources installed").assertExists()
            word("Show all sources").performClick()
            assertEquals(listOf<SourcesHomeEvent>(SourcesHomeEvent.MediumFilterChanged(MediumFilter.All)), sent.all)
        }

    @Test
    fun `sources keeps Add locked until every statement of the terms is ticked`() =
        runComposeUiTest {
            val sent = Sent<SourcesHomeEvent>()
            val pending = PendingRepoItem("https://r.example/repo", "Repo", listOf("one", "two"))
            mint { SourcesScreen(home.copy(pendingRepo = pending), sent.send, {}, animate = false) }
            onNodeWithTag(SourcesTags.TERMS_CONFIRM).assertIsNotEnabled()
            onNodeWithTag(SourcesTags.terms(0)).performClick()
            onNodeWithTag(SourcesTags.TERMS_CONFIRM).assertIsNotEnabled()
            onNodeWithTag(SourcesTags.terms(1)).performClick()
            onNodeWithTag(SourcesTags.TERMS_CONFIRM).performClick()
            assertEquals(listOf<SourcesHomeEvent>(SourcesHomeEvent.ConfirmAddRepo), sent.all)
        }

    private fun listing(
        id: String,
        status: ListingInstallStatus,
        otherRepo: Boolean = false,
    ) = ListingRow(
        id = id,
        name = "Listed $id",
        version = "2.0.0",
        description = "About $id",
        medium = SourceMedium.Both,
        rating = SourceContentRating.Mature,
        language = "en",
        icon = null,
        status = status,
        installedVersion = if (status == ListingInstallStatus.NotInstalled) null else "1.0.0",
        installedFromOtherRepo = otherRepo,
    )

    private fun catalog(vararg rows: ListingRow) =
        RepoCatalogUiState(
            repoUrl = "https://r.example/repo",
            repoName = "Repo",
            phase = CatalogPhase.Ready,
            rows = rows.toList(),
            totalListed = rows.size,
        )

    @Test
    fun `a catalog installs a source and updates another`() =
        runComposeUiTest {
            val sent = Sent<RepoCatalogEvent>()
            val state = catalog(listing("a", ListingInstallStatus.NotInstalled), listing("b", ListingInstallStatus.UpdateAvailable))
            mint { RepoCatalogScreen(state, sent.send, {}, {}, animate = false) }
            onNodeWithTag(SourcesTags.install("a")).performClick()
            onNodeWithTag(SourcesTags.install("b")).performClick()
            assertEquals(listOf<RepoCatalogEvent>(RepoCatalogEvent.Install("a"), RepoCatalogEvent.Install("b")), sent.all)
        }

    @Test
    fun `a catalog says a source came from another repository and offers no install`() =
        runComposeUiTest {
            val sent = Sent<RepoCatalogEvent>()
            val state = catalog(listing("a", ListingInstallStatus.Installed, otherRepo = true))
            mint { RepoCatalogScreen(state, sent.send, {}, {}, animate = false) }
            word("Installed from another repository. Remove it first.").assertExists()
            onNodeWithTag(SourcesTags.install("a")).performClick()
            assertEquals(emptyList(), sent.all)
        }

    @Test
    fun `a catalog filters by kind`() =
        runComposeUiTest {
            val sent = Sent<RepoCatalogEvent>()
            mint { RepoCatalogScreen(catalog(listing("a", ListingInstallStatus.NotInstalled)), sent.send, {}, {}, animate = false) }
            onNodeWithTag(SourcesTags.filter(CATALOG_FILTER, MediumFilter.Comics)).performClick()
            assertEquals(listOf<RepoCatalogEvent>(RepoCatalogEvent.MediumFilterChanged(MediumFilter.Comics)), sent.all)
        }

    @Test
    fun `a catalog hidden by the gate points to Settings`() =
        runComposeUiTest {
            var opened = 0
            val state = RepoCatalogUiState("https://r.example/repo", "Repo", phase = CatalogPhase.Ready, hiddenRestricted = 4)
            mint { RepoCatalogScreen(state, {}, {}, { opened++ }, animate = false) }
            word("Open Settings").performClick()
            assertEquals(1, opened)
        }

    private val settings =
        SourceSettingsUiState(
            phase = SettingsPhase.Ready,
            header =
                SourceHeaderUi(
                    id = "a",
                    name = "Alpha",
                    version = "1.0.0",
                    language = "en",
                    description = null,
                    icon = null,
                    declaredRating = SourceContentRating.Mature,
                    website = null,
                ),
            groups = listOf(SettingsGroupUi(null, listOf(SettingsFieldUi.Toggle("covers", "Load covers", checked = true)))),
        )

    @Test
    fun `source settings shows the fields and sends a toggle`() =
        runComposeUiTest {
            val sent = Sent<SourceSettingsEvent>()
            mint { SourceSettingsScreen(settings, sent.send, {}, animate = false) }
            onNodeWithTag(SourcesTags.SETTINGS_PAGE).assertIsDisplayed()
            word("Load covers").performScrollTo().performClick()
            assertEquals(listOf<SourceSettingsEvent>(SourceSettingsEvent.SetToggle("covers", false)), sent.all)
        }

    @Test
    fun `source settings sets a rating and asks before it removes`() =
        runComposeUiTest {
            val sent = Sent<SourceSettingsEvent>()
            mint { SourceSettingsScreen(settings, sent.send, {}, animate = false) }
            onNodeWithTag(SourcesTags.rating(SourceContentRating.Safe)).performScrollTo().performClick()
            onNodeWithTag(SourcesTags.SETTINGS_REMOVE).performScrollTo().performClick()
            assertEquals(listOf<SourceSettingsEvent>(SourceSettingsEvent.SetRatingOverride(SourceContentRating.Safe)), sent.all)
            word("Remove").performClick()
            assertEquals(SourceSettingsEvent.Remove, sent.all.last())
        }
}
