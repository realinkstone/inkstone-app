package moe.boundless.data.sources.install

import kotlinx.coroutines.flow.first
import moe.boundless.core.preferences.ContentPreferences

/**
 * The install lock over the saved unlock flag. It reads the same `unrestrictedUnlocked` the content rules read, on every
 * ask, so the lock and the rules cannot disagree and a flag that changes applies to the very next install.
 */
internal class PreferenceRestrictedContentGate(
    private val preferences: ContentPreferences,
) : RestrictedContentGate {
    override suspend fun isUnlocked(): Boolean = preferences.settings.first().unrestrictedUnlocked
}
