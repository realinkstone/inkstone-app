package moe.boundless.core.diagnostics

import moe.boundless.core.common.LogLevel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant

class ErrorReportTest {
    private val at = Instant.parse("2026-10-22T08:41:07Z").toEpochMilliseconds()

    @Test
    fun anEmptyLogStillHasTheHeader() {
        val text = ErrorReport.of(emptyList(), listOf("App version: 3.4.0 (155)", "OS: Android 15"), at)
        assertEquals(
            "App version: 3.4.0 (155)\nOS: Android 15\nCurrent time: 2026-10-22 08:41:07 UTC\n\n" +
                "--------- beginning of log (0 entries, newest first)\n",
            text,
        )
    }

    @Test
    fun entriesFollowTheHeaderWithTimeLevelAndCount() {
        val entries =
            listOf(
                ErrorEntry(2, LogLevel.Error, "Source failed: timeout", at, at + 120_000, 3),
                ErrorEntry(1, LogLevel.Warning, "Slow page", at - 60_000, at - 60_000),
            )
        val text = ErrorReport.of(entries, listOf("app"), at)
        assertTrue(text.contains("(2 entries, newest first)"))
        assertTrue(text.contains("2026-10-22 08:41:07 UTC ERROR (x3, last 2026-10-22 08:43:07 UTC)\nSource failed: timeout"))
        assertTrue(text.contains("2026-10-22 08:40:07 UTC WARNING\nSlow page"))
        assertTrue(text.indexOf("Source failed") < text.indexOf("Slow page"))
        assertTrue(text.endsWith("Slow page\n"))
    }

    @Test
    fun aSingleEntryIsNotPlural() {
        val text = ErrorReport.of(listOf(ErrorEntry(1, LogLevel.Crash, "m", at, at)), listOf("app"), at)
        assertTrue(text.contains("(1 entry, newest first)"))
        assertTrue(text.contains("CRASH\nm"))
    }

    @Test
    fun aSourcesEntryIsMarkedAndTheReportSaysWhatTheMarkMeans() {
        val entries = listOf(ErrorEntry(1, LogLevel.Warning, "Extension \"asura\" failed", at, at, source = "asura"))
        val text = ErrorReport.of(entries, listOf("app"), at)
        assertTrue(text.contains("2026-10-22 08:41:07 UTC WARNING [source asura]\nExtension"))
        assertTrue(text.contains("Entries marked [source] came from an installed source, not from Boundless."))
    }

    @Test
    fun withoutASourceEntryTheReportHasNoSourceNote() {
        val text = ErrorReport.of(listOf(ErrorEntry(1, LogLevel.Error, "m", at, at)), listOf("app"), at)
        assertFalse(text.contains("[source"))
    }
}
