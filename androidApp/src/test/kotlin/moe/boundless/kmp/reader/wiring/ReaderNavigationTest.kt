package moe.boundless.kmp.reader.wiring

import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.feature.reader.ReaderDestination
import moe.boundless.feature.reader.settings.ReadingSettingsKind
import moe.boundless.kmp.navigation.CommentsDest
import moe.boundless.kmp.navigation.FakeBackStack
import moe.boundless.kmp.navigation.ReaderDest
import moe.boundless.kmp.navigation.ReadingSettingsDest
import moe.boundless.kmp.navigation.ShellRequestPerformer
import moe.boundless.kmp.navigation.TabsActions
import moe.boundless.kmp.navigation.TabsDest
import moe.boundless.kmp.navigation.toDest
import kotlin.test.Test
import kotlin.test.assertEquals

class ReaderNavigationTest {
    private val series = SeriesRef("mangadex", "m42")
    private val chapter = ChapterRef(series, "c3")
    private val calls = mutableListOf<String>()
    private val navigation =
        ReaderNavigation(
            close = { calls += "close" },
            openComments = { calls += "comments:${it.chapterId}" },
            openSeries = { calls += "series:${it.mangaId}" },
            openReadingSettings = { calls += "settings:${it.name}" },
            openTextReplace = { calls += "textreplace" },
        )

    @Test
    fun `close pops the reader`() {
        navigation.perform(ReaderDestination.Close)

        assertEquals(listOf("close"), calls)
    }

    @Test
    fun `comments go to the shell with the chapter`() {
        navigation.perform(ReaderDestination.OpenComments(chapter))

        assertEquals(listOf("comments:c3"), calls)
    }

    @Test
    fun `the series goes to the shell with the title`() {
        navigation.perform(ReaderDestination.OpenSeries(series))

        assertEquals(listOf("series:m42"), calls)
    }

    @Test
    fun `the settings button pushes the page of the kind that was asked for`() {
        navigation.perform(ReaderDestination.ReadingSettings(ReadingSettingsKind.Novels))
        navigation.perform(ReaderDestination.ReadingSettings(ReadingSettingsKind.Comics))

        assertEquals(listOf("settings:Novels", "settings:Comics"), calls)
    }

    @Test
    fun `the sheet's Manage Rules opens the Text Replacement page`() {
        navigation.perform(ReaderDestination.TextReplace)

        assertEquals(listOf("textreplace"), calls)
    }

    private val stack = FakeBackStack()
    private val over = ReaderNavigation.over(TabsActions(stack, ShellRequestPerformer(stack, stack, selectTab = {}, finish = {})))

    @Test
    fun `over the shell the reader closes by popping`() {
        stack.open(chapter.toDest())

        over.perform(ReaderDestination.Close)

        assertEquals(listOf<Any>(TabsDest), stack.snapshot())
    }

    @Test
    fun `over the shell the series replaces the reader`() {
        stack.open(chapter.toDest())

        over.perform(ReaderDestination.OpenSeries(series))

        assertEquals(listOf(TabsDest, series.toDest()), stack.snapshot())
    }

    @Test
    fun `over the shell the series that is already below is shown by leaving`() {
        stack.open(series.toDest())
        stack.open(chapter.toDest())

        over.perform(ReaderDestination.OpenSeries(series))

        assertEquals(listOf(TabsDest, series.toDest()), stack.snapshot())
    }

    @Test
    fun `over the shell the settings page goes over the reader`() {
        stack.open(chapter.toDest())

        over.perform(ReaderDestination.ReadingSettings(ReadingSettingsKind.Novels))

        assertEquals(listOf(TabsDest, ReaderDest("mangadex", "m42", "c3"), ReadingSettingsDest("Novels")), stack.snapshot())
    }

    @Test
    fun `over the shell the comments request pushes the comments over the reader`() {
        stack.open(chapter.toDest())

        over.perform(ReaderDestination.OpenComments(chapter))

        assertEquals(listOf(TabsDest, ReaderDest("mangadex", "m42", "c3"), CommentsDest("mangadex", "m42", "c3")), stack.snapshot())
    }
}
