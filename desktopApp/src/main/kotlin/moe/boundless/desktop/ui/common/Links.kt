package moe.boundless.desktop.ui.common

import androidx.compose.runtime.staticCompositionLocalOf
import moe.boundless.desktop.platform.ExternalLinks

/** Hands a web address to the browser. False when it is not an address or there is no browser. A test puts a recorder in its place. */
internal val LocalLinkOpener = staticCompositionLocalOf<(String) -> Boolean> { ExternalLinks::browse }
