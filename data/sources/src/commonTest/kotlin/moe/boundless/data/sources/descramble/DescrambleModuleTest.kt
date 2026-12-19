package moe.boundless.data.sources.descramble

import moe.boundless.core.common.DispatcherProvider
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import kotlin.test.Test
import kotlin.test.assertIs
import kotlin.test.assertSame

/** The descramble module binds the shared descrambler over the platform's codec. */
class DescrambleModuleTest {
    private fun container() =
        koinApplication {
            modules(module { single<DispatcherProvider> { DescrambleTestDispatchers } }, descrambleModule)
        }

    @Test
    fun `the module provides the shared descrambler`() {
        val app = container()
        try {
            assertIs<DefaultImageDescrambler>(app.koin.get<ImageDescrambler>())
        } finally {
            app.close()
        }
    }

    @Test
    fun `the module provides the platform codec`() {
        val app = container()
        try {
            assertIs<RasterCodec>(app.koin.get<RasterCodec>())
        } finally {
            app.close()
        }
    }

    @Test
    fun `the descrambler is one shared instance`() {
        val app = container()
        try {
            assertSame(app.koin.get<ImageDescrambler>(), app.koin.get<ImageDescrambler>())
        } finally {
            app.close()
        }
    }
}
