package moe.boundless.core.webview

import org.koin.core.module.Module
import org.koin.dsl.module

/** Holds the registry the UI installs its [WebViewHost] in. The composition root lists it next to the other core modules. */
public val webViewHostModule: Module =
    module {
        single { WebViewHostRegistry() }
        // The platform installs its hidden page sniffer here; until then no player page is opened.
        single { EmbedSnifferRegistry() }
        single<EmbedSniffer> { get<EmbedSnifferRegistry>() }
    }
