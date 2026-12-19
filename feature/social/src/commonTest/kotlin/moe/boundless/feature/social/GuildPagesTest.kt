package moe.boundless.feature.social

import androidx.lifecycle.ViewModelStore
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import moe.boundless.core.model.community.BarCheck
import moe.boundless.core.model.community.BarKind
import moe.boundless.core.model.community.JoinMode
import moe.boundless.core.model.community.JoinStatus
import moe.boundless.core.model.community.RequestState
import moe.boundless.core.testing.FakeClock
import moe.boundless.data.social.CommunityError
import moe.boundless.feature.social.friends.SocialPhase
import moe.boundless.feature.social.guilds.ApplyPhase
import moe.boundless.feature.social.guilds.ApplySheetEvent
import moe.boundless.feature.social.guilds.ApplySheetViewModel
import moe.boundless.feature.social.guilds.DiscoverEvent
import moe.boundless.feature.social.guilds.DiscoverViewModel
import moe.boundless.feature.social.guilds.GuildNotice
import moe.boundless.feature.social.guilds.GuildPageEvent
import moe.boundless.feature.social.guilds.GuildPageViewModel
import moe.boundless.feature.social.guilds.GuildPhase
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class GuildPagesTest {
    private val clock = FakeClock(Instant.fromEpochMilliseconds(1_000L))

    @Test
    fun `discover waits for typing to stop and sends only listed modes`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val fake = FakeGuilds()
            val vm = make(store) { DiscoverViewModel(fake) }
            d.scheduler.advanceUntilIdle()
            vm.onEvent(DiscoverEvent.SetQuery("n"))
            vm.onEvent(DiscoverEvent.SetQuery("ni"))
            d.scheduler.advanceTimeBy(100)
            assertEquals(1, fake.calls.size)
            d.scheduler.advanceUntilIdle()
            assertEquals(2, fake.calls.size)
            assertTrue(fake.calls.last().startsWith("discover:ni:"))
            vm.onEvent(DiscoverEvent.SetMode(JoinMode.Closed))
            assertNull(vm.state.value.mode)
            vm.onEvent(DiscoverEvent.SetMode(JoinMode.Open))
            vm.onEvent(DiscoverEvent.SetRoleplayOnly(true))
            d.scheduler.advanceUntilIdle()
            assertTrue(fake.calls.last().contains(":Open:true:"))
            store.clear()
        }

    @Test
    fun `discover pages and a failure can be retried`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val fake = FakeGuilds()
            val vm = make(store) { DiscoverViewModel(fake) }
            d.scheduler.advanceUntilIdle()
            assertEquals(20, vm.state.value.items.size)
            vm.onEvent(DiscoverEvent.LoadMore)
            d.scheduler.advanceUntilIdle()
            assertEquals(40, vm.state.value.items.size)
            fake.fail = CommunityError.Forbidden()
            vm.onEvent(DiscoverEvent.SetLanguage("de"))
            d.scheduler.advanceUntilIdle()
            assertEquals(SocialPhase.Failed, vm.state.value.phase)
            fake.fail = null
            vm.onEvent(DiscoverEvent.Refresh)
            d.scheduler.advanceUntilIdle()
            assertEquals(SocialPhase.Ready, vm.state.value.phase)
            store.clear()
        }

    @Test
    fun `a guild page reads the door from the viewer state`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val fake = FakeGuilds().apply { guild = guild(viewer = viewer(cooldown = 5_000L)) }
            val vm = make(store) { GuildPageViewModel("night", fake, clock) }
            d.scheduler.advanceUntilIdle()
            assertEquals(JoinStatus.Cooldown(5_000L), vm.state.value.status)
            clock.set(Instant.fromEpochMilliseconds(9_000L))
            vm.onEvent(GuildPageEvent.Refresh)
            d.scheduler.advanceUntilIdle()
            assertEquals(JoinStatus.CanApply, vm.state.value.status)
            store.clear()
        }

    @Test
    fun `joining an open guild reloads it and shows the notice`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val fake = FakeGuilds().apply { guild = guild(mode = JoinMode.Open) }
            val vm = make(store) { GuildPageViewModel("night", fake, clock) }
            d.scheduler.advanceUntilIdle()
            assertEquals(JoinStatus.CanJoin(false), vm.state.value.status)
            fake.guild = guild(viewer = viewer(member = true), mode = JoinMode.Open)
            vm.onEvent(GuildPageEvent.Join)
            d.scheduler.advanceUntilIdle()
            assertEquals(GuildNotice.Joined, vm.state.value.notice)
            assertEquals(JoinStatus.Member, vm.state.value.status)
            assertFalse(vm.state.value.busy)
            store.clear()
        }

    @Test
    fun `a full guild on join is a waitlist and not an error`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val fake = FakeGuilds().apply { guild = guild(mode = JoinMode.Open) }
            val vm = make(store) { GuildPageViewModel("night", fake, clock) }
            d.scheduler.advanceUntilIdle()
            fake.fail = CommunityError.Full()
            fake.guild = guild(viewer = viewer(waitlist = true), mode = JoinMode.Open)
            vm.onEvent(GuildPageEvent.Join)
            d.scheduler.advanceUntilIdle()
            assertEquals(GuildNotice.Waitlisted, vm.state.value.notice)
            assertNull(vm.state.value.error)
            assertEquals(JoinStatus.Waitlisted, vm.state.value.status)
            store.clear()
        }

    @Test
    fun `a cooldown refusal turns the page into the cooldown state`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val fake = FakeGuilds().apply { guild = guild(mode = JoinMode.Open) }
            val vm = make(store) { GuildPageViewModel("night", fake, clock) }
            d.scheduler.advanceUntilIdle()
            fake.fail = CommunityError.Cooldown(77_000L)
            vm.onEvent(GuildPageEvent.Join)
            d.scheduler.advanceUntilIdle()
            assertEquals(JoinStatus.Cooldown(77_000L), vm.state.value.status)
            assertIs<CommunityError.Cooldown>(vm.state.value.error)
            store.clear()
        }

    @Test
    fun `the leader cannot leave and the refusal is kept`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val fake = FakeGuilds().apply { guild = guild(viewer = LEADER) }
            val vm = make(store) { GuildPageViewModel("night", fake, clock) }
            d.scheduler.advanceUntilIdle()
            fake.fail = CommunityError.Leader()
            vm.onEvent(GuildPageEvent.Leave)
            d.scheduler.advanceUntilIdle()
            assertIs<CommunityError.Leader>(vm.state.value.error)
            assertEquals(JoinStatus.Member, vm.state.value.status)
            store.clear()
        }

    @Test
    fun `my own guild page says no guild when the reader has none`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val fake = FakeGuilds()
            val vm = make(store) { GuildPageViewModel(null, fake, clock) }
            d.scheduler.advanceUntilIdle()
            assertEquals(GuildPhase.NoGuild, vm.state.value.phase)
            fake.mineGuild = guild(viewer = LEADER)
            vm.onEvent(GuildPageEvent.Refresh)
            d.scheduler.advanceUntilIdle()
            assertEquals(GuildPhase.Ready, vm.state.value.phase)
            store.clear()
        }

    @Test
    fun `withdrawing a pending request says withdrawn`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val fake = FakeGuilds().apply { guild = guild(viewer = viewer(request = RequestState.Pending)) }
            val vm = make(store) { GuildPageViewModel("night", fake, clock) }
            d.scheduler.advanceUntilIdle()
            assertEquals(JoinStatus.Pending, vm.state.value.status)
            fake.guild = guild()
            vm.onEvent(GuildPageEvent.Withdraw)
            d.scheduler.advanceUntilIdle()
            assertEquals(GuildNotice.Withdrawn, vm.state.value.notice)
            store.clear()
        }

    @Test
    fun `an apply sheet needs an answer only when the guild asks a question`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val fake = FakeGuilds().apply { guild = guild(question = "Why us?") }
            val vm = make(store) { ApplySheetViewModel("night", fake, clock) }
            d.scheduler.advanceUntilIdle()
            assertEquals("Why us?", vm.state.value.question)
            vm.onEvent(ApplySheetEvent.SetAnswer("   "))
            vm.onEvent(ApplySheetEvent.Submit)
            assertTrue(vm.state.value.answerMissing)
            assertTrue(fake.calls.none { it.startsWith("apply") })
            vm.onEvent(ApplySheetEvent.SetAnswer(" I read daily "))
            vm.onEvent(ApplySheetEvent.Submit)
            d.scheduler.advanceUntilIdle()
            assertEquals(ApplyPhase.Sent, vm.state.value.phase)
            assertTrue("apply:night:I read daily" in fake.calls)
            store.clear()
        }

    @Test
    fun `a filtered answer is marked and can be rewritten`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val fake = FakeGuilds().apply { guild = guild(question = "Why?") }
            val vm = make(store) { ApplySheetViewModel("night", fake, clock) }
            d.scheduler.advanceUntilIdle()
            vm.onEvent(ApplySheetEvent.SetAnswer("bad"))
            fake.fail = CommunityError.Filtered("answer")
            vm.onEvent(ApplySheetEvent.Submit)
            d.scheduler.advanceUntilIdle()
            assertTrue(vm.state.value.answerFiltered)
            assertEquals(ApplyPhase.Editing, vm.state.value.phase)
            vm.onEvent(ApplySheetEvent.SetAnswer("nice"))
            assertFalse(vm.state.value.answerFiltered)
            store.clear()
        }

    @Test
    fun `unmet bars and a cooldown block the sheet before anything is sent`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val fake = FakeGuilds().apply { guild = guild(viewer = viewer(checks = listOf(BarCheck(BarKind.Chapters, 50, 9, false)))) }
            val bars = make(store) { ApplySheetViewModel("night", fake, clock) }
            d.scheduler.advanceUntilIdle()
            assertIs<JoinStatus.BarsNotMet>(bars.state.value.blocked)
            assertFalse(bars.state.value.canSend)
            bars.onEvent(ApplySheetEvent.Submit)
            assertTrue(fake.calls.none { it.startsWith("apply") })
            val other =
                make(ViewModelStore()) {
                    ApplySheetViewModel(
                        "night",
                        FakeGuilds().apply {
                            guild =
                                guild(viewer = viewer(cooldown = 9_000))
                        },
                        clock,
                    )
                }
            d.scheduler.advanceUntilIdle()
            assertEquals(JoinStatus.Cooldown(9_000), other.state.value.blocked)
            assertNotNull(other.state.value.guildName)
            store.clear()
        }

    @Test
    fun `the three pending limit comes back as a refusal on the sheet`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val fake = FakeGuilds()
            val vm = make(store) { ApplySheetViewModel("night", fake, clock) }
            d.scheduler.advanceUntilIdle()
            fake.fail = CommunityError.Limit(null, "3 pending")
            vm.onEvent(ApplySheetEvent.Submit)
            d.scheduler.advanceUntilIdle()
            assertIs<CommunityError.Limit>(vm.state.value.error)
            assertEquals(ApplyPhase.Editing, vm.state.value.phase)
            assertNull(vm.state.value.blocked)
            store.clear()
        }
}
