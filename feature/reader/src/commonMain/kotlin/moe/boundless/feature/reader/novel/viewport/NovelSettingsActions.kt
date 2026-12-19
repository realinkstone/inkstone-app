package moe.boundless.feature.reader.novel.viewport

import moe.boundless.core.common.runDetached
import moe.boundless.core.model.reader.NovelReaderSettings
import moe.boundless.core.preferences.reader.updateNovels
import moe.boundless.feature.reader.session.ReaderHost
import moe.boundless.feature.reader.settings.ReadingSettingsViewModel

/**
 * The novel buttons of the top bar and the Mac type size keys: a step of the type size, the Scroll and Paged switch and the page
 * turn direction. Each writes the novel settings; the open text reflows from the change, so there is nothing to move here. Used on
 * the lane only.
 */
internal class NovelSettingsActions(
    private val host: ReaderHost,
) {
    /** The text one step smaller or larger, inside 80 to 160 percent. */
    suspend fun stepFont(increase: Boolean) = write { it.withFontStep(increase) }

    /** Command and 0 on a Mac: the type size back to 100 percent. */
    suspend fun resetFont() = write { it.copy(fontSize = NovelReaderSettings().fontSize) }

    /** Scroll becomes Paged and back. Paged returns to the direction it last had. */
    suspend fun toggleLayout() = write { it.withLayout(paged = !it.readingMode.isPaged) }

    /** The other page turn direction. Scroll has none, so it changes nothing there. */
    suspend fun toggleDirection() = write { it.withDirection(rtl = !it.readingMode.isRtl) }

    // DataStore throws when the disk refuses a write, and a detached coroutine that throws ends the process.
    private suspend fun write(change: (NovelReaderSettings) -> NovelReaderSettings) {
        runDetached(onFailure = { host.message(ReadingSettingsViewModel.WRITE_FAILED, isError = true) }) {
            host.services.preferences.updateNovels(change)
        }
    }
}
