package moe.boundless.data.social

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import moe.boundless.core.model.community.BarKind
import moe.boundless.core.model.community.JoinMode
import moe.boundless.core.model.community.LookFrame
import moe.boundless.core.model.community.LookPattern
import moe.boundless.core.model.community.Medal
import moe.boundless.core.model.community.Perm
import moe.boundless.core.model.community.RequestState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class ParsersTest {
    private fun obj(text: String) = Json.parseToJsonElement(text) as JsonObject

    @Test
    fun `a card is read with its look and medal`() {
        val card = assertNotNull(parseCard(obj(CARD)))
        assertEquals("night", card.slug)
        assertEquals(LookPattern.Waves, card.look.pattern)
        assertEquals(LookFrame.Duo, card.look.frame)
        assertEquals(JoinMode.Request, card.mode)
        assertEquals(Medal.Silver, card.medal)
        assertEquals(2, card.seasonRank)
    }

    @Test
    fun `an unknown word falls back and a card without a slug is dropped`() {
        val look = parseLook(obj("""{"pattern":"x","c0":"#000000","c1":"#111111","frame":"neon","tagStyle":"y"}"""))!!
        assertEquals(LookFrame.Plain, look.frame)
        assertEquals(LookPattern.Lines, look.pattern)
        assertEquals(JoinMode.Closed, JoinMode.of("weird"))
        assertNull(parseCard(obj("""{"name":"x"}""")))
        assertNull(parseLook(obj("""{"pattern":"dots"}""")))
    }

    @Test
    fun `a guild reads its viewer state and bar checks`() {
        val text =
            CARD.dropLast(1) +
                ""","description":"hello","question":"why?","bars":{"accountDays":30,"chapters":null},"founderLevel":"Supporter",
                "weeklyGoal":{"target":100,"done":40},
                "leadership":[{"person":{"username":"ann","displayName":"Ann","accent":"#fff","portrait":null,"frame":null},"rankName":"Leader"}],
                "viewer":{"member":true,"rank":{"name":"Officer","position":2,"perms":["kick","bogus","manage_requests"]},
                "request":"declined","cooldownUntil":null,"canApply":false,
                "barChecks":[{"kind":"accountDays","need":30,"have":12,"met":false}],"waitlist":false}}"""
        val guild = assertNotNull(parseGuild(obj(text)))
        assertEquals(1, guild.founderLevel)
        assertEquals(30, guild.bars.accountDays)
        assertNull(guild.bars.chapters)
        assertEquals(40, guild.weeklyGoal?.done)
        assertEquals(
            "Ann",
            guild.leadership
                .single()
                .person.displayName,
        )
        assertEquals(setOf(Perm.Kick, Perm.ManageRequests), guild.viewer.rank?.perms)
        assertEquals(RequestState.Declined, guild.viewer.request)
        assertEquals(
            BarKind.AccountDays,
            guild.viewer.barChecks
                .single()
                .kind,
        )
    }

    @Test
    fun `the founder level reads a number a word or nothing`() {
        assertEquals(2, founderLevel(Json.parseToJsonElement("2")))
        assertEquals(0, founderLevel(Json.parseToJsonElement("null")))
        assertEquals(0, founderLevel(Json.parseToJsonElement("\"none\"")))
        assertEquals(1, founderLevel(Json.parseToJsonElement("\"Patron\"")))
        assertEquals(0, founderLevel(null))
    }

    @Test
    fun `a board row needs a position a name and a value`() {
        val row =
            parseBoardEntry(
                obj("""{"position":1,"name":"Night","slug":"night","avatar":"u","value":9,"valueLabel":"9 pts","medal":"gold"}"""),
            )!!
        assertEquals("night", row.slug)
        assertEquals(Medal.Gold, row.medal)
        assertNull(parseBoardEntry(obj("""{"position":0,"name":"x","value":1}""")))
        assertNull(parseBoardEntry(obj("""{"position":1,"name":"","value":1}""")))
        assertNull(parseBoardEntry(obj("""{"position":1,"name":"x"}""")))
    }

    @Test
    fun `a season reads its winners and the readers own result`() {
        val season =
            parseSeason(
                obj(
                    """{"season":"2026-11","winners":[$CARD],"mine":{"rank":3,"medal":"bronze","chapters":120,"activeDays":14,"shareOfPoints":0.125}}""",
                ),
            )!!
        assertEquals(1, season.winners.size)
        assertEquals(Medal.Bronze, season.mine?.medal)
        assertEquals(0.125, season.mine?.shareOfPoints)
        assertNull(parseSeason(obj("""{"season":"2026-10","winners":[],"mine":null}"""))?.mine)
    }

    @Test
    fun `times read as iso seconds or milliseconds`() {
        assertEquals(1_796_083_200_000, obj("""{"at":"2026-12-01T00:00:00Z"}""").moment("at"))
        assertEquals(1_796_083_200_000, obj("""{"at":1796083200}""").moment("at"))
        assertEquals(1_796_083_200_000, obj("""{"at":1796083200000}""").moment("at"))
        assertNull(obj("""{"at":"nope"}""").moment("at"))
    }
}
