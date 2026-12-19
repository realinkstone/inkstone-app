package moe.boundless.kmp.player.engine

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.DatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import moe.boundless.kmp.player.logic.VideoCacheKeys
import moe.boundless.kmp.player.progress.PlayerPrefs
import java.io.File

/**
 * The disk cache of the video the viewer streams: parts they watched are kept, so a seek back or a replay does not fetch them again.
 * It lives in `cacheDir/video`, where the system may reclaim it, and holds at most the size the viewer chose, the least recently used
 * going first. With the size Off nothing is read or written. Saved episodes do not use it: they have their own store, and the
 * download manager never reads this one.
 *
 * The cache is opened the first time a request needs it, with the size chosen at that moment, so a new size applies the next time
 * the app starts (Off applies at once). A cache that cannot be opened leaves the video playing without it.
 */
@OptIn(UnstableApi::class)
internal class VideoCache(
    private val context: Context,
    private val prefs: PlayerPrefs,
    private val database: DatabaseProvider,
) {
    private val folder = File(context.cacheDir, DIRECTORY)
    private val lock = Any()
    private var cache: SimpleCache? = null
    private var broken = false

    /**
     * [upstream] with the cache in front of it. Media (segments and files) of an http or https address goes through the cache while the
     * size is not Off; playlists, subtitle files, every other address and every request while Off go to [upstream] as they are. The key
     * of an entry is built from the address alone ([VideoCacheKeys]), never from a header: the headers are added below this layer.
     */
    fun wrap(upstream: DataSource.Factory): DataSource.Factory =
        DataSource.Factory {
            RoutingDataSource { spec ->
                val store = if (VideoCacheKeys.cacheable(spec.uri.toString())) open() else null
                if (store == null) {
                    upstream.createDataSource()
                } else {
                    CacheDataSource
                        .Factory()
                        .setCache(store)
                        .setUpstreamDataSourceFactory(upstream)
                        .setCacheKeyFactory(::keyOf)
                        .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
                        .createDataSource()
                }
            }
        }

    /** The bytes the cache takes on disk. */
    suspend fun usedBytes(): Long =
        withContext(Dispatchers.IO) {
            synchronized(lock) { cache?.cacheSpace } ?: folder.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        }

    /** Empties the cache. What is playing right now is fetched again. */
    suspend fun clear() {
        withContext(Dispatchers.IO) {
            synchronized(lock) {
                val live = cache
                if (live == null) {
                    folder.deleteRecursively()
                } else {
                    live.keys.toList().forEach { key -> runCatching { live.removeResource(key) } }
                }
            }
        }
    }

    // A layer above may have put the whole address in as the key, which is the default, not a choice: that one is replaced by ours.
    private fun keyOf(spec: DataSpec): String {
        val address = spec.uri.toString()
        return spec.key?.takeIf { it != address } ?: VideoCacheKeys.keyOf(address)
    }

    private fun open(): SimpleCache? {
        val size = prefs.videoCacheSize
        if (!size.enabled) return null
        synchronized(lock) {
            cache?.let { return it }
            if (broken) return null
            return try {
                folder.mkdirs()
                SimpleCache(folder, LeastRecentlyUsedCacheEvictor(size.bytes), database).also { cache = it }
            } catch (failure: Exception) {
                Log.w(TAG, "The video cache could not be opened.", failure)
                broken = true
                null
            }
        }
    }

    companion object {
        /** The folder under the cache directory. */
        const val DIRECTORY = "video"
        private const val TAG = "VideoCache"
    }
}

/**
 * A data source that picks, for each request, the source that serves it. [choose] sees the request and returns a fresh source; the
 * source is closed with this one. Transfer listeners go to whichever source serves the request.
 */
@OptIn(UnstableApi::class)
private class RoutingDataSource(
    private val choose: (DataSpec) -> DataSource,
) : DataSource {
    private val listeners = ArrayList<TransferListener>()
    private var active: DataSource? = null

    override fun addTransferListener(transferListener: TransferListener) {
        listeners += transferListener
    }

    override fun open(dataSpec: DataSpec): Long {
        val source = choose(dataSpec)
        listeners.forEach(source::addTransferListener)
        active = source
        return source.open(dataSpec)
    }

    override fun read(
        buffer: ByteArray,
        offset: Int,
        length: Int,
    ): Int = checkNotNull(active) { "read before open" }.read(buffer, offset, length)

    override fun getUri(): Uri? = active?.uri

    override fun getResponseHeaders(): Map<String, List<String>> = active?.responseHeaders ?: emptyMap()

    override fun close() {
        val source = active
        active = null
        source?.close()
    }
}
