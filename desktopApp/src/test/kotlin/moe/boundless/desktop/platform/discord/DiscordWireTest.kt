package moe.boundless.desktop.platform.discord

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.navigation.AppTab
import moe.boundless.core.model.presence.DiscordActivities
import moe.boundless.core.model.presence.DiscordActivity
import moe.boundless.core.model.presence.DiscordAppScreen
import moe.boundless.core.model.presence.DiscordButton
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The pieces of Discord's wire format and the tab to card mapping, which need no pipe (the Swift `DiscordWireTests`). */
class DiscordWireTest {
    @Test
    fun `a frame is the opcode then the length then the body, little endian`() {
        val body = "{}".encodeToByteArray()
        val frame = DiscordWire.frame(1, body)

        assertContentEquals(byteArrayOf(1, 0, 0, 0, 2, 0, 0, 0), frame.copyOfRange(0, 8))
        assertContentEquals(body, frame.copyOfRange(8, frame.size))
        assertEquals(FrameHeader(opcode = 1, length = 2), DiscordWire.header(frame.copyOfRange(0, 8)))
    }

    @Test
    fun `the opcodes are the ones Discord numbers`() {
        assertEquals(
            listOf(0, 1, 2, 3, 4),
            listOf(
                DiscordWire.Opcode.HANDSHAKE,
                DiscordWire.Opcode.FRAME,
                DiscordWire.Opcode.CLOSE,
                DiscordWire.Opcode.PING,
                DiscordWire.Opcode.PONG,
            ),
        )
        assertContentEquals(byteArrayOf(4, 0, 0, 0, 0, 0, 0, 0), DiscordWire.frame(DiscordWire.Opcode.PONG, ByteArray(0)))
    }

    @Test
    fun `a header of the wrong size says nothing`() {
        assertNull(DiscordWire.header(byteArrayOf(1, 2, 3)))
        assertNull(DiscordWire.header(ByteArray(0)))
        assertNull(DiscordWire.header(ByteArray(9)))
    }

    @Test
    fun `a header with a length past two gigabytes says nothing`() {
        assertNull(DiscordWire.header(byteArrayOf(1, 0, 0, 0, -1, -1, -1, -1)))
    }

    @Test
    fun `the pipes are discord-ipc-0 to discord-ipc-9`() {
        val names = DiscordWire.pipeNames()

        assertEquals("""\\.\pipe\discord-ipc-0""", names.first())
        assertEquals("""\\.\pipe\discord-ipc-9""", names.last())
        assertEquals(10, names.size)
        assertEquals(names.size, names.toSet().size)
    }

    @Test
    fun `the handshake names the protocol version and the application`() {
        assertEquals(
            Json.parseToJsonElement("""{"v":1,"client_id":"1541847098884886691"}"""),
            DiscordWire.handshake(DiscordIpcClient.APPLICATION_ID),
        )
    }

    @Test
    fun `the activity json carries watching, the timer, the assets and the buttons`() {
        val activity =
            DiscordActivities.reading(
                series = SeriesRef("asura", "solo"),
                title = "Solo Leveling",
                chapterLabel = "Chapter 1",
                sourceName = "Asura Scans",
                cover = "https://cdn.example/c.jpg",
                startedAtEpochSeconds = 1_700_000_000L,
            )

        val json = DiscordWire.activity(activity)

        assertEquals(
            Json.parseToJsonElement(
                """
                {"type":3,"details":"Reading Solo Leveling","state":"Chapter 1","instance":false,
                 "timestamps":{"start":1700000000},
                 "assets":{"large_image":"https://cdn.example/c.jpg","large_text":"Solo Leveling",
                           "small_image":"${DiscordActivities.APP_ICON_URL}","small_text":"Boundless via Asura Scans"},
                 "buttons":[{"label":"Read on Boundless","url":"boundless://series?ext=asura&manga=solo"},
                            {"label":"Download Boundless","url":"https://boundless.moe/download"}]}
                """.trimIndent(),
            ),
            json,
        )
    }

    @Test
    fun `a tab card has no timer and one button`() {
        val json = DiscordWire.activity(DiscordActivities.screen(DiscordAppScreen.Library))

        assertNull(json["timestamps"])
        assertEquals("\"In the Library\"", json["details"].toString())
        assertNull(json["state"])
        assertEquals(1, (json["buttons"] as kotlinx.serialization.json.JsonArray).size)
    }

    @Test
    fun `a clear is the same command with a null activity and a nonce`() {
        val command = DiscordWire.setActivity(processId = 4242, activity = null, nonce = "n-1")

        assertEquals(
            Json.parseToJsonElement("""{"cmd":"SET_ACTIVITY","args":{"pid":4242,"activity":null},"nonce":"n-1"}"""),
            command,
        )
        assertTrue((command["args"] as kotlinx.serialization.json.JsonObject)["activity"] === JsonNull)
    }

    @Test
    fun `every tab has a card and the extra tabs read as the library`() {
        assertEquals(DiscordAppScreen.Library, DiscordScreens.of(AppTab.Library))
        assertEquals(DiscordAppScreen.Browse, DiscordScreens.of(AppTab.Browse))
        assertEquals(DiscordAppScreen.Search, DiscordScreens.of(AppTab.Search))
        assertEquals(DiscordAppScreen.History, DiscordScreens.of(AppTab.History))
        assertEquals(DiscordAppScreen.Settings, DiscordScreens.of(AppTab.More))
        for (extra in listOf(
            AppTab.Updates,
            AppTab.Upcoming,
            AppTab.Stats,
        )) {
            assertEquals(DiscordAppScreen.Library, DiscordScreens.of(extra))
        }
        for (tab in AppTab.entries) DiscordScreens.of(tab)
    }

    @Test
    fun `a line shorter than two characters is left out and the rest of the card still goes`() {
        val card =
            DiscordActivity(
                details = "Reading X",
                state = "1",
                largeImage = "https://a.example/i.png",
                largeText = "X",
                smallImage = "https://a.example/s.png",
                smallText = "  ",
            )

        val json = DiscordWire.activity(card)

        assertNull(json["state"], "Discord refuses a one character line, which would drop the whole card")
        assertEquals("Reading X", DiscordWire.text(json, "details"))
        assertEquals(
            Json.parseToJsonElement("""{"large_image":"https://a.example/i.png","small_image":"https://a.example/s.png"}"""),
            json["assets"],
        )
    }

    @Test
    fun `a line past 128 characters is cut, and not between the halves of a surrogate pair`() {
        val face = "😀"

        val split = DiscordWire.activity(DiscordActivity(details = "a".repeat(127) + face, state = "ok"))
        val plain = DiscordWire.activity(DiscordActivity(details = "b".repeat(300), state = "c".repeat(128)))

        assertEquals("a".repeat(127), DiscordWire.text(split, "details"))
        assertEquals(128, DiscordWire.text(plain, "details")?.length)
        assertEquals(128, DiscordWire.text(plain, "state")?.length)
    }

    @Test
    fun `at most two buttons go, and none that Discord would refuse`() {
        fun button(n: Int) = DiscordButton("Button $n", "https://a.example/$n")

        val three = DiscordWire.activity(DiscordActivity("Reading X", "Chapter 1", buttons = listOf(button(1), button(2), button(3))))
        val refused =
            DiscordWire.activity(
                DiscordActivity(
                    "Reading X",
                    "Chapter 1",
                    buttons =
                        listOf(
                            DiscordButton("L".repeat(33), "https://a.example/label"),
                            DiscordButton("Long address", "https://a.example/" + "x".repeat(520)),
                            DiscordButton("", "https://a.example/empty"),
                            button(4),
                        ),
                ),
            )
        val none =
            DiscordWire.activity(
                DiscordActivity("Reading X", "Chapter 1", buttons = listOf(DiscordButton("L".repeat(33), "https://a.example"))),
            )

        assertEquals(listOf("Button 1", "Button 2"), (three["buttons"] as JsonArray).map { DiscordWire.text(it as JsonObject, "label") })
        assertEquals(listOf("Button 4"), (refused["buttons"] as JsonArray).map { DiscordWire.text(it as JsonObject, "label") })
        assertNull(none["buttons"], "a card whose only button is refused goes with no buttons")
    }
}
