package moe.boundless.feature.social

import androidx.lifecycle.ViewModelStore
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import moe.boundless.core.model.community.BarKind
import moe.boundless.core.model.community.FrameAccess
import moe.boundless.core.model.community.GuildMember
import moe.boundless.core.model.community.GuildRequest
import moe.boundless.core.model.community.InviteExpiry
import moe.boundless.core.model.community.JoinMode
import moe.boundless.core.model.community.LookFrame
import moe.boundless.core.model.community.LookIssue
import moe.boundless.core.model.community.Perm
import moe.boundless.core.model.community.Rank
import moe.boundless.core.model.community.RankIssue
import moe.boundless.core.model.community.ViewerRank
import moe.boundless.data.social.CommunityError
import moe.boundless.data.social.RequestStatus
import moe.boundless.feature.social.friends.SocialPhase
import moe.boundless.feature.social.guilds.GuildLookEditorEvent
import moe.boundless.feature.social.guilds.GuildLookEditorViewModel
import moe.boundless.feature.social.guilds.GuildSettingsEvent
import moe.boundless.feature.social.guilds.GuildSettingsViewModel
import moe.boundless.feature.social.guilds.MembersEvent
import moe.boundless.feature.social.guilds.MembersViewModel
import moe.boundless.feature.social.guilds.RanksEditorEvent
import moe.boundless.feature.social.guilds.RanksEditorViewModel
import moe.boundless.feature.social.guilds.RequestsQueueEvent
import moe.boundless.feature.social.guilds.RequestsQueueViewModel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ManagementTest {
    private fun request(id: String) = GuildRequest(id, person("p$id"), "hi", 1, 2, 3, 4, 5L)

    private fun rank(
        id: String,
        position: Int,
        perms: Set<Perm> = emptySet(),
    ) = Rank(id, "R$id", position, null, perms, 0)

    private fun member(
        name: String,
        position: Int,
    ) = GuildMember(person(name), "R$position", position, "active")

    @Test
    fun `an answered request leaves the pending queue`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val fake = FakeGuilds().apply { requests = listOf(request("1"), request("2"), request("3")) }
            val vm = make(store) { RequestsQueueViewModel("night", fake) }
            d.scheduler.advanceUntilIdle()
            vm.onEvent(RequestsQueueEvent.Approve("1"))
            vm.onEvent(RequestsQueueEvent.Decline("2", "  full for now "))
            vm.onEvent(RequestsQueueEvent.Ban("3"))
            d.scheduler.advanceUntilIdle()
            assertTrue(
                vm.state.value.items
                    .isEmpty(),
            )
            assertTrue("decline:2:full for now" in fake.calls)
            assertTrue(
                vm.state.value.busy
                    .isEmpty(),
            )
            store.clear()
        }

    @Test
    fun `a refused approve keeps the request and the history list loads apart`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val fake = FakeGuilds().apply { requests = listOf(request("1")) }
            val vm = make(store) { RequestsQueueViewModel("night", fake) }
            d.scheduler.advanceUntilIdle()
            fake.fail = CommunityError.Full()
            vm.onEvent(RequestsQueueEvent.Approve("1"))
            d.scheduler.advanceUntilIdle()
            assertEquals(1, vm.state.value.items.size)
            assertIs<CommunityError.Full>(vm.state.value.error)
            fake.fail = null
            vm.onEvent(RequestsQueueEvent.SetStatus(RequestStatus.History))
            d.scheduler.advanceUntilIdle()
            assertEquals("requests:history", fake.calls.last())
            store.clear()
        }

    @Test
    fun `the ranks editor only changes ranks below the reader`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val fake =
                FakeGuilds().apply {
                    guild = guild(viewer = OFFICER)
                    ranks = listOf(rank("a", 0), rank("b", 1), rank("c", 2), rank("d", 3))
                }
            val vm = make(store) { RanksEditorViewModel("night", fake) }
            d.scheduler.advanceUntilIdle()
            assertEquals(listOf(false, false, true, true), vm.state.value.editable)
            vm.onEvent(RanksEditorEvent.Rename(0, "Boss"))
            vm.onEvent(RanksEditorEvent.Rename(2, "Scribe"))
            assertEquals(
                listOf("Ra", "Rb", "Scribe", "Rd"),
                vm.state.value.drafts
                    .map { it.name },
            )
            assertTrue(vm.state.value.dirty)
            vm.onEvent(RanksEditorEvent.Discard)
            assertFalse(vm.state.value.dirty)
            store.clear()
        }

    @Test
    fun `a right the reader lacks cannot be toggled and the editor lists their own`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val fake =
                FakeGuilds().apply {
                    guild = guild(viewer = OFFICER)
                    ranks = listOf(rank("a", 0), rank("b", 1), rank("c", 2))
                }
            val vm = make(store) { RanksEditorViewModel("night", fake) }
            d.scheduler.advanceUntilIdle()
            assertEquals(
                OFFICER.rank?.perms,
                vm.state.value.grantable
                    .toSet(),
            )
            vm.onEvent(RanksEditorEvent.TogglePerm(2, Perm.ManageInfo))
            assertEquals(
                emptySet(),
                vm.state.value.drafts[2]
                    .perms,
            )
            vm.onEvent(RanksEditorEvent.TogglePerm(2, Perm.Kick))
            assertEquals(
                setOf(Perm.Kick),
                vm.state.value.drafts[2]
                    .perms,
            )
            vm.onEvent(RanksEditorEvent.TogglePerm(2, Perm.Kick))
            assertEquals(
                emptySet(),
                vm.state.value.drafts[2]
                    .perms,
            )
            store.clear()
        }

    @Test
    fun `a rank that already holds a right the reader lacks does not block the save`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val fake =
                FakeGuilds().apply {
                    guild = guild(viewer = OFFICER)
                    ranks = listOf(rank("a", 0), rank("b", 1), rank("c", 2, setOf(Perm.ManageInfo)))
                }
            val vm = make(store) { RanksEditorViewModel("night", fake) }
            d.scheduler.advanceUntilIdle()
            assertTrue(
                vm.state.value.issues
                    .isEmpty(),
            )
            vm.onEvent(RanksEditorEvent.Rename(2, "Scribe"))
            assertTrue(
                vm.state.value.issues
                    .isEmpty(),
            )
            store.clear()
        }

    @Test
    fun `saving with a blank name shows the issue and asks nothing`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val fake =
                FakeGuilds().apply {
                    guild = guild(viewer = LEADER.copy(rank = ViewerRank("Leader", 0, Perm.entries.toSet())))
                    ranks =
                        listOf(rank("a", 0))
                }
            val vm = make(store) { RanksEditorViewModel("night", fake) }
            d.scheduler.advanceUntilIdle()
            vm.onEvent(RanksEditorEvent.Add)
            assertEquals(listOf<RankIssue>(RankIssue.BlankName(1)), vm.state.value.issues)
            vm.onEvent(RanksEditorEvent.Save)
            assertTrue(vm.state.value.showIssues)
            assertTrue(fake.calls.none { it.startsWith("saveRanks") })
            vm.onEvent(RanksEditorEvent.Rename(1, "Scribe"))
            vm.onEvent(RanksEditorEvent.Save)
            d.scheduler.advanceUntilIdle()
            assertTrue(vm.state.value.justSaved)
            assertFalse(vm.state.value.dirty)
            assertEquals("saveRanks:2", fake.calls.last())
            store.clear()
        }

    @Test
    fun `moving a rank swaps positions and the rank limit is kept as a refusal`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val fake =
                FakeGuilds().apply {
                    guild = guild(viewer = LEADER)
                    ranks = listOf(rank("a", 0), rank("b", 1), rank("c", 2))
                }
            val vm = make(store) { RanksEditorViewModel("night", fake) }
            d.scheduler.advanceUntilIdle()
            vm.onEvent(RanksEditorEvent.Move(2, -1))
            assertEquals(
                listOf("a", "c", "b"),
                vm.state.value.drafts
                    .map { it.id },
            )
            vm.onEvent(RanksEditorEvent.Move(1, -1))
            assertEquals(
                listOf("a", "c", "b"),
                vm.state.value.drafts
                    .map { it.id },
            )
            fake.fail = CommunityError.RankLimit()
            vm.onEvent(RanksEditorEvent.Save)
            d.scheduler.advanceUntilIdle()
            assertIs<CommunityError.RankLimit>(vm.state.value.error)
            assertTrue(vm.state.value.dirty)
            store.clear()
        }

    @Test
    fun `a private mode takes the listing with it`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val fake = FakeGuilds().apply { guild = guild(viewer = LEADER, mode = JoinMode.Request) }
            val vm = make(store) { GuildSettingsViewModel("night", fake) }
            d.scheduler.advanceUntilIdle()
            assertTrue(vm.state.value.canList)
            vm.onEvent(GuildSettingsEvent.SetMode(JoinMode.Closed))
            assertFalse(
                vm.state.value.draft
                    ?.listed == true,
            )
            assertFalse(vm.state.value.canList)
            vm.onEvent(GuildSettingsEvent.SetListed(true))
            assertFalse(
                vm.state.value.draft
                    ?.listed == true,
            )
            vm.onEvent(GuildSettingsEvent.Save)
            d.scheduler.advanceUntilIdle()
            assertTrue("settings:closed:false" in fake.calls)
            assertFalse(vm.state.value.dirty)
            store.clear()
        }

    @Test
    fun `bars and the question are edited and a filtered field is named`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val fake = FakeGuilds().apply { guild = guild(viewer = LEADER) }
            val vm = make(store) { GuildSettingsViewModel("night", fake) }
            d.scheduler.advanceUntilIdle()
            vm.onEvent(GuildSettingsEvent.SetBar(BarKind.Chapters, 50))
            vm.onEvent(GuildSettingsEvent.SetBar(BarKind.StreakDays, 0))
            vm.onEvent(GuildSettingsEvent.SetQuestion("  "))
            assertEquals(
                50,
                vm.state.value.draft
                    ?.bars
                    ?.chapters,
            )
            assertEquals(
                null,
                vm.state.value.draft
                    ?.bars
                    ?.streakDays,
            )
            assertEquals(
                null,
                vm.state.value.draft
                    ?.question,
            )
            fake.fail = CommunityError.Filtered("description")
            vm.onEvent(GuildSettingsEvent.SetDescription("bad words"))
            vm.onEvent(GuildSettingsEvent.Save)
            d.scheduler.advanceUntilIdle()
            assertEquals("description", vm.state.value.filteredField)
            assertTrue(vm.state.value.dirty)
            store.clear()
        }

    @Test
    fun `an officer without manage info cannot edit but the leader can hand the guild on`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val officerFake = FakeGuilds().apply { guild = guild(viewer = OFFICER) }
            val officer = make(store) { GuildSettingsViewModel("night", officerFake) }
            d.scheduler.advanceUntilIdle()
            assertFalse(officer.state.value.canEdit)
            officer.onEvent(GuildSettingsEvent.SetRoleplay(true))
            assertFalse(officer.state.value.dirty)
            officer.onEvent(GuildSettingsEvent.Transfer("bo"))
            assertTrue(officerFake.calls.none { it.startsWith("transfer") })
            val fake = FakeGuilds().apply { guild = guild(viewer = LEADER) }
            val leader = GuildSettingsViewModel("night", fake)
            d.scheduler.advanceUntilIdle()
            leader.onEvent(GuildSettingsEvent.CreateInvite(InviteExpiry.Week, 5))
            d.scheduler.advanceUntilIdle()
            leader.onEvent(GuildSettingsEvent.Transfer("bo"))
            d.scheduler.advanceUntilIdle()
            assertNotNull(leader.state.value.invite)
            assertTrue(leader.state.value.transferred)
            store.clear()
        }

    @Test
    fun `the look editor locks a frame the founder level does not reach`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val fake = FakeGuilds().apply { guild = guild(viewer = LEADER, founderLevel = 0) }
            val vm = make(store) { GuildLookEditorViewModel("night", fake) }
            d.scheduler.advanceUntilIdle()
            assertEquals(
                FrameAccess.Locked,
                vm.state.value.frames
                    .first { it.frame == LookFrame.Aurora }
                    .access,
            )
            assertEquals(
                FrameAccess.Earned,
                vm.state.value.frames
                    .first { it.frame == LookFrame.Gold }
                    .access,
            )
            vm.onEvent(GuildLookEditorEvent.SetFrame(LookFrame.Aurora))
            assertTrue(LookIssue.FrameLocked(LookFrame.Aurora) in vm.state.value.issues)
            assertFalse(vm.state.value.canSave)
            vm.onEvent(GuildLookEditorEvent.SetFrame(LookFrame.Duo))
            assertTrue(vm.state.value.canSave)
            vm.onEvent(GuildLookEditorEvent.Save)
            d.scheduler.advanceUntilIdle()
            assertEquals("look:duo:#101010", fake.calls.last())
            assertFalse(vm.state.value.canSave)
            store.clear()
        }

    @Test
    fun `a pill that cannot be read on both colours blocks the save`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val fake = FakeGuilds().apply { guild = guild(viewer = LEADER) }
            val vm = make(store) { GuildLookEditorViewModel("night", fake) }
            d.scheduler.advanceUntilIdle()
            vm.onEvent(GuildLookEditorEvent.SetC0("#000000"))
            vm.onEvent(GuildLookEditorEvent.SetC1("#ffffff"))
            assertEquals(
                "#FFFFFF",
                vm.state.value.draft
                    ?.c1,
            )
            assertTrue(
                vm.state.value.issues
                    .any { it is LookIssue.LowContrast },
            )
            assertFalse(vm.state.value.canSave)
            vm.onEvent(GuildLookEditorEvent.SetC1("#nothex"))
            assertTrue(LookIssue.BadColour("c1") in vm.state.value.issues)
            assertEquals(null, vm.state.value.contrast)
            vm.onEvent(GuildLookEditorEvent.Revert)
            assertTrue(
                vm.state.value.issues
                    .isEmpty(),
            )
            store.clear()
        }

    @Test
    fun `a member without the right sees a read only look editor`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val fake = FakeGuilds().apply { guild = guild(viewer = viewer(member = true, rank = ViewerRank("Member", 5, emptySet()))) }
            val vm = make(store) { GuildLookEditorViewModel("night", fake) }
            d.scheduler.advanceUntilIdle()
            assertFalse(vm.state.value.canEdit)
            vm.onEvent(GuildLookEditorEvent.SetFrame(LookFrame.Duo))
            assertEquals(
                LookFrame.Edge,
                vm.state.value.draft
                    ?.frame,
            )
            assertEquals(SocialPhase.Ready, vm.state.value.phase)
            store.clear()
        }

    @Test
    fun `member actions follow the rank rule`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val fake =
                FakeGuilds().apply {
                    guild = guild(viewer = OFFICER)
                    ranks = listOf(rank("a", 0), rank("b", 1), rank("c", 2), rank("d", 3))
                    members = listOf(member("boss", 0), member("peer", 1), member("low", 2), member("lowest", 3))
                }
            val vm = make(store) { MembersViewModel("night", fake) }
            d.scheduler.advanceUntilIdle()
            val rows =
                vm.state.value.rows
                    .associateBy { it.member.person.username }
            assertFalse(rows.getValue("boss").canRemove)
            assertFalse(rows.getValue("peer").canRemove)
            assertTrue(rows.getValue("low").canRemove)
            assertTrue(rows.getValue("lowest").canBan)
            assertEquals(
                listOf("c", "d"),
                vm.state.value.ranks
                    .map { it.id },
            )
            vm.onEvent(MembersEvent.Remove("peer"))
            assertTrue(fake.calls.none { it.startsWith("kick") })
            vm.onEvent(MembersEvent.Remove("low"))
            vm.onEvent(MembersEvent.ChangeRank("lowest", "c"))
            d.scheduler.advanceUntilIdle()
            assertEquals(
                listOf("boss", "peer", "lowest"),
                vm.state.value.rows
                    .map { it.member.person.username },
            )
            assertEquals(
                "Rc",
                vm.state.value.rows
                    .last()
                    .member.rankName,
            )
            assertTrue(
                vm.state.value.rows
                    .last()
                    .canRemove,
            )
            store.clear()
        }

    @Test
    fun `member search waits and a refused ban keeps the row`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val fake =
                FakeGuilds().apply {
                    guild = guild(viewer = LEADER)
                    members = listOf(member("ann", 1), member("bob", 2))
                }
            val vm = make(store) { MembersViewModel("night", fake) }
            d.scheduler.advanceUntilIdle()
            vm.onEvent(MembersEvent.SetQuery("bo"))
            d.scheduler.advanceTimeBy(100)
            assertEquals(SocialPhase.Loading, vm.state.value.phase)
            d.scheduler.advanceUntilIdle()
            assertEquals(
                listOf("bob"),
                vm.state.value.rows
                    .map { it.member.person.username },
            )
            fake.fail = CommunityError.Forbidden()
            vm.onEvent(MembersEvent.Ban("bob"))
            d.scheduler.advanceUntilIdle()
            assertEquals(1, vm.state.value.rows.size)
            assertIs<CommunityError.Forbidden>(vm.state.value.error)
            store.clear()
        }
}
