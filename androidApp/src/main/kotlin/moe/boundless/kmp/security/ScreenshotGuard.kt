package moe.boundless.kmp.security

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import moe.boundless.core.model.security.ScreenshotPolicy
import moe.boundless.core.model.security.TitleSafety
import moe.boundless.core.preferences.AppLockPreferences
import moe.boundless.data.library.IncognitoSession
import moe.boundless.data.library.OpenReaderSafety

/** When the window is marked secure, which blocks screenshots and screen recording and blanks the app switcher thumbnail. */
internal object ScreenshotRules {
    /**
     * Whether to secure the window. [safety] is the strictest title an open reader holds, or null with no reader open. "Mature and
     * Incognito" blocks while incognito is on or a Mature or Unrestricted title is open.
     */
    fun shouldSecure(
        policy: ScreenshotPolicy,
        incognito: Boolean,
        safety: TitleSafety?,
    ): Boolean =
        when (policy) {
            ScreenshotPolicy.Allow -> false
            ScreenshotPolicy.BlockAlways -> true
            ScreenshotPolicy.BlockBySafety -> incognito || (safety != null && safety != TitleSafety.Safe)
        }

    /** The first Android that can leave one window out of the recents snapshot without making it secure. */
    const val RECENTS_API = 33

    /**
     * Whether the window flag is set: the screenshot policy says so, or Hide in App Switcher is on a device with no recents switch,
     * where the flag is the only way to blank the snapshot.
     */
    fun flagSecure(
        secure: Boolean,
        hideInSwitcher: Boolean,
        api: Int,
    ): Boolean = secure || (hideInSwitcher && api < RECENTS_API)
}

/** Follows the Screenshots setting, incognito and the titles the open readers hold, and says whether the window is to be secure. */
internal class ScreenshotGuard(
    appLock: AppLockPreferences,
    incognito: IncognitoSession,
    openSafety: OpenReaderSafety,
) {
    /** True while Hide in App Switcher is on, so the system's own snapshot of the app is left out of the recents. */
    val hideInSwitcher: Flow<Boolean> =
        appLock.settings
            .map { it.hideInAppSwitcher }
            .distinctUntilChanged()

    /** True while the window is to be marked secure. */
    val secure: Flow<Boolean> =
        combine(
            appLock.settings
                .map {
                    it.screenshotPolicy
                }.distinctUntilChanged(),
            incognito.active,
            openSafety.strictest,
        ) { policy, active, safety ->
            ScreenshotRules.shouldSecure(policy, active, safety)
        }.distinctUntilChanged()
}
