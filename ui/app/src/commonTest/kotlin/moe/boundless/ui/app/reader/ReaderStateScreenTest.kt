package moe.boundless.ui.app.reader

import androidx.compose.ui.graphics.toArgb
import moe.boundless.core.common.ErrorKind
import moe.boundless.core.common.ScreenError
import moe.boundless.feature.reader.NovelText
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderPhase
import moe.boundless.feature.reader.ReaderUiState
import moe.boundless.feature.reader.rules.ReaderKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReaderStateScreenTest {
    private val error = ScreenError("No connection.", ErrorKind.Network)

    private fun ready(
        kind: ReaderKind,
        body: ReaderBody,
    ) = ReaderUiState(phase = ReaderPhase.Ready, kind = kind, body = body)

    @Test
    fun `each phase before the reader is open has its own screen`() {
        assertEquals(ReaderStateScreen.Opening, ReaderStateScreen.of(ReaderUiState(phase = ReaderPhase.Opening)))
        assertEquals(ReaderStateScreen.Failed(error), ReaderStateScreen.of(ReaderUiState(phase = ReaderPhase.Failed, error = error)))
        assertEquals(ReaderStateScreen.Failed(null), ReaderStateScreen.of(ReaderUiState(phase = ReaderPhase.Failed)))
        assertEquals(ReaderStateScreen.Blocked, ReaderStateScreen.of(ReaderUiState(phase = ReaderPhase.Blocked)))
        assertEquals(ReaderStateScreen.SourceUnavailable, ReaderStateScreen.of(ReaderUiState(phase = ReaderPhase.SourceUnavailable)))
        assertEquals(ReaderStateScreen.ChapterMissing, ReaderStateScreen.of(ReaderUiState(phase = ReaderPhase.ChapterMissing)))
    }

    @Test
    fun `an open reader shows a screen for a body that is not pages`() {
        assertEquals(ReaderStateScreen.BodyLoading, ReaderStateScreen.of(ready(ReaderKind.Comic, ReaderBody.Loading)))
        assertEquals(ReaderStateScreen.BodyFailed(error), ReaderStateScreen.of(ready(ReaderKind.Comic, ReaderBody.Failed(error))))
        assertEquals(ReaderStateScreen.Locked(1234L), ReaderStateScreen.of(ready(ReaderKind.Comic, ReaderBody.Locked(1234L))))
        assertEquals(ReaderStateScreen.Empty(novel = false), ReaderStateScreen.of(ready(ReaderKind.Comic, ReaderBody.Empty)))
        assertEquals(ReaderStateScreen.Empty(novel = true), ReaderStateScreen.of(ready(ReaderKind.Novel, ReaderBody.Empty)))
    }

    @Test
    fun `a novel on screen is not a state screen`() {
        val text = NovelText("c1", "Chapter", listOf("Once."), landing = null, marks = emptyList())
        assertNull(ReaderStateScreen.of(ready(ReaderKind.Novel, ReaderBody.Novel(text))))
    }

    private fun ms(
        hours: Long = 0,
        minutes: Long = 0,
        seconds: Long = 0,
        millis: Long = 0,
    ): Long = ((hours * 60 + minutes) * 60 + seconds) * 1000 + millis

    @Test
    fun `the countdown shows the largest unit and every smaller one`() {
        assertEquals("2h 5m 9s", ReaderCountdown.format(ms(hours = 2, minutes = 5, seconds = 9)))
        assertEquals("1h 0m 0s", ReaderCountdown.format(ms(hours = 1)))
        assertEquals("5m 9s", ReaderCountdown.format(ms(minutes = 5, seconds = 9)))
        assertEquals("9s", ReaderCountdown.format(ms(seconds = 9, millis = 400)))
        assertEquals("0s", ReaderCountdown.format(-5))
    }

    @Test
    fun `the countdown ticks on the next whole second`() {
        assertEquals(400, ReaderCountdown.nextTickMillis(ms(seconds = 3, millis = 400)))
        assertEquals(1000, ReaderCountdown.nextTickMillis(ms(seconds = 3)))
        assertEquals(0, ReaderCountdown.remaining(1000, 2000))
    }

    @Test
    fun `only a countdown that started with time left unlocks`() {
        assertTrue(ReaderCountdown.sendsUnlocked(1))
        assertFalse(ReaderCountdown.sendsUnlocked(0))
    }

    @Test
    fun `the state page follows the novel page or the comic background`() {
        val novel =
            ReaderUiState(
                kind = ReaderKind.Novel,
                novelSettings =
                    moe.boundless.core.model.reader.NovelReaderSettings(
                        textBackground = moe.boundless.core.model.reader.TextBackground.Sepia,
                    ),
            )
        val (sepiaPage, sepiaInk) = pageOf(novel, appDark = false)
        assertEquals(moe.boundless.core.model.reader.TextBackground.Sepia.background, sepiaPage.toArgb())
        assertEquals(moe.boundless.core.model.reader.TextBackground.Sepia.foreground, sepiaInk.toArgb())
        val (openingPage, _) = pageOf(ReaderUiState(), appDark = false)
        assertEquals(moe.boundless.ui.mint.MintColors.Page, openingPage)
    }
}
