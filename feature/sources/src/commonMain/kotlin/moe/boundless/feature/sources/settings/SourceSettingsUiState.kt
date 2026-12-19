package moe.boundless.feature.sources.settings

import moe.boundless.core.common.NavRequest
import moe.boundless.core.common.UserMessage
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.SettingsOption
import moe.boundless.core.model.SourceContentRating

/** What the screen has: still reading, ready, or the source was removed meanwhile and the view should leave. */
public enum class SettingsPhase {
    Loading,
    Ready,
    Removed,
}

/** The card at the top of a source's settings. */
public data class SourceHeaderUi(
    val id: String,
    val name: String,
    val version: String,
    val language: String?,
    val description: String?,
    val icon: ImageRef?,
    /** The rating the source declared, which an override can raise or relabel but never change. */
    val declaredRating: SourceContentRating,
    val website: String?,
)

/**
 * One control of a source's own settings form, with its current value. A source declares the fields, the reader's values
 * come from the settings store, and a secure field's value never reaches the state: it shows only whether one is set.
 */
public sealed interface SettingsFieldUi {
    /** The key the source reads the value back with. */
    public val key: String

    /** What the reader sees as the field's name. */
    public val label: String

    /** A text box. A secure one never carries its value in the state. */
    public data class Text(
        override val key: String,
        override val label: String,
        val placeholder: String?,
        val secure: Boolean,
        /** What to show in the box. Always empty for a secure field. */
        val value: String,
        /**
         * True when a non empty value is stored. For a secure field this is the only trace of it, and while it holds the
         * view offers "Remove saved value", which sends `SetText(key, "")`.
         */
        val isSet: Boolean,
    ) : SettingsFieldUi {
        /**
         * What a view sends as `SetText(key, ...)` when the box loses focus or the reader submits [typed], or null to send
         * nothing. One rule for both platforms. A secure box starts empty even when a secret is saved, so an empty box
         * commits nothing: focusing and leaving it must not wipe the secret, and the only way to remove one is the explicit
         * "Remove saved value" action. A plain box commits only text that differs from [value], so a blur that changed
         * nothing does not reload the source.
         */
        public fun textToCommit(typed: String): String? = if (secure) typed.takeIf { it.isNotEmpty() } else typed.takeIf { it != value }
    }

    /** A switch. */
    public data class Toggle(
        override val key: String,
        override val label: String,
        val checked: Boolean,
    ) : SettingsFieldUi

    /** One choice from a list. */
    public data class Select(
        override val key: String,
        override val label: String,
        val options: List<SettingsOption>,
        val selected: String,
    ) : SettingsFieldUi

    /** Any number of choices from a list. */
    public data class MultiSelect(
        override val key: String,
        override val label: String,
        val options: List<SettingsOption>,
        val selected: List<String>,
    ) : SettingsFieldUi
}

/** A run of fields under an optional title, as the source split them with section markers. */
public data class SettingsGroupUi(
    val title: String?,
    val fields: List<SettingsFieldUi>,
)

/** The login row. Shown only for a source with a website. */
public data class AccountUi(
    val website: String,
    /** False until the app has a web view host, so the view can hide the button instead of offering one that fails. */
    val canLogIn: Boolean,
    val loggedIn: Boolean,
    val busy: Boolean,
)

/** Where a source's settings screen asks the navigation layer to go. */
public sealed interface SourceSettingsDestination {
    /** The source was removed: leave this screen. */
    public data object Close : SourceSettingsDestination
}

/** Everything a source's settings screen shows. */
public data class SourceSettingsUiState(
    val phase: SettingsPhase = SettingsPhase.Loading,
    val header: SourceHeaderUi? = null,
    val groups: List<SettingsGroupUi> = emptyList(),
    val enabled: Boolean = true,
    val alwaysIncognito: Boolean = false,
    /** The reader's correction of the rating, or null for the declared one. */
    val ratingOverride: SourceContentRating? = null,
    val allowAllHosts: Boolean = false,
    /** The hosts the source declared, for the line under the allow all switch. Empty means it declared none. */
    val declaredHosts: List<String> = emptyList(),
    val account: AccountUi? = null,
    /** A remove is running. */
    val isRemoving: Boolean = false,
    val message: UserMessage? = null,
    val navRequest: NavRequest<SourceSettingsDestination>? = null,
)

/** What the reader can do on a source's settings. */
public sealed interface SourceSettingsEvent {
    /**
     * Commit a text field. Sent when the box loses focus or the reader submits, not on every key, because a change reloads
     * the source, and only when `SettingsFieldUi.Text.textToCommit` returns the text. An empty [value] for a secure field is
     * the "Remove saved value" action. The holder ignores a [value] equal to the stored text: no write and no reload.
     */
    public data class SetText(
        val key: String,
        val value: String,
    ) : SourceSettingsEvent

    /** Writes a switch. */
    public data class SetToggle(
        val key: String,
        val checked: Boolean,
    ) : SourceSettingsEvent

    /** Writes the single choice. */
    public data class SetSelect(
        val key: String,
        val value: String,
    ) : SourceSettingsEvent

    /** Adds [value] to a multi select, or removes it when it is already chosen. */
    public data class ToggleMulti(
        val key: String,
        val value: String,
    ) : SourceSettingsEvent

    /** Turns the source on or off for Browse. */
    public data class SetEnabled(
        val enabled: Boolean,
    ) : SourceSettingsEvent

    /** Treats every chapter read from this source as incognito. */
    public data class SetAlwaysIncognito(
        val enabled: Boolean,
    ) : SourceSettingsEvent

    /** Null goes back to the declared rating. */
    public data class SetRatingOverride(
        val rating: SourceContentRating?,
    ) : SourceSettingsEvent

    /** Lets the source reach any host. The view shows it in a warning color. */
    public data class SetAllowAllHosts(
        val enabled: Boolean,
    ) : SourceSettingsEvent

    /** Starts a login in the web view. */
    public data object LogIn : SourceSettingsEvent

    /** Forgets the saved login of the source's website. */
    public data object ClearSavedLogin : SourceSettingsEvent

    /** Uninstalls the source. The view confirms first. */
    public data object Remove : SourceSettingsEvent

    /** The view showed the message with this id once. */
    public data class MessageShown(
        val id: Long,
    ) : SourceSettingsEvent

    /** The view performed the navigation request with this id. */
    public data class NavHandled(
        val id: Long,
    ) : SourceSettingsEvent
}
