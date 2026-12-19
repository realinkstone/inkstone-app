package moe.boundless.data.sources.install

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentSettings
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SourceContentRating
import moe.boundless.core.preferences.ContentPreferences
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A [ContentPreferences] in memory. The shared fakes sit a layer above this module, so the test keeps its own. */
private class MemoryContentPreferences : ContentPreferences {
    private val state = MutableStateFlow(ContentSettings())
    override val settings: Flow<ContentSettings> = state

    override suspend fun setAction(
        rating: ContentRating,
        action: ContentAction,
    ) {
        state.value = state.value.withAction(rating, action)
    }

    override suspend fun setShowAdultSources(enabled: Boolean) {
        state.value = state.value.copy(showAdultSources = enabled)
    }

    override suspend fun setUnrestrictedUnlocked(unlocked: Boolean) {
        state.value = state.value.copy(unrestrictedUnlocked = unlocked)
    }
}

/**
 * The install lock over the saved unlock flag. Inkstone keeps nothing locked: a fresh store is open, and the stored flag is always
 * set. The lock itself still works, so the tests that take the flag back check it.
 */
class PreferenceRestrictedContentGateTest {
    private val preferences = MemoryContentPreferences()
    private val gate = PreferenceRestrictedContentGate(preferences)
    private val harness = InstallerHarness()

    // The harness installer has a gate of its own, so this one is the same installer wired to the real gate.
    private val installer =
        DefaultSourceInstaller(
            store = harness.store,
            settings = harness.settings,
            state = harness.state,
            downloader = SourceDownloader(harness.transport),
            catalog = harness.catalog,
            runtime = harness.runtime,
            gate = gate,
            errorLog = harness.errorLog,
        )

    private fun failure(outcome: Outcome<*>): AppError = assertIs<Outcome.Failure>(outcome).error

    private fun success(outcome: Outcome<InstalledSource>): InstalledSource = assertIs<Outcome.Success<InstalledSource>>(outcome).value

    @Test
    fun `restricted content is open on a fresh store`() =
        runTest {
            assertTrue(gate.isUnlocked())
        }

    @Test
    fun `setting the flag unlocks it`() =
        runTest {
            preferences.setUnrestrictedUnlocked(true)

            assertTrue(gate.isUnlocked())
        }

    @Test
    fun `taking the flag back locks it again`() =
        runTest {
            preferences.setUnrestrictedUnlocked(true)
            assertTrue(gate.isUnlocked())

            preferences.setUnrestrictedUnlocked(false)

            assertFalse(gate.isUnlocked())
        }

    @Test
    fun `it follows the flag on every ask`() =
        runTest {
            repeat(3) {
                preferences.setUnrestrictedUnlocked(true)
                assertTrue(gate.isUnlocked())
                preferences.setUnrestrictedUnlocked(false)
                assertFalse(gate.isUnlocked())
            }
        }

    @Test
    fun `the adult sources switch alone does not unlock it`() =
        runTest {
            preferences.setUnrestrictedUnlocked(false)
            preferences.setShowAdultSources(true)

            assertFalse(gate.isUnlocked())
        }

    @Test
    fun `a content action alone does not unlock it`() =
        runTest {
            preferences.setUnrestrictedUnlocked(false)
            preferences.setAction(ContentRating.Restricted, ContentAction.Show)

            assertFalse(gate.isUnlocked())
        }

    @Test
    fun `installing a restricted source is blocked while locked`() =
        runTest {
            preferences.setUnrestrictedUnlocked(false)
            val listing = harness.publish("adult", rating = SourceContentRating.Restricted)

            val error = failure(installer.install(REPO, listing))

            assertEquals(
                AppError.Blocked("\"adult\" is a restricted-content source. Unlock restricted content in Settings first."),
                error,
            )
            assertNull(harness.installed("adult"))
            assertEquals(emptyList(), harness.requests)
        }

    @Test
    fun `installing a restricted source works once the flag is set`() =
        runTest {
            preferences.setUnrestrictedUnlocked(true)

            val installed = success(installer.install(REPO, harness.publish("adult", rating = SourceContentRating.Restricted)))

            assertEquals(SourceContentRating.Restricted, installed.rating)
            assertNotNull(harness.installed("adult"))
        }

    @Test
    fun `a restricted source is blocked again after the flag is taken back`() =
        runTest {
            preferences.setUnrestrictedUnlocked(true)
            success(installer.install(REPO, harness.publish("adult", rating = SourceContentRating.Restricted)))
            preferences.setUnrestrictedUnlocked(false)

            val error = failure(installer.install(REPO, harness.publish("adult", "2.0.0", rating = SourceContentRating.Restricted)))

            assertIs<AppError.Blocked>(error)
        }

    @Test
    fun `a safe source installs while restricted content is locked`() =
        runTest {
            val installed = success(installer.install(REPO, harness.publish("safe")))

            assertEquals("safe", installed.id)
        }

    @Test
    fun `a mature source installs while restricted content is locked`() =
        runTest {
            val installed = success(installer.install(REPO, harness.publish("mature", rating = SourceContentRating.Mature)))

            assertEquals(SourceContentRating.Mature, installed.rating)
        }
}
