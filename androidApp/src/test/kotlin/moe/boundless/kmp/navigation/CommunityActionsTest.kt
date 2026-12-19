package moe.boundless.kmp.navigation

import kotlin.test.Test
import kotlin.test.assertEquals

class CommunityActionsTest {
    private val stack = FakeBackStack()
    private val performer = ShellRequestPerformer(stack, stack, selectTab = {}, finish = {})
    private val actions = TabsActions(stack, performer)

    @Test
    fun `the More row opens the Community home`() {
        actions.openCommunity()

        assertEquals(listOf(TabsDest, CommunityDest), stack.snapshot())
    }

    @Test
    fun `a board row opens a guild by its slug and the own guild has none`() {
        actions.openGuild("kaze")
        actions.openGuild(null)

        assertEquals(listOf(TabsDest, GuildDest("kaze"), GuildDest(null)), stack.snapshot())
    }

    @Test
    fun `the guild pages of management each have their own route`() {
        actions.openGuildMembers("kaze")
        actions.openGuildRequests("kaze")
        actions.openGuildRanks("kaze")
        actions.openGuildSettings("kaze")
        actions.openGuildLook("kaze")

        assertEquals(
            listOf(
                TabsDest,
                GuildMembersDest("kaze"),
                GuildRequestsDest("kaze"),
                GuildRanksDest("kaze"),
                GuildSettingsDest("kaze"),
                GuildLookDest("kaze"),
            ),
            stack.snapshot(),
        )
    }

    @Test
    fun `friend pages and a reader open over the tabs and back leaves them`() {
        actions.openFriendRequests()
        actions.openFriendPrivacy()
        actions.openReader(ReaderProfileDest(username = "ren", name = "Ren"))

        assertEquals(
            listOf(TabsDest, FriendRequestsDest, FriendPrivacyDest, ReaderProfileDest(username = "ren", name = "Ren")),
            stack.snapshot(),
        )

        actions.back()

        assertEquals(listOf(TabsDest, FriendRequestsDest, FriendPrivacyDest), stack.snapshot())
    }

    @Test
    fun `Discover opens the public guilds`() {
        actions.openDiscover()

        assertEquals(listOf(TabsDest, DiscoverDest), stack.snapshot())
    }
}
