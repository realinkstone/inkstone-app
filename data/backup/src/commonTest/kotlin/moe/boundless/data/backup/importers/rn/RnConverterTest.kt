package moe.boundless.data.backup.importers.rn

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.SavedRepo
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.backup.BackupOrigin
import moe.boundless.data.backup.container.ContainerErrors
import moe.boundless.data.backup.format.at
import moe.boundless.data.backup.format.readerOf
import moe.boundless.data.backup.format.value
import moe.boundless.data.backup.importers.ImportContainerKind
import moe.boundless.data.backup.importers.ImportProbe
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The Dart `rn_backup_converter_test` and the rest of `convertRnBackup`, over the file the converter writes. */
class RnConverterTest {
    private fun JsonObject.text(key: String): String = getValue(key).jsonPrimitive.content

    private fun claims(json: String): Boolean = RnImporter().claims(readerOf(json).inventory().value().probe(ImportContainerKind.Json))

    @Test
    fun coverHeadersComeFromTheHistorySnapshotWhenTheEntryHasNone() {
        val json =
            backupJson(
                entries = listOf(entryJson(cover = "https://cdn.example/c.jpg")),
                history =
                    listOf(
                        historyJson(
                            manga = ""","coverReferer":"https://kunmanga.example/","coverHeaders":{"Authorization":"Basic abc"}""",
                        ),
                    ),
            )
        convertingRn(json) { c ->
            assertEquals(
                mapOf("Referer" to "https://kunmanga.example/", "Authorization" to "Basic abc"),
                c.library.single().imageHeaders,
            )
        }
    }

    @Test
    fun theNewestSnapshotWithHeadersWinsAndTheEntryOwnHeadersBeatIt() {
        val json =
            backupJson(
                entries =
                    listOf(
                        entryJson(cover = "https://cdn.example/c.jpg"),
                        entryJson(id = "m2", cover = "https://cdn.example/d.jpg", extra = ""","coverReferer":"https://own.example/""""),
                    ),
                history =
                    listOf(
                        historyJson(at = "2026-01-01T00:00:00Z", manga = ""","coverReferer":"https://old.example/""""),
                        historyJson(at = "2026-03-01T00:00:00Z", manga = ""","coverReferer":"https://new.example/""""),
                        historyJson(id = "m2", manga = ""","coverReferer":"https://snapshot.example/""""),
                    ),
            )
        convertingRn(json) { c ->
            assertEquals(mapOf("Referer" to "https://new.example/"), c.library[0].imageHeaders)
            assertEquals(mapOf("Referer" to "https://own.example/"), c.library[1].imageHeaders)
        }
    }

    @Test
    fun noHeadersAnywhereLeavesThemOut() {
        convertingRn(backupJson(entries = listOf(entryJson(cover = "https://cdn.example/c.jpg")), history = listOf(historyJson()))) { c ->
            assertNull(c.library.single().imageHeaders)
        }
    }

    @Test
    fun aNullLibraryCoverFallsBackToTheSnapshotCover() {
        val json =
            backupJson(
                entries = listOf(entryJson()),
                history = listOf(historyJson(manga = ""","coverURL":"https://cdn.example/snap.jpg"""")),
            )
        convertingRn(json) { c -> assertEquals("https://cdn.example/snap.jpg", c.library.single().coverUrl) }
    }

    @Test
    fun aFileCoverThatCannotBeRebasedStaysNull() {
        convertingRn(backupJson(entries = listOf(entryJson(cover = "file:///old/container/c.jpg")))) { c ->
            assertNull(c.library.single().coverUrl)
        }
    }

    @Test
    fun anEntryBecomesATitleOnItsOwnSource() {
        val entry =
            """{"manga":{"sourceId":"local","id":"m1","title":"Mine","coverURL":"https://c/x.jpg","tags":["A","B",3],""" +
                """"status":"Ongoing","contentRating":"adult","chapters":12},""" +
                """"addedAt":"2026-01-01T00:00:00+00:00","knownChapterIds":["1","2","3"],"newChapterCount":2}"""
        convertingRn(backupJson(entries = listOf(entry))) { c ->
            assertEquals("Boundless 2", c.header.importSource)
            assertEquals(at("2026-04-01T10:00:00Z"), c.header.exportedAtEpochMillis)
            val item = c.library.single()
            assertEquals(SeriesRef("local", "m1"), item.series)
            assertEquals("Local", item.sourceLabel)
            assertEquals("Mine", item.title)
            assertEquals(listOf("A", "B"), item.genres)
            assertEquals("Ongoing", item.status)
            assertEquals(ContentRating.Restricted, item.contentRating)
            assertEquals(3, item.knownChapterCount)
            assertEquals(2, item.newChapterCount)
            assertEquals(at("2026-01-01T00:00:00Z"), item.addedAtEpochMillis)
            assertEquals(0, c.skippedWhileReading())
        }
    }

    @Test
    fun aFileWithNoKnownChaptersUsesTheMangaChapterCountAndRatingsMapByName() {
        fun manga(
            id: String,
            chapters: String,
            rating: String,
        ) = """{"sourceId":"s","id":"$id","title":"T","chapters":$chapters,"contentRating":"$rating"}"""
        val entries =
            listOf(
                """{"manga":${manga("a", "12", "mature")},"knownChapterIds":[]}""",
                """{"manga":${manga("b", "null", "safe")}}""",
            )
        convertingRn(backupJson(entries = entries)) { c ->
            assertEquals(listOf(12, null), c.library.map { it.knownChapterCount })
            assertEquals(listOf(ContentRating.Mature, null), c.library.map { it.contentRating })
        }
    }

    @Test
    fun shelvesFollowTheirSortOrderAndMembershipsKeepOnlyKnownOnes() {
        val json =
            backupJson(
                entries = listOf(entryJson()),
                extra = "",
            ).replace(
                """"library":{"entries":[""",
                """"library":{"categories":[{"id":2,"name":" B ","sortOrder":2},{"id":1,"name":"A","sortOrder":1},{"id":3,""" +
                    """"name":"  ","sortOrder":3}],""" +
                    """"mangaCategoryIds":{"kunmanga|m1":[1,2,3,9,"x"]},"entries":[""",
            )
        convertingRn(json) { c ->
            assertEquals(listOf("rn-1", "rn-2"), c.categories.map { it.category.id })
            assertEquals(listOf("A", "B"), c.categories.map { it.category.name })
            assertEquals(listOf(0, 1), c.categories.map { it.category.sortOrder })
            assertEquals(setOf("rn-1", "rn-2"), c.library.single().categoryIds)
        }
    }

    @Test
    fun completedProgressIsReadAndUnfinishedPositionsAreNoted() {
        val progress =
            """[{"sourceId":"s","mangaId":"m","chapterId":"1","completed":true},{"sourceId":"s","mangaId":"m",""" +
                """"chapterId":"2","completed":true},""" +
                """{"sourceId":"s","mangaId":"m","chapterId":"3","completed":false,"pageIndex":4},{"sourceId":"s",""" +
                """"mangaId":"m","chapterId":"4","pageIndex":0},{"sourceId":"s"}]"""
        val json = backupJson().replace(""""library":{"entries":[]""", """"library":{"entries":[],"progress":$progress""")
        convertingRn(json) { c ->
            assertEquals(listOf("1", "2"), c.readMarks.single().chapterIds)
            assertEquals(SeriesRef("s", "m"), c.readMarks.single().series)
            assertEquals(listOf("page positions in 1 unfinished chapters"), c.report.notes)
        }
    }

    @Test
    fun aHistoryRowKeepsItsChapterLabelFractionAndMedium() {
        val rows =
            listOf(
                historyJson(chapter = """"id":"c1","number":12.5,"title":"Quest"""", fraction = "1.7"),
                historyJson(id = "m2", chapter = """"id":"c2","number":3,"title":"Chapter 3"""", fraction = "-1"),
                historyJson(id = "m3", chapter = """"id":"c3","number":0"""),
                historyJson(
                    id = "m4",
                    chapter = """"id":"c4","number":12""",
                    manga = ""","medium":"novel","coverURL":"file:///gone.jpg"""",
                ),
            )
        convertingRn(backupJson(history = rows)) { c ->
            val byId = c.history.associateBy { it.series.mangaId }
            assertEquals("Ch. 12.5: Quest", byId.getValue("m1").chapterLabel)
            assertEquals(1.0, byId.getValue("m1").progressFraction)
            assertEquals(12.5, byId.getValue("m1").chapterNumber)
            assertEquals("Chapter 3", byId.getValue("m2").chapterLabel)
            assertEquals(0.0, byId.getValue("m2").progressFraction)
            assertEquals("Oneshot", byId.getValue("m3").chapterLabel)
            assertEquals("Chapter 12", byId.getValue("m4").chapterLabel)
            assertTrue(byId.getValue("m4").isNovel)
            assertNull(byId.getValue("m4").coverUrl)
            assertFalse(byId.getValue("m1").isNovel)
            assertEquals("kunmanga", byId.getValue("m1").sourceLabel)
            assertEquals(at("2026-02-01T00:00:00Z"), byId.getValue("m1").timestampEpochMillis)
            assertEquals(0, c.skippedWhileReading())
        }
    }

    @Test
    fun aHistoryRowTakesItsTitleFromTheLibraryEntryAndAnUnreadableOneIsCounted() {
        val rows =
            listOf(
                historyJson(),
                """{"manga":{"id":"x"},"chapter":{"id":"c"},"lastReadAt":"2026-02-01T00:00:00Z"}""",
                historyJson(id = "m9", at = "nope"),
            )
        val entry = entryJson().replace("Title m1", "Library Title")
        convertingRn(backupJson(entries = listOf(entry, """{"manga":{"id":"x"}}"""), history = rows)) { c ->
            assertEquals("Library Title", c.history.single().title)
            assertEquals(listOf("1 unreadable library entries", "2 unreadable history entries"), c.report.notes)
        }
    }

    private fun extensionsJson(): String =
        ""","extensions":{"repos":[{"url":"https://r.example/repo","name":"R"},{"url":"https://n.example"},{"name":"no url"}],""" +
            """"installed":[{"id":"a","repoURL":"https://r.example/repo"},{"id":"a","repoURL":"x"},{"id":"komga"},{"id":"other"}]}"""

    @Test
    fun theBundledKomgaIsRestoredOnlyWhenItWasUsed() {
        convertingRn(backupJson(entries = listOf(entryJson(sourceId = "komga")), extra = extensionsJson())) { c ->
            assertEquals(listOf("a", "komga"), c.extensionIds)
            assertEquals(
                listOf(
                    SavedRepo("https://r.example/repo", "R"),
                    SavedRepo("https://n.example", "https://n.example"),
                    SavedRepo("https://boundless.moe/repo", "boundless.moe"),
                ),
                c.repos,
            )
        }
        convertingRn(backupJson(entries = listOf(entryJson()), extra = extensionsJson())) { c ->
            assertEquals(listOf("a"), c.extensionIds)
            assertEquals(2, c.repos.size)
        }
    }

    @Test
    fun downloadsAreListedOnceAndTrackerLinksKeepOnlyKnownTrackers() {
        val extra =
            ""","downloads":[{"sourceId":"s","mangaId":"m","chapterId":"c","downloadedAt":"2026-01-02T03:04:05Z"},""" +
                """{"sourceId":"s","mangaId":"m","chapterId":"c"},{"sourceId":"s","mangaId":"m"}],""" +
                """"trackerLinks":[{"sourceId":"s","mangaId":"m","tracker":"anilist","trackerMediaId":123},""" +
                """{"sourceId":"s","mangaId":"m","tracker":"mal","trackerMediaId":"456"},""" +
                """{"sourceId":"s","mangaId":"m","tracker":"unknown","trackerMediaId":1},""" +
                """{"sourceId":"s","mangaId":"m","tracker":"kitsu","trackerMediaId":null}]"""
        convertingRn(backupJson(extra = extra)) { c ->
            val download = c.downloads.single()
            assertEquals("s", download.extensionId)
            assertEquals("c", download.chapterId)
            assertEquals(at("2026-01-02T03:04:05Z"), download.downloadedAtEpochMillis)
            assertEquals(listOf("anilist" to "123", "mal" to "456"), c.links.map { it.tracker to it.trackerMediaId })
        }
    }

    @Test
    fun theLibraryAndThemeSettingsMapToTheirFlutterNames() {
        val extra =
            ""","preferences":{"sortMode":"trackerMeanScore","sortAscending":true,"displayMode":"list",""" +
                """"gridDensity":"large","showNewChaptersBadge":false},""" +
                """"settings":{"theme":{"appearance":"dark","accentId":"rose"}}"""
        convertingRn(backupJson(extra = extra)) { c ->
            val library = c.stores.getValue("library_preferences_store_v1")
            assertEquals("trackerScore", library.text("sortBy"))
            assertFalse(library.getValue("descending").jsonPrimitive.boolean)
            assertEquals("list", library.text("displayMode"))
            assertEquals("large", library.text("gridDensity"))
            assertFalse(library.getValue("showNewChaptersBadge").jsonPrimitive.boolean)
            assertTrue(library.getValue("showContentRatingBadge").jsonPrimitive.boolean)
            val theme = c.stores.getValue("app_theme_store_v1")
            assertEquals("dark", theme.text("appearanceMode"))
            assertEquals("rose", theme.text("accentId"))
            assertEquals("boundless", theme.text("iconVariantId"))
        }
    }

    @Test
    fun theReadingSettingsMapComicsAndNovels() {
        val extra =
            ""","settings":{"readingPreferences":{"fontFamily":"literata","fontScale":1.25,"pagedTapZoneLayout":"kindle",""" +
                """"chapterListOrder":"oldest",""" +
                """"pagedCropBorders":true,"comic":{"defaultMode":"pagedRTL","defaultRotation":"lockedPortrait",""" +
                """"doubleTapAnimationSpeed":"off",""" +
                """"dimmerColor":"#ff9500","verticalNavigatorModes":["longStrip","bogus"],"prefetchDepth":"deep"},""" +
                """"novel":{"defaultRotation":"landscape"}}}"""
        convertingRn(backupJson(extra = extra)) { c ->
            val reading = c.stores.getValue("reading_preferences_store_v1")
            val comics = reading.getValue("comics").jsonObject
            assertEquals("pagedRtl", comics.text("readingMode"))
            assertEquals("portrait", comics.text("rotationLock"))
            assertEquals("none", comics.text("doubleTapAnimationSpeed"))
            assertEquals("warm", comics.text("dimmerColor"))
            assertEquals("kindleInspired", comics.text("tapZones"))
            assertEquals("oldestFirst", comics.text("chapterOrder"))
            assertEquals("deep", comics.text("cacheAhead"))
            assertTrue(comics.getValue("cropBorders").jsonPrimitive.boolean)
            assertFalse(comics.getValue("autoDetectCropAmount").jsonPrimitive.boolean)
            assertEquals("autoScrollButton", comics.text("bottomBarCenterSlot"))
            assertEquals(JsonArray(listOf(JsonPrimitive("longStrip"))), comics.getValue("verticalNavigatorModes"))
            val novels = reading.getValue("novels").jsonObject
            assertEquals("serif", novels.text("font"))
            assertEquals(
                125.0,
                novels
                    .getValue("fontSize")
                    .jsonPrimitive.content
                    .toDouble(),
            )
            assertEquals("landscape", novels.text("rotationLock"))
        }
    }

    @Test
    fun theContentSettingsMapRatingsAndGenres() {
        val extra =
            ""","settings":{"contentSettings":{"ratingRules":{"library.adult":"hide","discover.mature":"blur",""" +
                """"library.weird":"hide","bad":"show","library.unknown":"nope"},""" +
                """"genreRules":{"Ecchi":"blur","Gore":"nope"},"showAdultSources":true}}"""
        convertingRn(backupJson(extra = extra)) { c ->
            val content = c.stores.getValue("content_settings_store_v1")
            assertEquals(
                mapOf("restricted" to "hide"),
                content.getValue("libraryRatingActions").jsonObject.mapValues {
                    it.value.jsonPrimitive.content
                },
            )
            assertEquals(
                mapOf("mature" to "blur"),
                content.getValue("browseRatingActions").jsonObject.mapValues { it.value.jsonPrimitive.content },
            )
            val rules = content.getValue("genreRules").jsonArray.map { it.jsonObject.text("genre") to it.jsonObject.text("action") }
            assertEquals(listOf("Ecchi" to "blur"), rules)
            assertTrue(content.getValue("showAdultSources").jsonPrimitive.boolean)
            assertFalse(content.getValue("unrestrictedUnlocked").jsonPrimitive.boolean)
        }
    }

    @Test
    fun theLockSwapsRnsTwoSpecialGraceValues() {
        fun grace(minutes: Int?): String? {
            val value = minutes?.toString() ?: "null"
            var found: String? = null
            convertingRn(
                backupJson(
                    extra =
                        ""","settings":{"appLock":{"isEnabled":true,"useBiometrics":false,"gracePeriodMinutes":$value,""" +
                            """"lockedOutUntil":1234}}""",
                ),
            ) { c ->
                val lock = c.stores.getValue("app_lock_store_v1")
                assertTrue(lock.getValue("isEnabled").jsonPrimitive.boolean)
                assertFalse(lock.getValue("useFaceOrTouchId").jsonPrimitive.boolean)
                assertEquals("1234", lock.text("lockedUntilMillis"))
                found = lock.text("graceMinutes")
            }
            return found
        }
        assertEquals("-1", grace(0))
        assertEquals("0", grace(-1))
        assertEquals("5", grace(5))
        assertEquals("-1", grace(null))
    }

    @Test
    fun theParentalDownloadAndUpdateSettingsMapAndNoteWhatHasNoHome() {
        val extra =
            ""","settings":{"parentalControls":{"isReadingHoursEnabled":true,"blockedGenreKeywords":["gore",1]},""" +
                """"downloadPreferences":{"autoDownloadAheadCount":9,"autoDownloadNewChapters":true,"autoDownloadCategoryIds":[1]},""" +
                """"libraryUpdate":{"autoCheckEnabled":true,"autoCheckIntervalHours":6,"skipNeverReadManga":true,""" +
                """"excludedUpdateCategoryIds":[2]}}"""
        convertingRn(backupJson(extra = extra)) { c ->
            val parental = c.stores.getValue("parental_controls_store_v1")
            assertTrue(parental.getValue("isReadingHoursEnabled").jsonPrimitive.boolean)
            assertEquals(JsonArray(listOf(JsonPrimitive("gore"))), parental.getValue("blockedGenreKeywords"))
            assertEquals("960", parental.text("readingHoursStartMinute"))
            val downloads = c.stores.getValue("download_preferences_store_v1")
            assertEquals("5", downloads.text("downloadAhead"))
            assertTrue(downloads.getValue("autoDownloadNewChapters").jsonPrimitive.boolean)
            val updates = c.stores.getValue("library_update_preferences_store_v1")
            assertEquals("6", updates.text("checkIntervalHours"))
            assertTrue(updates.getValue("skipUnreadTitles").jsonPrimitive.boolean)
            assertEquals(listOf("auto download category filter", "update check category exclusions"), c.report.notes)
        }
    }

    @Test
    fun aFileWithNoSettingsWritesNoStoresAndNotesWhatItDrops() {
        val extra = ""","notes":[{},{}],"customCovers":{"a":"b"},"settings":{"syncPreferences":{},"streak":{}}"""
        convertingRn(backupJson(extra = extra)) { c ->
            assertTrue(c.stores.isEmpty())
            assertEquals(
                listOf("2 notes", "1 custom covers from the backup file", "Account Sync toggles", "streak counter"),
                c.report.notes,
            )
        }
    }

    @Test
    fun anIcloudSnapshotIsReadLikeABackup() {
        val snapshot =
            """{"version":1,"updatedAt":"2026-03-01T00:00:00Z","library":[{"sourceId":"s","mangaId":"m","title":"T",""" +
                """"coverUrl":"https://c/x.jpg","tags":["A"],""" +
                """"status":"Ongoing","medium":"comic","contentRating":"adult","addedAt":"2026-01-01T00:00:00Z",""" +
                """"knownChapterIds":["1","2"],"newChapterCount":2}],""" +
                """"progress":[{"sourceId":"s","mangaId":"m","chapterId":"1","completed":true}],"categories":[{"id":1,""" +
                """"name":"Fav","sortOrder":0}],""" +
                """"mangaCategoryIds":{"s|m":[1]}}"""
        assertTrue(claims(snapshot))
        convertingRn(snapshot) { c ->
            assertEquals(at("2026-03-01T00:00:00Z"), c.header.exportedAtEpochMillis)
            val item = c.library.single()
            assertEquals(SeriesRef("s", "m"), item.series)
            assertEquals("T", item.title)
            assertEquals("https://c/x.jpg", item.coverUrl)
            assertEquals(listOf("A"), item.genres)
            assertEquals(ContentRating.Restricted, item.contentRating)
            assertEquals(2, item.knownChapterCount)
            assertEquals(2, item.newChapterCount)
            assertEquals(setOf("rn-1"), item.categoryIds)
            assertEquals(listOf("1"), c.readMarks.single().chapterIds)
            assertEquals(listOf("Fav"), c.categories.map { it.category.name })
        }
    }

    @Test
    fun theProbeSeparatesBoundless2FromOtherJsonFiles() {
        assertTrue(claims("""{"version": 3, "library": {"entries": []}}"""))
        assertTrue(claims("""{"version": 1, "settings": {}}"""))
        assertTrue(claims("""{"version": 2, "extensions": {}}"""))
        assertTrue(claims("""{"version": 3, "history": [{"manga": {"id": "x"}}]}"""))
        assertFalse(claims("""{"version": 4, "library": {}}"""))
        assertFalse(claims("""{"version": 3, "stores": {}, "library": {}}"""))
        assertFalse(claims("""{"version": 3, "extensionIds": [], "library": {}}"""))
        assertFalse(claims("""{"version": 3, "library": []}"""))
        assertFalse(claims("""{"version": 1, "exportedAt": "2026-03-01T00:00:00Z", "library": [{"sourceId": "s"}]}"""))
        assertTrue(claims("""{"version": 1, "mangaCategoryIds": {}}"""))
        assertTrue(claims("""{"version": 1, "progress": []}"""))
        assertTrue(claims("""{"version": 1, "library": [{"sourceId": "s"}]}"""))
        assertFalse(claims("""{"version": 1, "library": [{"extensionId": "s"}]}"""))
        assertFalse(RnImporter().claims(ImportProbe(ImportContainerKind.Zip)))
        assertFalse(RnImporter().claims(ImportProbe(ImportContainerKind.Protobuf)))
        assertEquals(BackupOrigin.Boundless2, RnImporter().origin)
    }

    @Test
    fun textThatIsNotAnObjectOrNotJsonIsNotABackup() {
        for (text in listOf("[1, 2]", """{"version": """, "plain text")) {
            convertingRn(text) { c ->
                assertEquals(AppError.InvalidInput(RnMessages.NOT_A_BACKUP), assertIs<Outcome.Failure>(c.outcome).error)
                assertTrue(c.leftOver.isEmpty(), "left ${c.leftOver}")
            }
        }
    }

    @Test
    fun aFileOverTheSizeCapIsTooLarge() {
        convertingRn(backupJson(entries = listOf(entryJson())), maxBytes = 20) { c ->
            assertEquals(AppError.InvalidInput(ContainerErrors.TOO_LARGE), assertIs<Outcome.Failure>(c.outcome).error)
        }
    }

    @Test
    fun theSameFileConvertsToTheSameRecordsEveryTime() {
        val json = backupJson(entries = listOf(entryJson()), history = listOf(historyJson()), extra = ""","settings":{"theme":{}}""")
        var first: List<Any> = emptyList()
        convertingRn(json) { c -> first = listOf(c.library, c.categories, c.history, c.readMarks, c.stores, c.fileNotes) }
        convertingRn(json) { c -> assertEquals(first, listOf(c.library, c.categories, c.history, c.readMarks, c.stores, c.fileNotes)) }
    }
}
