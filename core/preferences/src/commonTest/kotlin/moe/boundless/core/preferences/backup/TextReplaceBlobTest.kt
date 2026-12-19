package moe.boundless.core.preferences.backup

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.backup.BackupSectionId
import moe.boundless.core.model.reader.replace.TextReplaceDocument
import moe.boundless.core.model.reader.replace.TextReplaceRule
import moe.boundless.core.preferences.reader.TextReplaceJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

/** `text_replace_rules_store_v1`: the rules merge in by id and time, and rules a restore left in the retained blobs are taken over. */
class TextReplaceBlobTest {
    private val harness = BlobHarness()
    private val blob = harness.blob("text_replace_rules_store_v1")

    private val key = "text_replace_rules_store_v1"

    @Test
    fun `the adapter is filed under reading preferences`() {
        assertEquals(BackupSectionId.ReadingPreferences, blob.section)
    }

    @Test
    fun `a fresh store reads an empty document`() =
        runTest {
            assertEquals(TextReplaceDocument(), TextReplaceJson.decode(blob.read()!!))
        }

    @Test
    fun `a restore into an empty store brings the rules back`() =
        runTest {
            val file =
                parse(
                    """{"rules":[{"id":"a","pattern":"x","replacement":"y","order":0,"updatedAt":10}],"titleOff":{"s|m":{"all":true,"updatedAt":4}}}""",
                )

            assertIs<Outcome.Success<Unit>>(blob.write(file))

            val stored = harness.replace.document.first()
            assertEquals("y", stored.ruleById("a")!!.replacement)
            assertEquals(true, stored.titleOverride("s", "m").all)
        }

    @Test
    fun `a restore keeps newer rules and adds the backed up ones`() =
        runTest {
            harness.replace.update { it.add(TextReplaceRule("local", "p", updatedAt = 0), now = 50)!! }

            blob.write(parse("""{"rules":[{"id":"local","pattern":"old","updatedAt":10},{"id":"far","pattern":"q","updatedAt":20}]}"""))

            val stored = harness.replace.document.first()
            assertEquals("p", stored.ruleById("local")!!.pattern)
            assertEquals("q", stored.ruleById("far")!!.pattern)
        }

    @Test
    fun `rules a restore left in the retained blobs are taken over at the first read`() =
        runTest {
            harness.retained.put(key, parse("""{"rules":[{"id":"kept","pattern":"from flutter","updatedAt":3}]}"""))

            val stored = harness.replace.document.first()

            assertEquals("from flutter", stored.ruleById("kept")!!.pattern)
            assertNull(harness.retained.get(key))
            assertEquals("from flutter", TextReplaceJson.decode(blob.read()!!).ruleById("kept")!!.pattern)
        }

    @Test
    fun `an edit made before the first read still finds the retained rules`() =
        runTest {
            harness.retained.put(key, parse("""{"rules":[{"id":"kept","pattern":"old","updatedAt":3}]}"""))

            harness.replace.update { it.setEnabled("kept", false, now = 9) }

            assertEquals(
                false,
                harness.replace.document
                    .first()
                    .ruleById("kept")!!
                    .enabled,
            )
        }
}
