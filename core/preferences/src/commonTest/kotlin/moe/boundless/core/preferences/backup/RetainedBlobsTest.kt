package moe.boundless.core.preferences.backup

import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.preferences.MemoryPreferencesStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The retained blobs: what a build with no field for a store keeps, and the rules a blob goes in under. */
class RetainedBlobsTest {
    private val store = MemoryPreferencesStore()
    private val retained: RetainedBlobs = StoredRetainedBlobs(DataStoreRetainedStorage(store), DevicePin.None)

    private suspend fun put(
        key: String,
        text: String,
        at: Long? = null,
    ) = assertIs<Outcome.Success<Unit>>(retained.put(key, parse(text), at))

    @Test
    fun `an unknown key is retained and exported`() =
        runTest {
            put("something_new_v1", """{"a":1,"b":[true]}""")
            put("series_page_store_v1", """{"layout":"wide"}""")

            assertEquals(parse("""{"a":1,"b":[true]}"""), retained.get("something_new_v1"))
            assertEquals(listOf("series_page_store_v1", "something_new_v1"), retained.all().keys.toList())
            assertEquals(parse("""{"layout":"wide"}"""), retained.all().getValue("series_page_store_v1"))
        }

    @Test
    fun `nothing is retained until something is put`() =
        runTest {
            assertNull(retained.get("series_page_store_v1"))
            assertEquals(emptyMap(), retained.all())
        }

    @Test
    fun `a blob of an included store replaces the one before whatever its time`() =
        runTest {
            put("series_page_store_v1", """{"layout":"wide"}""", at = 100)
            put("series_page_store_v1", """{"layout":"tall"}""", at = 50)

            assertEquals(parse("""{"layout":"tall"}"""), retained.get("series_page_store_v1"))
        }

    @Test
    fun `an empty blob removes the entry`() =
        runTest {
            put("series_page_store_v1", """{"layout":"wide"}""")

            put("series_page_store_v1", "{}")

            assertNull(retained.get("series_page_store_v1"))
            assertEquals(emptyMap(), retained.all())
        }

    @Test
    fun `a blob under a device local key is ignored`() =
        runTest {
            put("search_history_store_v1", """{"recentQueries":["a"]}""")
            put("challenge_sessions_v2", """{"cookies":"secret"}""")

            assertEquals(emptyMap(), retained.all())
        }

    @Test
    fun `a key with no name is refused`() =
        runTest {
            assertIs<Outcome.Failure>(retained.put(" ", parse("""{"a":1}""")))
            assertIs<Outcome.Failure>(retained.put("__exportedAt", parse("""{"a":1}""")))
            assertEquals(emptyMap(), retained.all())
        }

    @Test
    fun `a store that merges keeps the blob of the newer file`() =
        runTest {
            val key = "chapter_bookmarks_store_v1"
            put(key, """{"ext|m":["a"]}""", at = 100)

            put(key, """{"ext|m":["older"]}""", at = 50)
            assertEquals(parse("""{"ext|m":["a"]}"""), retained.get(key))

            put(key, """{"ext|m":["same"]}""", at = 100)
            assertEquals(parse("""{"ext|m":["a"]}"""), retained.get(key))

            put(key, """{"ext|m":["unknown time"]}""")
            assertEquals(parse("""{"ext|m":["a"]}"""), retained.get(key))

            put(key, """{"ext|m":["newer"]}""", at = 200)
            assertEquals(parse("""{"ext|m":["newer"]}"""), retained.get(key))
        }

    @Test
    fun `a store that merges takes a first blob whatever its time`() =
        runTest {
            put("title_override_store_v1", """{"ext|m":"Title"}""")

            assertEquals(parse("""{"ext|m":"Title"}"""), retained.get("title_override_store_v1"))
        }

    @Test
    fun `a blob with no known time is replaced by any known one`() =
        runTest {
            val key = "text_replace_rules_store_v1"
            put(key, """{"rules":[1]}""")

            put(key, """{"rules":[2]}""", at = 10)

            assertEquals(parse("""{"rules":[2]}"""), retained.get(key))
        }

    @Test
    fun `an app lock blob goes in off when the device has no PIN`() =
        runTest {
            put("app_lock_store_v1", """{"isEnabled":true,"useFaceOrTouchId":true,"failedAttempts":4,"lockedUntilMillis":1790000000000}""")

            assertEquals(
                parse("""{"isEnabled":false,"useFaceOrTouchId":true,"failedAttempts":0,"lockedUntilMillis":0}"""),
                retained.get("app_lock_store_v1"),
            )
        }

    @Test
    fun `a parental controls blob goes in off when the device has no PIN`() =
        runTest {
            put("parental_controls_store_v1", """{"isReadingHoursEnabled":true,"blockedGenreKeywords":["gore"],"failedAttempts":2}""")

            assertEquals(
                parse("""{"isReadingHoursEnabled":false,"blockedGenreKeywords":["gore"],"failedAttempts":0}"""),
                retained.get("parental_controls_store_v1"),
            )
        }

    @Test
    fun `a lock blob keeps its switch when the device has a PIN but never the lockout`() =
        runTest {
            val withPin = StoredRetainedBlobs(DataStoreRetainedStorage(MemoryPreferencesStore()), DevicePin { it == "app_lock_store_v1" })

            withPin.put("app_lock_store_v1", parse("""{"isEnabled":true,"failedAttempts":4,"lockedUntilMillis":99}"""))
            withPin.put("parental_controls_store_v1", parse("""{"isReadingHoursEnabled":true}"""))

            assertEquals(parse("""{"isEnabled":true,"failedAttempts":0,"lockedUntilMillis":0}"""), withPin.get("app_lock_store_v1"))
            assertEquals(parse("""{"isReadingHoursEnabled":false}"""), withPin.get("parental_controls_store_v1"))
        }

    @Test
    fun `a lock blob that asks for a new PIN keeps its switch`() =
        runTest {
            put("app_lock_store_v1", """{"isEnabled":true,"needsNewPin":true}""")

            assertEquals(parse("""{"isEnabled":true,"needsNewPin":true}"""), retained.get("app_lock_store_v1"))
        }

    @Test
    fun `a blob that is too large is refused and nothing is kept`() =
        runTest {
            val big = "x".repeat(RetainedBlobs.MAX_BLOB_CHARS)

            val result = retained.put("series_page_store_v1", parse("""{"a":"$big"}"""))

            assertIs<AppError.InvalidInput>(assertIs<Outcome.Failure>(result).error)
            assertEquals(emptyMap(), retained.all())
        }

    @Test
    fun `too many blobs together are refused and the earlier ones stay`() =
        runTest {
            val chunk = "x".repeat(900_000)
            for (index in 1..4) put("store_${index}_v1", """{"a":"$chunk"}""")

            val result = retained.put("store_5_v1", parse("""{"a":"$chunk"}"""))

            assertIs<AppError.InvalidInput>(assertIs<Outcome.Failure>(result).error)
            assertEquals(listOf("store_1_v1", "store_2_v1", "store_3_v1", "store_4_v1"), retained.all().keys.toList())
        }

    @Test
    fun `retained blobs outlive the object that stored them`() =
        runTest {
            put("something_new_v1", """{"a":1}""", at = 5)

            val reopened = StoredRetainedBlobs(DataStoreRetainedStorage(store), DevicePin.None)

            assertEquals(parse("""{"a":1}"""), reopened.get("something_new_v1"))
        }

    @Test
    fun `a damaged document reads as empty and the next write replaces it`() =
        runTest {
            store.updateData { it.toMutablePreferences().apply { set(stringPreferencesKey("backup_retained_stores_v1"), "{not json") } }

            assertEquals(emptyMap(), retained.all())
            put("something_new_v1", """{"a":1}""")

            assertEquals(listOf("something_new_v1"), retained.all().keys.toList())
        }

    @Test
    fun `an entry that is not a blob is ignored`() =
        runTest {
            store.updateData {
                it.toMutablePreferences().apply {
                    set(stringPreferencesKey("backup_retained_stores_v1"), """{"good_v1":{"a":1},"bad_v1":"text","list_v1":[1]}""")
                }
            }

            assertEquals(listOf("good_v1"), retained.all().keys.toList())
        }

    @Test
    fun `remove forgets a blob and keeps the others`() =
        runTest {
            put("something_new_v1", """{"a":1}""")
            put("another_v1", """{"b":2}""")

            assertIs<Outcome.Success<Unit>>(retained.remove("something_new_v1"))

            assertEquals(listOf("another_v1"), retained.all().keys.toList())
        }

    @Test
    fun `the in memory blobs follow the same rules`() =
        runTest {
            val memory = RetainedBlobs.inMemory()

            memory.put("app_lock_store_v1", parse("""{"isEnabled":true}"""))
            memory.put("search_history_store_v1", parse("""{"recentQueries":["a"]}"""))

            assertEquals(parse("""{"isEnabled":false}"""), memory.get("app_lock_store_v1"))
            assertFalse(memory.all().containsKey("search_history_store_v1"))
            assertTrue(memory.all().containsKey("app_lock_store_v1"))
        }
}
