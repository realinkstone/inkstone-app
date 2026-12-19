package moe.boundless.core.preferences.reader

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import moe.boundless.core.model.reader.ChapterNavigationMode
import moe.boundless.core.model.reader.ChapterNavigationSettings
import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.ComicReadingMode
import moe.boundless.core.model.reader.DualPageSpread
import moe.boundless.core.model.reader.FlashColor
import moe.boundless.core.model.reader.MarkColor
import moe.boundless.core.model.reader.NetworkGate
import moe.boundless.core.model.reader.NovelFont
import moe.boundless.core.model.reader.NovelReaderSettings
import moe.boundless.core.model.reader.NovelReadingMode
import moe.boundless.core.model.reader.PullSensitivity
import moe.boundless.core.model.reader.ReaderFloatingButton
import moe.boundless.core.model.reader.ReaderSettings
import moe.boundless.core.model.reader.ReaderTapGrid
import moe.boundless.core.model.reader.TapGridAction
import moe.boundless.core.model.reader.TapGridArea
import moe.boundless.core.model.reader.TapGridCell
import moe.boundless.core.model.reader.TapZones
import moe.boundless.core.model.reader.TextBackground
import moe.boundless.core.model.reader.TitleColorFilter
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The stored document against the cases of the Dart settings tests: defaults, round trips, old keys, lenient reading. */
class ReaderSettingsJsonTest {
    private fun parse(text: String): JsonObject = Json.parseToJsonElement(text).jsonObject

    private fun comics(text: String): ComicReaderSettings = ReaderSettingsJson.documentFrom(parse("""{"comics":$text}""")).comics

    private fun novels(text: String): NovelReaderSettings = ReaderSettingsJson.documentFrom(parse("""{"novels":$text}""")).novels

    @Test
    fun `no text and damaged text are the defaults`() {
        assertEquals(ReaderSettings(), ReaderSettingsJson.decode(null))
        assertEquals(ReaderSettings(), ReaderSettingsJson.decode(""))
        assertEquals(ReaderSettings(), ReaderSettingsJson.decode("{not json"))
        assertEquals(ReaderSettings(), ReaderSettingsJson.decode("[1,2]"))
    }

    @Test
    fun `a blob without the keys loads the defaults`() {
        assertEquals(ComicReaderSettings(), comics("{}"))
        assertEquals(NovelReaderSettings(), novels("{}"))
    }

    @Test
    fun `the defaults match the Flutter app`() {
        val c = ComicReaderSettings()
        assertEquals(ComicReadingMode.LongStrip, c.readingMode)
        assertEquals(90, c.volumeKeyScrollPercent)
        assertEquals(60.0, c.autoScrollSpeed)
        assertEquals(0.5, c.postScrollTapCooldown)
        assertEquals(ChapterNavigationMode.Buttons, c.chapterNavigation.mode)
        assertEquals(NetworkGate.Always, c.preloadPolicy)
        assertEquals(80, c.flashDurationMs)
        assertTrue(c.showPageNumber)
        assertNull(c.dualPageSpread)

        val n = NovelReaderSettings()
        assertEquals(NovelReadingMode.Scroll, n.readingMode)
        assertEquals(30.0, n.autoScrollSpeed)
        assertEquals(300, n.flashDurationMs)
        assertEquals(TextBackground.Dark, n.darkPage)
    }

    @Test
    fun `every field survives a round trip`() {
        val grid =
            ReaderTapGrid
                .fromPreset(TapZones.Edges, longTapMenu = true)
                .withCell(TapGridArea.BottomCenter, TapGridCell(TapGridAction.NextChapter, TapGridAction.PreviousChapter))
        val custom =
            ComicReaderSettings(
                readingMode = ComicReadingMode.PagedRtl,
                brightness = 120.0,
                cacheAhead = moe.boundless.core.model.reader.CacheAhead.Generous,
                tapGrid = grid,
                customTapGridEnabled = true,
                dualPageSpread = DualPageSpread.Always,
                chapterNavigation = ChapterNavigationSettings(ChapterNavigationMode.Pull, PullSensitivity.Firm, false, false, true),
                cropBordersLongStrip = false,
                verticalNavigatorModes = listOf(ComicReadingMode.PagedVertical),
                floatingButtons = listOf(ReaderFloatingButton.SharePage, ReaderFloatingButton.AutoScroll),
                floatingButtonLabels = true,
                autoPageTurnSeconds = 7,
                preloadPolicy = NetworkGate.WifiOnly,
                flashColor = FlashColor.Black,
                einkMode = true,
            )
        val novel =
            NovelReaderSettings(
                readingMode = NovelReadingMode.PagedRtl,
                lastPagedRtl = true,
                font = NovelFont.LiterarySerif,
                fontSize = 120.0,
                customTapGrid = NovelReaderSettings.gridFromPreset(TapZones.LShaped),
                markColor = MarkColor.Pink,
                darkPage = TextBackground.Black,
                autoDarkPage = true,
            )
        val settings =
            ReaderSettings(
                comics = custom,
                novels = novel,
                readingModeOverrides = mapOf("src" to ComicReadingMode.PagedLtr),
                titleReadingModeOverrides = mapOf("src:title" to ComicReadingMode.LongStrip),
                titleColorFilters = mapOf("src:title" to TitleColorFilter(brightness = 130.0, grayscale = true)),
            )

        assertEquals(settings, ReaderSettingsJson.decode(ReaderSettingsJson.encode(settings)))
    }

    @Test
    fun `an unknown enum name takes the default`() {
        val c = comics("""{"readingMode":"pagedSideways","cacheAhead":42,"tapZones":"lShaped"}""")

        assertEquals(ComicReadingMode.LongStrip, c.readingMode)
        assertEquals(ComicReaderSettings().cacheAhead, c.cacheAhead)
        assertEquals(TapZones.LShaped, c.tapZones)
    }

    @Test
    fun `a value of the wrong type reads as the default`() {
        val c = comics("""{"brightness":"bright","fullScreen":"yes","volumeKeyScrollPercent":"90","flashEveryPages":{"a":1}}""")

        assertEquals(100.0, c.brightness)
        assertTrue(c.fullScreen)
        assertEquals(90, c.volumeKeyScrollPercent)
        assertEquals(1, c.flashEveryPages)
    }

    @Test
    fun `an out of range scroll distance is clamped and the cadence and holds too`() {
        val c = comics("""{"volumeKeyScrollPercent":500,"flashEveryPages":99,"flashDurationMs":5,"autoPageTurnSeconds":1}""")

        assertEquals(100, c.volumeKeyScrollPercent)
        assertEquals(10, c.flashEveryPages)
        assertEquals(50, c.flashDurationMs)
        assertEquals(0, c.autoPageTurnSeconds)
        assertEquals(60, comics("""{"autoPageTurnSeconds":900}""").autoPageTurnSeconds)
        assertEquals(10, comics("""{"volumeKeyScrollPercent":3}""").volumeKeyScrollPercent)
    }

    @Test
    fun `a spread pick is kept as chosen or unchosen`() {
        assertNull(comics("{}").dualPageSpread)
        assertEquals(DualPageSpread.Off, comics("""{"dualPageSpread":"off","dualPageSpreadChosen":true}""").dualPageSpread)
        assertNull(comics("""{"dualPageSpread":"off"}""").dualPageSpread)
        assertEquals(DualPageSpread.Landscape, comics("""{"dualPageSpread":"landscape"}""").dualPageSpread)

        val written = parse(ReaderSettingsJson.encode(ReaderSettings())).getValue("comics").jsonObject
        assertFalse(written.getValue("dualPageSpreadChosen").jsonPrimitive.boolean)
    }

    @Test
    fun `old comic keys decide the navigation when the map is absent`() {
        assertEquals(
            ChapterNavigationMode.Pull,
            comics("""{"chapterTransitionMode":"manual","longStripPullToChangeChapter":true}""").chapterNavigation.mode,
        )
        assertEquals(ChapterNavigationMode.Buttons, comics("""{"chapterTransitionMode":"manual"}""").chapterNavigation.mode)
        assertEquals(ChapterNavigationMode.AutoAdvance, comics("""{"chapterTransitionMode":"autoAdvance"}""").chapterNavigation.mode)
        assertEquals(ChapterNavigationMode.InfiniteScroll, comics("""{"chapterTransitionMode":"infiniteScroll"}""").chapterNavigation.mode)
        assertEquals(ChapterNavigationMode.Buttons, comics("""{"chapterTransitionMode":"nonsense"}""").chapterNavigation.mode)
    }

    @Test
    fun `skip chapters marked read carries over and companions default`() {
        val nav = comics("""{"skipChaptersMarkedRead":true}""").chapterNavigation

        assertTrue(nav.skipReadChapters)
        assertEquals(PullSensitivity.Normal, nav.pullSensitivity)
        assertTrue(nav.pullHaptics)
        assertTrue(nav.preloadNextChapter)
    }

    @Test
    fun `a new map wins over the old keys beside it and a map missing a piece takes it from them`() {
        val wins = comics("""{"chapterTransitionMode":"autoAdvance","chapterNavigation":{"mode":"pull","skipReadChapters":false}}""")
        assertEquals(ChapterNavigationMode.Pull, wins.chapterNavigation.mode)

        val partial =
            comics("""{"chapterTransitionMode":"infiniteScroll","skipChaptersMarkedRead":true,"chapterNavigation":{"pullHaptics":false}}""")
        assertEquals(ChapterNavigationMode.InfiniteScroll, partial.chapterNavigation.mode)
        assertTrue(partial.chapterNavigation.skipReadChapters)
        assertFalse(partial.chapterNavigation.pullHaptics)
    }

    @Test
    fun `the old keys are written beside the new map for older builds`() {
        val doc =
            ReaderSettings(
                comics =
                    ComicReaderSettings(
                        chapterNavigation = ChapterNavigationSettings(mode = ChapterNavigationMode.Pull, skipReadChapters = true),
                    ),
            )
        val written = parse(ReaderSettingsJson.encode(doc)).getValue("comics").jsonObject

        assertEquals("manual", written.getValue("chapterTransitionMode").jsonPrimitive.content)
        assertTrue(written.getValue("longStripPullToChangeChapter").jsonPrimitive.boolean)
        assertTrue(written.getValue("skipChaptersMarkedRead").jsonPrimitive.boolean)
        assertEquals(
            "pull",
            written
                .getValue("chapterNavigation")
                .jsonObject
                .getValue("mode")
                .jsonPrimitive.content,
        )
    }

    @Test
    fun `crop long strip follows crop borders until it is set`() {
        val follows = comics("""{"cropBorders":true}""")
        assertTrue(follows.cropLongStrip)
        assertNull(follows.cropBordersLongStrip)
        assertFalse(comics("""{"cropBorders":true,"cropBordersLongStrip":false}""").cropLongStrip)
    }

    @Test
    fun `a partial tap grid reads missing areas as nothing`() {
        val c = comics("""{"tapGrid":{"topLeft":{"tap":"nextChapter","longTap":"showMenu"},"middleRight":{"tap":"bogus"}}}""")
        val grid = c.tapGrid!!

        assertEquals(TapGridCell(TapGridAction.NextChapter, TapGridAction.ShowMenu), grid.cell(TapGridArea.TopLeft))
        assertEquals(TapGridCell(), grid.cell(TapGridArea.MiddleRight))
        assertNull(comics("""{"tapGrid":"nope"}""").tapGrid)
    }

    @Test
    fun `floating buttons are read leniently`() {
        val c = comics("""{"floatingButtons":["sharePage","nope","sharePage","autoScroll","jumpToPage","readerSettings","rotateScreen"]}""")

        assertEquals(
            listOf(
                ReaderFloatingButton.SharePage,
                ReaderFloatingButton.AutoScroll,
                ReaderFloatingButton.JumpToPage,
                ReaderFloatingButton.ReaderSettings,
            ),
            c.floatingButtons,
        )
        assertEquals(emptyList(), comics("""{"floatingButtons":"x"}""").floatingButtons)
    }

    @Test
    fun `the old paged novel mode is paged left to right`() {
        assertEquals(NovelReadingMode.PagedLtr, novels("""{"readingMode":"paged"}""").readingMode)
        assertEquals(NovelReadingMode.PagedRtl, novels("""{"readingMode":"pagedRtl"}""").readingMode)
        assertEquals(NovelReadingMode.Scroll, novels("""{"readingMode":"flip"}""").readingMode)
    }

    @Test
    fun `a dark page choice that is not dark falls back and the margins are clamped`() {
        val n = novels("""{"darkPage":"paper","marginsVertical":400,"flashDurationMs":5}""")

        assertEquals(TextBackground.Dark, n.darkPage)
        assertEquals(150.0, n.marginsVertical)
        assertEquals(50, n.flashDurationMs)
        assertEquals(TextBackground.Dusk, novels("""{"darkPage":"dusk"}""").darkPage)
        assertEquals(50.0, novels("""{"marginsVertical":1}""").marginsVertical)
    }

    @Test
    fun `a custom novel tap grid needs nine known actions`() {
        val nine = JsonArray(List(9) { JsonPrimitive("nextPage") }).toString()
        val bad = JsonArray(List(9) { JsonPrimitive(if (it == 4) "bogus" else "nextPage") }).toString()

        assertEquals(List(9) { TapGridAction.NextPage }, novels("""{"customTapGrid":$nine}""").customTapGrid)
        assertNull(novels("""{"customTapGrid":$bad}""").customTapGrid)
        assertNull(novels("""{"customTapGrid":["nextPage"]}""").customTapGrid)
    }

    @Test
    fun `title overrides drop a bad entry without failing the rest`() {
        val doc =
            ReaderSettingsJson.documentFrom(
                parse(
                    """{"readingModeOverrides":{"a":"longStrip","b":"nonsense","c":5},
                       "titleReadingModeOverrides":{"a:1":"pagedLtr"},
                       "titleColorFilters":{"a:1":{"brightness":900,"saturation":"x","grayscale":true},"a:2":"bad"}}""",
                ),
            )

        assertEquals(mapOf("a" to ComicReadingMode.LongStrip), doc.readingModeOverrides)
        assertEquals(mapOf("a:1" to ComicReadingMode.PagedLtr), doc.titleReadingModeOverrides)
        assertEquals(TitleColorFilter(brightness = 150.0, saturation = 100.0, grayscale = true), doc.titleColorFilters["a:1"])
        assertNull(doc.titleColorFilters["a:2"])
    }

    @Test
    fun `reset novel appearance puts back the appearance and leaves the behavior`() {
        val changed =
            NovelReaderSettings(
                fontSize = 150.0,
                font = NovelFont.Kalam,
                justify = true,
                readingMode = NovelReadingMode.PagedRtl,
                volumeKeysPageTurn = true,
            )
        val reset = changed.resetAppearance()

        assertEquals(100.0, reset.fontSize)
        assertEquals(NovelFont.System, reset.font)
        assertFalse(reset.justify)
        assertEquals(NovelReadingMode.PagedRtl, reset.readingMode)
        assertTrue(reset.volumeKeysPageTurn)
        assertTrue("fontSize" in NovelReaderSettings.RESET_KEYS)
        assertFalse("readingMode" in NovelReaderSettings.RESET_KEYS)
    }

    @Test
    fun `the layout and direction switches remember the last paged direction`() {
        val paged = NovelReaderSettings().withLayout(paged = true)
        assertEquals(NovelReadingMode.PagedLtr, paged.readingMode)

        val rtl = paged.withDirection(rtl = true)
        assertEquals(NovelReadingMode.PagedRtl, rtl.readingMode)
        assertEquals(NovelReadingMode.Scroll, rtl.withLayout(paged = false).readingMode)
        assertEquals(NovelReadingMode.PagedRtl, rtl.withLayout(paged = false).withLayout(paged = true).readingMode)
        assertEquals(NovelReaderSettings(), NovelReaderSettings().withDirection(rtl = true))
    }
}
