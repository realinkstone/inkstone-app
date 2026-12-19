package moe.boundless.data.sources.webview.challenge

import app.cash.sqldelight.db.SqlDriver
import moe.boundless.core.database.createInMemoryDriver
import moe.boundless.core.database.sql.BoundlessDatabase
import moe.boundless.core.testing.FakeSecretStore
import moe.boundless.core.testing.InMemoryErrorLog
import moe.boundless.data.sources.webview.ChallengeMode
import moe.boundless.data.sources.webview.ChallengeSession
import kotlin.time.Clock
import kotlin.time.Instant

/** A [Clock] that reads a lambda, so a store test moves time by changing a variable. */
internal fun clockOf(now: () -> Long): Clock =
    object : Clock {
        override fun now(): Instant = Instant.fromEpochMilliseconds(now())
    }

/**
 * One in-memory database and one secret store, shared by every store [open]ed from it. Opening a second store over the
 * same fixture is a relaunch: nothing is in memory, and what SQLite and the secret store kept is all it has.
 */
internal class SqlStoreFixture(
    var nowMillis: Long = 1_000L,
) {
    val driver: SqlDriver = createInMemoryDriver()
    val database = BoundlessDatabase(driver)
    val secrets = FakeSecretStore()
    val log = InMemoryErrorLog()
    private val queries = database.challengeSessionEntityQueries

    fun open(now: () -> Long = { nowMillis }) = SqlChallengeSessionStore(database, secrets, UnconfinedDispatchers, log, clockOf(now))

    /** Every row as text, so a test can prove what a table holds without naming the row type. */
    fun rows(): List<String> = queries.selectAll().executeAsList().map { it.toString() }

    /** The row as `origin, agent, mode, solvedAt, expiresAt`, or null when there is none. */
    fun rowOf(origin: String): List<Any?>? = queries.selectByOrigin(origin, ::columns).executeAsOneOrNull()

    private fun columns(
        origin: String,
        agent: String,
        mode: String,
        solvedAt: Long,
        expiresAt: Long?,
    ): List<Any?> = listOf(origin, agent, mode, solvedAt, expiresAt)

    fun session(
        origin: String = "https://a.example",
        cookies: String = "cf_clearance=x",
        agent: String = "Agent/1.0",
        mode: ChallengeMode = ChallengeMode.CookieBridge,
        expiresAt: Long? = 5_000,
    ) = ChallengeSession(origin, cookies, agent, mode, solvedAtEpochMillis = 1_000, expiresAtEpochMillis = expiresAt)

    /** Writes a row the way a store would have left it, without going through one. */
    fun insertRow(
        origin: String,
        mode: String,
    ) {
        queries.upsert(origin, "Agent/1.0", mode, 1_000, 5_000)
    }
}
