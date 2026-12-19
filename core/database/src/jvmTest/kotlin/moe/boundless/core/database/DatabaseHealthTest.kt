package moe.boundless.core.database

import app.cash.sqldelight.db.AfterVersion
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.db.SqlSchema
import moe.boundless.core.database.sql.BoundlessDatabase
import java.io.File
import java.nio.file.Files
import java.sql.DriverManager
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

/** A schema of three versions that notes what it was asked, so each rule of the file driver shows without the real migrations. */
private class NotedSchema : SqlSchema<QueryResult.Value<Unit>> {
    val asked = mutableListOf<String>()
    override val version: Long = 3

    override fun create(driver: SqlDriver): QueryResult.Value<Unit> {
        asked += "create"
        return QueryResult.Unit
    }

    override fun migrate(
        driver: SqlDriver,
        oldVersion: Long,
        newVersion: Long,
        vararg callbacks: AfterVersion,
    ): QueryResult.Value<Unit> {
        asked += "migrate $oldVersion to $newVersion"
        return QueryResult.Unit
    }
}

/** A database file from a newer build: refused and left as it is, read out of each driver's own words, and told to the app once. */
class DatabaseHealthTest {
    private val directory = Files.createTempDirectory("boundless-health").toFile()
    private val file = File(directory, "boundless.db")
    private val drivers = mutableListOf<SqlDriver>()
    private val known = BoundlessDatabase.Schema.version

    private fun open(): SqlDriver = createFileDriver(file.absolutePath).also { drivers += it }

    @AfterTest
    fun close() {
        drivers.forEach { it.close() }
        directory.deleteRecursively()
    }

    // Reads and writes the version with a connection of its own, as another build of the app would.
    private fun version(set: Long? = null): Long =
        DriverManager.getConnection("jdbc:sqlite:${file.absolutePath}").use { connection ->
            connection.createStatement().use { statement ->
                if (set != null) statement.execute("PRAGMA user_version = $set")
                statement.executeQuery("PRAGMA user_version").use { rows -> if (rows.next()) rows.getLong(1) else 0L }
            }
        }

    private fun writtenByNewerBuild() {
        open().close()
        drivers.clear()
        version(set = known + 1)
    }

    @Test
    fun `a file from a newer build is refused and keeps its version`() {
        writtenByNewerBuild()

        val refused = assertFailsWith<DatabaseNewerException> { open() }

        assertEquals(known + 1, refused.found)
        assertEquals(known, refused.known)
        // Stamped down to this build's version, the newer build would run its migrations again over tables that have them.
        assertEquals(known + 1, version())
    }

    @Test
    fun `a new file gets the real schema and opens again at this build's version`() {
        open().close()
        drivers.clear()
        assertEquals(known, version())

        open()

        assertEquals(known, version())
    }

    @Test
    fun `a new file is created and a current one is opened as it is`() {
        val schema = NotedSchema()

        openFileDriver(file.absolutePath, schema).close()
        assertEquals(listOf("create"), schema.asked)
        assertEquals(schema.version, version())

        schema.asked.clear()
        drivers += openFileDriver(file.absolutePath, schema)
        assertEquals(emptyList(), schema.asked)
        assertEquals(schema.version, version())
    }

    @Test
    fun `an older file is migrated from its own version and stamped with this build's`() {
        val schema = NotedSchema()
        openFileDriver(file.absolutePath, schema).close()
        version(set = 1)
        schema.asked.clear()

        drivers += openFileDriver(file.absolutePath, schema)

        assertEquals(listOf("migrate 1 to 3"), schema.asked)
        assertEquals(schema.version, version())
    }

    @Test
    fun `a newer file is refused before the schema is asked anything`() {
        val schema = NotedSchema()
        openFileDriver(file.absolutePath, schema).close()
        version(set = 4)
        schema.asked.clear()

        assertFailsWith<DatabaseNewerException> { openFileDriver(file.absolutePath, schema) }

        assertEquals(emptyList(), schema.asked)
        assertEquals(4, version())
    }

    @Test
    fun `the health of a file this build can use is usable`() {
        assertEquals(DatabaseState.Usable, DatabaseHealth { open() }.state)
    }

    @Test
    fun `the health of a file from a newer build names both versions and asks the driver once`() {
        writtenByNewerBuild()
        var asked = 0
        val health =
            DatabaseHealth {
                asked += 1
                // The object graph wraps what a factory throws.
                try {
                    open()
                } catch (failure: DatabaseNewerException) {
                    throw IllegalStateException("Could not create the driver", failure)
                }
            }

        assertEquals(DatabaseState.Newer(found = known + 1, known = known), health.state)
        assertEquals(DatabaseState.Newer(found = known + 1, known = known), health.state)
        assertEquals(1, asked)
    }

    @Test
    fun `a refusal is read out of each driver's own words and nothing else is taken for one`() {
        val apple = DatabaseVersions.newer(IllegalStateException("Database version 18 newer than config version 17"))
        assertEquals(18L to 17L, apple?.let { it.found to it.known })

        val android = DatabaseVersions.newer(RuntimeException("Can't downgrade database from version 9 to 7"))
        assertEquals(9L to 7L, android?.let { it.found to it.known })

        val wrapped =
            DatabaseVersions.newer(
                RuntimeException("outer", IllegalStateException("Database version 3 newer than config version 2")),
            )
        assertEquals(3L to 2L, wrapped?.let { it.found to it.known })

        assertNull(DatabaseVersions.newer(IllegalStateException("database is locked")))
        assertNull(DatabaseVersions.newer(RuntimeException()))
    }
}
