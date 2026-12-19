package moe.boundless.desktop.ui.security

import androidx.compose.runtime.Composable
import moe.boundless.desktop.ui.nav.Route

/** The page of a security route: the shared Mint pages draw their own header. */
@Composable
internal fun SecurityPage(route: Route) {
    when (route) {
        Route.SourceSafety -> SourceSafetyPage()
        Route.ParentalControls -> ParentalPage()
        Route.AppLock -> AppLockPage()
        Route.SourcePreferences -> SourcePreferencesPage()
        Route.ContentSettings -> ContentSettingsPage()
        Route.Notifications -> NotificationsPage()
        else -> Unit
    }
}
