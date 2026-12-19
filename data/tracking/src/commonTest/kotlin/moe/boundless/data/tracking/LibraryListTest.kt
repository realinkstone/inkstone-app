package moe.boundless.data.tracking

import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.tracking.LocalTrackStatus
import moe.boundless.core.model.tracking.TrackerId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Each tracker's read of the reader's whole list: the titles with their other names, status, progress and score, and the next page. */
class LibraryListTest {
    @Test
    fun `AniList lists the entries of a chunk and asks for the next one`() =
        runTest {
            val http =
                scripted(
                    200 to
                        """{"data":{"MediaListCollection":{"hasNextChunk":true,"lists":[{"entries":[
                        {"id":5,"status":"CURRENT","progress":12,"scoreRaw":80,"media":{"id":30,"format":"MANGA","chapters":200,
                        "coverImage":{"large":"https://c/1.jpg"},"title":{"userPreferred":"Shingeki no Kyojin","english":"Attack on Titan","romaji":"Shingeki no Kyojin","native":"進撃の巨人"},"synonyms":["AoT"]}}]}]}}}""",
                )

            val page = AniListTracker(http, AGENT, CountingRandom()).listLibrary("tok", "77", null).value()

            val item = page.items.single()
            assertEquals("30", item.remoteId)
            assertEquals("5", item.entryId)
            assertEquals(LocalTrackStatus.Reading, item.status)
            assertEquals(12, item.progress)
            assertEquals(200, item.totalChapters)
            assertEquals(80, item.score)
            assertEquals(listOf("Attack on Titan", "進撃の巨人", "AoT"), item.altTitles)
            assertEquals("2", page.next)
            assertTrue(
                http.requests
                    .single()
                    .body!!
                    .contains("\"chunk\":1"),
            )
        }

    @Test
    fun `AniList ends the list when there is no next chunk`() =
        runTest {
            val http = scripted(200 to """{"data":{"MediaListCollection":{"hasNextChunk":false,"lists":[]}}}""")

            assertNull(AniListTracker(http, AGENT, CountingRandom()).listLibrary("tok", "77", "3").value().next)
        }

    @Test
    fun `MyAnimeList lists with the nsfw switch and reads rereading from the flag`() =
        runTest {
            val http =
                scripted(
                    200 to
                        """{"data":[{"node":{"id":2,"title":"Berserk","main_picture":{"large":"https://m/2.jpg"},"num_chapters":0,"media_type":"manga",
                        "alternative_titles":{"synonyms":["Berserk!"],"en":"Berserk","ja":"ベルセルク"}},
                        "list_status":{"status":"reading","score":9,"num_chapters_read":40,"is_rereading":true}}],
                        "paging":{"next":"https://api.myanimelist.net/v2/users/@me/mangalist?offset=100"}}""",
                )

            val page = MalTracker(http, AGENT, CountingRandom()).listLibrary("tok", "u", null).value()

            val item = page.items.single()
            assertEquals(LocalTrackStatus.Repeating, item.status)
            assertEquals(40, item.progress)
            assertNull(item.totalChapters)
            assertEquals(9, item.score)
            assertEquals(listOf("ベルセルク", "Berserk!"), item.altTitles)
            assertEquals("100", page.next)
            assertTrue(
                http.requests
                    .single()
                    .url
                    .contains("nsfw=true"),
            )
        }

    @Test
    fun `Kitsu lists entries and follows the end cursor`() =
        runTest {
            val http =
                scripted(
                    200 to
                        """{"data":{"currentAccount":{"profile":{"library":{"all":{"nodes":[
                        {"id":"9","status":"COMPLETED","progress":50,"rating":16,"media":{"id":"44","titles":{"canonical":"Vagabond"},
                        "posterImage":{"original":{"url":"https://k/v.jpg"}},"chapterCount":327,"subtype":"MANGA"}}],
                        "pageInfo":{"hasNextPage":true,"endCursor":"abc"}}}}}}}""",
                )

            val page = KitsuTracker(http, AGENT).listLibrary("tok", "1", null).value()

            val item = page.items.single()
            assertEquals("44", item.remoteId)
            assertEquals("Vagabond", item.title)
            assertEquals(LocalTrackStatus.Completed, item.status)
            assertEquals(16, item.score)
            assertEquals(327, item.totalChapters)
            assertEquals("abc", page.next)
        }

    @Test
    fun `Shikimori lists a page and stops at a short one`() =
        runTest {
            val http =
                scripted(
                    200 to
                        """[{"id":7,"score":8,"status":"completed","chapters":100,"target_id":11,"manga":{"id":11,"name":"Monster","russian":"Монстр",
                        "image":{"original":"/system/mangas/original/11.jpg"},"chapters":162,"kind":"manga"}}]""",
                )

            val page = ShikimoriTracker(http, AGENT, CountingRandom()).listLibrary("tok", "55", null).value()

            val item = page.items.single()
            assertEquals("11", item.remoteId)
            assertEquals(listOf("Монстр"), item.altTitles)
            assertEquals("https://shikimori.io/system/mangas/original/11.jpg", item.coverUrl)
            assertEquals(LocalTrackStatus.Completed, item.status)
            assertNull(page.next)
            assertTrue(
                http.requests
                    .single()
                    .url
                    .contains("/users/55/manga_rates"),
            )
        }

    @Test
    fun `Bangumi asks who the reader is then lists the book collections`() =
        runTest {
            val http =
                scripted(
                    200 to """{"id":9,"username":"sai"}""",
                    200 to
                        """{"total":120,"limit":50,"offset":0,"data":[{"subject_id":300,"type":3,"ep_status":14,"rate":8,
                        "subject":{"id":300,"name":"3月のライオン","name_cn":"三月的狮子","eps":0,"images":{"large":"https://b/3.jpg"},"platform":"漫画"}}]}""",
                )

            val page = BangumiTracker(http, AGENT, CountingRandom()).listLibrary("tok", "9", null).value()

            val item = page.items.single()
            assertEquals("三月的狮子", item.title)
            assertEquals(listOf("3月のライオン"), item.altTitles)
            assertEquals(LocalTrackStatus.Reading, item.status)
            assertEquals(14, item.progress)
            assertEquals("sai|50", page.next)
            assertTrue(http.requests[1].url.contains("/v0/users/sai/collections?subject_type=1&limit=50&offset=0"))
        }

    @Test
    fun `MangaUpdates walks its five lists in turn`() =
        runTest {
            val http =
                scripted(
                    200 to
                        """{"total_hits":1,"page":1,"per_page":100,"results":[{"record":{"series":{"id":123,"title":"Nano Machine"},"list_id":0,
                        "status":{"chapter":88}},"metadata":{"series":{"image":{"url":{"original":"https://mu/n.jpg"}},"type":"Manhwa"},"user_rating":8.5}}]}""",
                )

            val page = MangaUpdatesTracker(http, AGENT).listLibrary("tok", "1", "0:1").value()

            val item = page.items.single()
            assertEquals("123", item.remoteId)
            assertEquals("0:123", item.entryId)
            assertEquals(LocalTrackStatus.Reading, item.status)
            assertEquals(88, item.progress)
            assertEquals(9, item.score)
            assertEquals("1:1", page.next)
            assertTrue(
                http.requests
                    .single()
                    .url
                    .endsWith("/lists/0/search"),
            )
        }

    @Test
    fun `MangaUpdates ends after the last list`() =
        runTest {
            val http = scripted(200 to """{"total_hits":0,"page":1,"per_page":100,"results":[]}""")

            assertNull(MangaUpdatesTracker(http, AGENT).listLibrary("tok", "1", "4:1").value().next)
        }

    @Test
    fun `MangaBaka lists entries with their series and refuses a page with no titles`() =
        runTest {
            val titled =
                scripted(
                    200 to
                        """{"status":200,"pagination":{"count":1,"page":1,"limit":100,"next":null},"data":[{"state":"reading","progress_chapter":30,"rating":70,
                        "series":{"id":12,"title":"Dandadan","type":"manga","total_chapters":200}}]}""",
                )
            val page = MangaBakaTracker(titled, AGENT, CountingRandom()).listLibrary("tok", "u", null).value()
            assertEquals("Dandadan", page.items.single().title)
            assertEquals(LocalTrackStatus.Reading, page.items.single().status)
            assertEquals(30, page.items.single().progress)
            assertNull(page.next)

            val bare = scripted(200 to """{"status":200,"pagination":{"next":null},"data":[{"state":"reading","series_id":12}]}""")
            MangaBakaTracker(bare, AGENT, CountingRandom()).listLibrary("tok", "u", null).error()
        }

    @Test
    fun `Hardcover lists books by the reader`() =
        runTest {
            val http =
                scripted(
                    200 to
                        """{"data":{"user_books":[{"id":5,"status_id":2,"rating":4.5,"book":{"id":77,"title":"Mushoku Tensei","image":{"url":"https://h/m.jpg"}}}]}}""",
                )

            val page = HardcoverTracker(http, AGENT, CountingRandom()).listLibrary("tok", "9", null).value()

            val item = page.items.single()
            assertEquals("77", item.remoteId)
            assertEquals("5", item.entryId)
            assertEquals(LocalTrackStatus.Reading, item.status)
            assertEquals(9, item.score)
            assertNull(page.next)
        }

    @Test
    fun `every tracker with a list says so and TrackerId is covered`() {
        val adapters: List<TrackerAdapter> =
            listOf(
                AniListTracker(scripted(200 to "{}"), AGENT, CountingRandom()),
                MalTracker(scripted(200 to "{}"), AGENT, CountingRandom()),
                KitsuTracker(scripted(200 to "{}"), AGENT),
                ShikimoriTracker(scripted(200 to "{}"), AGENT, CountingRandom()),
                BangumiTracker(scripted(200 to "{}"), AGENT, CountingRandom()),
                MangaUpdatesTracker(scripted(200 to "{}"), AGENT),
                MangaBakaTracker(scripted(200 to "{}"), AGENT, CountingRandom()),
                HardcoverTracker(scripted(200 to "{}"), AGENT, CountingRandom()),
            )
        assertEquals(TrackerId.entries.toSet(), adapters.map { it.id }.toSet())
        assertTrue(adapters.all { it.hasLibraryList })
    }
}
