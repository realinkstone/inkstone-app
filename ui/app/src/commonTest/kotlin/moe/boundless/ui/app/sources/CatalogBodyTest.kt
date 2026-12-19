package moe.boundless.ui.app.sources

import moe.boundless.core.common.ErrorKind
import moe.boundless.core.common.ScreenError
import moe.boundless.core.model.SourceContentRating
import moe.boundless.core.model.SourceMedium
import moe.boundless.feature.sources.MediumFilter
import moe.boundless.feature.sources.catalog.CatalogPhase
import moe.boundless.feature.sources.catalog.ListingInstallStatus
import moe.boundless.feature.sources.catalog.ListingRow
import moe.boundless.feature.sources.catalog.RepoCatalogEvent
import moe.boundless.feature.sources.catalog.RepoCatalogUiState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CatalogBodyTest {
    private fun row(
        id: String,
        status: ListingInstallStatus = ListingInstallStatus.NotInstalled,
    ): ListingRow =
        ListingRow(
            id = id,
            name = "Source $id",
            version = "1.0.0",
            description = null,
            medium = SourceMedium.Comics,
            rating = SourceContentRating.Safe,
            language = "en",
            icon = null,
            status = status,
            installedVersion = null,
        )

    private fun state(
        phase: CatalogPhase = CatalogPhase.Ready,
        rows: List<ListingRow> = emptyList(),
        totalListed: Int = rows.size,
        hiddenRestricted: Int = 0,
        query: String = "",
        filter: MediumFilter = MediumFilter.All,
    ): RepoCatalogUiState =
        RepoCatalogUiState(
            repoUrl = "https://r.example",
            repoName = "r.example",
            phase = phase,
            rows = rows,
            totalListed = totalListed,
            hiddenRestricted = hiddenRestricted,
            query = query,
            mediumFilter = filter,
            error = if (phase == CatalogPhase.Failed) ScreenError("Could not reach the server.", ErrorKind.Network) else null,
        )

    @Test
    fun `a manifest on its way with nothing to show is loading`() {
        assertEquals(CatalogBody.Loading, catalogBody(state(phase = CatalogPhase.Loading)))
    }

    @Test
    fun `a refresh keeps the rows and says it is refreshing`() {
        assertEquals(CatalogBody.Listing(refreshing = true), catalogBody(state(phase = CatalogPhase.Loading, rows = listOf(row("a")))))
    }

    @Test
    fun `a ready catalog with rows is the list`() {
        assertEquals(CatalogBody.Listing(refreshing = false), catalogBody(state(rows = listOf(row("a"), row("b")))))
    }

    @Test
    fun `a failed manifest is the error whatever else is in the state`() {
        assertEquals(CatalogBody.Failed, catalogBody(state(phase = CatalogPhase.Failed)))
        assertEquals(CatalogBody.Failed, catalogBody(state(phase = CatalogPhase.Failed, rows = listOf(row("a")))))
    }

    @Test
    fun `a repository that lists nothing says so`() {
        assertEquals(CatalogBody.Empty(CatalogEmpty.RepositoryEmpty), catalogBody(state(totalListed = 0, hiddenRestricted = 0)))
    }

    @Test
    fun `a repository whose every listing the gate hides points to the settings`() {
        assertEquals(CatalogBody.Empty(CatalogEmpty.HiddenByGate), catalogBody(state(totalListed = 0, hiddenRestricted = 12)))
    }

    @Test
    fun `a search that matches nothing in a repository with sources says nothing matches`() {
        assertEquals(CatalogBody.Empty(CatalogEmpty.NoMatches), catalogBody(state(totalListed = 40, query = "zzz")))
    }

    @Test
    fun `a medium filter that matches nothing says nothing matches`() {
        assertEquals(CatalogBody.Empty(CatalogEmpty.NoMatches), catalogBody(state(totalListed = 40, filter = MediumFilter.Novels)))
    }

    @Test
    fun `some listings hidden and the rest filtered out says nothing matches and not that all are restricted`() {
        assertEquals(CatalogBody.Empty(CatalogEmpty.NoMatches), catalogBody(state(totalListed = 3, hiddenRestricted = 5, query = "zzz")))
    }

    @Test
    fun `a not installed source and one with an update send an install`() {
        assertEquals(RepoCatalogEvent.Install("a"), row("a", ListingInstallStatus.NotInstalled).tapEvent())
        assertEquals(RepoCatalogEvent.Install("b"), row("b", ListingInstallStatus.UpdateAvailable).tapEvent())
    }

    @Test
    fun `an installed source and one installing send nothing`() {
        assertNull(row("a", ListingInstallStatus.Installed).tapEvent())
        assertNull(row("b", ListingInstallStatus.Installing).tapEvent())
    }

    @Test
    fun `every status is handled`() {
        for (status in ListingInstallStatus.entries) row("x", status).tapEvent()
    }

    @Test
    fun `a search or a medium filter counts as narrowing the list`() {
        assertFalse(state().isNarrowed())
        assertTrue(state(query = "abc").isNarrowed())
        assertTrue(state(filter = MediumFilter.Comics).isNarrowed())
        assertFalse(state(query = "   ").isNarrowed())
    }
}
