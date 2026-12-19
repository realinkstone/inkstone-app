package moe.boundless.data.account.sync

import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import moe.boundless.data.account.AccountRig
import moe.boundless.data.account.SessionStore
import moe.boundless.data.account.response
import moe.boundless.data.account.session
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant

class ReadStateCloudTest {
    private suspend fun kotlinx.coroutines.test.TestScope.cloud(body: String): Pair<AccountRig, ReadStateCloud> {
        val rig = AccountRig { response(body) }
        SessionStore(rig.secrets).write(session())
        rig.repository.restore()
        return rig to DefaultReadStateCloud(rig.repository, CloudHistoryApi(rig.transport, "Test/1.0"))
    }

    private fun row(
        chapter: String,
        updated: String,
        synced: String?,
    ) =
        """{"source_id":"ext","manga_id":"m1","chapter_id":"$chapter","completed":true,"page_index":0,"time_read_ms":0,"updated_at":"$updated"${
            synced?.let { ""","synced_at":"$it"""" } ?: ""
        }}"""

    @Test
    fun `the pull asks what reached the server since the visit and falls back to the device time for rows from before the column`() =
        runTest {
            val (rig, cloud) = cloud("[]")

            cloud.pull(1_000_000L)

            val url =
                rig.transport.requests
                    .last { "reading_progress" in it.url }
                    .url
            assertTrue("synced_at.gt." in url, url)
            assertTrue("and(synced_at.is.null,updated_at.gt." in url, url)
            assertTrue("order=synced_at.asc.nullsfirst" in url, url)
        }

    @Test
    fun `the newest time is the server's arrival time and not the time the reading device gave`() =
        runTest {
            // Read offline at 12:00, uploaded at 13:00: the device said 12:00, the server saw 13:00.
            val offline = row("c1", updated = "2026-10-29T12:00:00Z", synced = "2026-10-29T13:00:00Z")
            val (_, cloud) = cloud("[$offline]")

            val brought = (cloud.pull(0L) as Outcome.Success).value

            assertEquals(Instant.parse("2026-10-29T13:00:00Z").toEpochMilliseconds(), brought.newestEpochMillis)
            assertEquals(
                Instant.parse("2026-10-29T12:00:00Z").toEpochMilliseconds(),
                brought.bySeries
                    .getValue(SeriesRef("ext", "m1"))
                    .single()
                    .atEpochMillis,
                "the mark keeps the time the reader made it, for conflicts",
            )
        }

    @Test
    fun `a row from before the column has no arrival time and counts by its own`() =
        runTest {
            val old = row("c1", updated = "2026-10-20T08:00:00Z", synced = null)
            val (_, cloud) = cloud("[$old]")

            val brought = (cloud.pull(0L) as Outcome.Success).value

            assertEquals(Instant.parse("2026-10-20T08:00:00Z").toEpochMilliseconds(), brought.newestEpochMillis)
        }
}
