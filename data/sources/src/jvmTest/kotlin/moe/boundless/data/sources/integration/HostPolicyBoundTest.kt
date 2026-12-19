package moe.boundless.data.sources.integration

import moe.boundless.core.common.commonModule
import moe.boundless.core.database.databaseModule
import moe.boundless.core.js.jsModule
import moe.boundless.core.security.securityModule
import moe.boundless.core.webview.webViewHostModule
import moe.boundless.data.sources.engine.HostPolicy
import moe.boundless.data.sources.engine.policy.InstalledSourceHostPolicy
import moe.boundless.data.sources.engine.realTime
import moe.boundless.data.sources.sourcesDataModule
import org.koin.dsl.koinApplication
import kotlin.test.Test
import kotlin.test.assertIs

/**
 * The modules an app lists, and nothing else. `sourcesCompositionRoot` of the other tests lists the host policy by hand,
 * which hid that `sourcesDataModule` did not bind it: the first engine an app loaded would have failed to resolve it.
 */
class HostPolicyBoundTest {
    @Test
    fun `an app that lists only the shipped modules gets the real host policy`() =
        realTime {
            val app =
                koinApplication {
                    modules(
                        listOf(commonModule, jsModule, databaseModule, securityModule, webViewHostModule) +
                            realNetworkModules() +
                            sourcesDataModule,
                    )
                }
            try {
                assertIs<InstalledSourceHostPolicy>(app.koin.get<HostPolicy>())
            } finally {
                app.close()
            }
        }
}
