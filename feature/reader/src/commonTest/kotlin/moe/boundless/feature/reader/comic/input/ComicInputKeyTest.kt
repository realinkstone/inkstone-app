package moe.boundless.feature.reader.comic.input

import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.ComicReadingMode
import moe.boundless.feature.reader.ReaderCommand
import moe.boundless.feature.reader.ReaderDestination
import moe.boundless.feature.reader.SERIES
import moe.boundless.feature.reader.rules.ReaderKey
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Hardware keys, volume keys and the Mac shortcuts through the real holder (the cases of the three Dart key tests). */
class ComicInputKeyTest {
    private val ltr = ComicReaderSettings(readingMode = ComicReadingMode.PagedLtr)

    // Where a key went: a page turn or a viewport scroll either way, or nowhere.
    private fun InputRig.go(
        key: ReaderKey,
        shift: Boolean = false,
        command: Boolean = false,
    ): String {
        acknowledge()
        key(key, shift, command)
        val sent = this.command
        acknowledge()
        return when (sent) {
            is ReaderCommand.TurnPage -> if (sent.forward) "next" else "previous"
            is ReaderCommand.ScrollViewport -> if (sent.forward) "scroll ${sent.fraction}" else "scroll back ${sent.fraction}"
            null -> "none"
            else -> sent.toString()
        }
    }

    private fun arrows(rig: InputRig) =
        with(rig) {
            listOf(
                go(ReaderKey.ArrowRight),
                go(ReaderKey.ArrowLeft),
                go(ReaderKey.ArrowDown),
                go(ReaderKey.ArrowUp),
                go(ReaderKey.Space),
                go(ReaderKey.Space, shift = true),
                go(ReaderKey.PageDown),
                go(ReaderKey.PageUp),
            )
        }

    private val logical = listOf("next", "previous", "next", "previous", "next", "previous", "next", "previous")
    private val flipped = logical.map { if (it == "next") "previous" else "next" }

    @Test
    fun `arrows space and page keys turn pages in a left to right layout`() =
        runInputTest(ltr) {
            start()
            paged(cell = 2, cellCount = 6)

            assertEquals(logical, arrows(this))
        }

    @Test
    fun `right to left keeps right as next unless the keys follow the reading direction`() {
        runInputTest(ltr.copy(readingMode = ComicReadingMode.PagedRtl)) {
            start()
            paged(cell = 2, cellCount = 6)
            assertEquals(logical, arrows(this))
        }
        runInputTest(ltr.copy(readingMode = ComicReadingMode.PagedRtl, hardwareKeysFollowReadingDirection = true)) {
            start()
            paged(cell = 2, cellCount = 6)
            // Only the two horizontal arrows flip with the direction.
            assertEquals(listOf("previous", "next", "next", "previous", "next", "previous", "next", "previous"), arrows(this))
        }
    }

    @Test
    fun `following the direction changes nothing in a left to right or a vertical layout`() {
        runInputTest(ltr.copy(hardwareKeysFollowReadingDirection = true)) {
            start()
            paged(cell = 2, cellCount = 6)
            assertEquals(logical, arrows(this))
        }
        runInputTest(ltr.copy(readingMode = ComicReadingMode.PagedVertical, hardwareKeysFollowReadingDirection = true)) {
            start()
            paged(cell = 2, cellCount = 6)
            assertEquals(logical, arrows(this))
        }
    }

    @Test
    fun `invert flips every key and follow with invert cancel on the arrows`() {
        runInputTest(ltr.copy(invertHardwareKeys = true)) {
            start()
            paged(cell = 2, cellCount = 6)
            assertEquals(flipped, arrows(this))
        }
        runInputTest(
            ltr.copy(readingMode = ComicReadingMode.PagedRtl, hardwareKeysFollowReadingDirection = true, invertHardwareKeys = true),
        ) {
            start()
            paged(cell = 2, cellCount = 6)
            assertEquals(listOf("next", "previous", "previous", "next", "previous", "next", "previous", "next"), arrows(this))
        }
    }

    @Test
    fun `a long strip scrolls a viewport for the page keys`() =
        runInputTest(ComicReaderSettings()) {
            start()

            assertEquals("scroll 1.0", go(ReaderKey.PageDown))
            assertEquals("scroll back 1.0", go(ReaderKey.PageUp))
            assertEquals("scroll 1.0", go(ReaderKey.Space))
            assertEquals("scroll 1.0", go(ReaderKey.ArrowDown))
            assertEquals("scroll back 1.0", go(ReaderKey.ArrowUp))
        }

    @Test
    fun `the chord with an arrow changes chapter and invert flips it too`() {
        runInputTest(ltr) {
            start()
            key(ReaderKey.ArrowRight, command = true)
            assertEquals("c3", chapterId)
            key(ReaderKey.ArrowLeft, command = true)
            assertEquals("c2", chapterId)
            key(ReaderKey.ArrowDown, command = true)
            assertEquals("c3", chapterId)
            key(ReaderKey.ArrowUp, command = true)
            assertEquals("c2", chapterId)
        }
        runInputTest(ltr.copy(invertHardwareKeys = true)) {
            start()
            key(ReaderKey.ArrowRight, command = true)
            assertEquals("c1", chapterId)
        }
    }

    @Test
    fun `before the first chapter the chord says so and nothing breaks`() =
        runInputTest(ltr, opened = ChapterRef(SERIES, "c1")) {
            start()

            key(ReaderKey.ArrowLeft, command = true)

            assertEquals("c1", chapterId)
            assertEquals("This is the first chapter.", state.toast?.text)
        }

    @Test
    fun `Enter toggles the controls and Escape asks to close`() =
        runInputTest(ltr) {
            start()

            key(ReaderKey.Enter)
            assertTrue(!state.chrome.visible)
            key(ReaderKey.Enter)
            assertTrue(state.chrome.visible)

            key(ReaderKey.Escape)
            assertEquals(ReaderDestination.Close, state.navRequest?.destination)
        }

    @Test
    fun `a key the reader does not answer to is left alone`() {
        val behind = Behind()
        runInputTest(ltr, behind = listOf(behind)) {
            start()

            key(ReaderKey.Plus)
            key(ReaderKey.Home)
            key(ReaderKey.W)

            assertNull(command)
            assertEquals(3, behind.seen.size)
        }
    }

    @Test
    fun `a key that is answered stops at the comic input`() {
        val behind = Behind()
        runInputTest(ltr, behind = listOf(behind)) {
            start()

            key(ReaderKey.ArrowRight)

            assertTrue(behind.seen.isEmpty())
        }
    }

    // ---- Volume keys ----

    @Test
    fun `volume keys scroll the set share of a long strip and turn pages of a paged comic`() {
        runInputTest(ComicReaderSettings(volumeKeysPageTurn = true, volumeKeyScrollPercent = 50), device = AndroidEink) {
            start()
            assertEquals("scroll 0.5", go(ReaderKey.VolumeDown))
            assertEquals("scroll back 0.5", go(ReaderKey.VolumeUp))
        }
        runInputTest(ltr.copy(volumeKeysPageTurn = true), device = AndroidEink) {
            start()
            paged(cell = 2, cellCount = 6)
            assertEquals("next", go(ReaderKey.VolumeDown))
            assertEquals("previous", go(ReaderKey.VolumeUp))
        }
    }

    @Test
    fun `invert swaps the volume keys and the reading direction never does`() {
        runInputTest(ltr.copy(volumeKeysPageTurn = true, invertHardwareKeys = true), device = AndroidEink) {
            start()
            paged(cell = 2, cellCount = 6)
            assertEquals("previous", go(ReaderKey.VolumeDown))
            assertEquals("next", go(ReaderKey.VolumeUp))
        }
        runInputTest(
            ltr.copy(readingMode = ComicReadingMode.PagedRtl, hardwareKeysFollowReadingDirection = true, volumeKeysPageTurn = true),
            device = AndroidEink,
        ) {
            start()
            paged(cell = 2, cellCount = 6)
            assertEquals("next", go(ReaderKey.VolumeDown))
        }
    }

    @Test
    fun `volume keys do nothing with the setting off or on a device that cannot take them`() {
        runInputTest(ltr.copy(volumeKeysPageTurn = false), device = AndroidEink) {
            start()
            paged(cell = 2, cellCount = 6)
            assertEquals("none", go(ReaderKey.VolumeDown))
            assertEquals("none", go(ReaderKey.VolumeUp))
        }
        runInputTest(ltr.copy(volumeKeysPageTurn = true)) {
            start()
            paged(cell = 2, cellCount = 6)
            assertEquals("none", go(ReaderKey.VolumeDown))
        }
    }

    @Test
    fun `a changed volume distance applies at once`() =
        runInputTest(ComicReaderSettings(volumeKeysPageTurn = true, volumeKeyScrollPercent = 50), device = AndroidEink) {
            start()
            assertEquals("scroll 0.5", go(ReaderKey.VolumeDown))

            fixture.preferences.update { it.copy(comics = it.comics.copy(volumeKeyScrollPercent = 100)) }
            settle()

            assertEquals("scroll 1.0", go(ReaderKey.VolumeDown))
        }

    @Test
    fun `Page Down scrolls a full viewport and not the share of the volume keys`() =
        runInputTest(ComicReaderSettings(volumeKeysPageTurn = true, volumeKeyScrollPercent = 50), device = AndroidEink) {
            start()

            assertEquals("scroll 1.0", go(ReaderKey.PageDown))
            assertEquals("scroll back 1.0", go(ReaderKey.PageUp))
        }

    // ---- The Mac ----

    @Test
    fun `the Mac zooms a page with the command keys and puts it back with zero`() =
        runInputTest(ltr, device = MacDevice) {
            start()
            paged(cell = 2, cellCount = 6)

            assertEquals(ReaderCommand.ZoomStep(zoomIn = true).toString(), go(ReaderKey.Plus, command = true))
            assertEquals(ReaderCommand.ZoomStep(zoomIn = false).toString(), go(ReaderKey.Minus, command = true))
            assertEquals(ReaderCommand.ResetZoom.toString(), go(ReaderKey.Zero, command = true))
        }

    @Test
    fun `the zoom keys exist on the Mac only`() =
        runInputTest(ltr) {
            start()
            paged(cell = 2, cellCount = 6)

            assertEquals("none", go(ReaderKey.Plus, command = true))
            assertEquals("none", go(ReaderKey.Minus, command = true))
            assertEquals("none", go(ReaderKey.Zero, command = true))
            assertEquals("none", go(ReaderKey.W, command = true))
            assertEquals("none", go(ReaderKey.Home))
            assertEquals("none", go(ReaderKey.End))
        }

    @Test
    fun `Home and End go to the first and last page and Command W closes`() =
        runInputTest(ltr, device = MacDevice) {
            start()
            paged(cell = 2, cellCount = 5)

            assertEquals(ReaderCommand.ShowPage("c2", 4).toString(), go(ReaderKey.End))
            assertEquals(ReaderCommand.ShowPage("c2", 0).toString(), go(ReaderKey.Home))

            key(ReaderKey.W, command = true)
            assertEquals(ReaderDestination.Close, state.navRequest?.destination)
        }

    @Test
    fun `the Mac zoom keys are commands in a long strip too and Home and End show the first and last page`() =
        runInputTest(ComicReaderSettings(), device = MacDevice) {
            start()

            assertEquals(ReaderCommand.ZoomStep(zoomIn = true).toString(), go(ReaderKey.Plus, command = true))
            assertEquals(ReaderCommand.ResetZoom.toString(), go(ReaderKey.Zero, command = true))
            assertEquals(ReaderCommand.ShowPage("c2", 4).toString(), go(ReaderKey.End))
            assertEquals(ReaderCommand.ShowPage("c2", 0).toString(), go(ReaderKey.Home))
        }

    @Test
    fun `up and down step a line in a long strip on the Mac and a page elsewhere`() {
        runInputTest(ComicReaderSettings(), device = MacDevice) {
            start()
            assertEquals(ReaderCommand.ScrollLine(forward = true).toString(), go(ReaderKey.ArrowDown))
            assertEquals(ReaderCommand.ScrollLine(forward = false).toString(), go(ReaderKey.ArrowUp))
            assertEquals("scroll 1.0", go(ReaderKey.PageDown))
        }
        runInputTest(ComicReaderSettings()) {
            start()
            assertEquals("scroll 1.0", go(ReaderKey.ArrowDown))
        }
        runInputTest(ltr, device = MacDevice) {
            start()
            paged(cell = 2, cellCount = 6)
            assertEquals("next", go(ReaderKey.ArrowDown))
            assertEquals("previous", go(ReaderKey.ArrowUp))
        }
    }

    @Test
    fun `invert flips the line keys on the Mac`() =
        runInputTest(ComicReaderSettings(invertHardwareKeys = true), device = MacDevice) {
            start()

            assertEquals(ReaderCommand.ScrollLine(forward = false).toString(), go(ReaderKey.ArrowDown))
        }
}
