package moe.boundless.desktop.reader

import moe.boundless.core.common.Outcome
import moe.boundless.core.images.ImageRef
import moe.boundless.feature.reader.platform.PageWarmer

/** Cache Ahead and the next chapter's lookahead: the page is fetched into the reader's folder and not decoded, so a warm never costs memory. */
internal class DesktopPageWarmer(
    private val files: ReaderPageFiles,
) : PageWarmer {
    override suspend fun warm(
        ref: ImageRef,
        targetWidthPx: Int,
    ): Outcome<Unit> = files.warm(ref)
}
