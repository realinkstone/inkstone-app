package moe.boundless.feature.tracking.screen

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.tracking.LocalTrackStatus
import moe.boundless.core.model.tracking.TrackEntryPatch
import moe.boundless.core.model.tracking.TrackLibraryEntry
import moe.boundless.core.model.tracking.TrackSearchResult
import moe.boundless.core.model.tracking.TrackerId
import moe.boundless.data.testing.TestDispatcherProvider
import moe.boundless.data.tracking.TrackerAuthChallenge
import moe.boundless.data.tracking.TrackerCallbackInbox
import moe.boundless.data.tracking.TrackerRegistry
import moe.boundless.data.tracking.TrackerSignInMethod
import moe.boundless.data.tracking.TrackerSignInOutcome
import moe.boundless.feature.tracking.FakeAdapter
import moe.boundless.feature.tracking.Rig
import moe.boundless.feature.tracking.SERIES
import moe.boundless.feature.tracking.chapters
import moe.boundless.feature.tracking.signIn
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class TrackingScreensTest {
    private fun screenTest(block: suspend TestScope.(Rig, TestDispatcher) -> Unit) =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            Dispatchers.setMain(dispatcher)
            try {
                block(Rig(this), dispatcher)
            } finally {
                Dispatchers.resetMain()
            }
        }

    // Every tracker has an adapter, as in the app, and the two password ones say so.
    private fun page(
        rig: Rig,
        dispatcher: TestDispatcher,
        inbox: TrackerCallbackInbox = TrackerCallbackInbox(),
    ): TrackingViewModel {
        val all =
            TrackerId.entries.associateWith { tracker ->
                rig.adapters[tracker]
                    ?: FakeAdapter(
                        tracker,
                        if (tracker == TrackerId.Kitsu ||
                            tracker == TrackerId.MangaUpdates
                        ) {
                            TrackerSignInMethod.Credentials
                        } else {
                            TrackerSignInMethod.RedirectOnDevice
                        },
                    )
            }
        return TrackingViewModel(rig.service, TrackerRegistry(all), inbox, TestDispatcherProvider(dispatcher))
    }

    @Test
    fun `the page lists every tracker with who is connected`() =
        screenTest { rig, dispatcher ->
            rig.connect()
            rig.connect(TrackerId.AniList)
            rig.cloud.accounts[TrackerId.AniList] =
                rig.cloud.accounts
                    .getValue(TrackerId.AniList)
                    .copy(needsReauth = true)
            val vm = page(rig, dispatcher)
            advanceUntilIdle()

            val state = vm.state.value
            assertTrue(state.isLoaded && state.signedIn)
            assertEquals(TrackerId.entries, state.rows.map { it.tracker })
            assertEquals(TrackerRowStatus.Connected, state.rows.first { it.tracker == TrackerId.MyAnimeList }.status)
            assertEquals("reader", state.rows.first { it.tracker == TrackerId.MyAnimeList }.username)
            assertEquals(TrackerRowStatus.NeedsReconnect, state.rows.first { it.tracker == TrackerId.AniList }.status)
            assertEquals(TrackerRowStatus.Disconnected, state.rows.first { it.tracker == TrackerId.Kitsu }.status)
            assertTrue(state.rows.first { it.tracker == TrackerId.Kitsu }.usesPassword)
        }

    @Test
    fun `connecting through the browser asks the platform to open the address`() =
        screenTest { rig, dispatcher ->
            rig.adapter().challenge = TrackerAuthChallenge("https://mal/authorize", verifier = "v")
            val vm = page(rig, dispatcher)
            advanceUntilIdle()

            vm.onEvent(TrackingEvent.Connect(TrackerId.MyAnimeList))
            advanceUntilIdle()

            val request = vm.state.value.navRequest!!
            assertEquals(TrackingDestination.OpenBrowser("https://mal/authorize"), request.destination)
            assertEquals(
                TrackerRowStatus.Connecting,
                vm.state.value.rows
                    .first { it.tracker == TrackerId.MyAnimeList }
                    .status,
            )
            vm.onEvent(TrackingEvent.NavHandled(request.id))
            assertNull(vm.state.value.navRequest)
            vm.onEvent(TrackingEvent.CancelConnecting)
            advanceUntilIdle()
            assertEquals(
                TrackerRowStatus.Disconnected,
                vm.state.value.rows
                    .first { it.tracker == TrackerId.MyAnimeList }
                    .status,
            )
        }

    @Test
    fun `a password tracker asks for the credentials and refuses blanks`() =
        screenTest { rig, dispatcher ->
            val vm = page(rig, dispatcher)
            advanceUntilIdle()

            vm.onEvent(TrackingEvent.Connect(TrackerId.Kitsu))
            assertEquals(
                TrackerId.Kitsu,
                vm.state.value.credentials
                    ?.tracker,
            )
            vm.onEvent(TrackingEvent.SubmitCredentials(" ", ""))
            assertEquals(
                "Enter your email or username and your password.",
                vm.state.value.credentials
                    ?.error,
            )
            vm.onEvent(TrackingEvent.DismissCredentials)
            assertNull(vm.state.value.credentials)
        }

    @Test
    fun `signing out asks first and then removes the tracker`() =
        screenTest { rig, dispatcher ->
            rig.connect()
            val vm = page(rig, dispatcher)
            advanceUntilIdle()

            vm.onEvent(TrackingEvent.AskDisconnect(TrackerId.MyAnimeList))
            assertEquals(TrackerId.MyAnimeList, vm.state.value.pendingDisconnect)
            vm.onEvent(TrackingEvent.ConfirmDisconnect)
            advanceUntilIdle()

            assertNull(vm.state.value.pendingDisconnect)
            assertEquals(
                TrackerRowStatus.Disconnected,
                vm.state.value.rows
                    .first { it.tracker == TrackerId.MyAnimeList }
                    .status,
            )
            assertEquals(
                "Signed out of MyAnimeList.",
                vm.state.value.message
                    ?.text,
            )
        }

    @Test
    fun `the outcome of a browser sign in is told`() =
        screenTest { rig, dispatcher ->
            val inbox = TrackerCallbackInbox()
            val vm = page(rig, dispatcher, inbox)
            advanceUntilIdle()

            inbox.report(TrackerSignInOutcome(TrackerId.MyAnimeList, null))
            advanceUntilIdle()
            assertEquals(
                "Connected to MyAnimeList.",
                vm.state.value.message
                    ?.text,
            )
            inbox.report(TrackerSignInOutcome(TrackerId.MangaBaka, "MangaBaka sign-in could not be verified. Try again."))
            advanceUntilIdle()
            assertEquals(
                "MangaBaka sign-in could not be verified. Try again.",
                vm.state.value.message
                    ?.text,
            )
        }

    @Test
    fun `signed out, the page says nothing is loading and connecting sends the reader to the account`() =
        screenTest { rig, dispatcher ->
            rig.cloud.signedIn = false
            val vm = page(rig, dispatcher)
            advanceUntilIdle()

            assertTrue(vm.state.value.isLoaded)
            assertFalse(vm.state.value.signedIn)
            vm.onEvent(TrackingEvent.OpenAccount)
            assertEquals(
                TrackingDestination.OpenAccount,
                vm.state.value.navRequest
                    ?.destination,
            )
        }

    // The card

    // The service is loaded at start by the app root, so a test loads it first.
    private suspend fun card(
        rig: Rig,
        dispatcher: TestDispatcher,
    ): TrackCardViewModel {
        rig.service.load()
        return TrackCardViewModel(SERIES, rig.service, TestDispatcherProvider(dispatcher))
    }

    @Test
    fun `the card shows the connected trackers and the entry of the linked one`() =
        screenTest { rig, dispatcher ->
            rig.connect()
            rig.connect(TrackerId.MangaBaka)
            rig.link(TrackerId.MyAnimeList, "77")
            rig.adapter().entries["77"] = TrackLibraryEntry("77", 12, "Reading", 8, null)
            val vm = card(rig, dispatcher)
            advanceUntilIdle()

            val rows = vm.state.value.rows
            assertEquals(listOf(TrackerId.MyAnimeList, TrackerId.MangaBaka), rows.map { it.tracker })
            val mal = rows.first()
            assertTrue(mal.isLinked)
            assertEquals("https://myanimelist.net/manga/77", mal.mediaUrl)
            assertEquals(12, mal.entry?.progress)
            assertFalse(rows.last().isLinked)
        }

    @Test
    fun `searching and picking a result links the title and closes the search`() =
        screenTest { rig, dispatcher ->
            rig.connect()
            val vm = card(rig, dispatcher)
            advanceUntilIdle()
            vm.onEvent(TrackCardEvent.Chapters(chapters(read = 3), 30))

            vm.onEvent(TrackCardEvent.OpenSearch(TrackerId.MyAnimeList, "solo"))
            advanceUntilIdle()
            val results =
                vm.state.value.search!!
                    .results
            assertEquals("Result for solo", results.single().title)

            vm.onEvent(TrackCardEvent.Pick(results.single()))
            advanceUntilIdle()
            assertNull(vm.state.value.search)
            assertTrue(
                vm.state.value.rows
                    .single()
                    .isLinked,
            )
            assertEquals(
                "Linked to MyAnimeList.",
                vm.state.value.message
                    ?.text,
            )
            assertTrue("create r1 3 Reading" in rig.adapter().calls)
        }

    @Test
    fun `a failed search or link is shown inside the search`() =
        screenTest { rig, dispatcher ->
            rig.connect()
            val vm = card(rig, dispatcher)
            advanceUntilIdle()
            rig.adapter().failWith = AppError.Network("offline")

            vm.onEvent(TrackCardEvent.OpenSearch(TrackerId.MyAnimeList, "solo"))
            advanceUntilIdle()
            assertEquals(
                "offline",
                vm.state.value.search
                    ?.error,
            )

            rig.adapter().failWith = null
            vm.onEvent(TrackCardEvent.Search("again"))
            advanceUntilIdle()
            rig.adapter().failWith = AppError.Http(500, "boom")
            vm.onEvent(TrackCardEvent.Pick(TrackSearchResult(TrackerId.MyAnimeList, "r1", "Again")))
            advanceUntilIdle()
            assertEquals(
                "boom",
                vm.state.value.search
                    ?.error,
            )
            assertNull(
                vm.state.value.search
                    ?.linking,
            )
        }

    @Test
    fun `editing, unlinking and removing go through the service`() =
        screenTest { rig, dispatcher ->
            rig.connect()
            rig.link()
            rig.adapter().entries["77"] = TrackLibraryEntry("77", 4, "Reading", null, null)
            val vm = card(rig, dispatcher)
            advanceUntilIdle()

            vm.onEvent(TrackCardEvent.Edit(TrackerId.MyAnimeList, TrackEntryPatch(status = LocalTrackStatus.OnHold, progress = 6)))
            advanceUntilIdle()
            assertEquals(
                6,
                rig
                    .adapter()
                    .entries
                    .getValue("77")
                    .progress,
            )
            assertEquals(
                6,
                vm.state.value.rows
                    .single()
                    .entry
                    ?.progress,
            )

            vm.onEvent(TrackCardEvent.AskRemoval(TrackerId.MyAnimeList))
            assertEquals(TrackerId.MyAnimeList, vm.state.value.pendingRemoval)
            vm.onEvent(TrackCardEvent.ConfirmRemoval)
            advanceUntilIdle()
            assertTrue(rig.adapter().entries.isEmpty())
            assertFalse(
                vm.state.value.rows
                    .single()
                    .isLinked,
            )
        }

    @Test
    fun `link all offers the trackers with an id and binds them`() =
        screenTest { rig, dispatcher ->
            rig.connect()
            rig.connect(TrackerId.AniList)
            val vm = card(rig, dispatcher)
            advanceUntilIdle()
            vm.onEvent(TrackCardEvent.Chapters(chapters(read = 2), 30))
            vm.onEvent(TrackCardEvent.CrossIds(mapOf(TrackerId.MyAnimeList to "5", TrackerId.AniList to "6", TrackerId.Bangumi to "7")))
            assertEquals(listOf(TrackerId.AniList, TrackerId.MyAnimeList), vm.state.value.linkAllCandidates)

            vm.onEvent(TrackCardEvent.LinkAll)
            advanceUntilIdle()
            assertTrue(
                vm.state.value.linkAllCandidates
                    .isEmpty(),
            )
            assertEquals(
                "Linked to AniList, MyAnimeList.",
                vm.state.value.message
                    ?.text,
            )
        }

    @Test
    fun `the tracker's page opens in the browser`() =
        screenTest { rig, dispatcher ->
            rig.connect()
            rig.link()
            val vm = card(rig, dispatcher)
            advanceUntilIdle()
            vm.onEvent(TrackCardEvent.OpenTrackerPage(TrackerId.MyAnimeList))
            assertEquals(
                TrackCardDestination.OpenBrowser("https://myanimelist.net/manga/77"),
                vm.state.value.navRequest
                    ?.destination,
            )
        }
}
