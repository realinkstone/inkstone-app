package moe.boundless.data.sources.images

import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.Outcome
import moe.boundless.core.images.ImageDescrambleGateway
import moe.boundless.core.images.ImageRequestResolver
import moe.boundless.core.tracing.Tracer
import moe.boundless.core.webview.WebViewHostRegistry
import moe.boundless.data.sources.descramble.ImageDescrambler
import moe.boundless.data.sources.engine.HostPolicy
import moe.boundless.data.sources.fakes.FakeChallengeSessionStore
import moe.boundless.data.sources.fakes.FakeHostPolicy
import moe.boundless.data.sources.fakes.FakeImageDescrambler
import moe.boundless.data.sources.fakes.FakeWebViewHost
import moe.boundless.data.sources.webview.ChallengeSessionStore
import org.koin.core.KoinApplication
import org.koin.core.module.Module
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertSame

/** The module binds the two contracts over what the source layer binds, with the tracer optional. */
class ImagesDataModuleTest {
    private val needs =
        module {
            single<HostPolicy> { FakeHostPolicy() }
            single<ChallengeSessionStore> { FakeChallengeSessionStore() }
            single { WebViewHostRegistry() }
            single<ImageDescrambler> { FakeImageDescrambler() }
            single<DispatcherProvider> { InlineDispatchers }
        }

    private fun container(vararg extra: Module): KoinApplication = koinApplication { modules(listOf(needs, imagesDataModule) + extra) }

    @Test
    fun `the module provides the source resolver`() {
        val app = container()
        try {
            assertIs<SourceImageRequestResolver>(app.koin.get<ImageRequestResolver>())
        } finally {
            app.close()
        }
    }

    @Test
    fun `the module provides the descramble gateway`() {
        val app = container()
        try {
            assertIs<DefaultImageDescrambleGateway>(app.koin.get<ImageDescrambleGateway>())
        } finally {
            app.close()
        }
    }

    @Test
    fun `each contract is one shared instance`() {
        val app = container()
        try {
            assertSame(app.koin.get<ImageRequestResolver>(), app.koin.get<ImageRequestResolver>())
            assertSame(app.koin.get<ImageDescrambleGateway>(), app.koin.get<ImageDescrambleGateway>())
        } finally {
            app.close()
        }
    }

    @Test
    fun `the resolver uses the registry the graph holds`() =
        runTest {
            val app = container()
            try {
                app.koin.get<WebViewHostRegistry>().host = FakeWebViewHost("FromGraph/1.0")

                val request = app.koin.get<ImageRequestResolver>().resolve(coverRef())

                assertEquals("FromGraph/1.0", request.headers["User-Agent"])
            } finally {
                app.close()
            }
        }

    @Test
    fun `a graph with no tracer still resolves and descrambles`() =
        runTest {
            val app = container()
            try {
                val outcome = app.koin.get<ImageDescrambleGateway>().descramble(byteArrayOf(1), emptyMap())

                assertIs<Outcome.Success<ByteArray>>(outcome)
            } finally {
                app.close()
            }
        }

    @Test
    fun `a tracer in the graph records the descramble span`() =
        runTest {
            val tracer = RecordingTracer()
            val app = container(module { single<Tracer> { tracer } })
            try {
                app.koin.get<ImageDescrambleGateway>().descramble(byteArrayOf(1), emptyMap())

                assertEquals(listOf("begin image.descramble", "end image.descramble"), tracer.events)
            } finally {
                app.close()
            }
        }
}
