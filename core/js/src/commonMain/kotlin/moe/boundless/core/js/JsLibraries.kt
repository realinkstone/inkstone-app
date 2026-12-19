package moe.boundless.core.js

import moe.boundless.core.js.bundles.CheerioBundle
import moe.boundless.core.js.bundles.CryptoJsBundle

/**
 * The libraries every source gets as globals, shipped as text. Evaluate [cheerio] and [cryptoJs] into a runtime before
 * the source's own code. Both are unmodified esbuild bundles of the npm packages, the same files the Flutter app ships.
 */
public object JsLibraries {
    /** `cheerio` 1.2 (`dist/browser/slim.js`) as an IIFE that defines the `cheerio` global. Needs `atob` first. */
    public fun cheerio(): String = cheerioText

    /** `crypto-js` 4.2.0 as an IIFE that defines the `CryptoJS` global. */
    public fun cryptoJs(): String = cryptoJsText

    // Joined from the generated chunks once, not on every engine load.
    private val cheerioText: String by lazy { CheerioBundle.source() }
    private val cryptoJsText: String by lazy { CryptoJsBundle.source() }

    // Internal: only the module's own test needs them, to prove the generated chunks rejoin to the original files.
    internal val cheerioSha256: String get() = CheerioBundle.SHA256
    internal val cryptoJsSha256: String get() = CryptoJsBundle.SHA256
    internal val cheerioLength: Int get() = CheerioBundle.LENGTH
    internal val cryptoJsLength: Int get() = CryptoJsBundle.LENGTH
}
