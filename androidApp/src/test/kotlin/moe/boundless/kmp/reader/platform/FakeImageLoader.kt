package moe.boundless.kmp.reader.platform

import android.graphics.Canvas
import coil3.ComponentRegistry
import coil3.Image
import coil3.ImageLoader
import coil3.decode.DataSource
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.request.Disposable
import coil3.request.ImageRequest
import coil3.request.ImageResult
import coil3.request.SuccessResult

/** A picture that draws nothing, for a cache entry and a result. */
internal object FakeImage : Image {
    override val size: Long = 4L
    override val width: Int = 1
    override val height: Int = 1
    override val shareable: Boolean = true

    override fun draw(canvas: Canvas) = Unit
}

/** A loader that records what it is asked and answers from [answer]. It has a real, empty memory cache so a test can see it stay empty. */
internal class FakeImageLoader : ImageLoader {
    val requests = mutableListOf<ImageRequest>()
    var shutdowns = 0
    var answer: (ImageRequest) -> ImageResult = { request -> SuccessResult(FakeImage, request, DataSource.NETWORK) }

    override val defaults: ImageRequest.Defaults = ImageRequest.Defaults()
    override val components: ComponentRegistry = ComponentRegistry()
    override val memoryCache: MemoryCache = MemoryCache.Builder().maxSizeBytes(MEMORY_BYTES).build()
    override val diskCache: DiskCache? = null

    override fun enqueue(request: ImageRequest): Disposable = throw UnsupportedOperationException()

    override suspend fun execute(request: ImageRequest): ImageResult {
        requests += request
        return answer(request)
    }

    override fun shutdown() {
        shutdowns++
    }

    override fun newBuilder(): ImageLoader.Builder = throw UnsupportedOperationException()

    /** Puts a picture in the memory cache, as a page on screen would. */
    fun cachePicture(key: String) {
        memoryCache[MemoryCache.Key(key)] = MemoryCache.Value(FakeImage)
    }

    private companion object {
        const val MEMORY_BYTES = 1_000_000L
    }
}
