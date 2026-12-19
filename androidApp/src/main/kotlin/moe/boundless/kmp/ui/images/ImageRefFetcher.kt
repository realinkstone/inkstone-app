package moe.boundless.kmp.ui.images

import coil3.Extras
import coil3.ImageLoader
import coil3.decode.DataSource
import coil3.decode.ImageSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.SourceFetchResult
import coil3.network.NetworkClient
import coil3.network.NetworkFetcher
import coil3.network.httpHeaders
import coil3.request.Options
import coil3.toUri
import moe.boundless.core.images.ImageDescrambleGateway
import moe.boundless.core.images.ImageRef
import moe.boundless.core.images.ImageRequest
import moe.boundless.core.images.ImageRequestResolver
import moe.boundless.core.model.parseWebUrl
import okio.Buffer
import okio.Path.Companion.toPath

/**
 * What the fetcher needs, each behind a [Lazy] so nothing is built until a picture is actually fetched: the resolver and
 * the gateway come out of Koin and may open the database, and the HTTP client is only needed on a cache miss.
 */
internal class ImageRefFetcherDependencies(
    val resolver: Lazy<ImageRequestResolver>,
    val gateway: Lazy<ImageDescrambleGateway>,
    val client: Lazy<NetworkClient>,
    val network: NetworkFetcher.Factory,
)

/** Makes the [ImageRefFetcher] for each [ImageRef] Coil could not find in a cache. */
internal class ImageRefFetcherFactory(
    private val dependencies: ImageRefFetcherDependencies,
) : Fetcher.Factory<ImageRef> {
    override fun create(
        data: ImageRef,
        options: Options,
        imageLoader: ImageLoader,
    ): Fetcher = ImageRefFetcher(data, options, imageLoader, dependencies)
}

/**
 * Fetches the bytes of an [ImageRef]. Coil runs this only after both caches missed, on its fetcher dispatcher, so this is
 * where the resolver may read the saved session: it never runs on the main thread and never for a picture already drawn.
 *
 * A reference marked scrambled takes the descramble path, which is the only user of [ImageDescrambleGateway]. Every other
 * picture is handed to Coil's own network fetcher with the resolved headers, so it streams to the disk cache and the bytes
 * never pass through Kotlin (ADR 0008).
 */
internal class ImageRefFetcher(
    private val ref: ImageRef,
    private val options: Options,
    private val imageLoader: ImageLoader,
    private val dependencies: ImageRefFetcherDependencies,
) : Fetcher {
    override suspend fun fetch(): FetchResult? {
        // A page saved by a download is a file, named `file://` and then its absolute path (never URL encoded).
        if (ref.url.startsWith(FILE_PREFIX)) return fetchFile(ref.url.removePrefix(FILE_PREFIX))
        // Every other picture is http or https; anything else shows the placeholder (ADR 0011, rule 2).
        require(parseWebUrl(ref.url) != null) { NOT_WEB_ADDRESS }
        val request = dependencies.resolver.value.resolve(ref)
        return if (request.descramble) fetchScrambled(request) else fetchPlain(request)
    }

    private suspend fun fetchPlain(request: ImageRequest): FetchResult? {
        val extras =
            options.extras
                .newBuilder()
                .set(Extras.Key.httpHeaders, coilHeaders(request))
                .build()
        val fetcher = dependencies.network.create(request.url.toUri(), options.copy(extras = extras), imageLoader)
        requireNotNull(fetcher) { NOT_WEB_ADDRESS }
        return fetcher.fetch()
    }

    // The saved bytes of a page go to the decoder as they are: the download put a scrambled page back in order before it kept it.
    private fun fetchFile(path: String): FetchResult =
        SourceFetchResult(ImageSource(path.toPath(), options.fileSystem), mimeType = null, dataSource = DataSource.DISK)

    private suspend fun fetchScrambled(request: ImageRequest): FetchResult {
        val bytes = fetchDescrambled(dependencies.client.value, request, dependencies.gateway.value)
        val source = ImageSource(Buffer().write(bytes), options.fileSystem)
        return SourceFetchResult(source, mimeType = null, dataSource = DataSource.NETWORK)
    }

    private companion object {
        const val NOT_WEB_ADDRESS = "Only http and https pictures and saved pages are loaded."
        const val FILE_PREFIX = "file://"
    }
}
