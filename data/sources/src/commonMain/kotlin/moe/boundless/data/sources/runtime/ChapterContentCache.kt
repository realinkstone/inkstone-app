package moe.boundless.data.sources.runtime

import moe.boundless.core.model.ChapterContent

/** A cached chapter and whether it is old enough to refresh in the background. */
internal data class CachedChapterContent(
    val content: ChapterContent,
    val isStale: Boolean,
)

/**
 * Chapter pages kept on disk so a reopened chapter is instant and works offline. A source's page URLs can be short
 * lived, which is why a stale copy is served and refreshed behind the reader. [SqlChapterContentCache] is the one the app
 * binds; [NoChapterContentCache] keeps nothing, for a graph that has no database.
 */
internal interface ChapterContentCache {
    suspend fun read(
        sourceId: String,
        mangaId: String,
        chapterId: String,
    ): CachedChapterContent?

    suspend fun write(
        sourceId: String,
        mangaId: String,
        chapterId: String,
        content: ChapterContent,
    )

    /** Forgets what is kept for [sourceId], the pages and the titles: it is gone. The titles the library saves stay. */
    suspend fun clearSource(sourceId: String) {}

    /** Forgets the chapters kept for [sourceId]: its code or its settings changed, so the pages it answered before may not hold. */
    suspend fun clearContent(sourceId: String) {}

    /** Forgets the details and chapter lists kept for [sourceId], except those of the titles the library saves. */
    suspend fun clearSnapshots(sourceId: String) {}

    /** What the source last answered for a title's details and chapter list, as raw JSON, or null when nothing is kept. */
    suspend fun readSnapshot(
        sourceId: String,
        mangaId: String,
    ): SeriesSnapshotJson? = null

    /** Keeps the details a source answered for a title. */
    suspend fun writeDetails(
        sourceId: String,
        mangaId: String,
        json: String,
    ) {}

    /** Keeps the chapter list a source answered for a title. */
    suspend fun writeChapters(
        sourceId: String,
        mangaId: String,
        json: String,
    ) {}
}

/** The kept answers for one title; a column is null until the source has answered for it. */
internal class SeriesSnapshotJson(
    val detailsJson: String?,
    val chaptersJson: String?,
)

/** Keeps nothing: every chapter is asked of the source. */
internal object NoChapterContentCache : ChapterContentCache {
    override suspend fun read(
        sourceId: String,
        mangaId: String,
        chapterId: String,
    ): CachedChapterContent? = null

    override suspend fun write(
        sourceId: String,
        mangaId: String,
        chapterId: String,
        content: ChapterContent,
    ) {
    }
}

/**
 * [inner] for one loaded engine: once [retired] says the engine was replaced, its writes are dropped. A call still running on the
 * old engine would otherwise write pages the source answered with the old code or settings back after they were cleared.
 */
internal class RetiredAwareCache(
    private val inner: ChapterContentCache,
    private val retired: () -> Boolean,
) : ChapterContentCache by inner {
    override suspend fun write(
        sourceId: String,
        mangaId: String,
        chapterId: String,
        content: ChapterContent,
    ) {
        if (!retired()) inner.write(sourceId, mangaId, chapterId, content)
    }

    override suspend fun writeDetails(
        sourceId: String,
        mangaId: String,
        json: String,
    ) {
        if (!retired()) inner.writeDetails(sourceId, mangaId, json)
    }

    override suspend fun writeChapters(
        sourceId: String,
        mangaId: String,
        json: String,
    ) {
        if (!retired()) inner.writeChapters(sourceId, mangaId, json)
    }
}
