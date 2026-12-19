package moe.boundless.data.backup.importers.mihon

import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.backup.TrackerNames
import moe.boundless.data.backup.format.at
import moe.boundless.data.backup.importers.proto.TestProtoWriter
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The Dart `mihon_backup_converter_test`, behavior for behavior, over the file the converter writes. */
class MihonConverterTest {
    private val asura = "mihon-$ASURA"

    private fun series(
        mangaId: String,
        sourceId: String = asura,
    ) = SeriesRef(sourceId, mangaId)

    @Test
    fun filesAFavoriteUnderAMihonSourceIdNamedByTheSourceList() {
        val bytes =
            backupBytes(
                sources = listOf(sourceMessage("Asura Scans", ASURA)),
                manga =
                    listOf(
                        mangaMessage(
                            source = ASURA,
                            url = "/series/roleplayer",
                            title = " Roleplayer ",
                            status = 1,
                            cover = "https://cdn.example/c.webp",
                            genres = listOf("Action", "Fantasy"),
                            dateAdded = 1784069183627L,
                            chapters =
                                listOf(
                                    chapterMessage("/series/roleplayer/chapter/1", number = 1f),
                                    chapterMessage("/series/roleplayer/chapter/2", number = 2f),
                                ),
                        ),
                    ),
            )
        converting(bytes) { c ->
            assertEquals("Mihon", c.header.importSource)
            assertEquals(CONVERTED_AT, c.header.exportedAtEpochMillis)
            val item = c.library.single()
            assertEquals(series("/series/roleplayer"), item.series)
            assertEquals("Asura Scans", item.sourceLabel)
            assertEquals("Roleplayer", item.title)
            assertEquals("https://cdn.example/c.webp", item.coverUrl)
            assertEquals(listOf("Action", "Fantasy"), item.genres)
            assertEquals("Ongoing", item.status)
            assertEquals(2, item.knownChapterCount)
            assertEquals(0, item.newChapterCount)
            assertEquals(at("2026-07-14T22:46:23.627Z"), item.addedAtEpochMillis)
            assertEquals(item.addedAtEpochMillis, item.updatedAtEpochMillis)
            assertTrue(item.categoryIds.isEmpty())
            assertEquals(0, c.skippedWhileReading())
        }
    }

    @Test
    fun aMangaWithNoFavoriteFieldIsInTheLibraryAndOneThatSaysFalseIsNot() {
        val bytes =
            backupBytes(
                manga =
                    listOf(
                        mangaMessage(source = ASURA, url = "/a", title = "In Library"),
                        mangaMessage(
                            source = ASURA,
                            url = "/b",
                            title = "Not In Library",
                            favorite = false,
                            chapters = listOf(chapterMessage("/b/1", read = true, number = 1f)),
                            history = listOf(historyMessage("/b/1", 1784102719368L, 1000)),
                        ),
                    ),
            )
        converting(bytes) { c ->
            assertEquals(listOf("In Library"), c.library.map { it.title })
            // What the other title keeps is its history and read chapters.
            assertEquals("Not In Library", c.history.single().title)
            assertEquals(listOf(series("/b")), c.readMarks.map { it.series })
        }
    }

    @Test
    fun skipsTheLocalSourceAndAMangaWithNoUrlOrTitleAndSaysSo() {
        val bytes =
            backupBytes(
                manga =
                    listOf(
                        mangaMessage(source = 0, url = "folder", title = "Local Thing"),
                        mangaMessage(source = ASURA, url = "/x"),
                        mangaMessage(source = ASURA, url = "/ok", title = "Fine"),
                    ),
            )
        converting(bytes) { c ->
            assertEquals("Fine", c.library.single().title)
            assertTrue(c.report.notes.containsAll(listOf("1 titles from Mihon's Local source", "1 unreadable entries")))
        }
    }

    @Test
    fun mapsMihonStatusesToTheNamesThisAppParses() {
        fun statusOf(status: Int): String? {
            var found: String? = null
            converting(backupBytes(manga = listOf(mangaMessage(source = ASURA, url = "/s", title = "S", status = status)))) { c ->
                found = c.library.single().status
            }
            return found
        }
        assertEquals("Ongoing", statusOf(1))
        assertEquals("Completed", statusOf(2))
        assertEquals("Completed", statusOf(4))
        assertEquals("Cancelled", statusOf(5))
        assertEquals("Hiatus", statusOf(6))
        assertNull(statusOf(0))
        assertNull(statusOf(3))
    }

    @Test
    fun dropsACoverThatIsNotAnAbsoluteHttpUrl() {
        val bytes = backupBytes(manga = listOf(mangaMessage(source = ASURA, url = "/c", title = "C", cover = "/covers/c.png")))
        converting(bytes) { c -> assertNull(c.library.single().coverUrl) }
    }

    @Test
    fun filesATitleUnderTheCategoriesItsOrderNumbersNameInCategoryOrder() {
        val bytes =
            backupBytes(
                categories = listOf(categoryMessage("Second", 5), categoryMessage("First", 2), categoryMessage("  ", 9)),
                manga =
                    listOf(
                        mangaMessage(source = ASURA, url = "/a", title = "A", categories = listOf(5L, 2L)),
                        mangaMessage(source = ASURA, url = "/b", title = "B", categories = listOf(7L)),
                    ),
            )
        converting(bytes) { c ->
            assertEquals(listOf("First", "Second"), c.categories.map { it.category.name })
            assertEquals(listOf(0, 1), c.categories.map { it.category.sortOrder })
            val byName = c.categories.associate { it.category.name to it.category.id }
            assertEquals(listOf(byName.getValue("Second"), byName.getValue("First")), c.library[0].categoryIds.toList())
            assertTrue(c.library[1].categoryIds.isEmpty())
            assertEquals(0, c.skippedWhileReading())
        }
    }

    @Test
    fun shelvesGetIdsOfTheirOwnInCategoryOrder() {
        val bytes = backupBytes(categories = listOf(categoryMessage("B", 1), categoryMessage("A", 0)))
        converting(bytes) { c ->
            assertEquals(listOf("mihon-category-0", "mihon-category-1"), c.categories.map { it.category.id })
            assertEquals(listOf("A", "B"), c.categories.map { it.category.name })
            assertTrue(c.categories.none { it.deleted })
        }
    }

    @Test
    fun twoCategoriesWithTheSameOrderKeepTheFirstOneAsTheTarget() {
        val bytes =
            backupBytes(
                categories = listOf(categoryMessage("One", 3), categoryMessage("Two", 3)),
                manga = listOf(mangaMessage(source = ASURA, url = "/a", title = "A", categories = listOf(3L))),
            )
        converting(bytes) { c ->
            assertEquals(2, c.categories.size)
            assertEquals(
                listOf("mihon-category-0"),
                c.library
                    .single()
                    .categoryIds
                    .toList(),
            )
        }
    }

    @Test
    fun readsCategoryNumbersAWriterPackedIntoOneField() {
        val manga =
            TestProtoWriter()
                .varint(1, ASURA)
                .string(2, "/p")
                .string(3, "Packed")
                .packedVarints(17, listOf(3L, 4L))
        val bytes = backupBytes(categories = listOf(categoryMessage("Three", 3), categoryMessage("Four", 4)), manga = listOf(manga))
        converting(bytes) { c ->
            assertEquals(
                2,
                c.library
                    .single()
                    .categoryIds.size,
            )
        }
    }

    @Test
    fun keepsReadChaptersByIdAndByChapterNumberAndCountsTheOnesWithNoNumber() {
        val bytes =
            backupBytes(
                manga =
                    listOf(
                        mangaMessage(
                            source = ASURA,
                            url = "/m",
                            title = "M",
                            chapters =
                                listOf(
                                    chapterMessage("/m/1", read = true, number = 1f),
                                    chapterMessage("/m/12.1", read = true, number = 12.1f),
                                    chapterMessage("/m/extra", read = true, number = -1f),
                                    chapterMessage("/m/2", number = 2f),
                                    chapterMessage("/m/3", number = 3f, lastPage = 4),
                                    chapterMessage("/m/4", number = 4f, bookmark = true),
                                ),
                        ),
                    ),
            )
        converting(bytes) { c ->
            val marks = c.readMarks.single()
            assertEquals(series("/m"), marks.series)
            assertEquals(listOf("/m/1", "/m/12.1", "/m/extra"), marks.chapterIds)
            assertEquals(listOf(1000L, 12100L), c.readNumbers.single().numberKeys)
            assertTrue(
                c.report.notes.containsAll(
                    listOf(
                        "1 read chapters with no chapter number, which Library Migration cannot carry over",
                        "1 page positions in unfinished chapters",
                        "1 bookmarked chapters",
                    ),
                ),
            )
        }
    }

    @Test
    fun turnsHistoryRowsIntoHistoryEntriesWithTheChapterNameReadStateAndReadingTime() {
        val bytes =
            backupBytes(
                sources = listOf(sourceMessage("MangaDex", MANGADEX)),
                manga =
                    listOf(
                        mangaMessage(
                            source = MANGADEX,
                            url = "/title/abc",
                            title = "Title",
                            cover = "https://cdn.example/t.jpg",
                            chapters =
                                listOf(
                                    chapterMessage("/chapter/1", name = "Vol.1 Ch.1 - Start", read = true, number = 1f),
                                    chapterMessage("/chapter/2", name = "Ch.2", number = 2f),
                                ),
                            history =
                                listOf(
                                    historyMessage("/chapter/1", 1784102719368L, 191112),
                                    historyMessage("/chapter/2", 1784202719368L, 5000),
                                    historyMessage("/chapter/gone", 1784002719368L, 10),
                                ),
                        ),
                    ),
            )
        converting(bytes) { c ->
            val rows = c.history
            assertEquals(3, rows.size)
            val first = rows[0]
            assertEquals(series("/title/abc", "mihon-$MANGADEX"), first.series)
            assertEquals("MangaDex", first.sourceLabel)
            assertEquals("Title", first.title)
            assertEquals("Vol.1 Ch.1 - Start", first.chapterLabel)
            assertEquals("/chapter/1", first.chapterId)
            assertEquals(1.0, first.chapterNumber)
            assertEquals(1.0, first.progressFraction)
            assertEquals(191112L, first.timeReadMs)
            assertEquals(at("2026-07-15T08:05:19.368Z"), first.timestampEpochMillis)
            assertEquals(first.timestampEpochMillis, first.updatedAtEpochMillis)
            assertFalse(first.isNovel)
            assertEquals(0, first.chapterIndex)
            assertEquals("https://cdn.example/t.jpg", first.coverUrl)
            assertEquals(0.0, rows[1].progressFraction)
            // A chapter the backup no longer lists still keeps its row.
            assertEquals("Chapter", rows[2].chapterLabel)
            assertNull(rows[2].chapterNumber)
            assertEquals(0, c.skippedWhileReading())
        }
    }

    @Test
    fun foldsTheReadingTimeOfAClearedHistoryRowOntoTheTitlesNewestRowSoTheTotalSurvivesAndTheRowDoesNotReturn() {
        val bytes =
            backupBytes(
                manga =
                    listOf(
                        mangaMessage(
                            source = ASURA,
                            url = "/kept",
                            title = "Kept",
                            history =
                                listOf(
                                    historyMessage("/kept/1", 1000000000000L, 1000),
                                    historyMessage("/kept/2", 1000000500000L, 2000),
                                    historyMessage("/kept/cleared", 0, 4000),
                                ),
                        ),
                        mangaMessage(
                            source = ASURA,
                            url = "/orphan",
                            title = "Orphan",
                            history = listOf(historyMessage("/orphan/1", 0, 7200000)),
                        ),
                    ),
            )
        converting(bytes) { c ->
            val rows = c.history
            assertEquals(2, rows.size)
            assertEquals(1000L, rows.first { it.chapterId == "/kept/1" }.timeReadMs)
            assertEquals(6000L, rows.first { it.chapterId == "/kept/2" }.timeReadMs)
            assertTrue(c.report.notes.contains("2.0 hours of reading time on titles whose history was cleared"))
        }
    }

    @Test
    fun clearedTimeUnderAnHourIsSaidInMinutesAndUnderAMinuteIsNotSaidAtAll() {
        fun notesFor(orphanMs: Long): List<String> {
            var notes = emptyList<String>()
            val manga =
                mangaMessage(source = ASURA, url = "/o", title = "O", history = listOf(historyMessage("/o/1", 0, orphanMs)))
            converting(backupBytes(manga = listOf(manga))) { c -> notes = c.report.notes }
            return notes
        }
        assertEquals(listOf("2 minutes of reading time on titles whose history was cleared"), notesFor(90_000))
        assertEquals(listOf("1.5 hours of reading time on titles whose history was cleared"), notesFor(5_400_000))
        assertEquals(emptyList(), notesFor(59_999))
    }

    @Test
    fun aRowWithNoReadTimeAndNoNewestRowToCarryItIsCountedNotLost() {
        val manga =
            mangaMessage(
                source = ASURA,
                url = "/o",
                title = "O",
                history = listOf(historyMessage("/o/1", 0, 60_000), historyMessage("/o/2", 0, 120_000)),
            )
        converting(backupBytes(manga = listOf(manga))) { c ->
            assertTrue(c.history.isEmpty())
            assertEquals(listOf("3 minutes of reading time on titles whose history was cleared"), c.report.notes)
        }
    }

    @Test
    fun roundsAFloat32ChapterNumberToTheThousandthsItMeans() {
        val bytes =
            backupBytes(
                manga =
                    listOf(
                        mangaMessage(
                            source = ASURA,
                            url = "/f",
                            title = "F",
                            chapters = listOf(chapterMessage("/f/12.1", number = 12.1f, read = true)),
                            history = listOf(historyMessage("/f/12.1", 1784102719368L, 1)),
                        ),
                    ),
            )
        converting(bytes) { c ->
            assertEquals(12.1, c.history.single().chapterNumber)
            assertEquals(listOf(12100L), c.readNumbers.single().numberKeys)
        }
    }

    @Test
    fun mapsTrackerLinksForSupportedTrackersReadingEitherMediaIdFieldAndCountsTheRest() {
        val bytes =
            backupBytes(
                manga =
                    listOf(
                        mangaMessage(
                            source = ASURA,
                            url = "/t",
                            title = "T",
                            tracking =
                                listOf(
                                    trackMessage(2, mediaId = 105778),
                                    trackMessage(1, legacyMediaId = 9001),
                                    trackMessage(3, mediaId = 0),
                                    trackMessage(6, mediaId = 55),
                                    trackMessage(7, mediaId = 5509955396100L),
                                    trackMessage(2, mediaId = 105778),
                                ),
                        ),
                    ),
            )
        converting(bytes) { c ->
            assertEquals(
                listOf("anilist:105778", "mal:9001", "mangaupdates:5509955396100"),
                c.links.map { "${it.tracker}:${it.trackerMediaId}" },
            )
            assertEquals(series("/t"), c.links.first().series)
            assertTrue(c.report.notes.contains("1 links to trackers this app does not support"))
        }
    }

    @Test
    fun everyTrackerNameItWritesIsARealTrackerHere() {
        val bytes =
            backupBytes(
                manga =
                    listOf(
                        mangaMessage(
                            source = ASURA,
                            url = "/t",
                            title = "T",
                            tracking = listOf(1, 2, 3, 4, 5, 7).map { trackMessage(it, mediaId = it.toLong()) },
                        ),
                    ),
            )
        converting(bytes) { c ->
            assertEquals(6, c.links.size)
            assertTrue(c.links.all { TrackerNames.isKnown(it.tracker) })
        }
    }

    @Test
    fun theMediaIdOfFieldHundredWinsOverTheLegacyOneWhenItIsPresent() {
        val track = trackMessage(2, mediaId = 7, legacyMediaId = 99)
        converting(backupBytes(manga = listOf(mangaMessage(source = ASURA, url = "/t", title = "T", tracking = listOf(track))))) { c ->
            assertEquals("7", c.links.single().trackerMediaId)
        }
    }

    @Test
    fun notesTheExtensionReposAndPreferencesItDoesNotCarry() {
        val bytes =
            backupBytes(manga = listOf(mangaMessage(source = ASURA, url = "/a", title = "A")), repos = 2, prefs = 22, sourcePrefs = 2)
        converting(bytes) { c ->
            assertTrue(c.report.notes.containsAll(listOf("2 extension repos", "22 app preferences", "2 source preferences")))
            assertEquals(c.report.notes, c.fileNotes)
        }
    }

    @Test
    fun aBackupWithNothingToNoteCarriesNoImportNotes() {
        converting(backupBytes(manga = listOf(mangaMessage(source = ASURA, url = "/a", title = "A")))) { c ->
            assertTrue(c.report.notes.isEmpty())
            assertTrue(c.fileNotes.isEmpty())
        }
    }

    @Test
    fun oneMalformedNestedRowDoesNotLoseTheRestOfTheBackup() {
        val good = mangaMessage(source = ASURA, url = "/g", title = "Good")
        val bad =
            TestProtoWriter()
                .varint(1, ASURA)
                .string(2, "/bad")
                .string(3, "Bad")
                .bytes(16, byteArrayOf(-1, -1, -1))
        val bytes =
            TestProtoWriter()
                .message(1, bad)
                .bytes(1, byteArrayOf(-1, -1, -1))
                .message(1, good)
                .build()
        converting(bytes) { c ->
            assertEquals(listOf("Bad", "Good"), c.library.map { it.title })
            assertTrue(c.report.notes.contains("2 unreadable entries"))
            assertEquals(2, c.report.counters["unreadable"])
        }
    }

    @Test
    fun rejectsBytesThatAreNotAMihonBackup() {
        val notBackups =
            listOf(
                byteArrayOf(1, 2, 3, 4),
                ByteArray(0),
                // A well formed message with none of a backup's fields.
                TestProtoWriter()
                    .varint(7, 1)
                    .build(),
            )
        for (bytes in notBackups) {
            converting(bytes) { c ->
                val failure = assertIs<Outcome.Failure>(c.outcome)
                assertEquals(AppError.InvalidInput("That file is not a Mihon backup."), failure.error)
            }
        }
    }

    @Test
    fun aListedTwiceTitleIsOneLibraryRowWithItsCategoriesAndReadsJoined() {
        val bytes =
            backupBytes(
                sources = listOf(sourceMessage("Asura Scans", ASURA)),
                categories = listOf(categoryMessage("Reading", 0), categoryMessage("Favorites", 1)),
                manga =
                    listOf(
                        mangaMessage(
                            source = ASURA,
                            url = "/series/a",
                            title = "Alpha Story",
                            categories = listOf(0L),
                            dateAdded = 2000000000000L,
                            chapters = listOf(chapterMessage("/a/1", number = 1f, read = true), chapterMessage("/a/2", number = 2f)),
                        ),
                        mangaMessage(
                            source = ASURA,
                            url = "/series/a",
                            title = "Alpha Story",
                            categories = listOf(1L),
                            dateAdded = 1900000000000L,
                            chapters =
                                listOf(
                                    chapterMessage("/a/1", number = 1f, read = true),
                                    chapterMessage("/a/2", number = 2f, read = true),
                                    chapterMessage("/a/3", number = 3f),
                                ),
                        ),
                    ),
            )
        converting(bytes) { c ->
            val row = c.library.single()
            assertEquals(2, row.categoryIds.size)
            assertEquals(3, row.knownChapterCount)
            assertEquals(1900000000000L, row.addedAtEpochMillis)
            assertEquals(1900000000000L, row.updatedAtEpochMillis)
            assertEquals(listOf("/a/1", "/a/2"), c.readMarks.single().chapterIds)
            assertEquals(listOf(1000L, 2000L), c.readNumbers.single().numberKeys)
        }
    }

    @Test
    fun aListedTwiceTitleKeepsTheLargerChapterCountWhicheverComesFirst() {
        val big =
            mangaMessage(source = ASURA, url = "/a", title = "A", chapters = (1..5).map { chapterMessage("/a/$it", number = it.toFloat()) })
        val small =
            mangaMessage(source = ASURA, url = "/a", title = "A", chapters = (1..2).map { chapterMessage("/a/$it", number = it.toFloat()) })
        converting(backupBytes(manga = listOf(big, small))) { c -> assertEquals(5, c.library.single().knownChapterCount) }
        converting(backupBytes(manga = listOf(small, big))) { c -> assertEquals(5, c.library.single().knownChapterCount) }
    }

    @Test
    fun aListedTwiceTitleTakesTheDateFromTheListingThatHasOne() {
        val undated = mangaMessage(source = ASURA, url = "/a", title = "A")
        val dated = mangaMessage(source = ASURA, url = "/a", title = "A", dateAdded = 1900000000000L)
        converting(backupBytes(manga = listOf(undated, dated))) { c -> assertEquals(1900000000000L, c.library.single().addedAtEpochMillis) }
        converting(backupBytes(manga = listOf(dated, undated))) { c -> assertEquals(1900000000000L, c.library.single().addedAtEpochMillis) }
    }

    @Test
    fun aListedTwiceTitleKeepsATrackerLinkOnce() {
        val track = trackMessage(2, mediaId = 555)
        val manga = (0 until 2).map { mangaMessage(source = ASURA, url = "/series/a", title = "Alpha Story", tracking = listOf(track)) }
        converting(backupBytes(manga = manga)) { c -> assertEquals(1, c.links.size) }
    }

    @Test
    fun aTitleWithNoDateAddedIsDatedByTheConversion() {
        converting(backupBytes(manga = listOf(mangaMessage(source = ASURA, url = "/a", title = "A"))), now = 1_900_000_000_000L) { c ->
            val row = c.library.single()
            assertEquals(1_900_000_000_000L, row.addedAtEpochMillis)
            assertEquals(1_900_000_000_000L, row.updatedAtEpochMillis)
        }
    }

    @Test
    fun aDateAddedBeyondWhatAFileCanHoldIsNoDate() {
        val manga = mangaMessage(source = ASURA, url = "/a", title = "A", dateAdded = Long.MAX_VALUE)
        converting(backupBytes(manga = listOf(manga)), now = 1_900_000_000_000L) { c ->
            assertEquals(1_900_000_000_000L, c.library.single().addedAtEpochMillis)
        }
    }

    @Test
    fun aSourceTheListDoesNotNameIsLabelledMihonSource() {
        converting(backupBytes(manga = listOf(mangaMessage(source = ASURA, url = "/a", title = "A")))) { c ->
            assertEquals("Mihon source", c.library.single().sourceLabel)
        }
    }

    @Test
    fun theLastSourceNameForAnIdWins() {
        val bytes =
            backupBytes(
                sources = listOf(sourceMessage("Old", ASURA), sourceMessage("New", ASURA)),
                manga = listOf(mangaMessage(source = ASURA, url = "/a", title = "A")),
            )
        converting(bytes) { c -> assertEquals("New", c.library.single().sourceLabel) }
    }

    @Test
    fun aDoubledTitleIsFoldedBeforeItIsFiled() {
        converting(backupBytes(manga = listOf(mangaMessage(source = ASURA, url = "/a", title = "NarutoNaruto")))) { c ->
            assertEquals("Naruto", c.library.single().title)
        }
    }

    @Test
    fun anIdTheCloudCannotStoreBecomesAStableStandIn() {
        val chapter = chapterMessage("/a/\u0000x", read = true, number = 1f)
        val manga = mangaMessage(source = ASURA, url = "/a\u0000", title = "A", chapters = listOf(chapter))
        converting(backupBytes(manga = listOf(manga))) { c ->
            assertEquals(
                ForeignText.standIn("/a\u0000"),
                c.library
                    .single()
                    .series.mangaId,
            )
            assertEquals(listOf(ForeignText.standIn("/a/\u0000x")), c.readMarks.single().chapterIds)
        }
    }

    @Test
    fun aNanOrInfiniteChapterNumberIsNoNumber() {
        val chapters =
            listOf(
                chapterMessage("/n/1", read = true, number = Float.NaN),
                chapterMessage("/n/2", read = true, number = Float.POSITIVE_INFINITY),
                chapterMessage("/n/3", read = true, number = 3f),
            )
        converting(backupBytes(manga = listOf(mangaMessage(source = ASURA, url = "/n", title = "N", chapters = chapters)))) { c ->
            assertEquals(listOf(3000L), c.readNumbers.single().numberKeys)
            assertTrue(c.report.notes.any { it.startsWith("2 read chapters with no chapter number") })
        }
    }

    @Test
    fun aDamagedCategoryListLeavesTheTitleOutWholeAndCountsIt() {
        val damaged =
            TestProtoWriter()
                .varint(1, ASURA)
                .string(2, "/d")
                .string(3, "Damaged")
                .bytes(17, byteArrayOf(-128))
                .message(16, chapterMessage("/d/1", read = true, number = 1f))
        val fine = mangaMessage(source = ASURA, url = "/f", title = "Fine")
        converting(backupBytes(manga = listOf(damaged, fine))) { c ->
            assertEquals(listOf("Fine"), c.library.map { it.title })
            assertTrue(c.readMarks.isEmpty())
            assertTrue(c.report.notes.contains("1 unreadable entries"))
        }
    }

    @Test
    fun aDamagedCategoryListOnATitleOutsideTheLibraryIsNotLookedAt() {
        val outside =
            TestProtoWriter()
                .varint(1, ASURA)
                .string(2, "/o")
                .string(3, "Outside")
                .boolean(100, false)
                .bytes(17, byteArrayOf(-128))
                .message(16, chapterMessage("/o/1", read = true, number = 1f))
        converting(backupBytes(manga = listOf(outside))) { c ->
            assertEquals(listOf("/o/1"), c.readMarks.single().chapterIds)
            assertTrue(c.report.notes.isEmpty())
        }
    }

    @Test
    fun aLibraryOfOnlyHistoryAndNoCategoriesStillWritesEveryPart() {
        converting(backupBytes(sources = listOf(sourceMessage("Asura Scans", ASURA)))) { c ->
            assertTrue(c.library.isEmpty())
            assertTrue(c.categories.isEmpty())
            assertTrue(c.history.isEmpty())
            assertTrue(c.readMarks.isEmpty())
            assertTrue(c.readNumbers.isEmpty())
            assertTrue(c.links.isEmpty())
        }
    }

    @Test
    fun theConversionReportsItsCounts() {
        val manga =
            mangaMessage(
                source = ASURA,
                url = "/a",
                title = "A",
                history = listOf(historyMessage("/a/1", 1784102719368L, 5)),
            )
        converting(backupBytes(manga = listOf(manga, mangaMessage(source = ASURA, url = "/b", title = "B")))) { c ->
            assertEquals(2, c.report.counters["titles"])
            assertEquals(1, c.report.counters["history"])
        }
    }
}
