package moe.boundless.feature.social

import androidx.lifecycle.ViewModelStore
import kotlinx.coroutines.test.advanceUntilIdle
import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.ContentSettings
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceContentRating
import moe.boundless.core.model.community.ShareBox
import moe.boundless.core.model.community.ShareLine
import moe.boundless.core.model.community.ShareSendResult
import moe.boundless.core.model.community.ShareSkip
import moe.boundless.core.model.community.ShareSkipReason
import moe.boundless.core.model.library.libraryKey
import moe.boundless.data.social.CommunityError
import moe.boundless.data.testing.FakeContentAccess
import moe.boundless.data.testing.FakeInstalledSourceRepository
import moe.boundless.data.testing.FakeLibrary
import moe.boundless.data.testing.testInstalled
import moe.boundless.feature.social.friends.SocialPhase
import moe.boundless.feature.social.shares.ShareCardDestination
import moe.boundless.feature.social.shares.ShareCardEvent
import moe.boundless.feature.social.shares.ShareCardViewModel
import moe.boundless.feature.social.shares.ShareInboxDestination
import moe.boundless.feature.social.shares.ShareInboxEvent
import moe.boundless.feature.social.shares.ShareInboxViewModel
import moe.boundless.feature.social.shares.ShareSendEvent
import moe.boundless.feature.social.shares.ShareSendViewModel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant

// Inkstone has no signed out floor, so a reader who hides mature titles is the strict case here.
private val HIDE_MATURE = ContentRules(ContentSettings(matureAction = ContentAction.Hide))

private val CLOCK =
    object : Clock {
        override fun now(): Instant = Instant.fromEpochMilliseconds(NOW)
    }

class SharesTest {
    private fun sendVm(
        store: ViewModelStore,
        fake: FakeShares = FakeShares(),
        friends: FakeFriends = FakeFriends(),
        rating: ContentRating? = null,
        content: FakeContentAccess = FakeContentAccess(),
        sources: FakeInstalledSourceRepository = FakeInstalledSourceRepository(),
    ) = make(store) { ShareSendViewModel(draftOf(rating), friends, fake, content, sources) }

    @Test
    fun `send loads friends and starts with must read and nothing to send`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val vm = sendVm(store)
            d.scheduler.advanceUntilIdle()
            val s = vm.state.value
            assertEquals(SocialPhase.Ready, s.phase)
            assertEquals(12, s.friends.size)
            assertEquals(ShareLine.MustRead, s.line)
            assertFalse(s.canSend)
            store.clear()
        }

    @Test
    fun `at most five friends can be picked`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val vm = sendVm(store)
            d.scheduler.advanceUntilIdle()
            (1..6).forEach { vm.onEvent(ShareSendEvent.Toggle("f$it")) }
            assertEquals(5, vm.state.value.selectedCount)
            assertTrue(vm.state.value.limitReached)
            assertFalse(
                vm.state.value.friends
                    .first { it.person.username == "f6" }
                    .selected,
            )
            vm.onEvent(ShareSendEvent.Toggle("f1"))
            assertEquals(4, vm.state.value.selectedCount)
            assertFalse(vm.state.value.limitReached)
            assertTrue(vm.state.value.canSend)
            store.clear()
        }

    @Test
    fun `the search narrows loaded friends by name and keeps the picks`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val vm = sendVm(store, friends = FakeFriends().also { it.friendsTotal = 12 })
            d.scheduler.advanceUntilIdle()
            vm.onEvent(ShareSendEvent.Toggle("f2"))
            vm.onEvent(ShareSendEvent.SetQuery("F1"))
            val names =
                vm.state.value.friends
                    .map { it.person.username }
            assertEquals(listOf("f1", "f10", "f11", "f12"), names)
            assertEquals(1, vm.state.value.selectedCount)
            store.clear()
        }

    @Test
    fun `a search on a long list keeps loading pages`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val fake = FakeFriends().also { it.friendsTotal = 30 }
            val vm = sendVm(store, friends = fake)
            d.scheduler.advanceUntilIdle()
            vm.onEvent(ShareSendEvent.SetQuery("f2"))
            d.scheduler.advanceUntilIdle()
            assertFalse(vm.state.value.more)
            assertTrue(
                vm.state.value.friends
                    .any { it.person.username == "f29" },
            )
            store.clear()
        }

    @Test
    fun `send passes the picks and the line and shows who was skipped and why`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val shares = FakeShares()
            shares.sendResult = ShareSendResult(listOf("f1"), listOf(ShareSkip("f2", ShareSkipReason.NotAccepting)))
            val vm = sendVm(store, shares)
            d.scheduler.advanceUntilIdle()
            vm.onEvent(ShareSendEvent.Toggle("f1"))
            vm.onEvent(ShareSendEvent.Toggle("f2"))
            vm.onEvent(ShareSendEvent.SetLine(ShareLine.Tissues))
            vm.onEvent(ShareSendEvent.Send)
            d.scheduler.advanceUntilIdle()
            assertEquals(listOf("f1", "f2"), shares.sentTo)
            assertEquals(ShareLine.Tissues, shares.sentLine)
            val s = vm.state.value
            assertEquals(listOf("f1"), s.result?.sent)
            assertEquals(
                ShareSkipReason.NotAccepting,
                s.result
                    ?.skipped
                    ?.single()
                    ?.reason,
            )
            assertEquals(listOf("f2"), s.friends.filter { it.selected }.map { it.person.username })
            assertFalse(s.sending)
            store.clear()
        }

    @Test
    fun `a restricted title is refused up front`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val shares = FakeShares()
            val friends = FakeFriends()
            val vm = sendVm(store, shares, friends, ContentRating.Restricted)
            d.scheduler.advanceUntilIdle()
            assertTrue(vm.state.value.restricted)
            vm.onEvent(ShareSendEvent.Toggle("f1"))
            vm.onEvent(ShareSendEvent.Send)
            d.scheduler.advanceUntilIdle()
            assertFalse(vm.state.value.canSend)
            assertTrue(friends.calls.isEmpty())
            assertTrue(shares.calls.isEmpty())
            store.clear()
        }

    @Test
    fun `a server refusal is shown and a restricted one locks the sheet`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val shares = FakeShares()
            shares.sendFail = CommunityError.Restricted()
            val vm = sendVm(store, shares)
            d.scheduler.advanceUntilIdle()
            vm.onEvent(ShareSendEvent.Toggle("f1"))
            vm.onEvent(ShareSendEvent.Send)
            d.scheduler.advanceUntilIdle()
            assertIs<CommunityError.Restricted>(vm.state.value.error)
            assertTrue(vm.state.value.restricted)
            assertFalse(vm.state.value.canSend)
            store.clear()
        }

    @Test
    fun `a filtered synopsis is retried once without it and reads as success`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val shares = FakeShares()
            shares.filterSynopsis = true
            val vm = sendVm(store, shares)
            d.scheduler.advanceUntilIdle()
            vm.onEvent(ShareSendEvent.Toggle("f1"))
            vm.onEvent(ShareSendEvent.Send)
            d.scheduler.advanceUntilIdle()
            assertEquals(listOf("A hunter.", ""), shares.sentSynopses)
            assertNull(vm.state.value.error)
            assertEquals(
                listOf("f1"),
                vm.state.value.result
                    ?.sent,
            )
            store.clear()
        }

    @Test
    fun `a filtered title is not retried`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val shares = FakeShares()
            shares.sendFail = CommunityError.Filtered("title")
            val vm = sendVm(store, shares)
            d.scheduler.advanceUntilIdle()
            vm.onEvent(ShareSendEvent.Toggle("f1"))
            vm.onEvent(ShareSendEvent.Send)
            d.scheduler.advanceUntilIdle()
            assertEquals(1, shares.sentSynopses.size)
            assertIs<CommunityError.Filtered>(vm.state.value.error)
            store.clear()
        }

    private fun inboxVm(
        store: ViewModelStore,
        shares: FakeShares,
        content: FakeContentAccess = FakeContentAccess(),
        sources: FakeInstalledSourceRepository = FakeInstalledSourceRepository(),
    ) = make(store) { ShareInboxViewModel(shares, content, sources, CLOCK) }

    @Test
    fun `the inbox lists a page with the unopened count and pages on`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val shares = FakeShares()
            shares.inbox = (1..25).map { titleShare("s$it") }
            shares.unopened = 3
            val vm = inboxVm(store, shares)
            d.scheduler.advanceUntilIdle()
            assertEquals(20, vm.state.value.items.size)
            assertEquals(3, vm.state.value.unopened)
            assertTrue(vm.state.value.more)
            vm.onEvent(ShareInboxEvent.LoadMore)
            d.scheduler.advanceUntilIdle()
            assertEquals(25, vm.state.value.items.size)
            assertEquals("list:in:20", shares.calls.last())
            store.clear()
        }

    @Test
    fun `expired cards are left out`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val shares = FakeShares()
            shares.inbox = listOf(titleShare("old", expires = NOW - 1), titleShare("new"))
            val vm = inboxVm(store, shares)
            d.scheduler.advanceUntilIdle()
            assertEquals(
                listOf("new"),
                vm.state.value.items
                    .map { it.id },
            )
            store.clear()
        }

    @Test
    fun `a card the rules hide is left out of what was received but not of what was sent`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val shares = FakeShares()
            shares.inbox = listOf(titleShare("a", rating = ContentRating.Mature), titleShare("b"))
            shares.outbox = shares.inbox
            val vm = inboxVm(store, shares, FakeContentAccess(HIDE_MATURE))
            d.scheduler.advanceUntilIdle()
            assertEquals(
                listOf("b"),
                vm.state.value.items
                    .map { it.id },
            )
            vm.onEvent(ShareInboxEvent.SetBox(ShareBox.Out))
            d.scheduler.advanceUntilIdle()
            assertEquals(
                listOf("a", "b"),
                vm.state.value.items
                    .map { it.id },
            )
            store.clear()
        }

    @Test
    fun `remove drops the row at once and brings it back when the server refuses`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val shares = FakeShares()
            shares.inbox = listOf(titleShare("a"), titleShare("b"), titleShare("c"))
            shares.unopened = 3
            shares.removeFail =
                CommunityError.Failed(
                    moe.boundless.core.common.AppError
                        .Network("down"),
                )
            val vm = inboxVm(store, shares)
            d.scheduler.advanceUntilIdle()
            vm.onEvent(ShareInboxEvent.Remove("b"))
            assertEquals(
                listOf("a", "c"),
                vm.state.value.items
                    .map { it.id },
            )
            assertEquals(2, vm.state.value.total)
            d.scheduler.advanceUntilIdle()
            assertEquals(
                listOf("a", "b", "c"),
                vm.state.value.items
                    .map { it.id },
            )
            assertEquals(3, vm.state.value.total)
            assertEquals(3, vm.state.value.unopened)
            assertIs<CommunityError.Failed>(vm.state.value.error)
            store.clear()
        }

    @Test
    fun `remove stays removed when the server agrees`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val shares = FakeShares()
            shares.inbox = listOf(titleShare("a"), titleShare("b"))
            shares.unopened = 2
            val vm = inboxVm(store, shares)
            d.scheduler.advanceUntilIdle()
            vm.onEvent(ShareInboxEvent.Remove("a"))
            d.scheduler.advanceUntilIdle()
            assertEquals(
                listOf("b"),
                vm.state.value.items
                    .map { it.id },
            )
            assertEquals(1, vm.state.value.unopened)
            assertNull(vm.state.value.error)
            store.clear()
        }

    @Test
    fun `opening a card asks to navigate and counts it opened`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val shares = FakeShares()
            shares.inbox = listOf(titleShare("a"))
            shares.unopened = 1
            val vm = inboxVm(store, shares)
            d.scheduler.advanceUntilIdle()
            vm.onEvent(ShareInboxEvent.Open("a"))
            val request = vm.state.value.navRequest!!
            val to = assertIs<ShareInboxDestination.OpenCard>(request.destination)
            assertEquals("a", to.share.id)
            assertEquals(ShareBox.In, to.box)
            assertEquals(0, vm.state.value.unopened)
            vm.onEvent(ShareInboxEvent.NavHandled(request.id))
            assertNull(vm.state.value.navRequest)
            store.clear()
        }

    private class CardRig(
        share: moe.boundless.core.model.community.TitleShare = titleShare(),
        installed: Boolean = true,
        box: ShareBox = ShareBox.In,
        val store: ViewModelStore = ViewModelStore(),
        lockedSource: Boolean = false,
    ) {
        val shares = FakeShares()
        val sources =
            FakeInstalledSourceRepository(
                if (installed) {
                    listOf(testInstalled("ext", "Ext", ratingOverride = if (lockedSource) SourceContentRating.Restricted else null))
                } else {
                    emptyList()
                },
            )
        val library = FakeLibrary()
        val content = FakeContentAccess().also { it.unlockEverything() }
        val vm = make(store) { ShareCardViewModel(share, box, shares, sources, library, content, CLOCK) }
    }

    @Test
    fun `a received card is marked opened once`() =
        runSocialTest { d ->
            val rig = CardRig()
            d.scheduler.advanceUntilIdle()
            rig.vm.onEvent(ShareCardEvent.DismissError)
            d.scheduler.advanceUntilIdle()
            assertEquals(listOf("open:s1"), rig.shares.calls)
            assertTrue(rig.vm.state.value.share.isOpened)
            rig.store.clear()
        }

    @Test
    fun `an opened card and a sent card are not marked`() =
        runSocialTest { d ->
            val a = CardRig(titleShare(opened = 5))
            val b = CardRig(box = ShareBox.Out)
            d.scheduler.advanceUntilIdle()
            assertTrue(a.shares.calls.isEmpty())
            assertTrue(b.shares.calls.isEmpty())
            a.store.clear()
            b.store.clear()
        }

    @Test
    fun `start reading and open title go to the series page`() =
        runSocialTest { d ->
            val rig = CardRig()
            d.scheduler.advanceUntilIdle()
            assertTrue(rig.vm.state.value.sourceAvailable)
            rig.vm.onEvent(ShareCardEvent.StartReading)
            val first = rig.vm.state.value.navRequest!!
            assertEquals(ShareCardDestination.OpenSeries(SeriesRef("ext", "m-s1"), resume = true), first.destination)
            rig.vm.onEvent(ShareCardEvent.NavHandled(first.id))
            rig.vm.onEvent(ShareCardEvent.OpenTitle)
            assertEquals(
                ShareCardDestination.OpenSeries(SeriesRef("ext", "m-s1"), resume = false),
                rig.vm.state.value.navRequest
                    ?.destination,
            )
            rig.store.clear()
        }

    @Test
    fun `a missing source offers find and does not open the series`() =
        runSocialTest { d ->
            val rig = CardRig(installed = false)
            d.scheduler.advanceUntilIdle()
            assertFalse(rig.vm.state.value.sourceAvailable)
            assertTrue(rig.vm.state.value.canFind)
            rig.vm.onEvent(ShareCardEvent.StartReading)
            assertNull(rig.vm.state.value.navRequest)
            rig.vm.onEvent(ShareCardEvent.FindInSources)
            assertEquals(
                ShareCardDestination.SearchFor("Title s1"),
                rig.vm.state.value.navRequest
                    ?.destination,
            )
            rig.store.clear()
        }

    @Test
    fun `a disabled source counts as missing`() =
        runSocialTest { d ->
            val rig = CardRig()
            rig.sources.setEnabled("ext", false)
            d.scheduler.advanceUntilIdle()
            assertFalse(rig.vm.state.value.sourceAvailable)
            assertTrue(rig.vm.state.value.canFind)
            rig.store.clear()
        }

    @Test
    fun `add to library saves the title once from the share`() =
        runSocialTest { d ->
            val rig = CardRig()
            d.scheduler.advanceUntilIdle()
            assertFalse(rig.vm.state.value.inLibrary)
            rig.vm.onEvent(ShareCardEvent.AddToLibrary)
            d.scheduler.advanceUntilIdle()
            assertTrue(rig.vm.state.value.inLibrary)
            val saved = rig.library.get(SeriesRef("ext", "m-s1"))!!
            assertEquals("Title s1", saved.title)
            assertEquals("Ext", saved.sourceLabel)
            assertNull(saved.knownChapterCount)
            rig.vm.onEvent(ShareCardEvent.AddToLibrary)
            d.scheduler.advanceUntilIdle()
            assertFalse(rig.vm.state.value.saveFailed)
            rig.store.clear()
        }

    @Test
    fun `remove closes the card and a refusal keeps it`() =
        runSocialTest { d ->
            val rig = CardRig()
            d.scheduler.advanceUntilIdle()
            rig.shares.removeFail = CommunityError.NotFound()
            rig.vm.onEvent(ShareCardEvent.Remove)
            d.scheduler.advanceUntilIdle()
            assertNull(rig.vm.state.value.navRequest)
            assertIs<CommunityError.NotFound>(rig.vm.state.value.error)
            rig.shares.removeFail = null
            rig.vm.onEvent(ShareCardEvent.Remove)
            d.scheduler.advanceUntilIdle()
            assertEquals(
                ShareCardDestination.Close,
                rig.vm.state.value.navRequest
                    ?.destination,
            )
            assertEquals(listOf("open:s1", "remove:s1", "remove:s1"), rig.shares.calls)
            rig.store.clear()
        }

    @Test
    fun `the content rules hide or blur the card by its rating`() =
        runSocialTest { d ->
            val mature = CardRig(titleShare(rating = ContentRating.Mature))
            d.scheduler.advanceUntilIdle()
            assertFalse(mature.vm.state.value.hidden)
            assertTrue(mature.vm.state.value.blurred)
            mature.vm.onEvent(ShareCardEvent.StartReading)
            assertIs<ShareCardDestination.OpenSeries>(
                mature.vm.state.value.navRequest
                    ?.destination,
            )
            mature.content.set(HIDE_MATURE)
            d.scheduler.advanceUntilIdle()
            assertTrue(mature.vm.state.value.hidden)
            assertFalse(mature.vm.state.value.blurred)
            mature.store.clear()
        }

    @Test
    fun `days left follows the clock`() =
        runSocialTest { d ->
            val rig = CardRig(titleShare(expires = NOW + 2 * DAY + 1))
            d.scheduler.advanceUntilIdle()
            assertEquals(3, rig.vm.state.value.daysLeft)
            rig.store.clear()
        }

    @Test
    fun `a source the reader rated restricted stops a share before anything loads`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val friends = FakeFriends()
            val shares = FakeShares()
            val sources =
                FakeInstalledSourceRepository(listOf(testInstalled("ext", "Ext", ratingOverride = SourceContentRating.Restricted)))
            val vm = sendVm(store, shares, friends, sources = sources)
            d.scheduler.advanceUntilIdle()
            assertTrue(vm.state.value.restricted)
            assertFalse(vm.state.value.canSend)
            assertTrue(friends.calls.isEmpty())
            assertTrue(shares.calls.isEmpty())
            store.clear()
        }

    @Test
    fun `a title the reader raised to restricted stops a share before anything loads`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val friends = FakeFriends()
            val rules = ContentRules(titleRatings = mapOf(libraryKey(SeriesRef("ext", "m1")) to ContentRating.Restricted))
            val vm = sendVm(store, friends = friends, content = FakeContentAccess(rules))
            d.scheduler.advanceUntilIdle()
            assertTrue(vm.state.value.restricted)
            assertTrue(friends.calls.isEmpty())
            store.clear()
        }

    @Test
    fun `a source rated mature sends the card as mature`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val shares = FakeShares()
            val sources = FakeInstalledSourceRepository(listOf(testInstalled("ext", "Ext", ratingOverride = SourceContentRating.Mature)))
            val vm = sendVm(store, shares, sources = sources)
            d.scheduler.advanceUntilIdle()
            assertFalse(vm.state.value.restricted)
            assertEquals(ContentRating.Mature, vm.state.value.draft.rating)
            vm.onEvent(ShareSendEvent.Toggle("f1"))
            vm.onEvent(ShareSendEvent.Send)
            d.scheduler.advanceUntilIdle()
            assertEquals(listOf<ContentRating?>(ContentRating.Mature), shares.sentRatings)
            store.clear()
        }

    @Test
    fun `a search stops loading once the matches fill a screen`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val fake = FakeFriends().also { it.friendsTotal = 500 }
            val vm = sendVm(store, friends = fake)
            d.scheduler.advanceUntilIdle()
            vm.onEvent(ShareSendEvent.SetQuery("f"))
            d.scheduler.advanceUntilIdle()
            assertEquals(listOf("friends:0", "friends:12"), fake.calls)
            assertEquals(24, vm.state.value.friends.size)
            assertTrue(vm.state.value.more)
            store.clear()
        }

    @Test
    fun `a search with no match loads ten extra pages and load more goes on`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val fake = FakeFriends().also { it.friendsTotal = 500 }
            val vm = sendVm(store, friends = fake)
            d.scheduler.advanceUntilIdle()
            vm.onEvent(ShareSendEvent.SetQuery("zzz"))
            d.scheduler.advanceUntilIdle()
            assertEquals(11, fake.calls.size)
            assertTrue(
                vm.state.value.friends
                    .isEmpty(),
            )
            vm.onEvent(ShareSendEvent.LoadMore)
            d.scheduler.advanceUntilIdle()
            assertEquals(22, fake.calls.size)
            store.clear()
        }

    private fun inboxCover(
        sources: FakeInstalledSourceRepository,
        box: ShareBox = ShareBox.In,
        content: FakeContentAccess = FakeContentAccess(),
    ): String? {
        var cover: String? = "unset"
        runSocialTest { d ->
            val store = ViewModelStore()
            val shares = FakeShares()
            shares.inbox = listOf(titleShare("a"))
            shares.outbox = shares.inbox
            val vm = inboxVm(store, shares, content, sources)
            d.scheduler.advanceUntilIdle()
            if (box == ShareBox.Out) {
                vm.onEvent(ShareInboxEvent.SetBox(ShareBox.Out))
                d.scheduler.advanceUntilIdle()
            }
            cover =
                vm.state.value.items
                    .single()
                    .cover
            store.clear()
        }
        return cover
    }

    @Test
    fun `the inbox withholds a cover unless its source is installed and open`() {
        assertEquals("https://c.example/a.jpg", inboxCover(FakeInstalledSourceRepository(listOf(testInstalled("ext")))))
        assertNull(inboxCover(FakeInstalledSourceRepository()))
        assertNull(inboxCover(FakeInstalledSourceRepository(listOf(testInstalled("ext", enabled = false)))))
    }

    @Test
    fun `a sent card keeps its cover`() {
        assertEquals("https://c.example/a.jpg", inboxCover(FakeInstalledSourceRepository(), ShareBox.Out))
    }

    @Test
    fun `the unopened badge leaves out hidden cards that are loaded`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val shares = FakeShares()
            shares.inbox =
                listOf(
                    titleShare("a", rating = ContentRating.Mature),
                    titleShare("b"),
                    titleShare("c", rating = ContentRating.Mature, opened = 5),
                )
            shares.unopened = 2
            val vm = inboxVm(store, shares, FakeContentAccess(HIDE_MATURE))
            d.scheduler.advanceUntilIdle()
            assertEquals(
                listOf("b"),
                vm.state.value.items
                    .map { it.id },
            )
            assertEquals(1, vm.state.value.unopened)
            vm.onEvent(ShareInboxEvent.Open("b"))
            assertEquals(0, vm.state.value.unopened)
            store.clear()
        }

    @Test
    fun `a received card shows no cover until its source is known usable`() =
        runSocialTest { d ->
            val rig = CardRig()
            assertNull(rig.vm.state.value.share.cover)
            d.scheduler.advanceUntilIdle()
            assertEquals("https://c.example/s1.jpg", rig.vm.state.value.share.cover)
            rig.store.clear()
            val missing = CardRig(installed = false)
            d.scheduler.advanceUntilIdle()
            assertNull(missing.vm.state.value.share.cover)
            missing.vm.onEvent(ShareCardEvent.AddToLibrary)
            d.scheduler.advanceUntilIdle()
            assertNull(missing.library.get(SeriesRef("ext", "m-s1"))!!.coverUrl)
            missing.store.clear()
            val sent = CardRig(installed = false, box = ShareBox.Out)
            d.scheduler.advanceUntilIdle()
            assertEquals("https://c.example/s1.jpg", sent.vm.state.value.share.cover)
            sent.store.clear()
        }

    @Test
    fun `a locked source is not available and its card opens nothing and shows no cover`() =
        runSocialTest { d ->
            val rig = CardRig(lockedSource = true)
            // Inkstone opens restricted content by default, so the lock is built on purpose.
            rig.content.set(ContentRules(ContentSettings(unrestrictedUnlocked = false)))
            d.scheduler.advanceUntilIdle()
            assertFalse(rig.vm.state.value.sourceAvailable)
            assertTrue(rig.vm.state.value.canFind)
            assertNull(rig.vm.state.value.share.cover)
            rig.vm.onEvent(ShareCardEvent.StartReading)
            rig.vm.onEvent(ShareCardEvent.OpenTitle)
            assertNull(rig.vm.state.value.navRequest)
            rig.store.clear()
        }
}
