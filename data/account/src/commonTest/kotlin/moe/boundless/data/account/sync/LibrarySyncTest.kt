package moe.boundless.data.account.sync

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.Category
import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.core.model.library.LibraryEntry
import moe.boundless.core.model.library.LinkedSource
import moe.boundless.core.network.TransportRequest
import moe.boundless.core.network.TransportResponse
import moe.boundless.data.account.AccountRig
import moe.boundless.data.account.SessionStore
import moe.boundless.data.account.session
import moe.boundless.data.library.sync.LibrarySyncStore
import moe.boundless.data.library.sync.LibraryTombstone
import moe.boundless.data.testing.FakeHistoryBackup
import moe.boundless.data.testing.FakeInstalledSourceRepository
import moe.boundless.data.testing.FakeLibrary
import moe.boundless.data.testing.FakeLibraryBackup
import moe.boundless.data.testing.FakeLinkedSources
import moe.boundless.data.testing.testNewEntry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

private const val TABLE_PATH = "https://account.invalid/rest/v1/library_entries"

private fun entry(
    source: String = "ext",
    manga: String,
    title: String = "Title $manga",
    cover: String? = "https://cdn.example.com/$manga.jpg",
    updated: Long = 2_000_000L,
): LibraryEntry =
    LibraryEntry(
        series = SeriesRef(source, manga),
        sourceLabel = source,
        title = title,
        subtitle = "Ongoing",
        coverUrl = cover,
        imageHeaders = mapOf("Referer" to "https://ref.example.com"),
        genres = listOf("Action", "Fantasy"),
        contentRating = null,
        status = "Ongoing",
        medium = null,
        knownChapterCount = 12,
        newChapterCount = 0,
        pinned = false,
        trackerScore = null,
        latestChapterAtEpochMillis = null,
        addedAtEpochMillis = 1_000_000L,
        updatedAtEpochMillis = updated,
        categoryIds = emptySet(),
        lastCheckedAtEpochMillis = null,
    )

private fun record(
    source: String,
    manga: String,
    chapter: String,
): HistoryRecord =
    HistoryRecord(
        series = SeriesRef(source, manga),
        chapterId = chapter,
        sourceLabel = source,
        title = "Title $manga",
        chapterLabel = "Chapter $chapter",
        chapterIndex = 0,
        chapterNumber = 1.0,
        progressFraction = 0.25,
        timeReadMs = 1_000L,
        isNovel = false,
        timestampEpochMillis = 3_000_000L,
        updatedAtEpochMillis = 3_000_000L,
        coverUrl = null,
    )

/** The cloud table in memory: it answers a read, an upsert and a retire the way PostgREST does, keyed by source and title. */
private class CloudTable(
    seed: List<JsonObject> = emptyList(),
) {
    val rows = linkedMapOf<Pair<String, String>, JsonObject>()
    val calls = mutableListOf<TransportRequest>()
    val shelfCalls = mutableListOf<TransportRequest>()
    var shelfRows: List<JsonObject> = emptyList()
    var linkRows: List<JsonObject> = emptyList()
    var historyRows: List<JsonObject> = emptyList()
    var progressRows: List<JsonObject> = emptyList()
    var failReads: Int? = null

    init {
        seed.forEach { rows[it.key()] = it }
    }

    private fun JsonObject.key() = (this["source_id"] as JsonPrimitive).content to (this["manga_id"] as JsonPrimitive).content

    fun handle(request: TransportRequest): Outcome<TransportResponse> {
        if (!request.url.startsWith(TABLE_PATH)) {
            // The shelves and their memberships.
            shelfCalls += request
            if (request.method != "GET") {
                return moe.boundless.data.account
                    .response("", 201)
            }
            val rows =
                when {
                    "library_category_memberships" in request.url -> linkRows
                    "reading_history" in request.url -> historyRows
                    "reading_progress" in request.url -> progressRows
                    else -> shelfRows
                }
            return moe.boundless.data.account
                .response(JsonArray(rows).toString())
        }
        calls += request
        return when (request.method) {
            "GET" -> {
                failReads?.let {
                    return moe.boundless.data.account
                        .response("""{"message":"boom"}""", it)
                }
                val offset = request.url.substringAfter("offset=").toInt()
                val limit =
                    request.url
                        .substringAfter("limit=")
                        .substringBefore('&')
                        .toInt()
                val wanted = request.url.contains("deleted_at=not.is.null")
                val matching = rows.values.filter { (it["deleted_at"] == null || it["deleted_at"] is JsonNull) != wanted }
                moe.boundless.data.account
                    .response(JsonArray(matching.drop(offset).take(limit)).toString())
            }

            "POST" -> {
                (Json.parseToJsonElement(request.body!!) as JsonArray).forEach { rows[(it as JsonObject).key()] = it }
                moe.boundless.data.account
                    .response("", 201)
            }

            else -> {
                val source = decode(request.url.substringAfter("source_id=eq.").substringBefore('&'))
                val manga = decode(request.url.substringAfter("manga_id=eq.").substringBefore('&'))
                val old = rows[source to manga]
                if (old != null) {
                    rows[source to manga] =
                        buildJsonObject {
                            old.forEach { (k, v) -> if (k != "deleted_at") put(k, v) }
                            put("deleted_at", "2026-10-19T22:00:00Z")
                        }
                }
                moe.boundless.data.account
                    .response("", 204)
            }
        }
    }

    fun live(): Set<Pair<String, String>> = rows.filterValues { it["deleted_at"] == null || it["deleted_at"] is JsonNull }.keys

    private fun decode(value: String): String {
        val out = ArrayList<Byte>()
        var i = 0
        while (i < value.length) {
            if (value[i] == '%') {
                out += value.substring(i + 1, i + 3).toInt(16).toByte()
                i += 3
            } else {
                out += value[i].code.toByte()
                i++
            }
        }
        return out.toByteArray().decodeToString()
    }
}

private fun cloudRow(
    source: String = "ext",
    manga: String,
    title: String = "Cloud $manga",
    updated: String = "2026-02-01T10:00:00+00:00",
    deleted: String? = null,
) = buildJsonObject {
    put("user_id", "u1")
    put("source_id", source)
    put("manga_id", manga)
    put("title", title)
    put("cover_url", "https://cdn.example.com/$manga.jpg")
    put("cover_referer", "https://ref.example.com")
    put("added_at", "2026-01-01T10:00:00.000000+00:00")
    put("updated_at", updated)
    put("tags", JsonArray(listOf(JsonPrimitive("Action"))))
    put("status", "Ongoing")
    put("chapters", 20)
    put("deleted_at", deleted?.let { JsonPrimitive(it) } ?: JsonNull)
}

/** A cloud row of `reading_history` for [chapter], last written at [updated]. */
private fun cloudHistoryRow(
    manga: String,
    chapter: String,
    updated: String,
) = buildJsonObject {
    put("user_id", "u1")
    put("source_id", "ext")
    put("manga_id", manga)
    put("chapter_id", chapter)
    put("updated_at", updated)
    put("progress_fraction", 0.9)
}

/** A cloud row of `reading_progress` for [chapter]: finished or not, as of [updated]. */
private fun cloudProgressRow(
    manga: String,
    chapter: String,
    completed: Boolean,
    updated: String,
) = buildJsonObject {
    put("user_id", "u1")
    put("source_id", "ext")
    put("manga_id", manga)
    put("chapter_id", chapter)
    put("completed", completed)
    put("page_index", 0)
    put("updated_at", updated)
}

/** A cloud write from before anything this device did in these tests. */
private const val OLD_CLOUD = "1970-01-01T00:00:01Z"

/** The sync store in memory: the removals the reader made, and the entries a pull asked it to update. */
private class FakeSyncStore(
    val removals: List<LibraryTombstone> = emptyList(),
) : LibrarySyncStore {
    val applied = mutableListOf<LibraryEntry>()

    override suspend fun tombstones(): Outcome<List<LibraryTombstone>> = Outcome.Success(removals)

    override suspend fun applyCloudUpdates(entries: List<LibraryEntry>): Outcome<Int> {
        applied += entries
        return Outcome.Success(entries.size)
    }
}

private class SyncRig(
    cloudRows: List<JsonObject> = emptyList(),
    local: List<LibraryEntry> = emptyList(),
    signedIn: Boolean = true,
    removals: List<LibraryTombstone> = emptyList(),
    installed: FakeInstalledSourceRepository = FakeInstalledSourceRepository(),
    val linked: FakeLinkedSources = FakeLinkedSources(),
) {
    val store = FakeSyncStore(removals)
    val table = CloudTable(cloudRows)
    val account = AccountRig { request -> table.handle(request) }
    val backup = FakeLibraryBackup(clock = { 5_000L }).also { it.seed(titles = local) }
    val library =
        FakeLibrary().also { lib -> local.forEach { lib.seed(testNewEntry(mangaId = it.series.mangaId, sourceId = it.series.sourceId)) } }
    val readingBackup = FakeHistoryBackup()
    val sync: LibrarySync =
        DefaultLibrarySync(
            accounts = account.repository,
            cloud = CloudLibraryApi(account.transport, "Test/1.0"),
            shelves = CloudShelvesApi(account.transport, "Test/1.0"),
            backup = backup,
            library = library,
            store = store,
            sources = installed,
            clock = account.clock,
            reading = CloudHistoryApi(account.transport, "Test/1.0"),
            history = readingBackup,
            linked = linked,
        )
    private val shouldSignIn = signedIn

    suspend fun ready(): SyncRig {
        if (shouldSignIn) SessionStore(account.secrets).write(session())
        account.repository.restore()
        return this
    }

    fun posts() = table.calls.filter { it.method == "POST" }

    fun retires() = table.calls.filter { it.method == "PATCH" }
}

class LibrarySyncTest {
    // MARK: push

    @Test
    fun `a push merge upserts every title with the columns the cloud keeps and the bearer token`() =
        runTest {
            val rig = SyncRig(local = listOf(entry(manga = "a"), entry(manga = "b", cover = "file:///photo.jpg"))).ready()

            val report = (rig.sync.run(SyncAction.PushMerge) as Outcome.Success).value

            assertEquals(SyncReport(SyncAction.PushMerge, pushed = 2), report)
            // PostgREST needs the objects of one bulk body to share keys, so the title with a cover and the one without go apart.
            val posts = rig.posts()
            assertEquals(2, posts.size)
            for (post in posts) {
                assertTrue(post.url.endsWith("?on_conflict=user_id,source_id,manga_id"))
                assertEquals("resolution=merge-duplicates,return=minimal", post.headers["Prefer"])
                assertTrue(post.repeatable, "an upsert sets rows, so it may be sent twice")
                assertEquals("Bearer access-1", post.headers["Authorization"])
                val keys = (Json.parseToJsonElement(post.body!!) as JsonArray).map { (it as JsonObject).keys }.toSet()
                assertEquals(1, keys.size)
            }
            val sent = posts.flatMap { (Json.parseToJsonElement(it.body!!) as JsonArray).map { row -> row as JsonObject } }
            val a = sent.first { (it["manga_id"] as JsonPrimitive).content == "a" }
            assertEquals("u1", (a["user_id"] as JsonPrimitive).content)
            assertEquals("https://cdn.example.com/a.jpg", (a["cover_url"] as JsonPrimitive).content)
            assertEquals("https://ref.example.com", (a["cover_referer"] as JsonPrimitive).content)
            assertEquals(JsonNull, a["deleted_at"])
            assertEquals(2, (a["tags"] as JsonArray).size)
            val b = sent.first { (it["manga_id"] as JsonPrimitive).content == "b" }
            assertNull(b["cover_url"], "a photo on this device means nothing to the cloud")
            assertEquals(
                setOf("a", "b"),
                rig.table
                    .live()
                    .map { it.second }
                    .toSet(),
            )
        }

    @Test
    fun `a push merge never retires anything`() =
        runTest {
            val rig = SyncRig(cloudRows = listOf(cloudRow(manga = "only-cloud")), local = listOf(entry(manga = "a"))).ready()

            rig.sync.run(SyncAction.PushMerge)

            assertTrue(rig.retires().isEmpty())
            assertEquals(2, rig.table.live().size)
        }

    @Test
    fun `a push replace retires the cloud titles this device does not have and keeps the rest`() =
        runTest {
            val rig =
                SyncRig(
                    cloudRows = listOf(cloudRow(manga = "only-cloud"), cloudRow(manga = "a"), cloudRow(manga = "only/odd id")),
                    local = listOf(entry(manga = "a")),
                ).ready()

            val report = (rig.sync.run(SyncAction.PushReplace) as Outcome.Success).value

            assertEquals(SyncReport(SyncAction.PushReplace, pushed = 1, removed = 2), report)
            assertEquals(setOf("ext" to "a"), rig.table.live())
            assertTrue(rig.retires().all { it.url.contains("user_id=eq.u1") }, "only this reader's rows")
            assertTrue(
                rig.retires().any { it.url.contains("manga_id=eq.only%2Fodd%20id") },
                "an id is encoded so it cannot change the filter",
            )
        }

    @Test
    fun `a push replace from an empty device is refused and touches nothing`() =
        runTest {
            val rig = SyncRig(cloudRows = listOf(cloudRow(manga = "a")), local = emptyList()).ready()

            val result = rig.sync.run(SyncAction.PushReplace)

            assertIs<AppError.InvalidInput>((result as Outcome.Failure).error)
            assertTrue(rig.table.calls.isEmpty())
        }

    @Test
    fun `a push that fails midway reports the server's words`() =
        runTest {
            val rig = SyncRig(local = listOf(entry(manga = "a"))).ready()
            val failing =
                AccountRig {
                    moe.boundless.data.account
                        .response("""{"message":"row level security"}""", 403)
                }
            SessionStore(failing.secrets).write(session())
            failing.repository.restore()
            val sync =
                DefaultLibrarySync(
                    failing.repository,
                    CloudLibraryApi(failing.transport, "T"),
                    CloudShelvesApi(failing.transport, "T"),
                    rig.backup,
                    rig.library,
                    rig.store,
                    FakeInstalledSourceRepository(),
                    failing.clock,
                )

            val result = sync.run(SyncAction.PushMerge)

            assertEquals(AppError.Http(403, "row level security"), (result as Outcome.Failure).error)
        }

    @Test
    fun `the cloud is read in pages over a total order of each table's key`() =
        runTest {
            val rig = SyncRig(local = listOf(entry(manga = "a"))).ready()

            rig.sync.run(SyncAction.PushMerge)

            val library = rig.table.calls.first { it.method == "GET" }
            assertTrue("order=updated_at.asc,source_id.asc,manga_id.asc&" in library.url, library.url)
            val history = rig.table.shelfCalls.first { it.method == "GET" && "reading_history" in it.url }
            assertTrue("order=updated_at.asc,source_id.asc,manga_id.asc,chapter_id.asc&" in history.url, history.url)
        }

    @Test
    fun `a push merge leaves a title the cloud has newer`() =
        runTest {
            val rig = SyncRig(cloudRows = listOf(cloudRow(manga = "a")), local = listOf(entry(manga = "a", title = "Mine"))).ready()

            val report = (rig.sync.run(SyncAction.PushMerge) as Outcome.Success).value

            assertEquals(0, report.pushed)
            assertEquals("Cloud a", (rig.table.rows.getValue("ext" to "a")["title"] as JsonPrimitive).content)
        }

    @Test
    fun `a push merge does not bring back a title another device removed after this one last changed it`() =
        runTest {
            val removed = cloudRow(manga = "a", deleted = "2026-03-01T10:00:00+00:00")
            val later = Instant.parse("2026-04-01T10:00:00Z").toEpochMilliseconds()
            val rig =
                SyncRig(
                    cloudRows = listOf(removed, cloudRow(manga = "b", deleted = "2026-03-01T10:00:00+00:00")),
                    local = listOf(entry(manga = "a"), entry(manga = "b", updated = later)),
                ).ready()

            val report = (rig.sync.run(SyncAction.PushMerge) as Outcome.Success).value

            assertEquals(1, report.pushed)
            assertEquals(setOf("ext" to "b"), rig.table.live(), "a title saved here again since the removal goes up")
        }

    @Test
    fun `a push retires a removal only over a cloud row older than it`() =
        runTest {
            val rig =
                SyncRig(
                    cloudRows = listOf(cloudRow(manga = "saved-elsewhere")),
                    removals = listOf(LibraryTombstone(SeriesRef("ext", "saved-elsewhere"), 3_000_000L)),
                ).ready()

            val report = (rig.sync.run(SyncAction.PushMerge) as Outcome.Success).value

            assertEquals(0, report.removed)
            assertTrue(rig.retires().isEmpty())
        }

    @Test
    fun `a push sends each finished chapter at the time it was marked and leaves a newer word in the cloud`() =
        runTest {
            val rig = SyncRig(local = listOf(entry(manga = "a"))).ready()
            val a = SeriesRef("ext", "a")
            val markedAt = Instant.parse("2026-05-01T10:00:00Z").toEpochMilliseconds()
            rig.readingBackup.seed(
                readMarks = mapOf(a to setOf("c1", "c2", "c3")),
                readTimes = mapOf((a to "c1") to markedAt, (a to "c2") to markedAt, (a to "c3") to markedAt),
            )
            rig.table.progressRows =
                listOf(
                    cloudProgressRow("a", "c2", completed = false, updated = "2026-06-01T10:00:00Z"),
                    cloudProgressRow("a", "c3", completed = true, updated = "2026-01-01T10:00:00Z"),
                )

            rig.sync.run(SyncAction.PushMerge)

            val progress = rig.table.shelfCalls.single { it.method == "POST" && "reading_progress" in it.url }
            val marks = (Json.parseToJsonElement(progress.body!!) as JsonArray).map { it as JsonObject }
            assertEquals(listOf("c1"), marks.map { (it["chapter_id"] as JsonPrimitive).content }, "c2 was marked unread since, c3 is done")
            assertEquals(markedAt, Instant.parse((marks.single()["updated_at"] as JsonPrimitive).content).toEpochMilliseconds())
        }

    @Test
    fun `a push merge leaves a history row the cloud has newer`() =
        runTest {
            val rig = SyncRig(local = listOf(entry(manga = "a"))).ready()
            rig.readingBackup.seed(history = listOf(record("ext", "a", "c1"), record("ext", "a", "c2")))
            rig.table.historyRows = listOf(cloudHistoryRow("a", "c1", updated = "2026-06-01T10:00:00Z"))

            val report = (rig.sync.run(SyncAction.PushMerge) as Outcome.Success).value

            assertEquals(1, report.history)
            val history = rig.table.shelfCalls.single { it.method == "POST" && "reading_history" in it.url }
            val sent = (Json.parseToJsonElement(history.body!!) as JsonArray).map { (it as JsonObject)["chapter_id"] as JsonPrimitive }
            assertEquals(listOf("c2"), sent.map { it.content })
        }

    // MARK: pull

    @Test
    fun `a pull merge adds what this device lacks and leaves the rest`() =
        runTest {
            val rig =
                SyncRig(
                    cloudRows = listOf(cloudRow(manga = "a"), cloudRow(manga = "new")),
                    local = listOf(entry(manga = "a", title = "Mine")),
                ).ready()

            val report = (rig.sync.run(SyncAction.PullMerge) as Outcome.Success).value

            assertEquals(SyncReport(SyncAction.PullMerge, added = 1, updated = 1), report)
            val titles = rig.backup.titles.associateBy { it.series.mangaId }
            assertEquals("Mine", titles.getValue("a").title, "a title already here is not overwritten")
            val added = titles.getValue("new")
            assertEquals("Cloud new", added.title)
            assertEquals(listOf("Action"), added.genres)
            assertEquals(20, added.knownChapterCount)
            assertEquals(mapOf("Referer" to "https://ref.example.com"), added.imageHeaders)
            assertTrue(added.updatedAtEpochMillis > added.addedAtEpochMillis, "the cloud's own times are kept")
        }

    @Test
    fun `a pull does not bring back a merged title as a card of its own`() =
        runTest {
            val linked = FakeLinkedSources()
            linked.seed(SeriesRef("ext", "a"), LinkedSource(SeriesRef("ext", "merged"), "ext"))
            val rig =
                SyncRig(
                    cloudRows = listOf(cloudRow(manga = "a"), cloudRow(manga = "merged"), cloudRow(manga = "new")),
                    local = listOf(entry(manga = "a")),
                    linked = linked,
                ).ready()

            val report = (rig.sync.run(SyncAction.PullMerge) as Outcome.Success).value

            assertEquals(1, report.added)
            assertEquals(
                setOf("a", "new"),
                rig.backup.titles
                    .map { it.series.mangaId }
                    .toSet(),
            )
        }

    @Test
    fun `a linked copy that also has a card here keeps taking the cloud's changes`() =
        runTest {
            val linked = FakeLinkedSources()
            linked.seed(SeriesRef("ext", "a"), LinkedSource(SeriesRef("ext", "b"), "ext"))
            val rig =
                SyncRig(
                    cloudRows = listOf(cloudRow(manga = "a"), cloudRow(manga = "b")),
                    local = listOf(entry(manga = "a", updated = 1_000L), entry(manga = "b", updated = 1_000L)),
                    linked = linked,
                ).ready()

            rig.sync.run(SyncAction.PullMerge)

            assertEquals(
                setOf("a", "b"),
                rig.store.applied
                    .map { it.series.mangaId }
                    .toSet(),
            )
        }

    @Test
    fun `a replace pull keeps the kept title and does not remove a merged copy it never had`() =
        runTest {
            val linked = FakeLinkedSources()
            linked.seed(SeriesRef("ext", "a"), LinkedSource(SeriesRef("ext", "merged"), "ext"))
            val rig =
                SyncRig(
                    cloudRows = listOf(cloudRow(manga = "a"), cloudRow(manga = "merged")),
                    local = listOf(entry(manga = "a")),
                    linked = linked,
                ).ready()

            val report = (rig.sync.run(SyncAction.PullReplace) as Outcome.Success).value

            assertEquals(0, report.removed)
            assertEquals(
                setOf("a"),
                rig.backup.titles
                    .map { it.series.mangaId }
                    .toSet(),
            )
        }

    @Test
    fun `a push sends the shelves and which title is filed on which`() =
        runTest {
            val filed = entry(manga = "a").copy(categoryIds = setOf("shelf-1", "unknown"))
            val rig = SyncRig(local = listOf(filed)).ready()
            rig.backup.seed(shelves = listOf(Category("shelf-1", "Favourites", 0, 4_000L)))

            val report = (rig.sync.run(SyncAction.PushMerge) as Outcome.Success).value

            assertEquals(1, report.shelves)
            val shelf = rig.table.shelfCalls.single { "/categories" in it.url }
            assertTrue(shelf.url.endsWith("?on_conflict=id"))
            assertTrue(shelf.repeatable, "an upsert sets rows, so it may be sent twice")
            val shelfRow = (Json.parseToJsonElement(shelf.body!!) as JsonArray).single() as JsonObject
            assertEquals("Favourites", (shelfRow["name"] as JsonPrimitive).content)
            assertEquals("u1", (shelfRow["user_id"] as JsonPrimitive).content)
            val link = rig.table.shelfCalls.single { "library_category_memberships" in it.url }
            assertTrue(link.url.endsWith("?on_conflict=user_id,source_id,manga_id,category_id"))
            val links = (Json.parseToJsonElement(link.body!!) as JsonArray).map { it as JsonObject }
            assertEquals(
                listOf("shelf-1"),
                links.map { (it["category_id"] as JsonPrimitive).content },
                "a shelf not on this device is not sent",
            )
        }

    @Test
    fun `a pull creates the cloud shelves and files the pulled titles on them`() =
        runTest {
            val rig = SyncRig(cloudRows = listOf(cloudRow(manga = "new"))).ready()
            rig.table.shelfRows =
                listOf(
                    buildJsonObject {
                        put("id", "7f3c1a52-0000-4000-8000-000000000001")
                        put("name", "Reading")
                        put("sort_order", 0)
                        put("updated_at", "2026-10-19T10:00:00Z")
                    },
                )
            rig.table.linkRows =
                listOf(
                    buildJsonObject {
                        put("source_id", "ext")
                        put("manga_id", "new")
                        put("category_id", "7f3c1a52-0000-4000-8000-000000000001")
                    },
                )

            val report = (rig.sync.run(SyncAction.PullMerge) as Outcome.Success).value

            assertEquals(1, report.shelves)
            assertEquals(1, report.added)
            val shelf = rig.backup.categories().let { (it as Outcome.Success).value.single() }
            assertEquals("Reading", shelf.category.name)
            val filed = rig.backup.titles.single { it.series.mangaId == "new" }
            assertEquals(setOf(shelf.category.id), filed.categoryIds)
        }

    @Test
    fun `a push sends the history and the finished chapters and keeps local file titles at home`() =
        runTest {
            val rig = SyncRig(local = listOf(entry(manga = "a"))).ready()
            rig.readingBackup.seed(
                history =
                    listOf(
                        record("ext", "a", "c1"),
                        record("local", "mine", "c9"),
                    ),
                readMarks = mapOf(SeriesRef("ext", "a") to setOf("c1", "c2"), SeriesRef("local", "mine") to setOf("c9")),
            )

            val report = (rig.sync.run(SyncAction.PushMerge) as Outcome.Success).value

            assertEquals(1, report.history)
            val history = rig.table.shelfCalls.single { it.method == "POST" && "reading_history" in it.url }
            assertTrue(history.url.endsWith("?on_conflict=user_id,source_id,manga_id,chapter_id"))
            assertTrue(history.repeatable, "an upsert sets rows, so it may be sent twice")
            val sent = (Json.parseToJsonElement(history.body!!) as JsonArray).single() as JsonObject
            assertEquals("c1", (sent["chapter_id"] as JsonPrimitive).content)
            assertEquals("manga", (sent["medium"] as JsonPrimitive).content)
            val progress = rig.table.shelfCalls.single { it.method == "POST" && "reading_progress" in it.url }
            val marks = (Json.parseToJsonElement(progress.body!!) as JsonArray).map { it as JsonObject }
            assertEquals(setOf("c1", "c2"), marks.map { (it["chapter_id"] as JsonPrimitive).content }.toSet())
            assertTrue(marks.all { it["time_read_ms"] == null }, "a push never writes a reading time over another device's total")
        }

    @Test
    fun `a pull merges the cloud history and finished chapters with the reading time`() =
        runTest {
            val rig = SyncRig().ready()
            rig.table.historyRows =
                listOf(
                    buildJsonObject {
                        put("source_id", "ext")
                        put("manga_id", "a")
                        put("chapter_id", "c1")
                        put("manga_title", "Title a")
                        put("medium", "novel")
                        put("chapter_title", "Chapter 1")
                        put("last_read_at", "2026-10-19T10:00:00Z")
                        put("updated_at", "2026-10-19T10:00:00Z")
                        put("progress_fraction", 0.5)
                    },
                    buildJsonObject {
                        put("source_id", "local")
                        put("manga_id", "mine")
                        put("chapter_id", "c9")
                        put("manga_title", "Mine")
                    },
                )
            rig.table.progressRows =
                listOf(
                    buildJsonObject {
                        put("source_id", "ext")
                        put("manga_id", "a")
                        put("chapter_id", "c1")
                        put("completed", true)
                        put("time_read_ms", 90_000)
                    },
                    buildJsonObject {
                        put("source_id", "ext")
                        put("manga_id", "a")
                        put("chapter_id", "c2")
                        put("completed", false)
                        put("time_read_ms", 1_000)
                    },
                )

            val report = (rig.sync.run(SyncAction.PullMerge) as Outcome.Success).value

            val row = rig.readingBackup.history.single()
            assertEquals("c1", row.chapterId)
            assertTrue(row.isNovel)
            assertEquals(0.5, row.progressFraction)
            assertEquals(90_000L, row.timeReadMs)
            assertEquals(mapOf(SeriesRef("ext", "a") to setOf("c1")), rig.readingBackup.readMarks)
            assertEquals(2, report.history, "one history row and one finished chapter")
        }

    @Test
    fun `a pull merge does not see a retired cloud row`() =
        runTest {
            val retired =
                buildJsonObject {
                    cloudRow(manga = "gone").forEach { (k, v) ->
                        if (k !=
                            "deleted_at"
                        ) {
                            put(k, v)
                        }
                    }
                    ; put("deleted_at", "2026-03-01T00:00:00Z")
                }
            val rig = SyncRig(cloudRows = listOf(retired, cloudRow(manga = "live"))).ready()

            rig.sync.run(SyncAction.PullMerge)

            assertEquals(listOf("live"), rig.backup.titles.map { it.series.mangaId })
        }

    @Test
    fun `a pull replace removes the titles the cloud does not have`() =
        runTest {
            val rig =
                SyncRig(
                    cloudRows = listOf(cloudRow(manga = "a")),
                    local = listOf(entry(manga = "a"), entry(manga = "mine-only")),
                ).ready()

            val report = (rig.sync.run(SyncAction.PullReplace) as Outcome.Success).value

            assertEquals(SyncReport(SyncAction.PullReplace, added = 0, updated = 1, removed = 1), report)
            assertNotNull(rig.library.get(SeriesRef("ext", "a")))
            assertNull(rig.library.get(SeriesRef("ext", "mine-only")))
        }

    @Test
    fun `a push keeps the titles from a file on this device out of the cloud library`() =
        runTest {
            val rig = SyncRig(local = listOf(entry(manga = "a"), entry(source = "local", manga = "/books/mine.cbz"))).ready()

            val report = (rig.sync.run(SyncAction.PushMerge) as Outcome.Success).value

            assertEquals(1, report.pushed)
            assertEquals(setOf("ext" to "a"), rig.table.live())
        }

    @Test
    fun `a pull replace keeps the titles from a file on this device`() =
        runTest {
            val rig =
                SyncRig(
                    cloudRows = listOf(cloudRow(manga = "a")),
                    local = listOf(entry(manga = "a"), entry(source = "local", manga = "/books/mine.cbz")),
                ).ready()

            val report = (rig.sync.run(SyncAction.PullReplace) as Outcome.Success).value

            assertEquals(0, report.removed)
            assertNotNull(rig.library.get(SeriesRef("local", "/books/mine.cbz")))
        }

    @Test
    fun `a pull makes no card for a title from a file on another device`() =
        runTest {
            val rig = SyncRig(cloudRows = listOf(cloudRow(manga = "a"), cloudRow(source = "local", manga = "/theirs.cbz"))).ready()

            val report = (rig.sync.run(SyncAction.PullMerge) as Outcome.Success).value

            assertEquals(1, report.added)
            assertEquals(listOf(SeriesRef("ext", "a")), rig.backup.titles.map { it.series })
        }

    @Test
    fun `a pull replace from an empty cloud is refused and removes nothing`() =
        runTest {
            val rig = SyncRig(cloudRows = emptyList(), local = listOf(entry(manga = "a"))).ready()

            val result = rig.sync.run(SyncAction.PullReplace)

            assertIs<AppError.InvalidInput>((result as Outcome.Failure).error)
            assertNotNull(rig.library.get(SeriesRef("ext", "a")))
        }

    @Test
    fun `a pull that cannot read the cloud changes nothing here`() =
        runTest {
            val rig = SyncRig(cloudRows = listOf(cloudRow(manga = "a")), local = listOf(entry(manga = "mine"))).ready()
            rig.table.failReads = 500

            val result = rig.sync.run(SyncAction.PullReplace)

            assertIs<AppError.Http>((result as Outcome.Failure).error)
            assertNotNull(rig.library.get(SeriesRef("ext", "mine")))
            assertEquals(listOf("mine"), rig.backup.titles.map { it.series.mangaId })
        }

    @Test
    fun `a big cloud library is read page by page`() =
        runTest {
            val rows = (1..1_001).map { cloudRow(manga = "m$it") }
            val rig = SyncRig(cloudRows = rows).ready()

            val report = (rig.sync.run(SyncAction.PullMerge) as Outcome.Success).value

            assertEquals(1_001, report.added)
            val live = rig.table.calls.filter { it.method == "GET" && it.url.contains("deleted_at=is.null") }
            assertEquals(2, live.size)
            assertTrue(live.last().url.contains("offset=1000"))
        }

    // MARK: removals, newer rows and labels

    @Test
    fun `a push retires the titles the reader removed here and never one saved again`() =
        runTest {
            val removals =
                listOf(
                    LibraryTombstone(SeriesRef("ext", "removed"), 3_000_000L),
                    LibraryTombstone(SeriesRef("ext", "a"), 1_000_000L),
                )
            val rig =
                SyncRig(
                    cloudRows = listOf(cloudRow(manga = "removed", updated = OLD_CLOUD), cloudRow(manga = "a", updated = OLD_CLOUD)),
                    local = listOf(entry(manga = "a")),
                    removals = removals,
                ).ready()

            val report = (rig.sync.run(SyncAction.PushMerge) as Outcome.Success).value

            assertEquals(SyncReport(SyncAction.PushMerge, pushed = 1, removed = 1), report)
            assertEquals(setOf("ext" to "a"), rig.table.live())
            assertEquals(1, rig.retires().size)
        }

    @Test
    fun `a pull takes the cloud's newer row for a title already here and leaves a newer local one`() =
        runTest {
            val rig =
                SyncRig(
                    cloudRows = listOf(cloudRow(manga = "a"), cloudRow(manga = "b")),
                    local = listOf(entry(manga = "a", updated = 9_000_000_000_000L), entry(manga = "b")),
                ).ready()

            val report = (rig.sync.run(SyncAction.PullMerge) as Outcome.Success).value

            assertEquals(1, report.updated)
            assertEquals(listOf("b"), rig.store.applied.map { it.series.mangaId })
            assertEquals(
                "Cloud b",
                rig.store.applied
                    .single()
                    .title,
            )
        }

    @Test
    fun `a removal made elsewhere removes the title here only when it is newer than the title`() =
        runTest {
            fun retired(
                manga: String,
                at: String,
            ) = buildJsonObject {
                cloudRow(manga = manga).forEach { (k, v) -> if (k != "deleted_at") put(k, v) }
                put("deleted_at", at)
            }
            val rig =
                SyncRig(
                    cloudRows = listOf(retired("old", "2026-05-01T00:00:00Z"), retired("again", "2026-05-01T00:00:00Z")),
                    local = listOf(entry(manga = "old", updated = 1_000L), entry(manga = "again", updated = 9_000_000_000_000L)),
                ).ready()

            val report = (rig.sync.run(SyncAction.PullMerge) as Outcome.Success).value

            assertEquals(1, report.removed)
            assertNull(rig.library.get(SeriesRef("ext", "old")))
            assertNotNull(rig.library.get(SeriesRef("ext", "again")))
        }

    @Test
    fun `a pulled title carries the name and medium of its installed source`() =
        runTest {
            val installed =
                FakeInstalledSourceRepository(
                    listOf(
                        moe.boundless.data.testing
                            .testInstalled(id = "ext", name = "Asura Scans"),
                    ),
                )
            val rig = SyncRig(cloudRows = listOf(cloudRow(manga = "new")), installed = installed).ready()

            rig.sync.run(SyncAction.PullMerge)

            val added = rig.backup.titles.single()
            assertEquals("Asura Scans", added.sourceLabel)
            assertNotNull(added.medium)
        }

    // MARK: who may sync

    @Test
    fun `nobody signed in cannot sync and no request is made`() =
        runTest {
            val rig = SyncRig(signedIn = false).ready()

            for (action in SyncAction.entries) {
                assertIs<AppError.InvalidInput>((rig.sync.run(action) as Outcome.Failure).error)
            }
            assertTrue(rig.table.calls.isEmpty())
        }
}
