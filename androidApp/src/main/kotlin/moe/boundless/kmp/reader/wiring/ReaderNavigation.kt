package moe.boundless.kmp.reader.wiring

import androidx.compose.runtime.Stable
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.feature.reader.ReaderDestination
import moe.boundless.feature.reader.settings.ReadingSettingsKind
import moe.boundless.kmp.navigation.TabsActions

/**
 * Where the reader's navigation requests go (design 5.7): the four places a [ReaderDestination] can name, as the lambdas of the
 * shell. The route performs what the holder asks for through [perform] and then acknowledges it, so this holds no state and a JVM
 * test drives it with recorders.
 */
@Stable
internal class ReaderNavigation(
    private val close: () -> Unit,
    private val openComments: (ChapterRef) -> Unit,
    private val openSeries: (SeriesRef) -> Unit,
    private val openReadingSettings: (ReadingSettingsKind) -> Unit,
    private val openTextReplace: () -> Unit = {},
) {
    /** Does what [destination] asks for. */
    fun perform(destination: ReaderDestination) {
        when (destination) {
            ReaderDestination.Close -> close()
            is ReaderDestination.OpenComments -> openComments(destination.chapter)
            is ReaderDestination.OpenSeries -> openSeries(destination.series)
            is ReaderDestination.ReadingSettings -> openReadingSettings(destination.kind)
            ReaderDestination.TextReplace -> openTextReplace()
        }
    }

    /** The shell's own wiring of the four places. */
    companion object {
        /** The navigation over the shell's [actions]: Close pops, the series replaces the reader, the settings push over it. */
        fun over(actions: TabsActions): ReaderNavigation =
            ReaderNavigation(
                close = actions::back,
                openComments = actions::openComments,
                openSeries = actions::leaveReaderForSeries,
                openReadingSettings = actions::openReadingSettings,
                openTextReplace = actions::openTextReplace,
            )
    }
}
