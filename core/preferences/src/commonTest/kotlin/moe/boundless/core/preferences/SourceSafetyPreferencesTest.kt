package moe.boundless.core.preferences

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.security.IncognitoRule
import moe.boundless.core.model.security.SafetyHideLevel
import moe.boundless.core.model.security.SafetySurface
import moe.boundless.core.model.security.SourceSafetySettings
import moe.boundless.core.model.security.TitleSafety
import kotlin.test.Test
import kotlin.test.assertEquals

class SourceSafetyPreferencesTest {
    private val store = MemoryPreferencesStore()
    private val preferences: SourceSafetyPreferences = DataStoreSourceSafetyPreferences(store)

    @Test
    fun `a fresh install changes nothing`() =
        runTest {
            val fresh = preferences.settings.first()
            assertEquals(SourceSafetySettings().incognitoRule, fresh.incognitoRule)
            for (surface in SafetySurface.entries) assertEquals(SafetyHideLevel.Off, fresh.levelFor(surface))
        }

    @Test
    fun `every field is remembered`() =
        runTest {
            val chosen =
                SourceSafetySettings(
                    levels = SafetySurface.entries.associateWith { SafetyHideLevel.MatureAndRestricted },
                    incognitoRule = IncognitoRule.Ask,
                    incognitoMinLevel = TitleSafety.Restricted,
                    pauseTrackersWhileIncognito = true,
                    keepIncognitoAtLaunch = true,
                    hiddenSourceIds = setOf("a", "b"),
                    hideMatureFromLibrary = true,
                    hideRestrictedFromLibrary = true,
                )
            preferences.update { chosen }
            assertEquals(chosen, DataStoreSourceSafetyPreferences(store).settings.first())
        }

    @Test
    fun `an update sees the stored value so two writers do not lose each other`() =
        runTest {
            preferences.update { it.withSourceHidden("a", true) }
            preferences.update { it.withSourceHidden("b", true).withLevel(SafetySurface.UpdatesFeed, SafetyHideLevel.Restricted) }
            val read = preferences.settings.first()
            assertEquals(setOf("a", "b"), read.hiddenSourceIds)
            assertEquals(SafetyHideLevel.Restricted, read.levelFor(SafetySurface.UpdatesFeed))
        }

    @Test
    fun `a stored minimum of safe reads as the default`() =
        runTest {
            preferences.update { it.copy(incognitoMinLevel = TitleSafety.Safe) }
            assertEquals(TitleSafety.Mature, preferences.settings.first().incognitoMinLevel)
        }
}
