package moe.boundless.kmp.navigation

import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.navigation.AppTab
import moe.boundless.feature.reader.settings.ReadingSettingsKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TabsActionsTest {
    private val stack = FakeBackStack()
    private val selected = mutableListOf<AppTab>()
    private val performer = ShellRequestPerformer(stack, stack, selectTab = { selected += it }, finish = {})
    private val actions = TabsActions(stack, performer)

    @Test
    fun `a Browse tile opens the source browse route`() {
        actions.openSource("mangadex")

        assertEquals(listOf(TabsDest, SourceBrowseDest("mangadex")), stack.snapshot())
    }

    @Test
    fun `a title card opens the series route with both ids`() {
        actions.openSeries(SeriesRef(sourceId = "mangadex", mangaId = "m42"))

        assertEquals(listOf(TabsDest, SeriesDest(sourceId = "mangadex", mangaId = "m42")), stack.snapshot())
    }

    @Test
    fun `the empty states open the plain Sources page`() {
        actions.openSources()

        assertEquals(listOf(TabsDest, SourcesDest()), stack.snapshot())
    }

    @Test
    fun `the Library menu opens Manage Categories and Library Updates`() {
        actions.openCategories()
        actions.openLibraryUpdates()

        assertEquals(listOf(TabsDest, CategoriesDest, LibraryUpdatesDest), stack.snapshot())
    }

    @Test
    fun `the More hub opens the Navigation page`() {
        actions.openNavigationSettings()

        assertEquals(listOf(TabsDest, NavigationSettingsDest), stack.snapshot())
    }

    @Test
    fun `a repository row opens its catalog and a source row its settings`() {
        actions.openRepo("https://boundless.moe/repo")
        actions.openSourceSettings("mangadex")

        assertEquals(listOf(TabsDest, RepoCatalogDest("https://boundless.moe/repo"), SourceSettingsDest("mangadex")), stack.snapshot())
    }

    @Test
    fun `a back arrow leaves the page in front`() {
        actions.openCategories()

        actions.back()

        assertEquals(listOf<Any>(TabsDest), stack.snapshot())
    }

    @Test
    fun `the catalog hint shows More after popping every page`() {
        actions.openSources()
        actions.openRepo("https://boundless.moe/repo")

        actions.showTab(AppTab.More)

        assertEquals(listOf<Any>(TabsDest), stack.snapshot())
        assertEquals(listOf(AppTab.More), selected)
    }

    @Test
    fun `a request to open a chapter pushes the reader with the three ids`() {
        actions.openChapter(ChapterRef(series = SeriesRef("mangadex", "m42"), chapterId = "c1"))

        assertEquals(listOf(TabsDest, ReaderDest(sourceId = "mangadex", mangaId = "m42", chapterId = "c1")), stack.snapshot())
    }

    @Test
    fun `a chapter from the series page lands over the series page`() {
        val series = SeriesRef("mangadex", "m42")
        actions.openSeries(series)

        actions.openChapter(ChapterRef(series, "c1"))

        assertEquals(listOf(TabsDest, series.toDest(), ReaderDest("mangadex", "m42", "c1")), stack.snapshot())
    }

    @Test
    fun `the Reading row opens the settings page on Comics`() {
        actions.openReadingSettings(ReadingSettingsKind.Comics)

        assertEquals(listOf(TabsDest, ReadingSettingsDest("Comics")), stack.snapshot())
    }

    @Test
    fun `the reader's settings button opens the page on the kind it is reading`() {
        actions.openChapter(ChapterRef(SeriesRef("mangadex", "m42"), "c1"))

        actions.openReadingSettings(ReadingSettingsKind.Novels)

        assertEquals(
            listOf(TabsDest, ReaderDest("mangadex", "m42", "c1"), ReadingSettingsDest("Novels")),
            stack.snapshot(),
        )
    }

    @Test
    fun `the reader's series action replaces the reader with the title page`() {
        val series = SeriesRef("mangadex", "m42")
        actions.openChapter(ChapterRef(series, "c1"))

        actions.leaveReaderForSeries(series)

        assertEquals(listOf(TabsDest, series.toDest()), stack.snapshot())
    }

    @Test
    fun `the reader's series action only leaves when the title page is already below`() {
        val series = SeriesRef("mangadex", "m42")
        actions.openSeries(series)
        actions.openChapter(ChapterRef(series, "c1"))

        actions.leaveReaderForSeries(series)

        assertEquals(listOf(TabsDest, series.toDest()), stack.snapshot())
    }

    @Test
    fun `the reader's series action leaves another title's page in place`() {
        val other = SeriesRef("mangadex", "m43")
        actions.openSeries(other)
        actions.openChapter(ChapterRef(SeriesRef("mangadex", "m42"), "c1"))

        actions.leaveReaderForSeries(SeriesRef("mangadex", "m42"))

        assertEquals(listOf(TabsDest, other.toDest(), SeriesRef("mangadex", "m42").toDest()), stack.snapshot())
    }

    @Test
    fun `the comments button pushes the comments page of the chapter`() {
        actions.openComments(ChapterRef(SeriesRef("mangadex", "m42"), "c1"))

        assertEquals(listOf<Any>(TabsDest, CommentsDest("mangadex", "m42", "c1")), stack.snapshot())
    }

    @Test
    fun `the comments page converts to and from its chapter`() {
        val chapter = ChapterRef(SeriesRef("mangadex", "m42"), "c1")

        assertEquals(CommentsDest("mangadex", "m42", "c1"), chapter.toCommentsDest())
        assertEquals(chapter, CommentsDest("mangadex", "m42", "c1").toRef())
    }
}
