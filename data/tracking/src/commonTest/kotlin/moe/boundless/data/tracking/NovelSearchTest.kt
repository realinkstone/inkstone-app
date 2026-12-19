package moe.boundless.data.tracking

import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.tracking.TrackFormats
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Novels are found and told apart from comics at every tracker, so a novel title can be linked. */
class NovelSearchTest {
    @Test
    fun `AniList no longer hides novels and says which result is one`() =
        runTest {
            val http =
                scripted(
                    200 to
                        """{"data":{"Page":{"media":[
                        {"id":1,"format":"MANGA","title":{"userPreferred":"Overlord"},"chapters":83},
                        {"id":2,"format":"NOVEL","title":{"userPreferred":"Overlord"},"chapters":null}]}}}""",
                )
            val results = AniListTracker(http, AGENT, CountingRandom()).search("tok", "overlord").value()
            assertEquals(listOf("Manga", "Novel"), results.map { it.format })
            val query = http.requests.single().body!!
            assertFalse("NOVEL" in query, "the query asks for every kind")
            assertTrue("format" in query)
        }

    @Test
    fun `MyAnimeList asks for the media type and reads light novels`() =
        runTest {
            val http =
                scripted(
                    200 to
                        """{"data":[{"node":{"id":9,"title":"Re:Zero","media_type":"light_novel"}},
                        {"node":{"id":10,"title":"Re:Zero","media_type":"manga","num_chapters":80,"mean":8.1}},
                        {"node":{"id":11,"title":"Odd","media_type":"unknown"}}]}""",
                )
            val results = MalTracker(http, AGENT, CountingRandom()).search("tok", "re zero").value()
            assertEquals(listOf("Light Novel", "Manga", null), results.map { it.format })
            assertTrue("media_type" in http.requests.single().url)
            assertEquals(listOf(true, false, false), results.map { TrackFormats.isNovel(it.format) })
        }

    @Test
    fun `Kitsu asks for the subtype and reads novels`() =
        runTest {
            val http =
                scripted(
                    200 to
                        """{"data":{"searchMangaByTitle":{"nodes":[
                        {"id":"26852","subtype":"NOVEL","titles":{"canonical":"Overlord"},"chapterCount":null},
                        {"id":"26616","subtype":"MANGA","titles":{"canonical":"Overlord"},"chapterCount":83}]}}}""",
                )
            val results = KitsuTracker(http, AGENT).search("tok", "overlord").value()
            assertEquals(listOf("Novel", "Manga"), results.map { it.format })
            assertTrue("subtype" in http.requests.single().body!!)
        }

    @Test
    fun `MangaUpdates reads the series type`() =
        runTest {
            val http =
                scripted(
                    200 to
                        """{"results":[
                        {"record":{"series_id":1,"title":"Overlord","type":"Manga"}},
                        {"record":{"series_id":2,"title":"Overlord (Novel)","type":"Novel"}}]}""",
                )
            val results = MangaUpdatesTracker(http, AGENT).search("tok", "overlord").value()
            assertEquals(listOf("Manga", "Novel"), results.map { it.format })
        }

    @Test
    fun `Bangumi searches with a POST and reads the platform of each book`() =
        runTest {
            val http =
                scripted(
                    200 to
                        """{"data":[
                        {"id":101929,"platform":"小说","name":"オーバーロード","name_cn":"OVERLORD","eps":0,"rating":{"score":7.9},
                         "images":{"large":"https://lain.bgm.tv/l.jpg"}},
                        {"id":55,"platform":"漫画","name":"オーバーロード","name_cn":"","eps":3}],"total":2,"limit":20,"offset":0}""",
                )
            val results = BangumiTracker(http, AGENT, CountingRandom()).search("tok", "overlord").value()

            val request = http.requests.single()
            assertEquals("POST", request.method)
            assertTrue(request.url.contains("/v0/search/subjects"))
            assertTrue("\"keyword\":\"overlord\"" in request.body!!)
            assertTrue("\"type\":[1]" in request.body!!)
            assertEquals(listOf("101929", "55"), results.map { it.remoteId })
            assertEquals(listOf("Novel", "Manga"), results.map { it.format })
            assertEquals("OVERLORD", results.first().title)
            assertEquals("オーバーロード", results.last().title, "an empty Chinese name falls back to the original")
            assertEquals(7.9, results.first().meanScore)
        }

    @Test
    fun `a Bangumi search with nothing found is an empty list`() =
        runTest {
            val results =
                BangumiTracker(
                    scripted(200 to """{"total":0,"limit":20,"offset":0}"""),
                    AGENT,
                    CountingRandom(),
                ).search("tok", "zzz").value()
            assertTrue(results.isEmpty())
        }
}
