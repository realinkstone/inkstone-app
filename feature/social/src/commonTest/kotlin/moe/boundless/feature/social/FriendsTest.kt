package moe.boundless.feature.social

import androidx.lifecycle.ViewModelStore
import kotlinx.coroutines.test.advanceUntilIdle
import moe.boundless.core.model.community.FriendReading
import moe.boundless.core.model.community.NudgesFrom
import moe.boundless.core.model.community.PersonAt
import moe.boundless.core.model.community.TitleReaders
import moe.boundless.data.social.CommunityError
import moe.boundless.feature.social.friends.FriendNoticeKind
import moe.boundless.feature.social.friends.FriendPrivacyEvent
import moe.boundless.feature.social.friends.FriendPrivacyViewModel
import moe.boundless.feature.social.friends.FriendRelation
import moe.boundless.feature.social.friends.FriendRequestsEvent
import moe.boundless.feature.social.friends.FriendRequestsViewModel
import moe.boundless.feature.social.friends.FriendsListEvent
import moe.boundless.feature.social.friends.FriendsListViewModel
import moe.boundless.feature.social.friends.ProfileNotice
import moe.boundless.feature.social.friends.SocialPhase
import moe.boundless.feature.social.friends.StripPhase
import moe.boundless.feature.social.friends.TitleFriendsStripEvent
import moe.boundless.feature.social.friends.TitleFriendsStripViewModel
import moe.boundless.feature.social.friends.UserProfileActionsEvent
import moe.boundless.feature.social.friends.UserProfileActionsViewModel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FriendsTest {
    @Test
    fun `the list pages through twelve at a time`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val fake = FakeFriends()
            val vm = make(store) { FriendsListViewModel(fake) }
            d.scheduler.advanceUntilIdle()
            assertEquals(12, vm.state.value.items.size)
            assertTrue(vm.state.value.more)
            vm.onEvent(FriendsListEvent.LoadMore)
            d.scheduler.advanceUntilIdle()
            assertEquals(24, vm.state.value.items.size)
            assertEquals("friends:12", fake.calls.last())
            store.clear()
        }

    @Test
    fun `removing a friend drops the row and a nudge keeps it`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val vm = make(store) { FriendsListViewModel(FakeFriends()) }
            d.scheduler.advanceUntilIdle()
            vm.onEvent(FriendsListEvent.Nudge("f1"))
            d.scheduler.advanceUntilIdle()
            assertEquals(
                FriendNoticeKind.NudgeSent,
                vm.state.value.notice
                    ?.kind,
            )
            assertEquals(12, vm.state.value.items.size)
            vm.onEvent(FriendsListEvent.Remove("f2"))
            d.scheduler.advanceUntilIdle()
            assertEquals(11, vm.state.value.items.size)
            assertEquals(29, vm.state.value.total)
            assertTrue(
                vm.state.value.busy
                    .isEmpty(),
            )
            store.clear()
        }

    @Test
    fun `a second nudge today is the servers refusal and the row stays`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val fake = FakeFriends()
            val vm = make(store) { FriendsListViewModel(fake) }
            d.scheduler.advanceUntilIdle()
            fake.fail = CommunityError.NudgeToday()
            vm.onEvent(FriendsListEvent.Nudge("f1"))
            d.scheduler.advanceUntilIdle()
            assertIs<CommunityError.NudgeToday>(vm.state.value.error)
            assertNull(vm.state.value.notice)
            assertEquals(12, vm.state.value.items.size)
            store.clear()
        }

    @Test
    fun `a failed list can be tried again`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val fake = FakeFriends().apply { fail = CommunityError.Unauthorized() }
            val vm = make(store) { FriendsListViewModel(fake) }
            d.scheduler.advanceUntilIdle()
            assertEquals(SocialPhase.Failed, vm.state.value.phase)
            fake.fail = null
            vm.onEvent(FriendsListEvent.Refresh)
            d.scheduler.advanceUntilIdle()
            assertEquals(SocialPhase.Ready, vm.state.value.phase)
            store.clear()
        }

    @Test
    fun `accepting a request moves it into the friend count`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val fake = FakeFriends().apply { incoming = listOf(PersonAt(person("bo"), 1), PersonAt(person("cy"), 2)) }
            val vm = make(store) { FriendRequestsViewModel(fake) }
            d.scheduler.advanceUntilIdle()
            assertEquals(2, vm.state.value.incoming.size)
            vm.onEvent(FriendRequestsEvent.Accept("bo"))
            d.scheduler.advanceUntilIdle()
            assertEquals(
                listOf("cy"),
                vm.state.value.incoming
                    .map { it.person.username },
            )
            assertEquals(3, vm.state.value.counts.friends)
            vm.onEvent(FriendRequestsEvent.DeclineAll)
            d.scheduler.advanceUntilIdle()
            assertTrue(
                vm.state.value.incoming
                    .isEmpty(),
            )
            assertEquals(listOf("respond:bo:true", "declineAll"), fake.calls)
            store.clear()
        }

    @Test
    fun `cancelling an outgoing request and a refused answer`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val fake = FakeFriends().apply { outgoing = listOf(PersonAt(person("dee"), 3)) }
            val vm = make(store) { FriendRequestsViewModel(fake) }
            d.scheduler.advanceUntilIdle()
            fake.fail = CommunityError.Forbidden()
            vm.onEvent(FriendRequestsEvent.Cancel("dee"))
            d.scheduler.advanceUntilIdle()
            assertEquals(1, vm.state.value.outgoing.size)
            assertIs<CommunityError.Forbidden>(vm.state.value.error)
            fake.fail = null
            vm.onEvent(FriendRequestsEvent.Cancel("dee"))
            d.scheduler.advanceUntilIdle()
            assertTrue(
                vm.state.value.outgoing
                    .isEmpty(),
            )
            store.clear()
        }

    @Test
    fun `privacy edits are dirty until saved and revert restores them`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val fake = FakeFriends().apply { blocked = listOf(person("zed")) }
            val vm = make(store) { FriendPrivacyViewModel(fake) }
            d.scheduler.advanceUntilIdle()
            assertFalse(vm.state.value.dirty)
            vm.onEvent(FriendPrivacyEvent.SetShareStreak(false))
            vm.onEvent(FriendPrivacyEvent.SetNudgesFrom(NudgesFrom.Nobody))
            assertTrue(vm.state.value.dirty)
            vm.onEvent(FriendPrivacyEvent.Revert)
            assertFalse(vm.state.value.dirty)
            vm.onEvent(FriendPrivacyEvent.SetShareReading(false))
            vm.onEvent(FriendPrivacyEvent.Save)
            d.scheduler.advanceUntilIdle()
            assertFalse(vm.state.value.dirty)
            assertEquals(
                false,
                vm.state.value.saved
                    ?.shareReading,
            )
            assertEquals(listOf("save"), fake.calls)
            store.clear()
        }

    @Test
    fun `unblocking removes the person and a failed save keeps the draft`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val fake = FakeFriends().apply { blocked = listOf(person("zed")) }
            val vm = make(store) { FriendPrivacyViewModel(fake) }
            d.scheduler.advanceUntilIdle()
            vm.onEvent(FriendPrivacyEvent.Unblock("zed"))
            d.scheduler.advanceUntilIdle()
            assertTrue(
                vm.state.value.blocked
                    .isEmpty(),
            )
            vm.onEvent(FriendPrivacyEvent.SetShowInFriendsReading(false))
            fake.fail = CommunityError.Limit(null)
            vm.onEvent(FriendPrivacyEvent.Save)
            d.scheduler.advanceUntilIdle()
            assertTrue(vm.state.value.dirty)
            assertIs<CommunityError.Limit>(vm.state.value.error)
            store.clear()
        }

    @Test
    fun `a profile finds its relation from requests blocks and the known friend`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val fake =
                FakeFriends().apply {
                    incoming = listOf(PersonAt(person("in"), 1))
                    outgoing = listOf(PersonAt(person("out"), 1))
                    blocked = listOf(person("bad"))
                }

            fun relation(
                name: String,
                friend: Boolean,
            ) = UserProfileActionsViewModel(name, friend, fake)
            val cases = listOf("in" to false, "out" to false, "bad" to true, "pal" to true, "who" to false)
            val got = cases.map { (n, f) -> relation(n, f) }
            d.scheduler.advanceUntilIdle()
            assertEquals(
                listOf(
                    FriendRelation.RequestReceived,
                    FriendRelation.RequestSent,
                    FriendRelation.Blocked,
                    FriendRelation.Friend,
                    FriendRelation.Stranger,
                ),
                got.map { it.state.value.relation },
            )
            store.clear()
        }

    @Test
    fun `sending a request moves the relation and a closed door says not accepting`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val fake = FakeFriends()
            val vm = make(store) { UserProfileActionsViewModel("who", false, fake) }
            d.scheduler.advanceUntilIdle()
            fake.fail = CommunityError.NotAccepting()
            vm.onEvent(UserProfileActionsEvent.SendRequest)
            d.scheduler.advanceUntilIdle()
            assertEquals(FriendRelation.Stranger, vm.state.value.relation)
            assertIs<CommunityError.NotAccepting>(vm.state.value.error)
            fake.fail = null
            vm.onEvent(UserProfileActionsEvent.SendRequest)
            d.scheduler.advanceUntilIdle()
            assertEquals(FriendRelation.RequestSent, vm.state.value.relation)
            assertEquals(ProfileNotice.RequestSent, vm.state.value.notice)
            store.clear()
        }

    @Test
    fun `a removed friend stays a stranger after a refresh`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val fake = FakeFriends()
            val vm = make(store) { UserProfileActionsViewModel("pal", true, fake) }
            d.scheduler.advanceUntilIdle()
            assertEquals(FriendRelation.Friend, vm.state.value.relation)
            vm.onEvent(UserProfileActionsEvent.Remove)
            d.scheduler.advanceUntilIdle()
            vm.onEvent(UserProfileActionsEvent.Refresh)
            d.scheduler.advanceUntilIdle()
            assertEquals(FriendRelation.Stranger, vm.state.value.relation)
            store.clear()
        }

    @Test
    fun `a friend opened from a page that did not know is still a friend`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val fake = FakeFriends()
            // f20 sits on the second page of the reader's friends.
            val vm = make(store) { UserProfileActionsViewModel("f20", false, fake) }
            d.scheduler.advanceUntilIdle()
            assertEquals(FriendRelation.Friend, vm.state.value.relation)
            assertTrue(vm.state.value.canNudge)
            store.clear()
        }

    @Test
    fun `only a friend can be nudged and a blank report is not sent`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val fake = FakeFriends()
            val stranger = UserProfileActionsViewModel("who", false, fake)
            val friend = UserProfileActionsViewModel("pal", true, fake)
            d.scheduler.advanceUntilIdle()
            stranger.onEvent(UserProfileActionsEvent.Nudge)
            friend.onEvent(UserProfileActionsEvent.Nudge)
            d.scheduler.advanceUntilIdle()
            friend.onEvent(UserProfileActionsEvent.Report("   "))
            friend.onEvent(UserProfileActionsEvent.Report(" spam "))
            d.scheduler.advanceUntilIdle()
            // The stranger's page walks the friends list to learn the relation; those reads are not actions.
            val acts = fake.calls.filterNot { it.startsWith("friends:") }
            assertEquals(listOf("nudge:pal"), acts.take(1))
            assertTrue("report:pal:spam" in acts)
            assertEquals(2, acts.size)
            store.clear()
        }

    @Test
    fun `the title strip shows friends and hides when there are none or signed out`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val fake = FakeFriends().apply { readers = TitleReaders(listOf(FriendReading(person("bo"), "12")), 4) }
            val vm = make(store) { TitleFriendsStripViewModel("mgd:solo", fake) }
            d.scheduler.advanceUntilIdle()
            assertEquals(StripPhase.Ready, vm.state.value.phase)
            assertEquals(4, vm.state.value.total)
            fake.readers = TitleReaders(emptyList(), 0)
            vm.onEvent(TitleFriendsStripEvent.Refresh)
            d.scheduler.advanceUntilIdle()
            assertEquals(StripPhase.Hidden, vm.state.value.phase)
            fake.stateFail = CommunityError.Unauthorized()
            vm.onEvent(TitleFriendsStripEvent.Refresh)
            d.scheduler.advanceUntilIdle()
            assertEquals(StripPhase.Hidden, vm.state.value.phase)
            assertIs<CommunityError.Unauthorized>(vm.state.value.error)
            store.clear()
        }

    @Test
    fun `a pending request or a block decides without walking the friends`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val fake =
                FakeFriends().apply {
                    incoming = listOf(PersonAt(person("In"), 1))
                    outgoing = listOf(PersonAt(person("out"), 1))
                    blocked = listOf(person("bad"))
                }
            val got = listOf("IN", "OUT", "Bad").map { UserProfileActionsViewModel(it, false, fake) }
            d.scheduler.advanceUntilIdle()
            assertEquals(
                listOf(FriendRelation.RequestReceived, FriendRelation.RequestSent, FriendRelation.Blocked),
                got.map { it.state.value.relation },
            )
            assertTrue(fake.calls.none { it.startsWith("friends:") })
            store.clear()
        }

    @Test
    fun `the friends walk reaches the last friend of a full list and ignores case`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val fake = FakeFriends().also { it.friendsTotal = 500 }
            val vm = make(store) { UserProfileActionsViewModel("F500", false, fake) }
            d.scheduler.advanceUntilIdle()
            assertEquals(FriendRelation.Friend, vm.state.value.relation)
            assertEquals(42, fake.calls.count { it.startsWith("friends:") })
            store.clear()
        }

    @Test
    fun `a failed walk keeps the hint and never claims a stranger for a known friend`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val fake = FakeFriends().also { it.friendsFail = CommunityError.Unauthorized() }
            val friend = UserProfileActionsViewModel("pal", true, fake)
            val other = UserProfileActionsViewModel("who", false, fake)
            d.scheduler.advanceUntilIdle()
            assertEquals(FriendRelation.Friend, friend.state.value.relation)
            friend.onEvent(UserProfileActionsEvent.Refresh)
            d.scheduler.advanceUntilIdle()
            assertEquals(SocialPhase.Ready, friend.state.value.phase)
            assertEquals(FriendRelation.Friend, friend.state.value.relation)
            assertEquals(FriendRelation.Stranger, other.state.value.relation)
            store.clear()
        }

    @Test
    fun `a refresh asks the friends list again even for a known friend`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val fake = FakeFriends()
            val vm = make(store) { UserProfileActionsViewModel("f1", true, fake) }
            d.scheduler.advanceUntilIdle()
            assertEquals(FriendRelation.Friend, vm.state.value.relation)
            assertTrue(fake.calls.none { it.startsWith("friends:") })
            fake.friendsTotal = 0
            vm.onEvent(UserProfileActionsEvent.Refresh)
            d.scheduler.advanceUntilIdle()
            assertEquals(FriendRelation.Stranger, vm.state.value.relation)
            store.clear()
        }
}
