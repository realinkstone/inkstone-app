package moe.boundless.feature.settings.search

import moe.boundless.feature.settings.SettingsDestination

/**
 * One searchable setting: a [label] and an optional [subtitle] that live under [section] on the page [destination] opens. Several
 * settings share a page, so a destination repeats; an entry says "this term is somewhere on that page". [aliases] are words that find
 * the entry without being shown, for the name another app or an older version gave the setting.
 */
public data class SettingsSearchEntry(
    val label: String,
    val section: String,
    val destination: SettingsDestination,
    val subtitle: String? = null,
    val aliases: String = "",
    /** The one app that has this setting, or null when both do. */
    val onlyOn: SettingsPlatform? = null,
)
