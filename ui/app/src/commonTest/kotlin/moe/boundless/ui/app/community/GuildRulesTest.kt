package moe.boundless.ui.app.community

import moe.boundless.core.model.community.InviteLink
import moe.boundless.core.model.community.JoinMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class GuildRulesTest {
    @Test
    fun `a bar keeps its digits and at most five`() {
        assertEquals(12345, GuildRules.barNumber("1a2b3c4d5e6"))
        assertNull(GuildRules.barNumber("abc"))
        assertNull(GuildRules.barNumber(""))
    }

    @Test
    fun `invite uses stay between one and the limit`() {
        assertEquals(1, GuildRules.stepUses(1, -1))
        assertEquals(GuildRules.MAX_USES, GuildRules.stepUses(GuildRules.MAX_USES, 1))
        assertEquals(11, GuildRules.stepUses(10, 1))
    }

    @Test
    fun `an invite is its link or else its token`() {
        assertEquals("https://x/y", GuildRules.inviteText(InviteLink("t", "https://x/y")))
        assertEquals("t", GuildRules.inviteText(InviteLink("t", null)))
    }

    @Test
    fun `a transfer target drops the at sign and spaces`() {
        assertEquals("kai", GuildRules.transferTarget("  @kai "))
    }

    @Test
    fun `filters toggle`() {
        assertNull(GuildRules.toggleMode(JoinMode.Open, JoinMode.Open))
        assertEquals(JoinMode.Request, GuildRules.toggleMode(JoinMode.Open, JoinMode.Request))
        assertEquals("en", GuildRules.toggleLanguage(null, "en"))
        assertNull(GuildRules.toggleLanguage("en", "en"))
    }

    @Test
    fun `a cooldown counts today`() {
        assertEquals(1, GuildRules.cooldownDays(0))
        assertEquals(4, GuildRules.cooldownDays(3))
        assertEquals(1, GuildRules.cooldownDays(null))
    }
}
