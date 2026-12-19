package moe.boundless.feature.reader.activity

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.security.SafetyLens
import moe.boundless.core.model.security.SafetySurface
import moe.boundless.core.preferences.AppLockPreferences
import moe.boundless.data.content.ContentAccess
import moe.boundless.data.sources.state.InstalledSourceRepository

/**
 * Whether the open series may be named on a card outside the app, the same rule as the downloads card: with App Lock on nothing is
 * named, and a series the Source Safety rules hide from the Home Widget level is not named either.
 */
public data class ReadingCardPrivacy(
    val locked: Boolean = false,
    private val lens: SafetyLens = SafetyLens.Plain,
) {
    /** Whether [series] must show as a generic reading. */
    public fun hides(series: SeriesRef): Boolean =
        locked || lens.hides(SafetySurface.HomeWidget, series.sourceId, null, mangaId = series.mangaId)

    /** Building them. */
    public companion object {
        /** Nothing hidden. */
        public val Open: ReadingCardPrivacy = ReadingCardPrivacy()

        /** The privacy now and after every change of App Lock, of the content rules or of the installed sources. */
        public fun follow(
            content: ContentAccess,
            installed: InstalledSourceRepository,
            appLock: AppLockPreferences,
        ): Flow<ReadingCardPrivacy> =
            combine(
                appLock.settings.map { it.isEnabled },
                combine(content.rules, installed.installed) { rules, sources -> SafetyLens.of(rules, sources) },
            ) { locked, lens -> ReadingCardPrivacy(locked, lens) }.distinctUntilChanged()
    }
}
