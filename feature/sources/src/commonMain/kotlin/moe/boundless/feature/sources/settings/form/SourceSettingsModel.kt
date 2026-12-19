package moe.boundless.feature.sources.settings.form

import moe.boundless.core.common.NavRequest
import moe.boundless.core.common.UserMessage
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.parseWebUrl
import moe.boundless.feature.sources.settings.AccountUi
import moe.boundless.feature.sources.settings.SettingsPhase
import moe.boundless.feature.sources.settings.SourceHeaderUi
import moe.boundless.feature.sources.settings.SourceSettingsDestination
import moe.boundless.feature.sources.settings.SourceSettingsUiState

/**
 * Everything a source's settings screen is made of before it is rendered: what the stores last said and what the reader did
 * since. The state holder changes this one value and renders it off the main thread, so two writers never race over the
 * state. [values] stay in here: a secure value is read when the form is rendered and never leaves this class.
 */
internal data class SourceSettingsModel(
    /** The installed source, or null before the list arrived and after the source left it. */
    val source: InstalledSource? = null,
    val installedLoaded: Boolean = false,
    /** The stored text of each key the reader set, secrets included. */
    val values: Map<String, String> = emptyMap(),
    val valuesLoaded: Boolean = false,
    val loggedIn: Boolean = false,
    /** A login or a clear of the saved login is running. */
    val accountBusy: Boolean = false,
    val isRemoving: Boolean = false,
    /** This screen removed the source. */
    val removed: Boolean = false,
    val message: UserMessage? = null,
    val navRequest: NavRequest<SourceSettingsDestination>? = null,
)

/** The address the account row logs in to: the source's website when it is an http or https address, else null. */
internal fun InstalledSource.loginSite(): String? = website?.takeIf { parseWebUrl(it) != null }

/** The state the view shows for this model. Pure, so it can run on any thread. [canLogIn] is whether a web view host exists. */
internal fun SourceSettingsModel.toUiState(canLogIn: Boolean): SourceSettingsUiState {
    val phase =
        when {
            removed -> SettingsPhase.Removed

            !installedLoaded -> SettingsPhase.Loading

            // A source that left the list for any reason closes the screen, not only one this screen removed.
            source == null -> SettingsPhase.Removed

            !valuesLoaded -> SettingsPhase.Loading

            else -> SettingsPhase.Ready
        }
    val installed = source
    if (installed == null) {
        return SourceSettingsUiState(phase = phase, isRemoving = isRemoving, message = message, navRequest = navRequest)
    }
    return SourceSettingsUiState(
        phase = phase,
        header = installed.toHeader(),
        groups = installed.settingsSchema.toGroupsUi(values),
        enabled = installed.enabled,
        alwaysIncognito = installed.alwaysIncognito,
        ratingOverride = installed.ratingOverride,
        allowAllHosts = installed.allowAllHosts,
        declaredHosts = installed.hosts,
        account =
            installed.loginSite()?.let { site ->
                AccountUi(website = site, canLogIn = canLogIn, loggedIn = loggedIn, busy = accountBusy)
            },
        isRemoving = isRemoving,
        message = message,
        navRequest = navRequest,
    )
}

private fun InstalledSource.toHeader(): SourceHeaderUi =
    SourceHeaderUi(
        id = id,
        name = name,
        version = version,
        language = language,
        description = description,
        icon = iconUrl?.let { ImageRef(url = it, sourceId = id) },
        declaredRating = rating,
        website = website,
    )
