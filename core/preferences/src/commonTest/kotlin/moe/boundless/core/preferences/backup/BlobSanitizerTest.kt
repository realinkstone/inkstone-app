package moe.boundless.core.preferences.backup

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** The Flutter `sanitizeRestore` rules of the registry, and the lockout rule on top of them. */
class BlobSanitizerTest {
    private val appLock = "app_lock_store_v1"
    private val parental = "parental_controls_store_v1"

    @Test
    fun `only the two lock stores depend on a PIN`() {
        assertTrue(BlobSanitizer.dependsOnPin(appLock))
        assertTrue(BlobSanitizer.dependsOnPin(parental))
        assertFalse(BlobSanitizer.dependsOnPin("library_preferences_store_v1"))
    }

    @Test
    fun `any other blob passes through as it is`() {
        val blob = parse("""{"isEnabled":true,"failedAttempts":5}""")

        assertSame(blob, BlobSanitizer.sanitized("series_page_store_v1", blob, hasPin = false))
    }

    @Test
    fun `a restored lock or reading hours switch is forced off without a PIN`() {
        assertEquals(parse("""{"isEnabled":false}"""), BlobSanitizer.sanitized(appLock, parse("""{"isEnabled":true}"""), hasPin = false))
        assertEquals(
            parse("""{"isReadingHoursEnabled":false}"""),
            BlobSanitizer.sanitized(parental, parse("""{"isReadingHoursEnabled":true}"""), hasPin = false),
        )
    }

    @Test
    fun `both switches go off in either store`() {
        val both = parse("""{"isEnabled":true,"isReadingHoursEnabled":true}""")

        assertEquals(parse("""{"isEnabled":false,"isReadingHoursEnabled":false}"""), BlobSanitizer.sanitized(appLock, both, hasPin = false))
        assertEquals(
            parse("""{"isEnabled":false,"isReadingHoursEnabled":false}"""),
            BlobSanitizer.sanitized(parental, both, hasPin = false),
        )
    }

    @Test
    fun `a switch stays on when the backup asks for a new PIN`() {
        val blob = parse("""{"isEnabled":true,"needsNewPin":true}""")

        assertEquals(blob, BlobSanitizer.sanitized(appLock, blob, hasPin = false))
    }

    @Test
    fun `only a real true asks for a new PIN`() {
        for (ask in listOf("false", "\"true\"", "1", "null")) {
            val blob = parse("""{"isEnabled":true,"needsNewPin":$ask}""")

            assertEquals(false.toString(), BlobSanitizer.sanitized(appLock, blob, hasPin = false).getValue("isEnabled").toString(), ask)
        }
    }

    @Test
    fun `a switch stays on when the device has a PIN`() {
        val blob = parse("""{"isEnabled":true}""")

        assertEquals(blob, BlobSanitizer.sanitized(appLock, blob, hasPin = true))
    }

    @Test
    fun `the failed attempts and the lockout are zeroed in every case`() {
        val blob = parse("""{"isEnabled":true,"failedAttempts":7,"lockedUntilMillis":1790000000000,"needsNewPin":true}""")

        for (hasPin in listOf(true, false)) {
            assertEquals(
                parse("""{"isEnabled":true,"failedAttempts":0,"lockedUntilMillis":0,"needsNewPin":true}"""),
                BlobSanitizer.sanitized(parental, blob, hasPin),
            )
        }
    }

    @Test
    fun `a field the blob lacks is not added`() {
        val blob = parse("""{"graceMinutes":5}""")

        assertEquals(blob, BlobSanitizer.sanitized(appLock, blob, hasPin = false))
    }

    @Test
    fun `the other fields and their order are untouched`() {
        val blob = parse("""{"graceMinutes":5,"isEnabled":true,"screenshotPolicy":"block","failedAttempts":3}""")

        val safe = BlobSanitizer.sanitized(appLock, blob, hasPin = false)

        assertEquals(listOf("graceMinutes", "isEnabled", "screenshotPolicy", "failedAttempts"), safe.keys.toList())
        assertEquals("5", safe.getValue("graceMinutes").toString())
        assertEquals("\"block\"", safe.getValue("screenshotPolicy").toString())
    }
}
