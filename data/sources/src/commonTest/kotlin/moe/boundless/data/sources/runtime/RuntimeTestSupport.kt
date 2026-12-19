package moe.boundless.data.sources.runtime

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ChapterContent
import moe.boundless.core.model.SourceManga
import moe.boundless.core.testing.InMemoryErrorLog
import moe.boundless.data.sources.fakes.FakeSourceEngine
import kotlin.test.assertIs

internal fun jsonElement(text: String): JsonElement = Json.parseToJsonElement(text)

internal fun jsonObject(text: String): JsonObject = jsonElement(text).jsonObject

/** A source call that resolved with [text] as its JSON. */
internal fun resolved(text: String): Outcome<JsonElement?> = Outcome.Success(jsonElement(text))

/** A source call that resolved with `undefined`. */
internal fun resolvedNothing(): Outcome<JsonElement?> = Outcome.Success(null)

/** A source call that failed, as the engine reports a source's own error. */
internal fun failed(message: String = "The source failed."): Outcome<JsonElement?> = Outcome.Failure(AppError.Source(message))

internal fun <T> Outcome<T>.value(): T = assertIs<Outcome.Success<T>>(this).value

internal fun Outcome<*>.error(): AppError = assertIs<Outcome.Failure>(this).error

/** A [ChapterContentCache] in memory. [stale] decides what a read reports. */
internal class FakeChapterContentCache(
    var stale: Boolean = false,
) : ChapterContentCache {
    private val stored = mutableMapOf<Triple<String, String, String>, ChapterContent>()
    val reads = mutableListOf<Triple<String, String, String>>()
    val writes = mutableListOf<Pair<Triple<String, String, String>, ChapterContent>>()
    var failRead: Exception? = null
    var failWrite: Exception? = null
    var failWriteChapters: Exception? = null

    /** The sources whose kept pages were forgotten, and those whose kept titles were, in order. */
    val contentCleared = mutableListOf<String>()
    val snapshotsCleared = mutableListOf<String>()

    /** The chapter lists kept, as the source and the title. */
    val chapterWrites = mutableListOf<Pair<String, String>>()

    override suspend fun writeChapters(
        sourceId: String,
        mangaId: String,
        json: String,
    ) {
        failWriteChapters?.let { throw it }
        chapterWrites += sourceId to mangaId
    }

    override suspend fun clearContent(sourceId: String) {
        contentCleared += sourceId
    }

    override suspend fun clearSnapshots(sourceId: String) {
        snapshotsCleared += sourceId
    }

    fun seed(
        sourceId: String,
        mangaId: String,
        chapterId: String,
        content: ChapterContent,
    ) {
        stored[Triple(sourceId, mangaId, chapterId)] = content
    }

    override suspend fun read(
        sourceId: String,
        mangaId: String,
        chapterId: String,
    ): CachedChapterContent? {
        val key = Triple(sourceId, mangaId, chapterId)
        reads += key
        failRead?.let { throw it }
        return stored[key]?.let { CachedChapterContent(it, stale) }
    }

    override suspend fun write(
        sourceId: String,
        mangaId: String,
        chapterId: String,
        content: ChapterContent,
    ) {
        val key = Triple(sourceId, mangaId, chapterId)
        failWrite?.let { throw it }
        stored[key] = content
        writes += key to content
    }
}

/** An [InstalledSourceClient] over a [FakeSourceEngine], with a background scope the test steps by hand. */
@OptIn(ExperimentalCoroutinesApi::class)
internal class ClientHarness(
    testScope: TestScope,
    respond: suspend (method: String, args: List<JsonElement?>) -> Outcome<JsonElement?> = { _, _ -> resolvedNothing() },
    methods: Set<String> = emptySet(),
    headersByOrigin: Map<String, Map<String, String>> = emptyMap(),
    val cache: FakeChapterContentCache = FakeChapterContentCache(),
    books: BookResolver = BookResolver.None,
) {
    val log = InMemoryErrorLog()
    val engine = FakeSourceEngine(sourceId = "ext", methods = methods, headersByOrigin = headersByOrigin, respond = respond)
    val background = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScope.testScheduler))
    val client = InstalledSourceClient(engine, "Ext Source", cache, log, background, books = books)

    /** The methods the engine was called with, in order. */
    val methodsCalled: List<String> get() = engine.calls.map { it.first }
}

/** A title with only an id, a name and tags, which is all the similar titles logic reads. */
internal fun sourceManga(
    id: String,
    vararg tags: String,
    title: String = id,
) = SourceManga(
    mangaId = id,
    title = title,
    image = null,
    headers = null,
    summary = null,
    tags = tags.toList(),
    chapterCount = null,
    completed = false,
    publisher = null,
    status = null,
    contentRating = null,
    medium = null,
    author = null,
    communityRating = null,
    volumesId = null,
)
