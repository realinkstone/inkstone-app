package moe.boundless.data.library.backup.history

import app.cash.sqldelight.db.QueryResult
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.data.testing.FakeTrackingLinks
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** The contract against the fake that feature tests use, so the fake is held to what the real port does. */
class FakeTrackingLinksContractTest : TrackingLinksContract() {
    override fun newHarness(): LinksHarness = FakeLinksHarness()

    @Test
    fun `a fake that fails answers every call with its error and changes nothing`() =
        runTest {
            val fake = FakeTrackingLinks()
            fake.failWith = AppError.Storage("disk")

            assertEquals(Outcome.Failure(AppError.Storage("disk")), fake.merge(sequenceOf(link("a"))))
            assertEquals(Outcome.Failure(AppError.Storage("disk")), fake.linkedTitles())
            assertEquals(Outcome.Failure(AppError.Storage("disk")), fake.preview(sequenceOf(link("a"))))
            assertEquals(listOf(Outcome.Failure(AppError.Storage("disk"))), fake.export().toList())
            assertEquals(emptyList(), fake.links)
        }

    @Test
    fun `a seeded fake lists what it was given`() =
        runTest {
            val fake = FakeTrackingLinks()
            fake.seed(link("b"), link("a"))

            assertEquals(listOf("a", "b"), fake.links.map { it.series.mangaId })
        }
}

/** What only the SQL port does: the creation time, and how it fails. */
class SqlTrackingLinksTest {
    private val harness = SqlLinksHarness()
    private val db = harness.db

    @AfterTest
    fun close() = harness.close()

    @Test
    fun `a stored link carries the time it was restored`() =
        runTest {
            harness.links.merge(sequenceOf(link("a"))).ok()

            val times = ArrayList<Long>()
            db.driver.executeQuery(
                null,
                "SELECT createdAtEpochMillis FROM trackingLinkEntity",
                { cursor ->
                    while (cursor.next().value) times += cursor.getLong(0) ?: 0L
                    QueryResult.Unit
                },
                0,
            )
            assertEquals(listOf(5_000L), times)
        }

    @Test
    fun `a sequence that fails rolls the merge back and answers a storage failure`() =
        runTest {
            harness.links.merge(sequenceOf(link("keep"))).ok()
            val broken =
                sequence {
                    yield(link("a"))
                    error("the file ended in the middle")
                }

            val failed = harness.links.merge(broken)

            assertIs<AppError.Storage>(assertIs<Outcome.Failure>(failed).error)
            assertEquals(listOf(link("keep")), harness.links.exported())
            assertTrue(harness.log.entries.any { it.level == LogLevel.Error && "the file ended" in it.message })
        }

    @Test
    fun `a database that refuses answers failures and never throws`() =
        runTest {
            db.driver.execute(null, "DROP TABLE trackingLinkEntity", 0)

            val failed = harness.links.linkedTitles()

            assertEquals("Your tracker links could not be read for the backup. Try again.", assertIs<Outcome.Failure>(failed).error.message)
            assertIs<AppError.Storage>(assertIs<Outcome.Failure>(harness.links.merge(sequenceOf(link("a")))).error)
            assertEquals(0, harness.links.count())
            assertEquals(
                1,
                harness.links
                    .export()
                    .toList()
                    .size,
            )
        }
}
