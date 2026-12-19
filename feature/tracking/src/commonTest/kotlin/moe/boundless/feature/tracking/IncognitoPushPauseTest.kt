package moe.boundless.feature.tracking

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.security.SourceSafetySettings
import moe.boundless.data.testing.FakeIncognitoSession
import moe.boundless.data.testing.FakeInstalledSourceRepository
import moe.boundless.data.testing.FakeSourceSafetyPreferences
import moe.boundless.data.testing.testInstalled
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class IncognitoPushPauseTest {
    private val series = SeriesRef("src", "m1")

    private fun testScopeRig(
        scope: CoroutineScope,
        pause: Boolean,
        always: Boolean = false,
    ): Triple<IncognitoPushPause, FakeIncognitoSession, FakeSourceSafetyPreferences> {
        val incognito = FakeIncognitoSession()
        val preferences = FakeSourceSafetyPreferences(SourceSafetySettings(pauseTrackersWhileIncognito = pause))
        val installed = FakeInstalledSourceRepository(listOf(testInstalled("src").copy(alwaysIncognito = always)))
        return Triple(IncognitoPushPause(incognito, preferences, installed, scope), incognito, preferences)
    }

    @Test
    fun `nothing is held with the switch off incognito or not`() =
        runTest(UnconfinedTestDispatcher()) {
            val (pause, incognito, _) = testScopeRig(backgroundScope, pause = false)
            assertFalse(pause.isPaused(series))
            incognito.set(true)
            assertFalse(pause.isPaused(series))
        }

    @Test
    fun `with the switch on a push is held only while incognito is in effect`() =
        runTest(UnconfinedTestDispatcher()) {
            val (pause, incognito, _) = testScopeRig(backgroundScope, pause = true)
            assertFalse(pause.isPaused(series))
            incognito.set(true)
            assertTrue(pause.isPaused(series))
            incognito.set(false)
            assertFalse(pause.isPaused(series))
        }

    @Test
    fun `a source that always reads in incognito holds its pushes without the session switch`() =
        runTest(UnconfinedTestDispatcher()) {
            val (pause, _, _) = testScopeRig(backgroundScope, pause = true, always = true)
            assertTrue(pause.isPaused(series))
            assertFalse(pause.isPaused(SeriesRef("other", "m1")))
        }

    @Test
    fun `turning the switch on later takes effect`() =
        runTest(UnconfinedTestDispatcher()) {
            val (pause, incognito, preferences) = testScopeRig(backgroundScope, pause = false)
            incognito.set(true)
            assertFalse(pause.isPaused(series))
            preferences.update { it.copy(pauseTrackersWhileIncognito = true) }
            assertTrue(pause.isPaused(series))
        }
}
