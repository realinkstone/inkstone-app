package moe.boundless.feature.sources.catalog

import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.ContentSettings
import moe.boundless.core.model.SourceContentRating
import moe.boundless.core.model.SourceMedium
import moe.boundless.data.testing.testInstalled
import moe.boundless.data.testing.testListing
import moe.boundless.feature.sources.MediumFilter
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RepoCatalogRowsTest {
    private fun mixed() =
        manifestOf(
            testListing(id = "safe", name = "Safe One"),
            testListing(id = "mature", name = "Mature One", rating = SourceContentRating.Mature),
            testListing(id = "adult-a", name = "Adult A", rating = SourceContentRating.Restricted),
            testListing(id = "adult-b", name = "Adult B", rating = SourceContentRating.Restricted),
        )

    @Test
    fun `a row carries what the listing says`() =
        runCatalogTest(
            manifest =
                manifestOf(
                    testListing(
                        id = "ext",
                        name = "Some Source",
                        version = "2.0.0",
                        medium = SourceMedium.Novel,
                        description = "Reads novels",
                        rating = SourceContentRating.Mature,
                        language = "ja",
                    ).copy(iconUrl = "https://cdn.example.com/ext.png"),
                ),
        ) {
            assertEquals(
                ListingRow(
                    id = "ext",
                    name = "Some Source",
                    version = "2.0.0",
                    description = "Reads novels",
                    medium = SourceMedium.Novel,
                    rating = SourceContentRating.Mature,
                    language = "ja",
                    icon = ImageRef(url = "https://cdn.example.com/ext.png", sourceId = "ext"),
                    status = ListingInstallStatus.NotInstalled,
                    installedVersion = null,
                ),
                row("ext"),
            )
        }

    @Test
    fun `a listing without an icon address has no icon`() =
        runCatalogTest(manifest = manifestOf(testListing(id = "ext"))) {
            assertNull(row("ext").icon)
        }

    @Test
    fun `the gate hides restricted listings and counts them`() =
        runCatalogTest(manifest = mixed()) {
            assertEquals(listOf("safe", "mature"), rowIds)
            assertEquals(2, state.hiddenRestricted)
            assertEquals(2, state.totalListed)
        }

    @Test
    fun `unlocking and choosing to show them lists the restricted listings`() =
        runCatalogTest(manifest = mixed(), rules = unlockedRules()) {
            assertEquals(listOf("safe", "mature", "adult-a", "adult-b"), rowIds)
            assertEquals(0, state.hiddenRestricted)
            assertEquals(4, state.totalListed)
        }

    @Test
    fun `a rules change re-applies to the rows on screen`() =
        runCatalogTest(manifest = mixed()) {
            assertEquals(2, state.rows.size)

            content.set(unlockedRules())
            settle()
            assertEquals(4, state.rows.size)
            assertEquals(0, state.hiddenRestricted)

            content.set(ContentRules())
            settle()
            assertEquals(2, state.rows.size)
            assertEquals(2, state.hiddenRestricted)
        }

    @Test
    fun `choosing to show restricted sources without the unlock reveals nothing`() =
        runCatalogTest(
            manifest = mixed(),
            rules = ContentRules(ContentSettings(showAdultSources = true, unrestrictedUnlocked = false)),
        ) {
            assertEquals(listOf("safe", "mature"), rowIds)
            assertEquals(2, state.hiddenRestricted)
        }

    @Test
    fun `the unlock without the choice reveals nothing`() =
        runCatalogTest(
            manifest = mixed(),
            rules = ContentRules(ContentSettings(showAdultSources = false, unrestrictedUnlocked = true)),
        ) {
            assertEquals(listOf("safe", "mature"), rowIds)
        }

    @Test
    fun `the search matches the name ignoring case`() =
        runCatalogTest(manifest = manifestOf(testListing(id = "a", name = "Dragon Tales"), testListing(id = "b", name = "Other"))) {
            send(RepoCatalogEvent.QueryChanged("dRaGoN"))

            assertEquals(listOf("a"), rowIds)
        }

    @Test
    fun `the search matches the description ignoring case`() =
        runCatalogTest(
            manifest =
                manifestOf(
                    testListing(id = "a", name = "A", description = "Mirrors the SELF hosted library"),
                    testListing(id = "b", name = "B", description = "Something else"),
                ),
        ) {
            send(RepoCatalogEvent.QueryChanged("self hosted"))

            assertEquals(listOf("a"), rowIds)
        }

    @Test
    fun `the search matches a capability ignoring case`() =
        runCatalogTest(
            manifest =
                manifestOf(
                    testListing(id = "a", name = "A", capabilities = listOf("search", "Latest")),
                    testListing(id = "b", name = "B", capabilities = listOf("search")),
                ),
        ) {
            send(RepoCatalogEvent.QueryChanged("LATEST"))

            assertEquals(listOf("a"), rowIds)
        }

    @Test
    fun `the search ignores spaces around the text and keeps the text as typed in the state`() =
        runCatalogTest(manifest = manifestOf(testListing(id = "a", name = "Dragon"), testListing(id = "b", name = "Other"))) {
            send(RepoCatalogEvent.QueryChanged("  dragon  "))

            assertEquals(listOf("a"), rowIds)
            assertEquals("  dragon  ", state.query)
        }

    @Test
    fun `a search that matches nothing leaves the totals alone and an empty search restores the list`() =
        runCatalogTest(manifest = manifestOf(testListing(id = "a", name = "A"), testListing(id = "b", name = "B"))) {
            send(RepoCatalogEvent.QueryChanged("zzz"))

            assertTrue(state.rows.isEmpty())
            assertEquals(2, state.totalListed)

            send(RepoCatalogEvent.QueryChanged(""))

            assertEquals(listOf("a", "b"), rowIds)
        }

    @Test
    fun `the search never reveals a listing the gate hides`() =
        runCatalogTest(manifest = mixed()) {
            send(RepoCatalogEvent.QueryChanged("adult"))

            assertTrue(state.rows.isEmpty())
            assertEquals(2, state.hiddenRestricted)
        }

    @Test
    fun `the latest query wins`() =
        runCatalogTest(manifest = manifestOf(testListing(id = "a", name = "Alpha"), testListing(id = "b", name = "Beta"))) {
            viewModel.onEvent(RepoCatalogEvent.QueryChanged("alpha"))
            viewModel.onEvent(RepoCatalogEvent.QueryChanged("beta"))
            settle()

            assertEquals("beta", state.query)
            assertEquals(listOf("b"), rowIds)
        }

    @Test
    fun `the all filter lists every medium`() =
        runCatalogTest(manifest = mediums()) {
            assertEquals(listOf("both", "comic", "novel"), rowIds)
        }

    @Test
    fun `the comics filter lists comics and sources that have both`() =
        runCatalogTest(manifest = mediums()) {
            send(RepoCatalogEvent.MediumFilterChanged(MediumFilter.Comics))

            assertEquals(MediumFilter.Comics, state.mediumFilter)
            assertEquals(listOf("both", "comic"), rowIds)
        }

    @Test
    fun `the novels filter lists novels and sources that have both`() =
        runCatalogTest(manifest = mediums()) {
            send(RepoCatalogEvent.MediumFilterChanged(MediumFilter.Novels))

            assertEquals(listOf("both", "novel"), rowIds)
        }

    @Test
    fun `the filter and the search combine and the total ignores both`() =
        runCatalogTest(manifest = mediums()) {
            send(RepoCatalogEvent.MediumFilterChanged(MediumFilter.Novels))
            send(RepoCatalogEvent.QueryChanged("no"))

            assertEquals(listOf("novel"), rowIds)
            assertEquals(3, state.totalListed)
        }

    @Test
    fun `a source that is installed at the listed version shows installed with its version`() =
        runCatalogTest(
            manifest = manifestOf(testListing(id = "ext", name = "Ext", version = "1.2.0")),
            installed = listOf(testInstalled(id = "ext", version = "1.2.0")),
        ) {
            assertEquals(ListingInstallStatus.Installed, row("ext").status)
            assertEquals("1.2.0", row("ext").installedVersion)
        }

    @Test
    fun `a source installed from another repository is no update and is not installable here`() =
        runCatalogTest(
            manifest = manifestOf(testListing(id = "ext", name = "Ext", version = "2.0.0")),
            installed = listOf(testInstalled(id = "ext", version = "1.0.0").copy(repoUrl = "https://evil.example/repo")),
        ) {
            assertEquals(ListingInstallStatus.Installed, row("ext").status)
            assertTrue(row("ext").installedFromOtherRepo)
            assertEquals("1.0.0", row("ext").installedVersion)
        }

    @Test
    fun `a different listed version is an update available from the installed one`() =
        runCatalogTest(
            manifest = manifestOf(testListing(id = "ext", name = "Ext", version = "1.3.0")),
            installed = listOf(testInstalled(id = "ext", version = "1.2.0")),
        ) {
            assertEquals(ListingInstallStatus.UpdateAvailable, row("ext").status)
            assertEquals("1.2.0", row("ext").installedVersion)
            assertEquals("1.3.0", row("ext").version)
        }

    @Test
    fun `the same version republished with a different digest is an update`() =
        runCatalogTest(
            manifest = manifestOf(testListing(id = "ext", version = "1.0.0").copy(sha256 = "bbbb")),
            installed = listOf(testInstalled(id = "ext", version = "1.0.0").copy(sha256 = "aaaa")),
        ) {
            assertEquals(ListingInstallStatus.UpdateAvailable, row("ext").status)
        }

    @Test
    fun `an installed copy without a digest is an update when the listing has one`() =
        runCatalogTest(
            manifest = manifestOf(testListing(id = "ext", version = "1.0.0").copy(sha256 = "aaaa")),
            installed = listOf(testInstalled(id = "ext", version = "1.0.0")),
        ) {
            assertEquals(ListingInstallStatus.UpdateAvailable, row("ext").status)
        }

    @Test
    fun `the same version and the same digest is installed`() =
        runCatalogTest(
            manifest = manifestOf(testListing(id = "ext", version = "1.0.0").copy(sha256 = "aaaa")),
            installed = listOf(testInstalled(id = "ext", version = "1.0.0").copy(sha256 = "aaaa")),
        ) {
            assertEquals(ListingInstallStatus.Installed, row("ext").status)
        }

    @Test
    fun `a listing without a digest is not an update when the version matches`() =
        runCatalogTest(
            manifest = manifestOf(testListing(id = "ext", version = "1.0.0")),
            installed = listOf(testInstalled(id = "ext", version = "1.0.0").copy(sha256 = "aaaa")),
        ) {
            assertEquals(ListingInstallStatus.Installed, row("ext").status)
        }

    @Test
    fun `an install or an uninstall elsewhere changes the rows live`() =
        runCatalogTest(manifest = manifestOf(testListing(id = "ext", name = "Ext", version = "1.0.0"))) {
            assertEquals(ListingInstallStatus.NotInstalled, row("ext").status)

            installedStore.add(testInstalled(id = "ext", version = "1.0.0"))
            settle()
            assertEquals(ListingInstallStatus.Installed, row("ext").status)

            installedStore.remove("ext")
            settle()
            assertEquals(ListingInstallStatus.NotInstalled, row("ext").status)
            assertNull(row("ext").installedVersion)
        }

    @Test
    fun `an installed source that the repository does not list adds no row`() =
        runCatalogTest(manifest = manifestOf(testListing(id = "ext")), installed = listOf(testInstalled(id = "elsewhere"))) {
            assertEquals(listOf("ext"), rowIds)
        }

    private fun mediums() =
        manifestOf(
            testListing(id = "comic", name = "Comic", medium = SourceMedium.Comics),
            testListing(id = "novel", name = "Novel", medium = SourceMedium.Novel),
            testListing(id = "both", name = "Both", medium = SourceMedium.Both),
        )
}
