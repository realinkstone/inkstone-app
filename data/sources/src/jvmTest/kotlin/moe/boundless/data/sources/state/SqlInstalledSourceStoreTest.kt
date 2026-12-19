package moe.boundless.data.sources.state

import app.cash.sqldelight.db.SqlDriver
import app.cash.turbine.test
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import moe.boundless.core.database.createInMemoryDriver
import moe.boundless.core.database.sql.BoundlessDatabase
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SettingsField
import moe.boundless.core.model.SourceContentRating
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.testing.FakeClock
import moe.boundless.data.sources.contracts.InstalledSourceStoreContract
import moe.boundless.data.sources.fakes.installedSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.seconds

/** The SQLite store passes the same contract as the fake, then proves what only SQLite decides. */
class SqlInstalledSourceStoreTest : InstalledSourceStoreContract() {
    private val driver: SqlDriver = createInMemoryDriver()
    private val database = BoundlessDatabase(driver)
    private val clock = FakeClock()
    private val store = SqlInstalledSourceStore(database, ImmediateDispatchers, clock)

    override fun newStore(): InstalledSourceStore = store

    private val row get() = database.installedSourceEntityQueries

    @Test
    fun `every field of a source survives the row`() =
        runTest {
            val source =
                InstalledSource(
                    id = "full",
                    name = "Full Source",
                    version = "3.1.4",
                    repoUrl = "https://example.com/repo",
                    medium = SourceMedium.Both,
                    description = "Everything set",
                    website = "https://example.com",
                    iconUrl = "https://example.com/icon.png",
                    rating = SourceContentRating.Restricted,
                    language = "en",
                    sha256 = "abc123",
                    hosts = listOf("example.com", "*.cdn.example.com"),
                    settingsSchema =
                        listOf(
                            SettingsField.Section("Server"),
                            SettingsField.Text("url", "URL", placeholder = "https://x"),
                            SettingsField.Text("password", "Password", secure = true),
                        ),
                )

            store.upsert(source, "code")

            assertEquals(source, store.get("full"))
        }

    @Test
    fun `a rating override round trips as null and as a value`() =
        runTest {
            store.upsert(installedSource("none"), "")
            store.upsert(installedSource("set"), "")
            store.setRatingOverride("set", SourceContentRating.Restricted)

            assertNull(store.get("none")!!.ratingOverride)
            assertEquals(SourceContentRating.Restricted, store.get("set")!!.ratingOverride)
            assertEquals(SourceContentRating.Restricted, store.get("set")!!.effectiveRating)

            store.setRatingOverride("set", null)

            assertNull(store.get("set")!!.ratingOverride)
        }

    @Test
    fun `a first install keeps the switches it arrives with`() =
        runTest {
            val arriving =
                installedSource("a").copy(
                    enabled = false,
                    pinned = true,
                    alwaysIncognito = true,
                    allowAllHosts = true,
                    ratingOverride = SourceContentRating.Mature,
                    pinnedFeedIds = listOf("popular"),
                )

            store.upsert(arriving, "code")

            assertEquals(arriving, store.get("a"))
        }

    @Test
    fun `a reinstall ignores the switches of the copy it is given`() =
        runTest {
            store.upsert(installedSource("a"), "old")
            store.setEnabled("a", false)

            store.upsert(installedSource("a", version = "2.0.0").copy(enabled = true, pinned = true), "new")

            val reinstalled = store.get("a")!!
            assertEquals(false, reinstalled.enabled)
            assertEquals(false, reinstalled.pinned)
        }

    @Test
    fun `the install time is kept and the update time moves on a reinstall`() =
        runTest {
            store.upsert(installedSource("a"), "")
            val first = row.selectById("a").executeAsOne()
            clock.advance(10.seconds)

            store.upsert(installedSource("a", version = "2.0.0"), "")

            val second = row.selectById("a").executeAsOne()
            assertEquals(first.installedAtEpochMillis, second.installedAtEpochMillis)
            assertEquals(first.updatedAtEpochMillis + 10_000, second.updatedAtEpochMillis)
        }

    @Test
    fun `the code lives in its own table and a listing never reads it`() =
        runTest {
            store.upsert(installedSource("a"), "module.exports = {}")

            assertEquals("module.exports = {}", database.installedSourceCodeEntityQueries.selectCode("a").executeAsOne())
            assertEquals(listOf("a"), store.installed.first().map { it.id })
        }

    @Test
    fun `an order that names an unknown id or repeats one is applied to the installed sources only`() =
        runTest {
            store.upsert(installedSource("a"), "")
            store.upsert(installedSource("b"), "")
            store.upsert(installedSource("c"), "")

            store.setOrder(listOf("ghost", "c", "c", "a"))

            assertEquals(listOf("c", "a", "b"), store.installed.first().map { it.id })
        }

    @Test
    fun `an applied order keeps pinned sources first`() =
        runTest {
            store.upsert(installedSource("a"), "")
            store.upsert(installedSource("b"), "")
            store.upsert(installedSource("c"), "")
            store.setPinned("b", true)

            store.setOrder(listOf("c", "b", "a"))

            assertEquals(listOf("b", "c", "a"), store.installed.first().map { it.id })
        }

    @Test
    fun `unpinning returns a source to its own place`() =
        runTest {
            store.upsert(installedSource("a"), "")
            store.upsert(installedSource("b"), "")
            store.upsert(installedSource("c"), "")
            store.setPinned("c", true)

            store.setPinned("c", false)

            assertEquals(listOf("a", "b", "c"), store.installed.first().map { it.id })
        }

    @Test
    fun `a switch or a feed pin for an id that is not installed changes nothing`() =
        runTest {
            store.upsert(installedSource("a"), "")

            store.setEnabled("ghost", false)
            store.setPinned("ghost", true)
            store.toggleFeedPinned("ghost", "popular")
            store.setRatingOverride("ghost", SourceContentRating.Mature)

            assertEquals(listOf("a"), store.installed.first().map { it.id })
            assertNull(store.get("ghost"))
        }

    @Test
    fun `observers see a change to a switch`() =
        runTest {
            store.upsert(installedSource("a"), "")

            store.installed.test {
                assertEquals(true, awaitItem().single().enabled)
                store.setEnabled("a", false)
                assertEquals(false, awaitItem().single().enabled)
            }
        }

    @Test
    fun `a row with values this version does not know still reads`() =
        runTest {
            store.upsert(installedSource("a"), "")
            driver.execute(
                null,
                "UPDATE installedSourceEntity SET rating = 'weird', medium = 'hologram', hostsJson = 'oops', " +
                    "settingsSchemaJson = 'oops', pinnedFeedIdsJson = '{}', ratingOverride = 'weird' WHERE id = 'a'",
                0,
            )

            val read = store.get("a")!!

            assertEquals(SourceContentRating.Safe, read.rating)
            assertEquals(SourceMedium.Comics, read.medium)
            assertEquals(emptyList(), read.hosts)
            assertEquals(emptyList(), read.settingsSchema)
            assertEquals(emptyList(), read.pinnedFeedIds)
            assertEquals(SourceContentRating.Safe, read.ratingOverride)
        }

    @Test
    fun `delete leaves other sources and their code alone`() =
        runTest {
            store.upsert(installedSource("a"), "code a")
            store.upsert(installedSource("b"), "code b")

            store.delete("a")

            assertEquals(listOf("b"), store.installed.first().map { it.id })
            assertEquals("code b", store.sourceCode("b"))
        }
}
