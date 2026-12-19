package moe.boundless.feature.shell.presence

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.ReadingSession
import moe.boundless.core.model.presence.DiscordActivities
import moe.boundless.core.model.presence.DiscordActivity
import moe.boundless.core.model.presence.DiscordAppScreen
import moe.boundless.core.model.security.SafetyHideLevel
import moe.boundless.core.model.security.SafetySurface
import moe.boundless.core.model.security.SourceSafetySettings
import moe.boundless.data.testing.FakeAppearancePreferences
import moe.boundless.data.testing.FakeContentAccess
import moe.boundless.data.testing.FakeDiscordPresencePreferences
import moe.boundless.data.testing.FakeInstalledSourceRepository
import moe.boundless.data.testing.TestDispatcherProvider
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant

private sealed interface Sent {
    data class Set(
        val activity: DiscordActivity,
    ) : Sent

    data object Cleared : Sent
}

private class RecordingIpc : DiscordIpc {
    val sent = mutableListOf<Sent>()

    override suspend fun setActivity(activity: DiscordActivity) {
        sent += Sent.Set(activity)
    }

    override suspend fun clearActivity() {
        sent += Sent.Cleared
    }
}

private class FixedClock(
    var seconds: Long,
) : Clock {
    override fun now(): Instant = Instant.fromEpochSeconds(seconds)
}

@OptIn(ExperimentalCoroutinesApi::class)
class DiscordPresenceServiceTest {
    private val session =
        ReadingSession(
            series = SeriesRef("asura", "solo"),
            chapterId = "c179",
            sourceLabel = "Asura Scans",
            title = "Solo Leveling",
            chapterLabel = "Chapter 179",
            chapterIndex = 178,
            chapterNumber = 179.0,
            progressFraction = 0.1,
            isNovel = false,
            coverUrl = "https://cdn.example/solo.jpg",
            sourceAlwaysIncognito = false,
            contentRating = null,
        )

    private class Rig(
        scope: TestScope,
        enabled: Boolean = true,
        val vets: Boolean = true,
        val gate: CompletableDeferred<Unit>? = null,
    ) {
        val ipc = RecordingIpc()
        val prefs = FakeDiscordPresencePreferences(enabled)
        val content = FakeContentAccess()
        val sources = FakeInstalledSourceRepository()
        val appearance = FakeAppearancePreferences()
        val clock = FixedClock(1_700_000_000L)
        val vetCalls = mutableListOf<String>()
        val dispatcher = StandardTestDispatcher(scope.testScheduler)
        val service =
            DiscordPresenceService(
                prefs,
                content,
                sources,
                ipc,
                CoverVetter { url ->
                    vetCalls += url
                    gate?.await()
                    vets
                },
                clock,
                TestDispatcherProvider(dispatcher),
                appearance,
            )

        fun settle() = dispatcher.scheduler.advanceUntilIdle()

        val activities: List<DiscordActivity> get() = ipc.sent.filterIsInstance<Sent.Set>().map { it.activity }
    }

    private fun rig(
        enabled: Boolean = true,
        vets: Boolean = true,
        gate: CompletableDeferred<Unit>? = null,
        block: suspend TestScope.(Rig) -> Unit,
    ) = runTest { block(Rig(this, enabled, vets, gate)) }

    @Test
    fun `a tab shows its card`() =
        rig { r ->
            r.settle()
            r.service.screen(DiscordAppScreen.Library)

            assertEquals(listOf(DiscordActivities.screen(DiscordAppScreen.Library)), r.activities)
        }

    @Test
    fun `nothing is sent while the switch is off and turning it on shows the tab`() =
        rig(enabled = false) { r ->
            r.settle()
            r.service.screen(DiscordAppScreen.Browse)
            r.service.reading(session)
            r.settle()
            assertTrue(r.activities.isEmpty())

            r.prefs.setEnabled(true)
            r.settle()
            assertEquals(listOf(DiscordActivities.screen(DiscordAppScreen.Browse)), r.activities)
        }

    @Test
    fun `turning the switch off clears the card`() =
        rig { r ->
            r.settle()
            r.service.screen(DiscordAppScreen.Library)
            r.ipc.sent.clear()

            r.prefs.setEnabled(false)
            r.settle()

            assertEquals(listOf<Sent>(Sent.Cleared), r.ipc.sent)
        }

    @Test
    fun `a chapter shows the icon first then swaps in a cover that loads keeping the timer`() =
        rig { r ->
            r.settle()
            r.service.reading(session)
            r.settle()

            val first = r.activities.first()
            assertEquals("Reading Solo Leveling", first.details)
            assertEquals(DiscordActivities.APP_ICON_URL, first.largeImage)
            assertEquals(1_700_000_000L, first.startedAtEpochSeconds)

            val second = r.activities.last()
            assertEquals(2, r.activities.size)
            assertEquals("https://cdn.example/solo.jpg", second.largeImage)
            assertEquals(DiscordActivities.APP_ICON_URL, second.smallImage)
            assertEquals(first.startedAtEpochSeconds, second.startedAtEpochSeconds)
            assertEquals(listOf("https://cdn.example/solo.jpg"), r.vetCalls)
        }

    @Test
    fun `a cover that does not load keeps the app icon and is not asked again`() =
        rig(vets = false) { r ->
            r.settle()
            r.service.reading(session)
            r.settle()
            r.service.reading(session.copy(chapterId = "c180", chapterLabel = "Chapter 180"))
            r.settle()

            assertTrue(r.activities.all { it.largeImage == DiscordActivities.APP_ICON_URL })
            assertEquals(1, r.vetCalls.size)
        }

    @Test
    fun `a chapter does not wait for its cover to be asked for and one request serves the chapters opened meanwhile`() {
        val gate = CompletableDeferred<Unit>()
        rig(gate = gate) { r ->
            r.settle()
            r.service.reading(session)
            r.settle()
            // The request is still out, and the card with the app icon is on show.
            assertEquals(listOf(DiscordActivities.APP_ICON_URL), r.activities.map { it.largeImage })

            r.service.reading(session.copy(chapterId = "c180", chapterLabel = "Chapter 180"))
            r.settle()
            assertEquals(1, r.vetCalls.size)

            gate.complete(Unit)
            r.settle()

            assertEquals("https://cdn.example/solo.jpg", r.activities.last().largeImage)
            assertEquals("Chapter 180", r.activities.last().state)
        }
    }

    @Test
    fun `a vetted cover is used at once the next time`() =
        rig { r ->
            r.settle()
            r.service.reading(session)
            r.settle()
            r.ipc.sent.clear()
            r.service.reading(session.copy(chapterId = "c180", chapterLabel = "Chapter 180"))

            assertEquals(1, r.activities.size)
            assertEquals("https://cdn.example/solo.jpg", r.activities.single().largeImage)
            assertEquals("Chapter 180", r.activities.single().state)
            assertEquals(1, r.vetCalls.size)
        }

    @Test
    fun `the timer is kept across chapters of the same title and starts over for another`() =
        rig { r ->
            r.settle()
            r.service.reading(session.copy(coverUrl = null))
            r.clock.seconds += 600
            r.service.reading(session.copy(coverUrl = null, chapterId = "c180"))
            r.service.reading(session.copy(coverUrl = null, series = SeriesRef("asura", "other"), title = "Other"))

            assertEquals(listOf(1_700_000_000L, 1_700_000_000L, 1_700_000_600L), r.activities.map { it.startedAtEpochSeconds })
        }

    @Test
    fun `closing the reader goes back to the tab underneath and forgets the timer`() =
        rig { r ->
            r.settle()
            r.service.screen(DiscordAppScreen.Library)
            r.service.reading(session.copy(coverUrl = null))
            r.service.stopReading()

            assertEquals(DiscordActivities.screen(DiscordAppScreen.Library), r.activities.last())

            r.clock.seconds += 100
            r.service.reading(session.copy(coverUrl = null))
            assertEquals(1_700_000_100L, r.activities.last().startedAtEpochSeconds)
        }

    @Test
    fun `closing the reader with no tab known clears the card`() =
        rig { r ->
            r.settle()
            r.service.reading(session.copy(coverUrl = null))
            r.service.stopReading()

            assertEquals(Sent.Cleared, r.ipc.sent.last())
        }

    @Test
    fun `a tab change while a reader is open is remembered but not shown`() =
        rig { r ->
            r.settle()
            r.service.reading(session.copy(coverUrl = null))
            val count = r.ipc.sent.size
            r.service.screen(DiscordAppScreen.History)

            assertEquals(count, r.ipc.sent.size)
            r.service.stopReading()
            assertEquals(DiscordActivities.screen(DiscordAppScreen.History), r.activities.last())
        }

    @Test
    fun `a title the Discord level hides is not shown and the tab shows instead`() =
        rig { r ->
            r.content.set(
                ContentRules(
                    safety =
                        SourceSafetySettings(
                            levels =
                                mapOf(SafetySurface.DiscordPresence to SafetyHideLevel.MatureAndRestricted),
                        ),
                ),
            )
            r.settle()
            r.service.screen(DiscordAppScreen.Library)
            r.ipc.sent.clear()

            r.service.reading(session.copy(contentRating = ContentRating.Mature, coverUrl = null))

            assertEquals(listOf(DiscordActivities.screen(DiscordAppScreen.Library)), r.activities)
            assertTrue(r.activities.none { it.details.startsWith("Reading") })
        }

    @Test
    fun `a title the level does not hide is shown`() =
        rig { r ->
            r.content.set(
                ContentRules(
                    safety =
                        SourceSafetySettings(
                            levels =
                                mapOf(SafetySurface.DiscordPresence to SafetyHideLevel.MatureAndRestricted),
                        ),
                ),
            )
            r.settle()
            r.service.reading(session.copy(contentRating = null, coverUrl = null))

            assertEquals("Reading Solo Leveling", r.activities.single().details)
        }

    @Test
    fun `raising the level mid read pulls the card`() =
        rig { r ->
            r.settle()
            r.service.screen(DiscordAppScreen.Library)
            r.service.reading(session.copy(contentRating = ContentRating.Mature, coverUrl = null))
            assertEquals("Reading Solo Leveling", r.activities.last().details)

            r.content.set(
                ContentRules(
                    safety =
                        SourceSafetySettings(
                            levels =
                                mapOf(SafetySurface.DiscordPresence to SafetyHideLevel.MatureAndRestricted),
                        ),
                ),
            )
            r.settle()

            assertEquals(DiscordActivities.screen(DiscordAppScreen.Library), r.activities.last())
        }

    @Test
    fun `a cover that is not a public address is never asked for`() =
        rig { r ->
            r.settle()
            r.service.reading(session.copy(coverUrl = "https://192.168.1.5/a.jpg"))
            r.service.reading(session.copy(coverUrl = null))

            assertTrue(r.vetCalls.isEmpty())
            assertNull(r.activities.first().smallImage)
        }

    @Test
    fun `the card swaps its icon when the accent changes`() =
        rig { r ->
            r.settle()
            r.service.screen(DiscordAppScreen.Library)
            r.settle()
            assertEquals(DiscordActivities.APP_ICON_URL, r.activities.last().largeImage)

            r.appearance.update { it.copy(accentId = "ember") }
            r.settle()

            assertEquals(DiscordActivities.iconUrl("ember"), r.activities.last().largeImage)
            assertTrue(
                r.activities
                    .last()
                    .largeImage!!
                    .endsWith("icon-ember.png?v=2"),
            )
        }
}
