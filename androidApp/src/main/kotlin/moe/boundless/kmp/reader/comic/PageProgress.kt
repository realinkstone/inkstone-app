package moe.boundless.kmp.reader.comic

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.MediaType
import okhttp3.Response
import okhttp3.ResponseBody
import okio.Buffer
import okio.BufferedSource
import okio.ForwardingSource
import okio.Source
import okio.buffer
import java.util.concurrent.ConcurrentHashMap

/**
 * Tells a page how much of its picture has come (the Flutter reader's "120 KB / 1.4 MB"). The image loader's HTTP client counts the
 * body of every picture it reads and reports the bytes under the address; a page that is loading listens for its address. The last
 * numbers of a body still being read are kept, so a page whose picture the warmer started fetching before the page came on screen
 * shows how far it has got at once instead of a bare spinner. The listener is called on the thread that reads the body (or the
 * caller of [listen]), at most every [MIN_GAP_MS] milliseconds, so it hands the numbers to the main thread itself.
 */
internal object PageProgress {
    private const val MIN_GAP_MS = 80L

    private val listeners = ConcurrentHashMap<String, (loaded: Long, total: Long?) -> Unit>()
    private val latest = ConcurrentHashMap<String, Pair<Long, Long?>>()

    /** Starts telling [listener] how far [url] has got, until [stop]. One listener to an address. A body already on its way is told at once. */
    fun listen(
        url: String,
        listener: (loaded: Long, total: Long?) -> Unit,
    ) {
        val key = key(url)
        listeners[key] = listener
        latest[key]?.let { (loaded, total) -> listener(loaded, total) }
    }

    /** Stops telling about [url]. */
    fun stop(url: String) {
        listeners.remove(key(url))
    }

    /** For tests: whether numbers are kept for [url]. */
    fun hasReading(url: String): Boolean = latest.containsKey(key(url))

    /** The interceptor the image loader's client is built with. */
    val interceptor: Interceptor =
        Interceptor { chain ->
            val response = chain.proceed(chain.request())
            val body = response.body
            if (body == null || !response.isSuccessful) {
                response
            } else {
                val key = key(chain.request().url.toString())
                response.newBuilder().body(CountingBody(body, body.contentLength().takeIf { it > 0L }, key)).build()
            }
        }

    // The body of [key] has [loaded] of [total] bytes: kept for a page that starts listening later, told to the one listening now.
    private fun report(
        key: String,
        loaded: Long,
        total: Long?,
    ) {
        latest[key] = loaded to total
        listeners[key]?.invoke(loaded, total)
    }

    private fun finished(key: String) {
        latest.remove(key)
    }

    // The address as the client spells it, so the page's own spelling and the request's meet.
    private fun key(url: String): String = url.toHttpUrlOrNull()?.toString() ?: url

    private class CountingBody(
        private val delegate: ResponseBody,
        private val total: Long?,
        private val key: String,
    ) : ResponseBody() {
        private var buffered: BufferedSource? = null

        override fun contentType(): MediaType? = delegate.contentType()

        override fun contentLength(): Long = delegate.contentLength()

        override fun source(): BufferedSource = buffered ?: counting(delegate.source()).buffer().also { buffered = it }

        override fun close() {
            finished(key)
            delegate.close()
        }

        private fun counting(source: Source): Source =
            object : ForwardingSource(source) {
                private var loaded = 0L
                private var last = 0L

                override fun read(
                    sink: Buffer,
                    byteCount: Long,
                ): Long {
                    val read = super.read(sink, byteCount)
                    if (read > 0L) {
                        loaded += read
                        val now = System.nanoTime() / NANOS_PER_MS
                        if (now - last >= MIN_GAP_MS || (total != null && loaded >= total)) {
                            last = now
                            report(key, loaded, total)
                        }
                    } else if (read == -1L) {
                        finished(key)
                    }
                    return read
                }

                override fun close() {
                    finished(key)
                    super.close()
                }
            }
    }

    private const val NANOS_PER_MS = 1_000_000L
}
