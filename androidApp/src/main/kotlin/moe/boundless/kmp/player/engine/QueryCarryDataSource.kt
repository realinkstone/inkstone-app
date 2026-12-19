package moe.boundless.kmp.player.engine

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener

/**
 * Asks for the addresses a stream's playlists leave its own query out of with that query, once a host has refused one (see
 * [StreamHeaders.learnFrom]). It sits on the network side of the cache, so the cache keeps the addresses as the playlists wrote them
 * and a token that changes between plays does not split it. A stream no host refuses is passed through as it is.
 */
@OptIn(UnstableApi::class)
internal class QueryCarryDataSource(
    private val upstream: DataSource,
    private val headers: StreamHeaders,
) : DataSource {
    override fun addTransferListener(transferListener: TransferListener) = upstream.addTransferListener(transferListener)

    override fun open(dataSpec: DataSpec): Long {
        val asked = dataSpec.uri.toString()
        val first = headers.carried(asked)
        try {
            return upstream.open(if (first == asked) dataSpec else dataSpec.withUri(Uri.parse(first)))
        } catch (refusal: HttpDataSource.InvalidResponseCodeException) {
            // An address that already had the query is refused for another reason.
            if (first != asked) throw refusal
            val again = headers.learnFrom(asked, refusal.responseCode) ?: throw refusal
            upstream.close()
            return upstream.open(dataSpec.withUri(Uri.parse(again)))
        }
    }

    override fun read(
        buffer: ByteArray,
        offset: Int,
        length: Int,
    ): Int = upstream.read(buffer, offset, length)

    override fun getUri(): Uri? = upstream.uri

    override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders

    override fun close() = upstream.close()

    /** Gives each reader its own wrapper over a source of [upstream]. */
    class Factory(
        private val upstream: DataSource.Factory,
        private val headers: StreamHeaders,
    ) : DataSource.Factory {
        override fun createDataSource(): DataSource = QueryCarryDataSource(upstream.createDataSource(), headers)
    }
}
