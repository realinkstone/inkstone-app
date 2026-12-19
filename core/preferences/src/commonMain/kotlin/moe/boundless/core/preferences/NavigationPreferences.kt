package moe.boundless.core.preferences

import kotlinx.coroutines.flow.Flow
import moe.boundless.core.model.navigation.NavLayout
import moe.boundless.core.model.navigation.SidebarPreference

/**
 * Which tabs the shell shows, in what order, and the switches around them (the Flutter `NavLayoutStore`). One typed value so
 * a screen reads it once and a write changes the fields it names (`update { it.moved(0, 2) }`) atomically. A value this build
 * does not know, and a damaged one, reads as its repaired default; a fresh install is `NavLayout()`.
 */
public interface NavLayoutPreferences {
    /** The layout now and after every change. */
    public val layout: Flow<NavLayout>

    /** Applies [change] to the stored layout in one atomic write. */
    public suspend fun update(change: (NavLayout) -> NavLayout)
}

/**
 * Whether a tablet window docks the sidebar (the Flutter `SidebarPreference` in the appearance settings), and whether this
 * device ever summoned it (the Flutter `SidebarHintStore`), so the edge hint shown at launch can stop. Both are device local.
 */
public interface SidebarPreferences {
    /** The preference now and after every change. A fresh install, and a name this build does not know, is `Auto`. */
    public val preference: Flow<SidebarPreference>

    /** Saves the preference. */
    public suspend fun setPreference(preference: SidebarPreference)

    /** Whether the reader has summoned the sidebar on this device at least once. */
    public val summonLearned: Flow<Boolean>

    /** Records that the reader summoned the sidebar, which stops the launch hint. */
    public suspend fun markSummonLearned()

    /** Whether a docked sidebar folds to a slim rail of icons, the cinematic style. Device local; a fresh install is off. */
    public val cinematic: Flow<Boolean>

    /** Saves whether the docked sidebar is the cinematic rail. */
    public suspend fun setCinematic(on: Boolean)
}

/** Which tab bar the phone draws. Device local; a fresh install is the platform's glass bar. */
public interface NavBarStylePreferences {
    /** The style now and after every change. */
    public val style: Flow<moe.boundless.core.model.navigation.NavBarStyle>

    /** Saves the style. */
    public suspend fun setStyle(style: moe.boundless.core.model.navigation.NavBarStyle)
}
