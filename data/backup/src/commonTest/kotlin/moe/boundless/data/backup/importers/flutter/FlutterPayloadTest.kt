package moe.boundless.data.backup.importers.flutter

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class FakeFlutterData(
    val prefs: Map<String, String> = emptyMap(),
    val blobs: Map<String, String> = emptyMap(),
) : FlutterAppData {
    override fun isPresent(): Boolean = prefs.isNotEmpty() || blobs.isNotEmpty()

    override fun preference(key: String): String? = prefs[key]

    override fun preferenceKeys(): Set<String> = prefs.keys

    override fun blob(key: String): String? = blobs[key]
}

class FlutterPayloadTest {
    private val at = "2026-10-23T12:00:00Z"
    private val json = Json

    private val library =
        """{"items":[{"extensionId":"x","mangaId":"m1","title":"A","categoryIds":[]},{"extensionId":"x","mangaId":"m2",""" +
            """"title":"B","categoryIds":[]}]}"""
    private val history = """{"entries":[{"extensionId":"x","mangaId":"m1","chapterIndex":3,"progressFraction":0.5}],"evictedTimeMs":0}"""
    private val extensions =
        """{"installed":[{"id":"x.komga","name":"Komga"},{"id":"x.pg","name":"PG"}],"repos":[{"url":"https://repo.example",""" +
            """"name":"example","addedAt":"2026-10-19"}],"autoUpdateOnLaunch":true}"""

    private fun payload(data: FlutterAppData): JsonObject =
        json.parseToJsonElement(assertNotNull(FlutterPayload.assemble(data, at))).jsonObject

    @Test
    fun `the library history and sources of the stores become the arrays of a backup`() {
        val result =
            payload(
                FakeFlutterData(
                    blobs = mapOf("library_store_v1" to library, "history_store_v1" to history),
                    prefs =
                        mapOf("extensions_store_v1" to extensions),
                ),
            )

        assertEquals(1, result["version"]!!.jsonPrimitive.content.toInt())
        assertEquals(at, result["exportedAt"]!!.jsonPrimitive.content)
        assertEquals(listOf("m1", "m2"), result["library"]!!.jsonArray.map { it.jsonObject["mangaId"]!!.jsonPrimitive.content })
        assertEquals(1, result["history"]!!.jsonArray.size)
        assertEquals(listOf("x.komga", "x.pg"), result["extensionIds"]!!.jsonArray.map { it.jsonPrimitive.content })
        assertEquals(
            "https://repo.example",
            result["repos"]!!
                .jsonArray
                .single()
                .jsonObject["url"]!!
                .jsonPrimitive.content,
        )
    }

    @Test
    fun `a store in the preferences is read as well as one in a file and the file wins`() {
        val fromPrefs = payload(FakeFlutterData(prefs = mapOf("library_store_v1" to library)))
        assertEquals(2, fromPrefs["library"]!!.jsonArray.size)

        val both =
            payload(
                FakeFlutterData(
                    prefs = mapOf("library_store_v1" to """{"items":[{"extensionId":"x","mangaId":"old"}]}"""),
                    blobs = mapOf("library_store_v1" to library),
                ),
            )
        assertEquals(2, both["library"]!!.jsonArray.size)
    }

    @Test
    fun `only a completed download travels with its completion time`() {
        val downloads =
            """{"records":[
                {"extensionId":"x","mangaId":"m1","chapterId":"c1","status":"completed","completedAt":"2026-10-01T00:00:00Z"},
                {"extensionId":"x","mangaId":"m1","chapterId":"c2","status":"queued"},
                {"extensionId":"x","mangaId":"m1","chapterId":"c3","status":"completed"}
            ],"queueOrder":[],"paused":false}"""
        val result = payload(FakeFlutterData(blobs = mapOf("library_store_v1" to library, "downloads_store_v1" to downloads)))

        val rows = result["downloads"]!!.jsonArray.map { it.jsonObject }
        assertEquals(listOf("c1", "c3"), rows.map { it["chapterId"]!!.jsonPrimitive.content })
        assertEquals("2026-10-01T00:00:00Z", rows[0]["downloadedAt"]!!.jsonPrimitive.content)
        assertEquals(at, rows[1]["downloadedAt"]!!.jsonPrimitive.content)
    }

    @Test
    fun `settings travel as blobs and what is of the old install only does not`() {
        val prefs =
            mapOf(
                "library_store_v1" to library,
                "reading_preferences_store_v1" to """{"comics":{"readingMode":"paged"}}""",
                "app_theme_store_v1" to """{"accentId":"nova"}""",
                "error_log_store_v1" to """{"entries":[{"m":"x"}]}""",
                "local_folder_store_v1" to """{"folders":[]}""",
                "reading_session_log_v1" to """{"sessions":[]}""",
                "glass_performance_v1" to """{"tier":"a"}""",
                "not_a_store" to """{"a":1}""",
                "plain_text_v1" to "not json",
            )
        val stores = payload(FakeFlutterData(prefs = prefs))["stores"]!!.jsonObject

        assertEquals(setOf("reading_preferences_store_v1", "app_theme_store_v1"), stores.keys)
    }

    @Test
    fun `categories keep their order of storage and drop the deleted ones`() {
        val categories =
            """{"categories":[{"id":"c1","name":"Reading","deleted":false},{"id":"c2","name":"Gone","deleted":true}],""" +
                """"showAllTab":true}"""
        val result = payload(FakeFlutterData(blobs = mapOf("library_store_v1" to library, "category_store_v1" to categories)))

        assertEquals(listOf("c1"), result["categories"]!!.jsonArray.map { it.jsonObject["id"]!!.jsonPrimitive.content })
        assertFalse("category_store_v1" in result["stores"]!!.jsonObject)
    }

    @Test
    fun `a store that cannot be read is skipped and the rest still go`() {
        val result = payload(FakeFlutterData(blobs = mapOf("library_store_v1" to library, "history_store_v1" to "{broken")))

        assertTrue("library" in result)
        assertFalse("history" in result)
    }

    @Test
    fun `nothing worth a backup is no payload`() {
        assertNull(FlutterPayload.assemble(FakeFlutterData(), at))
        assertNull(
            FlutterPayload.assemble(
                FakeFlutterData(
                    prefs =
                        mapOf(
                            "error_log_store_v1" to """{"entries":[]}""",
                            "library_store_v1" to """{"items":[]}""",
                        ),
                ),
                at,
            ),
        )
        assertEquals(JsonArray(emptyList()), JsonArray(emptyList()))
    }
}
