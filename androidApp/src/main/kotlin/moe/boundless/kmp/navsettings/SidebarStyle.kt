package moe.boundless.kmp.navsettings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import moe.boundless.core.preferences.SidebarPreferences
import org.koin.compose.koinInject

/** Test tags of the sidebar style choice, shared by the Navigation page and the introduction. */
internal object SidebarStyleTags {
    const val STANDARD = "sidebar_style_standard"
    const val CINEMATIC = "sidebar_style_cinematic"

    fun of(cinematic: Boolean): String = if (cinematic) CINEMATIC else STANDARD
}

/** Whether the docked sidebar is the slim cinematic rail, and how to change it. Device local. */
@Immutable
internal class CinematicSidebar(
    val on: Boolean,
    val set: (Boolean) -> Unit,
)

/** The cinematic setting as the shell keeps it: read once here and written back through the preferences. */
@Composable
internal fun rememberCinematicSidebar(): CinematicSidebar {
    val preferences = koinInject<SidebarPreferences>()
    val scope = rememberCoroutineScope()
    val on by preferences.cinematic.collectAsStateWithLifecycle(initialValue = false)
    return remember(on, preferences) { CinematicSidebar(on) { value -> scope.launch { preferences.setCinematic(value) } } }
}
