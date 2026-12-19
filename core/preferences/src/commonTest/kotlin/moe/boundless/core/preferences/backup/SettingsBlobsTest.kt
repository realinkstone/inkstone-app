package moe.boundless.core.preferences.backup

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.backup.BackupSectionId
import moe.boundless.core.model.backup.BackupSections
import moe.boundless.core.model.library.HistorySettings
import moe.boundless.core.model.library.HistorySortOrder
import moe.boundless.core.model.library.LibraryUpdateSettings
import moe.boundless.core.model.navigation.AppTab
import moe.boundless.core.model.navigation.NavLayout
import moe.boundless.core.model.panorama.CoverPanoramaSettings
import moe.boundless.core.model.panorama.PanoramaLook
import moe.boundless.core.model.panorama.PanoramaSpeed
import moe.boundless.core.model.reader.PageThumbAspect
import moe.boundless.core.model.reader.PageThumbSize
import moe.boundless.core.model.search.SearchContentKind
import moe.boundless.core.model.search.SearchMatchScope
import moe.boundless.core.model.search.SearchSettings
import moe.boundless.core.model.series.SeriesBannerLook
import moe.boundless.core.model.series.SeriesBannerRange
import moe.boundless.core.model.series.SeriesDefaultPane
import moe.boundless.core.model.series.SeriesPageSettings
import moe.boundless.core.preferences.ChapterListSettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** History, library update, search, navigation and chapter list stores against the cases of their Dart tests. */
class SettingsBlobsTest {
    private val harness = BlobHarness()

    private suspend fun write(
        key: String,
        text: String,
    ) = assertIs<Outcome.Success<Unit>>(harness.blob(key).write(parse(text)))

    private suspend fun read(key: String) = checkNotNull(harness.blob(key).read())

    @Test
    fun `every adapter is filed under the section of the registry`() {
        val keys =
            setOf(
                "library_preferences_store_v1",
                "history_preferences_store_v1",
                "library_update_preferences_store_v1",
                "search_preferences_store_v1",
                "nav_layout_store_v1",
                "series_page_store_v1",
                "cover_panorama_store_v1",
                "migration_preferences_store_v1",
                "chapter_list_preferences_store_v1",
                "content_settings_store_v1",
                "reading_preferences_store_v1",
                "text_replace_rules_store_v1",
                "chapter_bookmarks_store_v1",
                "title_override_store_v1",
                "updates_feed_preferences_store_v1",
                "statistics_preferences_store_v1",
                "tracking_automation_store_v1",
                "download_preferences_store_v1",
                "app_lock_store_v1",
                "parental_controls_store_v1",
                "source_safety_preferences_store_v1",
            )

        assertEquals(
            keys,
            harness.blobs
                .all()
                .map { it.key }
                .toSet(),
        )
        for (blob in harness.blobs.all()) {
            assertEquals(BackupSections.ofStoreKey(blob.key), blob.section, blob.key)
            assertEquals(blob, harness.blobs.blobFor(blob.key))
        }
        assertEquals(BackupSectionId.OtherSettings, harness.blob("nav_layout_store_v1").section)
        assertEquals(BackupSectionId.OtherSettings, harness.blob("series_page_store_v1").section)
        assertEquals(BackupSectionId.OtherSettings, harness.blob("cover_panorama_store_v1").section)
    }

    @Test
    fun `history round trips with the offline switch`() =
        runTest {
            val fixture = """{"sortOrder":"titleDescending","groupByDate":false,"openDownloadedWhenOffline":false}"""

            write("history_preferences_store_v1", fixture)

            assertEquals(
                HistorySettings(HistorySortOrder.TitleDescending, groupByDate = false, openDownloadedWhenOffline = false),
                harness.history.settings.first(),
            )
            assertEquals(parse(fixture), read("history_preferences_store_v1"))
            assertEquals(null, harness.retained.get("history_preferences_store_v1")?.keys)
        }

    @Test
    fun `history falls back on wrong types and an unknown order`() =
        runTest {
            write("history_preferences_store_v1", """{"sortOrder":"mostTimeRead","groupByDate":"no","openDownloadedWhenOffline":3}""")

            assertEquals(HistorySettings(), harness.history.settings.first())
            val read = read("history_preferences_store_v1")
            assertEquals("lastRead", read.str("sortOrder"))
            assertEquals("true", read.str("openDownloadedWhenOffline"))
        }

    @Test
    fun `library updates round trip all eleven fields`() =
        runTest {
            val fixture =
                """{"autoCheckEnabled":true,"checkIntervalHours":6,"notifyOnNewChapters":false,"perTitleNotifications":true,
                |"hideNotificationContent":true,"skipCompletedTitles":true,"skipUnreadTitles":true,"wifiOnly":true,
                |"unmeteredOnly":true,"smartSkip":true,"excludeUncategorized":true}
                """.trimMargin()

            write("library_update_preferences_store_v1", fixture)

            assertEquals(
                LibraryUpdateSettings(
                    autoCheckEnabled = true,
                    checkIntervalHours = 6,
                    notifyOnNewChapters = false,
                    perTitleNotifications = true,
                    hideNotificationContent = true,
                    skipCompletedTitles = true,
                    skipUnreadTitles = true,
                    wifiOnly = true,
                    unmeteredOnly = true,
                    smartSkip = true,
                    excludeUncategorized = true,
                ),
                harness.update.settings.first(),
            )
            assertEquals(parse(fixture), read("library_update_preferences_store_v1"))
        }

    @Test
    fun `library updates read an old blob and odd intervals as the defaults`() =
        runTest {
            write("library_update_preferences_store_v1", """{"someOldKey":1}""")
            assertEquals(LibraryUpdateSettings(), harness.update.settings.first())

            write("library_update_preferences_store_v1", """{"checkIntervalHours":8}""")
            assertEquals(
                12,
                harness.update.settings
                    .first()
                    .checkIntervalHours,
            )

            write("library_update_preferences_store_v1", """{"checkIntervalHours":6.5}""")
            assertEquals(
                12,
                harness.update.settings
                    .first()
                    .checkIntervalHours,
            )

            write("library_update_preferences_store_v1", """{"checkIntervalHours":24.0}""")
            assertEquals(
                24,
                harness.update.settings
                    .first()
                    .checkIntervalHours,
            )
        }

    @Test
    fun `search round trips and writes the excluded sources sorted`() =
        runTest {
            write(
                "search_preferences_store_v1",
                """{"saveHistory":false,"matchScope":"author","contentKind":"novels","hideEmptySources":false,
                |"excludedSourceIds":["b.ext","a.ext"]}
                """.trimMargin(),
            )

            assertEquals(
                SearchSettings(false, SearchMatchScope.Author, SearchContentKind.Novels, false, setOf("a.ext", "b.ext")),
                harness.search.settings.first(),
            )
            assertEquals(
                parse(
                    """{"saveHistory":false,"matchScope":"author","contentKind":"novels","hideEmptySources":false,
                    |"alternateNames":true,"excludedSourceIds":["a.ext","b.ext"]}
                    """.trimMargin(),
                ),
                read("search_preferences_store_v1"),
            )
        }

    @Test
    fun `search skips what is not a source id and takes defaults for the rest`() =
        runTest {
            write("search_preferences_store_v1", """{"matchScope":"everything","contentKind":7,"excludedSourceIds":["x",1,null,"y"]}""")
            assertEquals(SearchSettings(excludedSourceIds = setOf("x", "y")), harness.search.settings.first())

            write("search_preferences_store_v1", """{"excludedSourceIds":"x"}""")
            assertEquals(SearchSettings(), harness.search.settings.first())
        }

    @Test
    fun `the series page round trips under the Flutter names`() =
        runTest {
            val fixture =
                """{"bannerEnabled":true,"bannerRange":"half","bannerBlur":60,"bannerTopOpacity":85,"bannerTransition":100,
                |"bannerScrollLinked":false,"synopsisExpandedByDefault":true,"defaultPane":"last","lastPane":1,"tapToExpandInfo":false}
                """.trimMargin()

            write("series_page_store_v1", fixture)

            assertEquals(
                SeriesPageSettings(
                    bannerEnabled = true,
                    bannerRange = SeriesBannerRange.Half,
                    bannerLook = SeriesBannerLook(blur = 60, transition = 100, topOpacity = 85),
                    bannerScrollLinked = false,
                    synopsisExpandedByDefault = true,
                    defaultPane = SeriesDefaultPane.Last,
                    lastPane = 1,
                    tapToExpandInfo = false,
                ),
                harness.seriesPage.settings.first(),
            )
            assertEquals(parse(fixture), read("series_page_store_v1"))
        }

    @Test
    fun `a series page with nothing chosen says no to the synopsis in the file`() =
        runTest {
            val back = read("series_page_store_v1")

            assertEquals(kotlinx.serialization.json.JsonNull, back["synopsisExpandedByDefault"])
            assertEquals(parse("""{"x":"info"}""").getValue("x"), back["defaultPane"])
        }

    @Test
    fun `the cover panorama round trips under the Flutter names`() =
        runTest {
            val fixture = """{"enabled":true,"look":"hazy","motion":false,"speed":"fast"}"""

            write("cover_panorama_store_v1", fixture)

            assertEquals(
                CoverPanoramaSettings(enabled = true, look = PanoramaLook.Hazy, motion = false, speed = PanoramaSpeed.Fast),
                harness.panorama.settings.first(),
            )
            assertEquals(parse(fixture), read("cover_panorama_store_v1"))
        }

    @Test
    fun `a damaged cover panorama takes the defaults`() =
        runTest {
            write("cover_panorama_store_v1", """{"enabled":"yes","look":3,"speed":"warp"}""")

            assertEquals(CoverPanoramaSettings(), harness.panorama.settings.first())
        }

    @Test
    fun `a damaged series page falls back to the defaults and holds the numbers to 0 to 100`() =
        runTest {
            write(
                "series_page_store_v1",
                """{"bannerEnabled":"yes","bannerRange":"wide","bannerBlur":240,"bannerTopOpacity":-3,"bannerTransition":"x","defaultPane":9,"lastPane":5}""",
            )

            assertEquals(
                SeriesPageSettings(bannerLook = SeriesBannerLook(blur = 100, transition = 100, topOpacity = 0)),
                harness.seriesPage.settings.first(),
            )
        }

    @Test
    fun `a field of the series page this build does not know goes back out`() =
        runTest {
            write("series_page_store_v1", """{"bannerEnabled":true,"newerField":{"a":1}}""")

            val back = read("series_page_store_v1")

            assertEquals(parse("""{"a":1}"""), back["newerField"])
            assertEquals(parse("""{"x":true}""").getValue("x"), back["bannerEnabled"])
        }

    @Test
    fun `navigation round trips with More stored as settings`() =
        runTest {
            val fixture =
                """{"tabOrder":["history","library","browse","search","settings"],"hiddenTabs":["search"],"hideBarOnScroll":true,
                |"continueButton":true,"confirmExit":true}
                """.trimMargin()

            write("nav_layout_store_v1", fixture)

            assertEquals(
                NavLayout(
                    order =
                        listOf(
                            AppTab.History,
                            AppTab.Library,
                            AppTab.Browse,
                            AppTab.Search,
                            AppTab.Updates,
                            AppTab.Upcoming,
                            AppTab.Stats,
                            AppTab.Community,
                            AppTab.More,
                        ),
                    hidden = setOf(AppTab.Search) + AppTab.OffByDefault,
                    hideBarOnScroll = true,
                    continueButton = true,
                    confirmExit = true,
                ),
                harness.nav.layout.first(),
            )
            // The keys the Flutter app reads are what it wrote; the extras of this app travel in two keys of their own.
            val back = read("nav_layout_store_v1")
            assertEquals(parse(fixture)["tabOrder"], back["tabOrder"])
            assertEquals(parse(fixture)["hiddenTabs"], back["hiddenTabs"])
            assertEquals(
                parse(
                    """{"x":["history","library","browse","search","updates","upcoming","stats","community","settings"]}""",
                ).getValue("x"),
                back["kmpTabOrder"],
            )
        }

    @Test
    fun `double tap pairs travel in a Kotlin key and an older file has none`() =
        runTest {
            write(
                "nav_layout_store_v1",
                """{"tabOrder":["library","browse","search","history","settings"],"kmpTabPairs":["library:stats","browse:nope"]}""",
            )

            assertEquals(
                mapOf(AppTab.Library to AppTab.Stats),
                harness.nav.layout
                    .first()
                    .pairs,
            )
            assertEquals(parse("""{"x":["library:stats"]}""").getValue("x"), read("nav_layout_store_v1")["kmpTabPairs"])

            write("nav_layout_store_v1", """{"tabOrder":["library","browse","search","history","settings"]}""")

            assertEquals(
                emptyMap(),
                harness.nav.layout
                    .first()
                    .pairs,
            )
        }

    @Test
    fun `an extra that is turned on travels in the Kotlin keys and not in the Flutter ones`() =
        runTest {
            write(
                "nav_layout_store_v1",
                """{"tabOrder":["library","browse","search","history","settings"],"hiddenTabs":[],
                |"kmpTabOrder":["library","browse","search","history","updates","upcoming","stats","settings"],"kmpHiddenTabs":["upcoming","stats"]}
                """.trimMargin(),
            )

            val layout = harness.nav.layout.first()
            val back = read("nav_layout_store_v1")

            assertEquals(
                listOf(AppTab.Library, AppTab.Browse, AppTab.Search, AppTab.History, AppTab.Updates, AppTab.More),
                layout.visibleTabs,
            )
            assertEquals(parse("""{"x":["library","browse","search","history","settings"]}""").getValue("x"), back["tabOrder"])
            assertEquals(parse("""{"x":["upcoming","stats","community"]}""").getValue("x"), back["kmpHiddenTabs"])
        }

    @Test
    fun `navigation repairs an order the way the Dart normaliser does`() =
        runTest {
            write("nav_layout_store_v1", """{"tabOrder":["history","nope","history",3,"library"]}""")

            assertEquals(
                listOf(
                    AppTab.History,
                    AppTab.Library,
                    AppTab.Browse,
                    AppTab.Search,
                    AppTab.Updates,
                    AppTab.Upcoming,
                    AppTab.Stats,
                    AppTab.Community,
                    AppTab.More,
                ),
                harness.nav.layout
                    .first()
                    .tabOrder,
            )
        }

    @Test
    fun `navigation takes the defaults from a blob of the wrong shape`() =
        runTest {
            write("nav_layout_store_v1", """{"tabOrder":"library","hiddenTabs":{"a":1},"confirmExit":"yes","hideBarOnScroll":1}""")

            assertEquals(NavLayout(), harness.nav.layout.first())
        }

    @Test
    fun `navigation cannot hide Library or More from a blob`() =
        runTest {
            write("nav_layout_store_v1", """{"hiddenTabs":["library","settings","search","bogus"]}""")

            assertEquals(
                setOf(AppTab.Search) + AppTab.OffByDefault,
                harness.nav.layout
                    .first()
                    .hidden,
            )
            assertEquals(parse("""{"x":["search"]}""").getValue("x"), read("nav_layout_store_v1")["hiddenTabs"])
        }

    @Test
    fun `chapter lists round trip and leave the sort direction alone`() =
        runTest {
            harness.chapters.setNewestFirst(false)
            val fixture = """{"hideReadChapters":true,"mergeDuplicateChapters":true,"pageThumbSize":"large","pageThumbAspect":"square"}"""

            write("chapter_list_preferences_store_v1", fixture)

            assertEquals(
                ChapterListSettings(
                    hideRead = true,
                    mergeDuplicates = true,
                    newestFirst = false,
                    pageThumbSize = PageThumbSize.Large,
                    pageThumbAspect = PageThumbAspect.Square,
                ),
                harness.chapters.settings.first(),
            )
            assertEquals(parse(fixture), read("chapter_list_preferences_store_v1"))
        }

    @Test
    fun `chapter lists fall back on an unknown name and an old blob`() =
        runTest {
            write("chapter_list_preferences_store_v1", """{"pageThumbSize":"huge","pageThumbAspect":"wide"}""")
            assertEquals(
                PageThumbSize.Medium,
                harness.chapters.settings
                    .first()
                    .pageThumbSize,
            )
            assertEquals(
                PageThumbAspect.Portrait,
                harness.chapters.settings
                    .first()
                    .pageThumbAspect,
            )

            write("chapter_list_preferences_store_v1", """{"someOldKey":1}""")
            assertEquals(ChapterListSettings(), harness.chapters.settings.first())
            assertEquals("1", read("chapter_list_preferences_store_v1").str("someOldKey"))
        }

    @Test
    fun `an unknown field survives a write then a read in every store`() =
        runTest {
            for (blob in harness.blobs.all()) {
                // The members of these documents are the titles themselves, so a member there is a title and not a field.
                if (blob.key == "chapter_bookmarks_store_v1" || blob.key == "title_override_store_v1") continue
                assertIs<Outcome.Success<Unit>>(blob.write(parse("""{"fromTheFuture":[1,{"a":true}]}""")), blob.key)

                assertEquals(parse("""{"x":[1,{"a":true}]}""").getValue("x"), checkNotNull(blob.read())["fromTheFuture"], blob.key)
            }
        }
}
