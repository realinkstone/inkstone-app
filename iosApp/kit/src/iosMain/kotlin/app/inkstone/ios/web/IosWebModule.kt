package app.inkstone.ios.web

import app.inkstone.ios.web.sniff.IosEmbedSniffer
import moe.boundless.core.webview.EmbedSnifferRegistry
import moe.boundless.core.webview.WebViewHostRegistry
import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * Installs the iPhone's web view host and player page sniffer in the engine's registries when the graph starts, the way the Android
 * and desktop apps install theirs right after it. Listed after the web view module that holds the registries.
 */
internal val iosWebModule: Module =
    module {
        single(createdAtStart = true) {
            IosWebViewHost().also { get<WebViewHostRegistry>().host = it }
        }
        single(createdAtStart = true) {
            IosEmbedSniffer().also { sniffer ->
                val registry = get<EmbedSnifferRegistry>()
                registry.sniffer = sniffer
                // A player page that needs the viewer is shown to them in a sheet.
                registry.assists = true
            }
        }
    }
