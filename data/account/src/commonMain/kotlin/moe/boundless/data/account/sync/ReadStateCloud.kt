package moe.boundless.data.account.sync

import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import moe.boundless.data.account.AccountRepository
import moe.boundless.data.account.AccountState
import moe.boundless.data.library.ReadMarkChange
import moe.boundless.data.library.RemoteMark
import kotlin.time.Instant

/** What other devices changed in the read state of the reader's chapters, by title, and when the newest of them reached the server. */
public data class RemoteReadMarks(
    val bySeries: Map<SeriesRef, List<RemoteMark>>,
    val newestEpochMillis: Long,
)

/** The account's per chapter read state in the cloud: what the automatic sync sends and brings. */
public interface ReadStateCloud {
    /** Sends [changes]: a chapter marked read goes as finished, one marked unread as not finished. */
    public suspend fun push(changes: List<ReadMarkChange>): Outcome<Unit>

    /** The chapters other devices marked after [sinceEpochMillis]. A chapter in progress is not a mark, so it is left out. */
    public suspend fun pull(sinceEpochMillis: Long): Outcome<RemoteReadMarks>
}

internal class DefaultReadStateCloud(
    private val accounts: AccountRepository,
    private val api: CloudHistoryApi,
) : ReadStateCloud {
    override suspend fun push(changes: List<ReadMarkChange>): Outcome<Unit> {
        val (token, userId) = credentials() ?: return Outcome.Failure(AppError.InvalidInput("Sign in to sync your reading."))
        val marks =
            changes
                .filter { !staysOnDevice(it.series.sourceId) }
                .flatMap { change ->
                    val at = Instant.fromEpochMilliseconds(change.atEpochMillis).toString()
                    change.chapterIds.map { CloudMark(change.series, it, change.read, at) }
                }
        for (chunk in marks.chunked(PUSH_CHUNK)) {
            val sent = api.upsertMarks(token, userId, chunk)
            if (sent is Outcome.Failure) return sent
        }
        return Outcome.Success(Unit)
    }

    override suspend fun pull(sinceEpochMillis: Long): Outcome<RemoteReadMarks> {
        val (token, userId) = credentials() ?: return Outcome.Failure(AppError.InvalidInput("Sign in to sync your reading."))
        val rows =
            when (val read = api.fetchProgressSince(token, userId, Instant.fromEpochMilliseconds(sinceEpochMillis).toString())) {
                is Outcome.Failure -> return read
                is Outcome.Success -> read.value
            }
        // A row with a page is a chapter in progress, not a statement that it is unread; a finished row is always a statement.
        val marks = rows.filter { it.completed || it.pageIndex == 0 }
        return Outcome.Success(
            RemoteReadMarks(
                bySeries = marks.groupBy({ it.series }, { RemoteMark(it.chapterId, it.completed, it.updatedAtEpochMillis) }),
                // The newest arrival by the server's clock, which no device's clock can move; a row with no arrival time is judged by
                // the time its reading device gave it.
                newestEpochMillis =
                    rows.maxOfOrNull { it.syncedAtEpochMillis.takeIf { synced -> synced > 0L } ?: it.updatedAtEpochMillis } ?: 0L,
            ),
        )
    }

    private suspend fun credentials(): Pair<String, String>? {
        val userId = (accounts.state.value as? AccountState.SignedIn)?.session?.userId ?: return null
        val token = accounts.accessToken() ?: return null
        return token to userId
    }
}
