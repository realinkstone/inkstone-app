package moe.boundless.data.servers.kavita

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.data.servers.ServerConfig
import moe.boundless.data.servers.ServerSecrets
import moe.boundless.data.servers.ServerTransports
import moe.boundless.data.servers.loginOf
import moe.boundless.data.servers.pushResultOf
import moe.boundless.data.servers.sync.PendingProgress
import moe.boundless.data.servers.sync.ProgressPusher
import moe.boundless.data.servers.sync.PushResult

/**
 * Sends the reading progress of a Kavita server: a finished chapter, an unread one, or the page the reader is on. Kavita wants the
 * series, volume and library beside the chapter, so each chapter is looked up once and the answer kept for the run.
 */
internal class KavitaProgressPusher(
    private val secrets: ServerSecrets,
    private val transports: ServerTransports,
    private val sessions: KavitaSessions,
) : ProgressPusher {
    private val lock = Mutex()
    private val known = HashMap<String, KavitaChapterInfo>()

    override suspend fun push(
        config: ServerConfig,
        entry: PendingProgress,
    ): PushResult {
        val api =
            KavitaApi(config.id, config.baseUrl, transports.get(config.id, config.pinnedCertSha256), sessions) { loginOf(config, secrets) }
        val info =
            when (val answer = infoOf(api, config.id, entry.bookId)) {
                is Outcome.Failure -> return pushResultOf(answer)
                is Outcome.Success -> answer.value
            }
        val chapterId = entry.bookId.toIntOrNull() ?: return PushResult.Gone
        val answer =
            when (entry.kind) {
                PendingProgress.Kind.Complete -> {
                    api.markRead(KavitaMarkReadBody(info.seriesId, chapterId))
                }

                PendingProgress.Kind.Unread -> {
                    api.markUnread(KavitaMarkUnreadBody(info.seriesId, volumeIds = emptyList(), chapterIds = listOf(chapterId)))
                }

                // The reader counts pages from 1, Kavita from 0.
                PendingProgress.Kind.Page -> {
                    api.saveProgress(
                        KavitaProgressBody(
                            volumeId = info.volumeId,
                            chapterId = chapterId,
                            pageNum = ((entry.page ?: 1) - 1).coerceAtLeast(0),
                            seriesId = info.seriesId,
                            libraryId = info.libraryId,
                        ),
                    )
                }
            }
        return pushResultOf(answer)
    }

    private suspend fun infoOf(
        api: KavitaApi,
        serverId: String,
        chapterId: String,
    ): Outcome<KavitaChapterInfo> {
        val key = "$serverId/$chapterId"
        lock.withLock { known[key] }?.let { return Outcome.Success(it) }
        if (chapterId.toIntOrNull() == null) return Outcome.Failure(AppError.NotFound("This chapter is not on your server."))
        val answer = api.chapterInfo(chapterId)
        if (answer is Outcome.Success) lock.withLock { known[key] = answer.value }
        return answer
    }
}
