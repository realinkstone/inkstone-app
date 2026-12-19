package moe.boundless.data.testing

import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SettingsField
import moe.boundless.core.model.SourceChapter
import moe.boundless.core.model.SourceContentRating
import moe.boundless.core.model.SourceListing
import moe.boundless.core.model.SourceManga
import moe.boundless.core.model.SourceMedium

/** A repository listing with sensible defaults, so a test names only what it cares about. */
public fun testListing(
    id: String = "ext",
    name: String = id,
    version: String = "1.0.0",
    medium: SourceMedium = SourceMedium.Comics,
    description: String? = null,
    rating: SourceContentRating = SourceContentRating.Safe,
    language: String? = null,
    capabilities: List<String> = emptyList(),
    settingsSchema: List<SettingsField> = emptyList(),
): SourceListing =
    SourceListing(
        id = id,
        name = name,
        version = version,
        medium = medium,
        description = description,
        capabilities = capabilities,
        website = null,
        iconUrl = null,
        contentRating = rating,
        language = language,
        sha256 = null,
        hosts = emptyList(),
        settingsSchema = settingsSchema,
    )

/** An installed source with sensible defaults. */
public fun testInstalled(
    id: String = "ext",
    name: String = id,
    version: String = "1.0.0",
    medium: SourceMedium = SourceMedium.Comics,
    rating: SourceContentRating = SourceContentRating.Safe,
    ratingOverride: SourceContentRating? = null,
    enabled: Boolean = true,
    pinned: Boolean = false,
    website: String? = null,
    settingsSchema: List<SettingsField> = emptyList(),
    hosts: List<String> = emptyList(),
    pinnedFeedIds: List<String> = emptyList(),
): InstalledSource =
    InstalledSource(
        id = id,
        name = name,
        version = version,
        repoUrl = "https://example.com/repo",
        medium = medium,
        description = null,
        website = website,
        iconUrl = null,
        rating = rating,
        language = null,
        sha256 = null,
        hosts = hosts,
        settingsSchema = settingsSchema,
        enabled = enabled,
        pinned = pinned,
        ratingOverride = ratingOverride,
        pinnedFeedIds = pinnedFeedIds,
    )

/** A title a source returned, with only the id and the title filled in unless a test says more. */
public fun testManga(
    mangaId: String = "m1",
    title: String = "Title $mangaId",
    image: String? = "https://cdn.example.com/$mangaId.jpg",
    headers: Map<String, String>? = null,
    summary: String? = null,
    tags: List<String> = emptyList(),
    chapterCount: Int? = null,
    completed: Boolean = false,
    publisher: String? = null,
    status: String? = null,
    contentRating: ContentRating? = null,
    medium: SourceMedium? = null,
    author: String? = null,
    communityRating: Double? = null,
    volumesId: String? = null,
): SourceManga =
    SourceManga(
        mangaId = mangaId,
        title = title,
        image = image,
        headers = headers,
        summary = summary,
        tags = tags,
        chapterCount = chapterCount,
        completed = completed,
        publisher = publisher,
        status = status,
        contentRating = contentRating,
        medium = medium,
        author = author,
        communityRating = communityRating,
        volumesId = volumesId,
    )

/** A chapter with sensible defaults. */
public fun testChapter(
    id: String = "c1",
    name: String = "Chapter 1",
    number: Double = 1.0,
    timeEpochMillis: Long? = null,
    scanlator: String? = null,
    volume: String? = null,
): SourceChapter =
    SourceChapter(
        id = id,
        name = name,
        number = number,
        timeEpochMillis = timeEpochMillis,
        scanlator = scanlator,
        volume = volume,
    )
