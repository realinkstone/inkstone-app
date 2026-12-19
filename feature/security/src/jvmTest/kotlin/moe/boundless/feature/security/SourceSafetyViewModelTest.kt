package moe.boundless.feature.security

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.ContentSettings
import moe.boundless.core.model.SourceContentRating
import moe.boundless.core.model.security.IncognitoRule
import moe.boundless.core.model.security.SafetyHideLevel
import moe.boundless.core.model.security.SafetySurface
import moe.boundless.core.model.security.SourceSafetySettings
import moe.boundless.core.model.security.TitleSafety
import moe.boundless.data.testing.FakeContentAccess
import moe.boundless.data.testing.FakeIncognitoSession
import moe.boundless.data.testing.FakeInstalledSourceRepository
import moe.boundless.data.testing.FakeSourceSafetyPreferences
import moe.boundless.data.testing.testInstalled
import moe.boundless.feature.security.safety.LaunchIncognito
import moe.boundless.feature.security.safety.SafetySurfaceOffers
import moe.boundless.feature.security.safety.SourceSafetyEvent
import moe.boundless.feature.security.safety.SourceSafetyViewModel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class SourceSafetyViewModelTest {
    private class Rig(
        dispatcher: kotlinx.coroutines.CoroutineDispatcher,
        initial: SourceSafetySettings,
        unlocked: Boolean,
    ) {
        val preferences = FakeSourceSafetyPreferences(initial)
        val incognito = FakeIncognitoSession()
        val content = FakeContentAccess(ContentRules(ContentSettings(unrestrictedUnlocked = unlocked)))
        val installed =
            FakeInstalledSourceRepository(
                listOf(testInstalled("a", "Asura"), testInstalled("m", "Mature Hub", rating = SourceContentRating.Mature)),
            )
        val model = SourceSafetyViewModel(preferences, incognito, content, installed, OneDispatcher(dispatcher))
    }

    private fun pageTest(
        initial: SourceSafetySettings = SourceSafetySettings(),
        unlocked: Boolean = false,
        block: suspend TestScope.(Rig) -> Unit,
    ) = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val rig = Rig(dispatcher, initial, unlocked)
            runCurrent()
            block(rig)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `the page lists the surfaces this app has, in order`() =
        pageTest { rig ->
            val state = rig.model.state.value
            assertTrue(state.isLoaded)
            assertEquals(
                listOf(SafetySurface.UpdateNotifications, SafetySurface.HistoryAndContinue, SafetySurface.UpdatesFeed),
                state.surfaces.map { it.surface },
            )
        }

    @Test
    fun `a surface a platform offers comes first and goes with the offer`() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            Dispatchers.setMain(dispatcher)
            try {
                val offered = MutableStateFlow(listOf(SafetySurface.DiscordPresence))
                val model =
                    SourceSafetyViewModel(
                        FakeSourceSafetyPreferences(SourceSafetySettings()),
                        FakeIncognitoSession(),
                        FakeContentAccess(),
                        FakeInstalledSourceRepository(),
                        OneDispatcher(dispatcher),
                        SafetySurfaceOffers(offered),
                    )
                runCurrent()
                assertEquals(
                    listOf(
                        SafetySurface.DiscordPresence,
                        SafetySurface.UpdateNotifications,
                        SafetySurface.HistoryAndContinue,
                        SafetySurface.UpdatesFeed,
                    ),
                    model.state.value.surfaces
                        .map { it.surface },
                )

                offered.value = emptyList()
                runCurrent()
                assertEquals(
                    SourceSafetyViewModel.SURFACES,
                    model.state.value.surfaces
                        .map { it.surface },
                )
            } finally {
                Dispatchers.resetMain()
            }
        }

    @Test
    fun `unrestricted is offered only once unlocked or already chosen`() {
        assertEquals(
            listOf(SafetyHideLevel.Off, SafetyHideLevel.MatureAndRestricted),
            SourceSafetyViewModel.levelOptions(false, SafetyHideLevel.Off),
        )
        assertEquals(
            listOf(SafetyHideLevel.Off, SafetyHideLevel.Restricted, SafetyHideLevel.MatureAndRestricted),
            SourceSafetyViewModel.levelOptions(true, SafetyHideLevel.Off),
        )
        assertEquals(
            listOf(SafetyHideLevel.Off, SafetyHideLevel.Restricted, SafetyHideLevel.MatureAndRestricted),
            SourceSafetyViewModel.levelOptions(false, SafetyHideLevel.Restricted),
        )
    }

    @Test
    fun `a level is written at once and read back`() =
        pageTest { rig ->
            rig.model.onEvent(SourceSafetyEvent.SetLevel(SafetySurface.UpdatesFeed, SafetyHideLevel.MatureAndRestricted))
            runCurrent()
            assertEquals(SafetyHideLevel.MatureAndRestricted, rig.preferences.now.levelFor(SafetySurface.UpdatesFeed))
            assertEquals(
                SafetyHideLevel.MatureAndRestricted,
                rig.model.state.value.surfaces
                    .single {
                        it.surface ==
                            SafetySurface.UpdatesFeed
                    }.level,
            )
        }

    @Test
    fun `the library hide and the incognito choices write through`() =
        pageTest { rig ->
            rig.model.onEvent(SourceSafetyEvent.SetHideMature(true))
            rig.model.onEvent(SourceSafetyEvent.SetHideRestricted(true))
            rig.model.onEvent(SourceSafetyEvent.SetRule(IncognitoRule.Ask))
            rig.model.onEvent(SourceSafetyEvent.SetMinLevel(TitleSafety.Restricted))
            rig.model.onEvent(SourceSafetyEvent.SetPauseTrackers(true))
            rig.model.onEvent(SourceSafetyEvent.SetKeepIncognitoAtLaunch(true))
            runCurrent()
            val now = rig.preferences.now
            assertTrue(
                now.hideMatureFromLibrary && now.hideRestrictedFromLibrary && now.pauseTrackersWhileIncognito && now.keepIncognitoAtLaunch,
            )
            assertEquals(IncognitoRule.Ask, now.incognitoRule)
            assertEquals(TitleSafety.Restricted, now.incognitoMinLevel)
        }

    @Test
    fun `the minimum level offers unrestricted only when unlocked or chosen`() {
        pageTest { rig -> assertEquals(listOf(TitleSafety.Mature), rig.model.state.value.incognitoMinOptions) }
        pageTest(unlocked = true) { rig ->
            assertEquals(listOf(TitleSafety.Mature, TitleSafety.Restricted), rig.model.state.value.incognitoMinOptions)
        }
    }

    @Test
    fun `sources are listed with their rating, and hiding one counts it`() =
        pageTest { rig ->
            val sources = rig.model.state.value.sources
            assertEquals(listOf("Asura", "Mature Hub"), sources.map { it.name })
            assertEquals(listOf(null, "Mature"), sources.map { it.ratingLabel })
            rig.model.onEvent(SourceSafetyEvent.SetSourceHidden("m", true))
            runCurrent()
            assertEquals(1, rig.model.state.value.hiddenSourceCount)
            assertTrue(
                rig.model.state.value.sources
                    .single { it.id == "m" }
                    .hidden,
            )
            rig.model.onEvent(SourceSafetyEvent.SetSourceHidden("m", false))
            runCurrent()
            assertEquals(0, rig.model.state.value.hiddenSourceCount)
        }

    @Test
    fun `the sources list opens and closes without touching the settings`() =
        pageTest { rig ->
            rig.model.onEvent(SourceSafetyEvent.OpenSources)
            assertTrue(rig.model.state.value.sourcesShown)
            rig.model.onEvent(SourceSafetyEvent.SetHideMature(true))
            runCurrent()
            assertTrue(rig.model.state.value.sourcesShown)
            rig.model.onEvent(SourceSafetyEvent.CloseSources)
            assertFalse(rig.model.state.value.sourcesShown)
        }

    @Test
    fun `the incognito switch drives the session and follows it`() =
        pageTest { rig ->
            rig.model.onEvent(SourceSafetyEvent.SetIncognito(true))
            runCurrent()
            assertTrue(rig.incognito.active.value)
            assertTrue(rig.model.state.value.incognitoActive)
            rig.incognito.set(false)
            runCurrent()
            assertFalse(rig.model.state.value.incognitoActive)
        }

    @Test
    fun `keep incognito at launch turns it on once at start`() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val incognito = FakeIncognitoSession()
            val starter =
                LaunchIncognito(
                    FakeSourceSafetyPreferences(SourceSafetySettings(keepIncognitoAtLaunch = true)),
                    incognito,
                    OneDispatcher(dispatcher),
                    moe.boundless.core.common.NoErrorLog,
                )
            starter.start()
            runCurrent()
            assertTrue(incognito.active.value)
            incognito.set(false)
            starter.start()
            runCurrent()
            assertFalse(incognito.active.value)
        }

    @Test
    fun `keep incognito at launch does nothing when off`() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val incognito = FakeIncognitoSession()
            LaunchIncognito(
                FakeSourceSafetyPreferences(),
                incognito,
                OneDispatcher(dispatcher),
                moe.boundless.core.common.NoErrorLog,
            ).start()
            runCurrent()
            assertFalse(incognito.active.value)
        }
}
