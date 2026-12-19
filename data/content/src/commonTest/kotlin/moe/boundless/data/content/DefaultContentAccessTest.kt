package moe.boundless.data.content

import app.cash.turbine.test
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.TimeZone
import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.ContentSettings
import moe.boundless.core.model.security.ParentalSettings
import moe.boundless.core.model.security.SourceSafetySettings
import moe.boundless.core.preferences.ContentPreferences
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Clock
import kotlin.time.Instant

private class MemoryContentPreferences : ContentPreferences {
    val state = MutableStateFlow(ContentSettings())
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

private class MutableAccountGate : AccountGate {
    val state = MutableStateFlow(false)
    override val signedIn: StateFlow<Boolean> = state
}

class DefaultContentAccessTest {
    private val preferences = MemoryContentPreferences()
    private val account = MutableAccountGate()
    private val access: ContentAccess = DefaultContentAccess(preferences, account)

    @Test
    fun `a fresh install is signed out with the default settings`() =
        runTest {
            assertEquals(ContentRules(ContentSettings(), signedIn = false), access.current())
        }

    @Test
    fun `a changed setting reaches the rules`() =
        runTest {
            access.rules.test {
                assertEquals(ContentRules(), awaitItem())
                preferences.setAction(ContentRating.Mature, ContentAction.Show)
                assertEquals(ContentAction.Show, awaitItem().settings.matureAction)
            }
        }

    @Test
    fun `signing in reaches the rules`() =
        runTest {
            access.rules.test {
                assertEquals(false, awaitItem().signedIn)
                account.state.value = true
                assertEquals(true, awaitItem().signedIn)
            }
        }

    @Test
    fun `unlocking restricted content lifts the floor`() =
        runTest {
            preferences.setUnrestrictedUnlocked(true)
            preferences.setAction(ContentRating.Restricted, ContentAction.Blur)

            assertEquals(ContentAction.Blur, access.current().actionForRating(ContentRating.Restricted))
        }

    @Test
    fun `nobody is signed in until the account slice says so`() {
        assertEquals(false, SignedOutAccountGate.signedIn.value)
    }

    @Test
    fun `parental controls reach the rules`() =
        runTest {
            val parental = MutableStateFlow(ParentalSettings())
            val withParental = DefaultContentAccess(preferences, account, parental)
            withParental.rules.test {
                assertEquals(emptyList(), awaitItem().parental.blockedKeywords)
                parental.value = ParentalSettings(blockedKeywords = listOf("gore"))
                assertEquals(listOf("gore"), awaitItem().parental.blockedKeywords)
            }
        }

    // A clock that moves with the test scheduler, so the delays of the window run in virtual time.
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun TestScope.schedulerClock(start: String): Clock {
        val base = Instant.parse(start).toEpochMilliseconds()
        return object : Clock {
            override fun now(): Instant = Instant.fromEpochMilliseconds(base + testScheduler.currentTime)
        }
    }

    @Test
    fun `source safety reaches the rules`() =
        runTest {
            val safety = MutableStateFlow(SourceSafetySettings())
            val withSafety = DefaultContentAccess(preferences, account, safety = safety)
            withSafety.rules.test {
                assertEquals(false, awaitItem().safety.hideMatureFromLibrary)
                safety.value = SourceSafetySettings(hideMatureFromLibrary = true)
                assertEquals(true, awaitItem().safety.hideMatureFromLibrary)
            }
        }

    @Test
    fun `the ratings the reader raised single titles to reach the rules`() =
        runTest {
            val ratings = MutableStateFlow<Map<String, ContentRating>>(emptyMap())
            val withRatings = DefaultContentAccess(preferences, account, titleRatings = ratings)
            withRatings.rules.test {
                assertEquals(emptyMap(), awaitItem().titleRatings)
                ratings.value = mapOf("ext:m" to ContentRating.Mature)
                assertEquals(mapOf("ext:m" to ContentRating.Mature), awaitItem().titleRatings)
            }
        }

    @Test
    fun `the reading window opens and closes at its edges`() =
        runTest {
            val hours = MutableStateFlow(ParentalSettings(readingHoursEnabled = true, startMinute = 480, endMinute = 1320))
            val timed = DefaultContentAccess(preferences, account, hours, clock = schedulerClock("2026-10-22T07:59:30Z")) { TimeZone.UTC }
            timed.rules.test {
                assertEquals(false, awaitItem().readingHoursOpen)
                assertEquals(true, awaitItem().readingHoursOpen)
                assertEquals(false, awaitItem().readingHoursOpen)
            }
        }

    @Test
    fun `turning the hours off opens the window at once`() =
        runTest {
            val hours = MutableStateFlow(ParentalSettings(readingHoursEnabled = true, startMinute = 480, endMinute = 1320))
            val timed = DefaultContentAccess(preferences, account, hours, clock = schedulerClock("2026-10-22T03:00:00Z")) { TimeZone.UTC }
            timed.rules.test {
                assertEquals(false, awaitItem().readingHoursOpen)
                hours.value = hours.value.copy(readingHoursEnabled = false)
                assertEquals(true, awaitItem().readingHoursOpen)
                expectNoEvents()
            }
        }

    @Test
    fun `with the hours off the window is open and never wakes again`() =
        runTest {
            val timed =
                DefaultContentAccess(
                    preferences,
                    account,
                    MutableStateFlow(ParentalSettings()),
                    clock = schedulerClock("2026-10-22T03:00:00Z"),
                ) {
                    TimeZone.UTC
                }
            timed.rules.test {
                assertEquals(true, awaitItem().readingHoursOpen)
                expectNoEvents()
            }
        }
}
