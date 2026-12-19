package moe.boundless.data.sources.runtime

import kotlinx.coroutines.flow.MutableStateFlow
import moe.boundless.core.model.InstalledSource
import moe.boundless.data.sources.fakes.installedSource
import org.koin.core.qualifier.named
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import kotlin.test.Test
import kotlin.test.assertNotNull

/** Two modules each bind a built in part: both must stay reachable, so a part needs its own qualifier. */
class BuiltInPartsBindingTest {
    private class Part(
        private val id: String,
    ) : BuiltInSourcePart {
        override val records = MutableStateFlow<List<InstalledSource>>(listOf(installedSource(id = id).copy(builtIn = true)))

        override fun clientFor(sourceId: String): SourceClient? = null
    }

    @Test
    fun `unqualified parts replace each other which is why each part is qualified`() {
        val app =
            koinApplication {
                modules(
                    module { single<BuiltInSourcePart> { Part("local") } },
                    module { single<BuiltInSourcePart> { Part("server") } },
                    builtInSourcesModule,
                )
            }
        // Koin keeps only the last: this is the 3.6.0 bug that dropped Local Files.
        kotlin.test.assertEquals(1, app.koin.getAll<BuiltInSourcePart>().size)
    }

    @Test
    fun `qualified parts all stay`() {
        val app =
            koinApplication {
                modules(
                    module { single<BuiltInSourcePart>(named("local")) { Part("local") } },
                    module { single<BuiltInSourcePart>(named("server")) { Part("server") } },
                    builtInSourcesModule,
                )
            }
        kotlin.test.assertEquals(2, app.koin.getAll<BuiltInSourcePart>().size)
        assertNotNull(app.koin.get<BuiltInSources>())
    }
}
