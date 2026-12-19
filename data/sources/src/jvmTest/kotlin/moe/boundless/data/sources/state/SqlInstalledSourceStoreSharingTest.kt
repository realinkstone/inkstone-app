package moe.boundless.data.sources.state

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlCursor
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.db.SqlPreparedStatement
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import moe.boundless.core.database.createInMemoryDriver
import moe.boundless.core.database.sql.BoundlessDatabase
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.testing.FakeClock
import moe.boundless.data.sources.fakes.installedSource
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

/** Many screens collect the installed list: they share one query and one decode, and an unchanged list is not sent again. */
class SqlInstalledSourceStoreSharingTest {
    private class CountingDriver(
        private val delegate: SqlDriver,
    ) : SqlDriver by delegate {
        var queries = 0

        override fun <R> executeQuery(
            identifier: Int?,
            sql: String,
            mapper: (SqlCursor) -> QueryResult<R>,
            parameters: Int,
            binders: (SqlPreparedStatement.() -> Unit)?,
        ): QueryResult<R> {
            queries++
            return delegate.executeQuery(identifier, sql, mapper, parameters, binders)
        }
    }

    private val driver = CountingDriver(createInMemoryDriver())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val store = SqlInstalledSourceStore(BoundlessDatabase(driver), ImmediateDispatchers, FakeClock(), scope)

    @AfterTest
    fun stop() {
        scope.cancel()
    }

    @Test
    fun `two collectors cause one query`() =
        runTest {
            store.upsert(installedSource("a"), "code")
            val before = driver.queries
            val first = mutableListOf<List<InstalledSource>>()
            val second = mutableListOf<List<InstalledSource>>()

            val one = launch(Dispatchers.Unconfined) { store.installed.collect { first += it } }
            val two = launch(Dispatchers.Unconfined) { store.installed.collect { second += it } }

            assertEquals(1, driver.queries - before)
            assertEquals(listOf("a"), first.single().map { it.id })
            assertEquals(first, second)
            one.cancel()
            two.cancel()
        }

    @Test
    fun `a change reaches every collector with one more query`() =
        runTest {
            store.upsert(installedSource("a"), "code")
            val first = mutableListOf<List<InstalledSource>>()
            val second = mutableListOf<List<InstalledSource>>()
            val one = launch(Dispatchers.Unconfined) { store.installed.collect { first += it } }
            val two = launch(Dispatchers.Unconfined) { store.installed.collect { second += it } }
            val before = driver.queries

            store.setPinned("a", true)

            assertEquals(1, driver.queries - before)
            assertEquals(listOf(false, true), first.map { it.single().pinned })
            assertEquals(first, second)
            one.cancel()
            two.cancel()
        }

    @Test
    fun `a write that changes nothing emits nothing`() =
        runTest {
            store.upsert(installedSource("a"), "code")
            val seen = mutableListOf<List<InstalledSource>>()
            val job = launch(Dispatchers.Unconfined) { store.installed.collect { seen += it } }

            store.setEnabled("a", true)
            store.setAlwaysIncognito("a", false)

            assertEquals(1, seen.size)
            job.cancel()
        }

    @Test
    fun `the write count moves before a write returns`() =
        runTest {
            store.upsert(installedSource("a"), "code")
            val before = store.writeCount!!

            store.setAllowAllHosts("a", true)
            val afterSwitch = store.writeCount!!
            store.delete("a")

            assertNotEquals(before, afterSwitch)
            assertNotEquals(afterSwitch, store.writeCount)
        }
}
