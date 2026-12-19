package moe.boundless.data.sources.webview

import moe.boundless.data.sources.webview.challenge.webViewChallengeModule
import moe.boundless.data.sources.webview.scripts.webViewScriptsModule
import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * Wiring for everything between the engine and the web view host. Each task fills its own module. The registry the UI
 * installs its host in comes from core:webview's `webViewHostModule`, which the composition root lists.
 */
internal val webViewModule: Module =
    module {
        includes(webViewChallengeModule, webViewScriptsModule)
    }
