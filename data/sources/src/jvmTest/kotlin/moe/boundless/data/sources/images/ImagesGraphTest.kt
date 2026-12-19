package moe.boundless.data.sources.images

import kotlinx.coroutines.CompletableDeferred
import moe.boundless.core.images.DescrambleCallback
import moe.boundless.core.images.ImageDescrambleGateway
import moe.boundless.core.images.ImageRef
import moe.boundless.core.images.ImageRequest
import moe.boundless.core.images.ImageRequestBridge
import moe.boundless.core.images.ImageRequestCallback
import moe.boundless.core.images.ImageRequestResolver
import moe.boundless.core.images.imagesModule
import moe.boundless.core.tracing.Tracer
import moe.boundless.core.tracing.tracingModule
import moe.boundless.data.sources.engine.realTime
import moe.boundless.data.sources.fakes.installedSource
import moe.boundless.data.sources.integration.realNetworkModules
import moe.boundless.data.sources.integration.sourcesCompositionRoot
import moe.boundless.data.sources.state.InstalledSourceStore
import moe.boundless.data.sources.webview.ChallengeSessionStore
import org.koin.core.Koin
import org.koin.core.module.Module
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame

/**
 * The image contracts out of the modules an app lists: the source layer's composition root, the tracing module and the
 * images module. A missing or mistyped binding fails here and not when the first picture is requested.
 */
class ImagesGraphTest {
    private fun withGraph(
        extra: List<Module> = listOf(tracingModule, imagesModule),
        block: suspend (Koin) -> Unit,
    ) = realTime {
        val app = koinApplication { modules(sourcesCompositionRoot(realNetworkModules()) + extra) }
        try {
            block(app.koin)
        } finally {
            app.close()
        }
    }

    private suspend fun ImageRequestBridge.requestFor(ref: ImageRef): ImageRequest {
        val resolved = CompletableDeferred<ImageRequest>()
        resolve(ref, ImageRequestCallback { resolved.complete(it) })
        return resolved.await()
    }

    @Test
    fun `the resolver the gateway and the bridge resolve`() =
        withGraph { koin ->
            assertIs<SourceImageRequestResolver>(koin.get<ImageRequestResolver>())
            assertIs<DefaultImageDescrambleGateway>(koin.get<ImageDescrambleGateway>())
            koin.get<ImageRequestBridge>()
        }

    @Test
    fun `the resolver and the gateway are single instances`() =
        withGraph { koin ->
            assertSame(koin.get<ImageRequestResolver>(), koin.get<ImageRequestResolver>())
            assertSame(koin.get<ImageDescrambleGateway>(), koin.get<ImageDescrambleGateway>())
            assertSame(koin.get<ImageRequestBridge>(), koin.get<ImageRequestBridge>())
        }

    @Test
    fun `a graph without the tracing module still resolves both contracts`() =
        withGraph(extra = listOf(imagesModule)) { koin ->
            assertIs<SourceImageRequestResolver>(koin.get<ImageRequestResolver>())
            assertIs<DefaultImageDescrambleGateway>(koin.get<ImageDescrambleGateway>())
        }

    @Test
    fun `the bridge resolves a picture through the real policy and the real session store`() =
        withGraph { koin ->
            koin.get<InstalledSourceStore>().upsert(installedSource(id = "ext", hosts = listOf("cdn.example.com")), "code")
            koin.get<ChallengeSessionStore>().save(
                imageSession("https://cdn.example.com", cookies = "cf_clearance=abc", agent = "Solved/2.0"),
            )
            koin.get<ChallengeSessionStore>().save(imageSession("https://cdn.other.example", cookies = "other=1", agent = "Other/2.0"))
            val bridge = koin.get<ImageRequestBridge>()

            val reachable =
                bridge.requestFor(
                    coverRef(url = "https://cdn.example.com/a.jpg", headers = mapOf("Authorization" to "Bearer t")),
                )
            val refused =
                bridge.requestFor(
                    coverRef(url = "https://cdn.other.example/a.jpg", headers = mapOf("Authorization" to "Bearer t")),
                )

            assertEquals("cf_clearance=abc", reachable.headers["Cookie"])
            assertEquals("Solved/2.0", reachable.headers["User-Agent"])
            assertEquals("Bearer t", reachable.headers["Authorization"])
            assertNull(refused.headers["Cookie"])
            assertNull(refused.headers["Authorization"])
            assertEquals("Mozilla/5.0 (compatible)", refused.headers["User-Agent"])
        }

    @Test
    fun `the bridge descrambles through the gateway under the tracer the app lists last`() {
        val tracer = RecordingTracer()
        withGraph(extra = listOf(tracingModule, module { single<Tracer> { tracer } }, imagesModule)) { koin ->
            val outcome = CompletableDeferred<ByteArray?>()

            koin.get<ImageRequestBridge>().descramble(
                byteArrayOf(5, 6),
                emptyMap(),
                null,
                DescrambleCallback { bytes, _ -> outcome.complete(bytes) },
            )

            assertContentEquals(byteArrayOf(5, 6), outcome.await())
            assertEquals(listOf("begin image.descramble", "end image.descramble"), tracer.events)
        }
    }
}
