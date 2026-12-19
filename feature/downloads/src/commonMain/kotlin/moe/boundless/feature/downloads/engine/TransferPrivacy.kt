package moe.boundless.feature.downloads.engine

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import moe.boundless.core.model.downloads.DownloadRecord
import moe.boundless.core.model.security.SafetyLens
import moe.boundless.core.model.security.SafetySurface
import moe.boundless.core.preferences.AppLockPreferences
import moe.boundless.data.content.ContentAccess
import moe.boundless.data.sources.state.InstalledSourceRepository

/**
 * Whether a download may name its series outside the app: on the Lock Screen card of an iPhone and in the notification of Android.
 * With App Lock on nothing is named, and a series the Source Safety rules hide from the Home Widget level is not named either.
 */
public data class TransferPrivacy(
    val locked: Boolean = false,
    private val lens: SafetyLens = SafetyLens.Plain,
) {
    /** Whether [record] must show as a generic download. */
    public fun hides(record: DownloadRecord): Boolean =
        locked || lens.hides(SafetySurface.HomeWidget, record.chapter.series.sourceId, null, mangaId = record.chapter.series.mangaId)

    /** Building them. */
    public companion object {
        /** The title shown in place of a hidden one. */
        public const val GENERIC_TITLE: String = "Downloading"

        /** Nothing hidden. */
        public val Open: TransferPrivacy = TransferPrivacy()

        /** The privacy now and after every change of App Lock, of the content rules or of the installed sources. */
        public fun follow(
            content: ContentAccess,
            installed: InstalledSourceRepository,
            appLock: AppLockPreferences,
        ): Flow<TransferPrivacy> =
            combine(
                appLock.settings.map { it.isEnabled },
                combine(content.rules, installed.installed) { rules, sources -> SafetyLens.of(rules, sources) },
            ) { locked, lens -> TransferPrivacy(locked, lens) }.distinctUntilChanged()
    }
}
