package moe.boundless.core.model.community

import kotlin.test.Test
import kotlin.test.assertEquals

class JoinStatusTest {
    private val now = 1_000L

    private fun status(
        v: ViewerState,
        mode: JoinMode = JoinMode.Open,
        full: Boolean = false,
    ) = JoinStatus.of(guild(v, mode, full), now)

    @Test
    fun `a member is a member before anything else`() {
        assertEquals(JoinStatus.Member, status(viewer(member = true, cooldown = 9_999)))
    }

    @Test
    fun `a ban outranks a cooldown`() {
        assertEquals(JoinStatus.Banned, status(viewer(request = RequestState.Banned, cooldown = 9_999)))
    }

    @Test
    fun `a future cooldown blocks and a past one does not`() {
        assertEquals(JoinStatus.Cooldown(2_000), status(viewer(cooldown = 2_000)))
        assertEquals(JoinStatus.CanJoin(false), status(viewer(cooldown = 500)))
    }

    @Test
    fun `a pending request shows as pending`() {
        assertEquals(JoinStatus.Pending, status(viewer(request = RequestState.Pending), JoinMode.Request))
    }

    @Test
    fun `closed and invite only guilds take nobody`() {
        assertEquals(JoinStatus.Closed, status(viewer(), JoinMode.Closed))
        assertEquals(JoinStatus.InviteOnly, status(viewer(), JoinMode.Invite))
    }

    @Test
    fun `unmet bars list only the failing ones`() {
        val ok = BarCheck(BarKind.Chapters, 10, 20, true)
        val bad = BarCheck(BarKind.StreakDays, 7, 2, false)
        assertEquals(JoinStatus.BarsNotMet(listOf(bad)), status(viewer(checks = listOf(ok, bad))))
    }

    @Test
    fun `a full open guild offers the waitlist`() {
        assertEquals(JoinStatus.CanJoin(true), status(viewer(), full = true))
        assertEquals(JoinStatus.Waitlisted, status(viewer(waitlist = true), full = true))
    }

    @Test
    fun `a request guild offers apply and a refusal with no reason is unavailable`() {
        assertEquals(JoinStatus.CanApply, status(viewer(), JoinMode.Request))
        assertEquals(JoinStatus.Unavailable, status(viewer(canApply = false), JoinMode.Request))
    }
}
