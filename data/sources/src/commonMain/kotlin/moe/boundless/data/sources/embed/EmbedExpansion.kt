package moe.boundless.data.sources.embed

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.VideoStream
import moe.boundless.data.sources.failure.NetworkTexts

/** One entry of `getVideos` as the source sent it: a stream to play, or an embed page to open first. */
internal sealed interface VideoItem {
    data class Plain(
        val stream: VideoStream,
    ) : VideoItem

    data class Embed(
        val entry: EmbedEntry,
    ) : VideoItem
}

private const val MAX_PARALLEL = 4

/**
 * Replaces each embed entry of [items] with the streams [embeds] opens for it, in the order the source listed them. Plain entries
 * pass through untouched. An embed that is skipped is one Warning through [warn]; the viewer's call fails only when nothing
 * is left to play and an embed was skipped, with the most useful of the reasons (a security check first, then the network,
 * a host that is not allowed, the rest). A stream whose address is already in the list is dropped from an embed's result.
 *
 * A player page with no resolver comes back as a pending stream (type `embed`), after every other stream, in the order the source
 * listed them and once per page address. It counts as something to play, so it keeps the call from failing.
 *
 * Embeds are opened up to four at a time, so one slow player does not hold up the others.
 */
internal suspend fun expandEmbeds(
    sourceId: String,
    items: List<VideoItem>,
    embeds: EmbedStreams,
    warn: (String) -> Unit,
): Outcome<List<VideoStream>> {
    if (items.none { it is VideoItem.Embed }) return Outcome.Success(items.map { (it as VideoItem.Plain).stream })
    val results =
        coroutineScope {
            val gate = Semaphore(MAX_PARALLEL)
            items
                .map { item ->
                    async { (item as? VideoItem.Embed)?.let { gate.withPermit { embeds.resolve(sourceId, it.entry) } } }
                }.awaitAll()
        }
    val out = mutableListOf<VideoStream>()
    val pending = mutableListOf<VideoStream>()
    val seen = items.filterIsInstance<VideoItem.Plain>().mapTo(HashSet()) { it.stream.url }
    val skipped = mutableListOf<Skip>()
    items.forEachIndexed { index, item ->
        when (item) {
            is VideoItem.Plain -> {
                out += item.stream
            }

            is VideoItem.Embed -> {
                val host = item.entry.host ?: item.entry.url
                when (val result = results[index]) {
                    is EmbedResult.Streams -> out += result.streams.filter { seen.add(it.url) }
                    is EmbedResult.Pending -> if (seen.add(result.stream.url)) pending += result.stream
                    is EmbedResult.NoResolver -> skipped += Skip(host, "no resolver", AppError.Source("No resolver for $host"), host)
                    is EmbedResult.Skipped -> skipped += Skip(host, result.error.message, result.error, null)
                    null -> Unit
                }
            }
        }
    }
    skipped.forEach { warn("getVideos: Embed ${it.host}: ${it.reason}") }
    if (out.isEmpty() && pending.isEmpty() && skipped.isNotEmpty()) return Outcome.Failure(failureOf(skipped))
    return Outcome.Success(out + pending)
}

private class Skip(
    val host: String,
    val reason: String,
    val error: AppError,
    /** The host, when no resolver opens it. */
    val unresolved: String?,
)

// A check the viewer can finish comes first, then a network problem, then a host the source may not reach. The rest say so in one sentence.
private fun failureOf(skipped: List<Skip>): AppError {
    skipped.firstNotNullOfOrNull { it.error as? AppError.Challenge }?.let { return it }
    skipped.firstNotNullOfOrNull { it.error.takeIf { error -> error is AppError.Network || error is AppError.Http } }?.let { return it }
    skipped.firstNotNullOfOrNull { it.error as? AppError.Blocked }?.let { return it }
    val unresolved = skipped.mapNotNull { it.unresolved }.distinct()
    val others = skipped.filter { it.unresolved == null }.map { it.error.message }.distinct()
    val parts = listOfNotNull(NetworkTexts.names(unresolved)?.let { "No resolver for $it" }) + others
    return AppError.Source(parts.joinToString("; "))
}
