package moe.boundless.core.database

import app.cash.sqldelight.db.QueryResult
import moe.boundless.core.database.sql.BoundlessDatabase
import moe.boundless.core.database.sql.InstalledSourceEntityQueries
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Proves migration 2 builds the tables and that the queries the source stores rely on behave. */
class SourceTablesTest {
    private val driver = createInMemoryDriver()
    private val database = BoundlessDatabase(driver)
    private val sources: InstalledSourceEntityQueries = database.installedSourceEntityQueries

    private fun install(
        id: String,
        version: String = "1.0.0",
    ) {
        database.transaction {
            sources.insertListing(
                id,
                id,
                version,
                "https://repo",
                "comics",
                null,
                null,
                null,
                "safe",
                null,
                null,
                "[]",
                "[]",
                sources.nextSortOrder().executeAsOne(),
                1L,
                1L,
            )
            sources.updateListing(id, version, "https://repo", "comics", null, null, null, "safe", null, null, "[]", "[]", 2L, id)
        }
    }

    @Test
    fun `a first install lands at the end of the list`() {
        install("a")
        install("b")

        assertEquals(listOf("a", "b"), sources.selectAll().executeAsList().map { it.id })
    }

    @Test
    fun `a reinstall replaces the listing and keeps the switches and the place`() {
        install("a")
        install("b")
        sources.setEnabled(0, "a")
        sources.setAllowAllHosts(1, "a")
        sources.setRatingOverride("mature", "a")
        sources.setPinnedFeedIds("[\"popular\"]", "a")

        install("a", version = "2.0.0")

        val row = sources.selectById("a").executeAsOne()
        assertEquals("2.0.0", row.version)
        assertEquals(0L, row.enabled)
        assertEquals(1L, row.allowAllHosts)
        assertEquals("mature", row.ratingOverride)
        assertEquals("[\"popular\"]", row.pinnedFeedIdsJson)
        assertEquals(listOf("a", "b"), sources.selectAll().executeAsList().map { it.id })
    }

    @Test
    fun `pinned sources list first then manual order`() {
        install("a")
        install("b")
        install("c")

        sources.setPinned(1, "c")
        assertEquals(listOf("c", "a", "b"), sources.selectAll().executeAsList().map { it.id })

        sources.setSortOrder(5, "a")
        sources.setSortOrder(1, "b")
        assertEquals(listOf("c", "b", "a"), sources.selectAll().executeAsList().map { it.id })
    }

    @Test
    fun `code is stored apart and deleted on its own`() {
        install("a")
        database.installedSourceCodeEntityQueries.upsertCode("a", "module.exports = {}")

        assertEquals("module.exports = {}", database.installedSourceCodeEntityQueries.selectCode("a").executeAsOne())
        database.installedSourceCodeEntityQueries.deleteCode("a")
        assertNull(database.installedSourceCodeEntityQueries.selectCode("a").executeAsOneOrNull())
    }

    @Test
    fun `settings are kept per source and cleared per source`() {
        val settings = database.sourceSettingEntityQueries
        settings.upsert("a", "serverUrl", "https://one", 0)
        settings.upsert("b", "serverUrl", "https://two", 0)

        assertEquals("https://one", settings.selectOne("a", "serverUrl").executeAsOne().value_)
        settings.deleteForSource("a")

        assertNull(settings.selectOne("a", "serverUrl").executeAsOneOrNull())
        assertEquals("https://two", settings.selectOne("b", "serverUrl").executeAsOne().value_)
    }

    @Test
    fun `a secret setting keeps its flag and no value`() {
        val settings = database.sourceSettingEntityQueries
        settings.upsert("a", "password", "", 1)
        settings.upsert("a", "username", "alice", 0)

        val rows = settings.selectForSource("a").executeAsList().associateBy { it.key }

        assertEquals(1L, rows.getValue("password").secret)
        assertEquals("", rows.getValue("password").value_)
        assertEquals(0L, rows.getValue("username").secret)
        assertEquals("alice", rows.getValue("username").value_)
    }

    @Test
    fun `a setting that becomes secret is replaced in place`() {
        val settings = database.sourceSettingEntityQueries
        settings.upsert("a", "token", "plain", 0)

        settings.upsert("a", "token", "", 1)

        assertEquals(1, settings.selectForSource("a").executeAsList().size)
        assertEquals(1L, settings.selectOne("a", "token").executeAsOne().secret)
    }

    @Test
    fun `a challenge session is replaced for the same origin`() {
        val sessions = database.challengeSessionEntityQueries
        sessions.upsert("https://a.example", "Agent/1", "cookieBridge", 10L, 20L)
        sessions.upsert("https://a.example", "Agent/2", "webviewPassthrough", 11L, null)

        val row = sessions.selectByOrigin("https://a.example").executeAsOne()
        assertEquals("Agent/2", row.userAgent)
        assertEquals("webviewPassthrough", row.mode)
        assertNull(row.expiresAtEpochMillis)
        assertEquals(1, sessions.selectAll().executeAsList().size)
    }

    @Test
    fun `no table keeps a cookie or a source state value`() {
        val tables = mutableListOf<String>()
        driver.executeQuery(
            null,
            "SELECT name FROM sqlite_master WHERE type = 'table'",
            { cursor ->
                while (cursor.next().value) tables += cursor.getString(0).orEmpty()
                QueryResult.Unit
            },
            0,
        )

        assertTrue("sourceStateEntity" !in tables)
        val columns = mutableListOf<String>()
        driver.executeQuery(
            null,
            "SELECT name FROM pragma_table_info('challengeSessionEntity')",
            { cursor ->
                while (cursor.next().value) columns += cursor.getString(0).orEmpty()
                QueryResult.Unit
            },
            0,
        )
        assertTrue("cookieHeader" !in columns)
    }
}
