package moe.boundless.core.model.community

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CommunityRulesTest {
    private val leader = viewer(member = true, rank = ViewerRank("Leader", 0, emptySet()))
    private val officer = viewer(member = true, rank = ViewerRank("Officer", 1, setOf(Perm.Kick, Perm.ManageRequests)))

    @Test
    fun `a leader holds every right without listing them`() {
        Perm.entries.forEach { assertTrue(CommunityRules.can(leader, it)) }
    }

    @Test
    fun `an officer holds only the rights listed`() {
        assertTrue(CommunityRules.can(officer, Perm.Kick))
        assertFalse(CommunityRules.can(officer, Perm.ManageInfo))
    }

    @Test
    fun `a non member holds nothing even with a rank`() {
        val out = viewer(member = false, rank = ViewerRank("Leader", 0, emptySet()))
        assertFalse(CommunityRules.can(out, Perm.Kick))
        assertFalse(CommunityRules.can(viewer(), Perm.Kick))
    }

    @Test
    fun `acting on a rank needs the right and a higher rank`() {
        assertTrue(CommunityRules.canActOn(officer, Perm.Kick, 2))
        assertFalse(CommunityRules.canActOn(officer, Perm.Kick, 1))
        assertFalse(CommunityRules.canActOn(officer, Perm.Kick, 0))
        assertFalse(CommunityRules.canActOn(officer, Perm.Ban, 5))
        assertTrue(CommunityRules.canActOn(leader, Perm.Ban, 1))
        assertFalse(CommunityRules.canActOn(leader, Perm.Ban, 0))
    }

    @Test
    fun `only ranks below your own can be handed out`() {
        val ranks = (0..3).map { Rank("r$it", "R$it", it, null, emptySet(), 0) }
        assertEquals(listOf("r2", "r3"), CommunityRules.assignable(officer, ranks).map { it.id })
        assertEquals(emptyList(), CommunityRules.assignable(viewer(), ranks))
    }

    @Test
    fun `a rank cannot get a right its editor lacks`() {
        assertEquals(setOf(Perm.Kick, Perm.ManageRequests), CommunityRules.grantable(officer))
        assertEquals(Perm.entries.toSet(), CommunityRules.grantable(leader))
        val issues = CommunityRules.rankIssues(officer, listOf(RankDraft(null, "Scribe", 3, null, setOf(Perm.Kick, Perm.Ban))))
        assertEquals(listOf<RankIssue>(RankIssue.PermNotHeld(0, setOf(Perm.Ban))), issues)
    }

    @Test
    fun `blank names bad colours and doubled positions are reported`() {
        val drafts =
            listOf(
                RankDraft("a", " ", 1, "nope", emptySet()),
                RankDraft("b", "Ok", 1, "#112233", emptySet()),
            )
        val found = CommunityRules.rankIssues(leader, drafts)
        assertTrue(RankIssue.BlankName(0) in found)
        assertTrue(RankIssue.BadColour(0) in found)
        assertTrue(RankIssue.DuplicatePosition(listOf(1)) in found)
    }

    @Test
    fun `only the leader can transfer`() {
        assertTrue(CommunityRules.canTransfer(leader))
        assertFalse(CommunityRules.canTransfer(officer))
    }
}
