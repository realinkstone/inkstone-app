package moe.boundless.feature.reader.novel.viewport

import moe.boundless.core.model.reader.NovelReaderSettings
import moe.boundless.feature.reader.ReaderCommand
import moe.boundless.feature.reader.ReaderDestination
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.rules.ReaderKey
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Keys through the real holder: page steps, chapter chords, the volume keys, Escape and the Mac shortcuts. */
class NovelKeyTest {
    private val forward = ReaderCommand.ScrollViewport(forward = true, fraction = 0.9)
    private val back = ReaderCommand.ScrollViewport(forward = false, fraction = 0.9)

    @Test
    fun `Page Down and Page Up move most of a viewport through a scrolling novel`() =
        runNovelTest {
            start()
            scrolled(fraction = 0.3)

            key(ReaderKey.PageDown)
            assertEquals(forward, command)
            acknowledge()

            key(ReaderKey.PageUp)
            assertEquals(back, command)
        }

    @Test
    fun `Space and Shift Space and the arrows step a page`() =
        runNovelTest {
            start()
            scrolled(fraction = 0.3)

            key(ReaderKey.Space)
            assertEquals(forward, command)
            acknowledge()
            key(ReaderKey.Space, shift = true)
            assertEquals(back, command)
            acknowledge()
            key(ReaderKey.ArrowRight)
            assertEquals(forward, command)
            acknowledge()
            key(ReaderKey.ArrowLeft)
            assertEquals(back, command)
            acknowledge()
            key(ReaderKey.ArrowDown)
            assertEquals(forward, command)
            acknowledge()
            key(ReaderKey.ArrowUp)
            assertEquals(back, command)
        }

    @Test
    fun `a paged novel turns a page on the keys`() =
        runNovelTest(novel = PagedNovel) {
            start()
            paged(page = 3, pageCount = 10)

            key(ReaderKey.PageDown)
            assertEquals(ReaderCommand.TurnPage(forward = true, auto = false), command)
            acknowledge()

            key(ReaderKey.PageUp)
            assertEquals(ReaderCommand.TurnPage(forward = false, auto = false), command)
        }

    @Test
    fun `Invert Key Direction flips every key`() =
        runNovelTest(novel = NovelReaderSettings(invertHardwareKeys = true)) {
            start()
            scrolled(fraction = 0.3)

            key(ReaderKey.PageDown)
            assertEquals(back, command)
            acknowledge()
            key(ReaderKey.PageUp)
            assertEquals(forward, command)
        }

    @Test
    fun `a key at the end of the text opens the next chapter and at the top backs into the one before`() {
        runNovelTest {
            start()
            scrolled(fraction = 1.0, extent = 1000.0, scrollOffset = 1000.0)

            key(ReaderKey.PageDown)
            settle()

            assertEquals("c3", chapterId)
        }
        runNovelTest {
            start()
            scrolled(fraction = 0.0, extent = 1000.0, scrollOffset = 0.0)

            key(ReaderKey.PageUp)
            settle()

            assertEquals("c1", chapterId)
            assertEquals(1.0, assertNotNull(text.landing).fraction)
        }
    }

    @Test
    fun `a key at the top of the first chapter does nothing`() =
        runNovelTest(opened = chapterRef("c1")) {
            start()
            scrolled(fraction = 0.0, extent = 1000.0, scrollOffset = 0.0)

            key(ReaderKey.PageUp)

            assertNull(command)
            assertEquals("c1", chapterId)
        }

    @Test
    fun `text that fits goes on to the next chapter at once`() =
        runNovelTest {
            start()
            fits()

            key(ReaderKey.PageDown)
            settle()

            assertEquals("c3", chapterId)
        }

    @Test
    fun `a held key before the renderer reports does not run through chapters`() =
        runNovelTest {
            start()

            repeat(4) { key(ReaderKey.PageDown) }
            settle()

            assertEquals("c2", chapterId)
            assertNull(command)
        }

    @Test
    fun `Control and an arrow change chapter and Command and an arrow do too`() =
        runNovelTest {
            start()
            scrolled(fraction = 0.3)

            key(ReaderKey.ArrowRight, command = true)
            settle()
            assertEquals("c3", chapterId)

            scrolled(fraction = 0.1)
            key(ReaderKey.ArrowLeft, command = true)
            settle()
            assertEquals("c2", chapterId)

            scrolled(fraction = 0.1)
            key(ReaderKey.ArrowDown, command = true)
            settle()
            assertEquals("c3", chapterId)
        }

    @Test
    fun `a chapter chord opens the top of the chapter and nothing past either end`() {
        runNovelTest(opened = chapterRef("c1")) {
            start()
            scrolled(fraction = 0.3)

            key(ReaderKey.ArrowLeft, command = true)
            assertEquals("c1", chapterId)
            assertNull(state.toast)
        }
        runNovelTest(opened = chapterRef("c5")) {
            start()
            scrolled(fraction = 0.3)

            key(ReaderKey.ArrowRight, command = true)
            assertEquals("c5", chapterId)
            assertNull(state.toast)
        }
        runNovelTest(opened = chapterRef("c3")) {
            start()
            scrolled(fraction = 0.3)
            key(ReaderKey.ArrowRight, command = true)
            settle()
            scrolled(fraction = 0.3)
            key(ReaderKey.ArrowLeft, command = true)
            settle()

            assertEquals("c3", chapterId)
            assertNull(text.landing)
        }
    }

    @Test
    fun `Invert Key Direction swaps the chapter chords too`() =
        runNovelTest(novel = NovelReaderSettings(invertHardwareKeys = true)) {
            start()
            scrolled(fraction = 0.3)

            key(ReaderKey.ArrowRight, command = true)
            settle()

            assertEquals("c1", chapterId)
        }

    @Test
    fun `Enter toggles the controls`() =
        runNovelTest {
            start()
            val visible = state.chrome.visible

            key(ReaderKey.Enter)

            assertEquals(!visible, state.chrome.visible)
        }

    @Test
    fun `Escape closes the reader`() =
        runNovelTest {
            start()

            key(ReaderKey.Escape)

            assertEquals(ReaderDestination.Close, state.navRequest?.destination)
        }

    @Test
    fun `Escape closes Find first and the reader on the next press`() =
        runNovelTest {
            start()
            scrolled(fraction = 0.3)
            send(ReaderEvent.OpenFind)
            send(ReaderEvent.FindQuery("word3"))
            assertNotNull(state.sheet)

            key(ReaderKey.Escape)

            assertNull(state.sheet)
            assertTrue(text.matches.isEmpty())
            assertNull(state.navRequest)

            key(ReaderKey.Escape)
            assertEquals(ReaderDestination.Close, state.navRequest?.destination)
        }

    @Test
    fun `a key the reader has no use for is left to the view`() {
        val spy = NovelBehind()
        runNovelTest(behind = listOf(spy)) {
            start()
            scrolled(fraction = 0.3)

            key(ReaderKey.W)
            key(ReaderKey.Home)
            key(ReaderKey.Plus, command = true)

            assertEquals(3, spy.seen.count { it is ReaderEvent.Key })
            assertNull(command)
            assertEquals(100.0, stored.fontSize)
        }
    }

    @Test
    fun `every key counts as activity`() =
        runNovelTest {
            start()
            val chrome = CountingChrome(host.chrome)
            host.chrome = chrome
            scrolled(fraction = 0.3)

            key(ReaderKey.PageDown)

            assertEquals(1, chrome.activity)
        }

    @Test
    fun `the volume keys step a page only on a device that has them and with the setting on`() {
        runNovelTest(novel = NovelReaderSettings(volumeKeysPageTurn = true), device = AndroidEink) {
            start()
            scrolled(fraction = 0.3)

            key(ReaderKey.VolumeDown)
            assertEquals(forward, command)
            acknowledge()
            key(ReaderKey.VolumeUp)
            assertEquals(back, command)
        }
        val spy = NovelBehind()
        runNovelTest(novel = NovelReaderSettings(volumeKeysPageTurn = true), behind = listOf(spy)) {
            start()
            scrolled(fraction = 0.3)

            key(ReaderKey.VolumeDown)

            assertNull(command, "this device cannot take the volume keys from the system")
            assertEquals(1, spy.seen.count { it is ReaderEvent.Key })
        }
        val off = NovelBehind()
        runNovelTest(device = AndroidEink, behind = listOf(off)) {
            start()
            scrolled(fraction = 0.3)

            key(ReaderKey.VolumeDown)

            assertNull(command)
            assertEquals(1, off.seen.count { it is ReaderEvent.Key })
        }
    }

    @Test
    fun `Invert Key Direction swaps the volume keys and a paged novel turns on them`() {
        runNovelTest(
            novel = NovelReaderSettings(volumeKeysPageTurn = true, invertHardwareKeys = true),
            device = AndroidEink,
        ) {
            start()
            scrolled(fraction = 0.3)

            key(ReaderKey.VolumeDown)
            assertEquals(back, command)
        }
        runNovelTest(novel = PagedNovel.copy(volumeKeysPageTurn = true), device = AndroidEink) {
            start()
            paged(page = 2, pageCount = 10)

            key(ReaderKey.VolumeDown)
            assertEquals(ReaderCommand.TurnPage(forward = true, auto = false), command)
        }
    }

    @Test
    fun `StepPage goes forward whatever the key settings say`() =
        runNovelTest(novel = NovelReaderSettings(invertHardwareKeys = true)) {
            start()
            scrolled(fraction = 0.3)

            send(ReaderEvent.StepPage(forward = true))
            assertEquals(forward, command)
            acknowledge()

            send(ReaderEvent.StepPage(forward = false))
            assertEquals(back, command)
        }

    @Test
    fun `StepPage crosses the chapter edge as a key does`() =
        runNovelTest(novel = PagedNovel) {
            start()
            paged(page = 9, pageCount = 10, fraction = 0.9)

            send(ReaderEvent.StepPage(forward = true))
            settle()

            assertEquals("c3", chapterId)
        }

    // The Mac shortcuts.

    @Test
    fun `on a Mac Up and Down step a line in a scrolling novel and a page in a paged one`() {
        runNovelTest(device = Mac) {
            start()
            scrolled(fraction = 0.3)

            key(ReaderKey.ArrowDown)
            assertEquals(ReaderCommand.ScrollLine(forward = true), command)
            acknowledge()
            key(ReaderKey.ArrowUp)
            assertEquals(ReaderCommand.ScrollLine(forward = false), command)
            acknowledge()
            key(ReaderKey.PageDown)
            assertEquals(forward, command)
        }
        runNovelTest(novel = PagedNovel, device = Mac) {
            start()
            paged(page = 3, pageCount = 10)

            key(ReaderKey.ArrowDown)
            assertEquals(ReaderCommand.TurnPage(forward = true, auto = false), command)
        }
    }

    @Test
    fun `off a Mac Up and Down step a page`() =
        runNovelTest {
            start()
            scrolled(fraction = 0.3)

            key(ReaderKey.ArrowDown)

            assertEquals(forward, command)
        }

    @Test
    fun `on a Mac Home and End land at the ends of the chapter`() =
        runNovelTest(device = Mac) {
            start()
            scrolled(fraction = 0.3)

            key(ReaderKey.End)
            assertEquals(1.0, assertNotNull(text.landing).fraction)
            land()

            key(ReaderKey.Home)
            assertEquals(0.0, assertNotNull(text.landing).fraction)
        }

    @Test
    fun `on a Mac Command with Plus and Minus step the type size and with 0 put it back`() =
        runNovelTest(novel = NovelReaderSettings(fontSize = 130.0), device = Mac) {
            start()
            scrolled(fraction = 0.3)

            key(ReaderKey.Plus, command = true)
            assertEquals(140.0, stored.fontSize)
            key(ReaderKey.Minus, command = true)
            key(ReaderKey.Minus, command = true)
            assertEquals(120.0, stored.fontSize)
            key(ReaderKey.Zero, command = true)
            assertEquals(100.0, stored.fontSize)
        }

    @Test
    fun `the type size keys stay inside eighty to a hundred and sixty`() =
        runNovelTest(novel = NovelReaderSettings(fontSize = 150.0), device = Mac) {
            start()
            repeat(3) { key(ReaderKey.Plus, command = true) }
            assertEquals(160.0, stored.fontSize)

            repeat(10) { key(ReaderKey.Minus, command = true) }
            assertEquals(80.0, stored.fontSize)
        }

    @Test
    fun `on a Mac Command W closes the reader`() =
        runNovelTest(device = Mac) {
            start()

            key(ReaderKey.W, command = true)

            assertEquals(ReaderDestination.Close, state.navRequest?.destination)
        }

    @Test
    fun `off a Mac the Mac shortcuts are left alone`() {
        val spy = NovelBehind()
        runNovelTest(behind = listOf(spy)) {
            start()
            scrolled(fraction = 0.3)

            key(ReaderKey.End)
            key(ReaderKey.Plus, command = true)
            key(ReaderKey.W, command = true)

            assertEquals(3, spy.seen.count { it is ReaderEvent.Key })
            assertNull(text.landing)
            assertNull(state.navRequest)
            assertEquals(100.0, stored.fontSize)
        }
    }
}
