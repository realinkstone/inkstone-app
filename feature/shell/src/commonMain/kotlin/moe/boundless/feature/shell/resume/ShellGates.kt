package moe.boundless.feature.shell.resume

import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.library.LibraryContentSettings
import moe.boundless.core.model.library.forLibrary
import moe.boundless.core.preferences.LibraryContentPreferences
import moe.boundless.data.content.ContentAccess
import moe.boundless.data.sources.state.InstalledSourceRepository
import kotlin.time.Duration

/** The [ShellGate] of the Library surface, from the three stores that decide it. */
internal class ShellGates(
    private val content: ContentAccess,
    private val libraryContent: LibraryContentPreferences,
    private val installed: InstalledSourceRepository,
) {
    /** The gate now and after every change that moves a decision. */
    val flow: Flow<ShellGate> =
        combine(content.rules, libraryContent.actions, installed.installed) { rules, actions, sources ->
            ShellGate.of(rules.forLibrary(actions), sources)
        }.distinctUntilChanged()

    /**
     * The gate as the stores say right now. A store that has not answered after [wait] is read as a fresh install would read
     * (the Flutter `liveContinueTarget` reads whatever did load), which is the cautious reading: signed out, mature titles hidden.
     */
    suspend fun current(wait: Duration): ShellGate =
        coroutineScope {
            val rules = async { withTimeoutOrNull(wait) { content.rules.first() } ?: ContentRules() }
            val actions = async { withTimeoutOrNull(wait) { libraryContent.actions.first() } ?: LibraryContentSettings() }
            val sources = async { withTimeoutOrNull(wait) { installed.installed.first() }.orEmpty() }
            ShellGate.of(rules.await().forLibrary(actions.await()), sources.await())
        }
}
