package moe.boundless.data.backup.format

import moe.boundless.data.backup.json.LS

/**
 * A backup written by hand from the Dart sources (`buildBackupPayload`, version 1, the key order of backup 3.2), standing
 * in for the golden files of the real Flutter app until backup-integration swaps them in. Twelve titles are not needed to
 * pin the shapes: it has colons in a manga id, null optionals, a pinned title, three shelves (one with `manualOrder`, one
 * deleted), a history row with a null `chapterId`, a novel, UTC and local times with three and six fractional digits, and
 * emoji, CJK, right to left text and U+2028.
 */
internal object ProvisionalBackup {
    const val SHELF_READING: String = "11111111-1111-4111-8111-111111111111"
    const val SHELF_FAVORITES: String = "22222222-2222-4222-8222-222222222222"
    const val SHELF_OLD: String = "33333333-3333-4333-8333-333333333333"

    const val LIBRARY_COUNT: Int = 4
    const val CATEGORY_COUNT: Int = 3
    const val HISTORY_COUNT: Int = 5

    val text: String =
        """
        {
          "version": 1,
          "exportedAt": "2026-02-10T18:45:30.250",
          "stores": {
            "reading_preferences_store_v1": {"readingMode": "paged", "fontSize": 18},
            "library_preferences_store_v1": {"sortBy": "title", "descending": false},
            "app_theme_store_v1": {"mode": "dark", "seed": 4283215696}
          },
          "library": [
            {"extensionId": "asurascans", "mangaId": "series:with:colons", "sourceLabel": "Asura Scans", "title": "Ode to the Brave",
             "subtitle": "Ongoing", "coverUrl": "https://example.org/c1.jpg", "imageHeaders": {"Referer": "https://example.org/"},
             "genres": ["Action", "Fantasy"], "contentRating": "mature", "status": "ongoing", "knownChapterCount": 120,
             "newChapterCount": 3, "categoryIds": ["$SHELF_READING", "$SHELF_FAVORITES"], "pinned": true,
             "linkedSources": [{"extensionId": "other", "mangaId": "x1", "sourceLabel": "Other"}], "trackerScore": 8.5,
             "latestChapterAt": "2026-02-09T10:00:00.000Z", "originalCoverUrl": null, "hasCustomCover": false,
             "addedAt": "2026-01-01T00:00:00.000Z", "updatedAt": "2026-02-01T12:30:00.123456Z"},
            {"extensionId": "komga", "mangaId": "m2", "sourceLabel": "Komga", "title": "Plain", "subtitle": null, "coverUrl": null,
             "imageHeaders": null, "genres": [], "contentRating": null, "status": null, "knownChapterCount": null,
             "newChapterCount": 0, "categoryIds": [], "pinned": false, "linkedSources": [], "trackerScore": null,
             "latestChapterAt": null, "originalCoverUrl": null, "hasCustomCover": false,
             "addedAt": "2026-01-02T08:00:00.000", "updatedAt": "2026-01-02T08:00:00.000"},
            {"extensionId": "mangadex", "mangaId": "uuid-3", "sourceLabel": "مصدر", "title": "🐉 龍の書 كتاب${LS}end",
             "subtitle": "Completed", "coverUrl": "https://example.org/c3.jpg", "imageHeaders": null, "genres": ["Drama"],
             "contentRating": "restricted", "status": "completed", "knownChapterCount": 40, "newChapterCount": 0,
             "categoryIds": ["$SHELF_OLD"], "pinned": false, "linkedSources": [], "trackerScore": 7.0,
             "latestChapterAt": "2025-12-24T00:00:00.000", "originalCoverUrl": null, "hasCustomCover": false,
             "addedAt": "2025-11-11T11:11:11.111", "updatedAt": "2026-01-01T00:00:00.000"},
            {"extensionId": "novelsrc", "mangaId": "n:1", "sourceLabel": "Novel Source", "title": "The Long Tale",
             "subtitle": "Volume 2", "coverUrl": null, "imageHeaders": null, "genres": ["Slice of Life"],
             "contentRating": "unknown", "status": "ongoing", "knownChapterCount": 300, "newChapterCount": 12,
             "categoryIds": [], "pinned": false, "linkedSources": [], "trackerScore": null, "latestChapterAt": null,
             "originalCoverUrl": null, "hasCustomCover": false,
             "addedAt": "2026-02-01T00:00:00.000Z", "updatedAt": "2026-02-01T00:00:00.000Z"}
          ],
          "categories": [
            {"id": "$SHELF_READING", "name": "Reading", "sortOrder": 0, "deleted": false, "updatedAt": "2026-01-05T09:00:00.000Z",
             "trackUpdates": true, "sortMode": "customOrder", "sortDescending": false, "showInLibrary": true,
             "manualOrder": ["komga:m2", "asurascans:series:with:colons"]},
            {"id": "$SHELF_FAVORITES", "name": "Favorites", "sortOrder": 1, "deleted": false, "updatedAt": "2026-01-06T09:00:00.000Z",
             "trackUpdates": false, "sortMode": "title", "sortDescending": true, "showInLibrary": false, "manualOrder": []},
            {"id": "$SHELF_OLD", "name": "Old", "sortOrder": 2, "deleted": true, "updatedAt": "2026-01-07T09:00:00.000",
             "trackUpdates": true, "sortMode": "libraryDefault", "sortDescending": false, "showInLibrary": true, "manualOrder": []}
          ],
          "history": [
            {"extensionId": "asurascans", "mangaId": "series:with:colons", "sourceLabel": "Asura Scans", "title": "Ode to the Brave",
             "subtitle": "Chapter 1", "chapterIndex": 39, "chapterId": "c1", "chapterNumber": 1, "progressFraction": 1.0,
             "timeReadMs": 120000, "isNovel": false, "timestamp": "2026-02-10T18:45:30.250Z",
             "coverUrl": "https://example.org/c1.jpg", "updatedAt": "2026-02-10T18:45:30.250Z"},
            {"extensionId": "asurascans", "mangaId": "series:with:colons", "sourceLabel": "Asura Scans", "title": "Ode to the Brave",
             "subtitle": "Chapter 3.5", "chapterIndex": 36, "chapterId": "c3", "chapterNumber": 3.5, "progressFraction": 0.5,
             "timeReadMs": 45000, "isNovel": false, "timestamp": "2026-02-09T08:00:00.123456", "coverUrl": null,
             "updatedAt": "2026-02-09T08:00:00.123456"},
            {"extensionId": "novelsrc", "mangaId": "n:1", "sourceLabel": "Novel Source", "title": "The Long Tale",
             "subtitle": "Volume 2", "chapterIndex": 1, "chapterId": "v2", "chapterNumber": null, "progressFraction": 0.25,
             "timeReadMs": 600000, "isNovel": true, "timestamp": "2026-02-08T21:00:00.000Z", "coverUrl": null,
             "updatedAt": "2026-02-08T21:00:00.000Z"},
            {"extensionId": "komga", "mangaId": "m2", "sourceLabel": "Komga", "title": "Plain", "subtitle": "One-shot",
             "chapterIndex": 0, "chapterId": null, "chapterNumber": 7, "progressFraction": 0.1, "timeReadMs": 1000,
             "isNovel": false, "timestamp": "2026-02-07T07:07:07.007Z", "coverUrl": null, "updatedAt": "2026-02-07T07:07:07.007Z"},
            {"extensionId": "mangadex", "mangaId": "uuid-3", "sourceLabel": "مصدر", "title": "🐉 龍の書 كتاب${LS}end",
             "subtitle": "Ch. 9", "chapterIndex": 8, "chapterId": "uuid-ch-9", "chapterNumber": 9, "progressFraction": 0.0,
             "timeReadMs": 0, "isNovel": false, "timestamp": "2026-02-06T00:00:00.000", "coverUrl": null,
             "updatedAt": "2026-02-06T00:00:00.000"}
          ],
          "downloads": [
            {"extensionId": "asurascans", "mangaId": "series:with:colons", "chapterId": "c1", "downloadedAt": "2026-02-01T00:00:00.000Z"}
          ],
          "extensionIds": ["asurascans", "komga", "mangadex"],
          "repos": [
            {"url": "https://boundless.moe/repo", "name": "Boundless"},
            {"url": "https://example.org/index.min.json", "name": "Example"}
          ],
          "trackingLinks": [
            {"extensionId": "asurascans", "mangaId": "series:with:colons", "tracker": "anilist", "trackerMediaId": "12345"},
            {"extensionId": "komga", "mangaId": "m2", "tracker": "mangabaka", "trackerMediaId": "abc"}
          ]
        }
        """.trimIndent()

    /** A converted file: no stores, the read marks and numbers only imports carry, and the notes. */
    val importShaped: String =
        """
        {
          "version": 1,
          "exportedAt": "2026-03-01T00:00:00.000Z",
          "importSource": "Mihon",
          "importNotes": ["12 bookmarked chapters", "3 titles from the Local source"],
          "stores": {},
          "library": [],
          "readChapters": {
            "mihon-77|/manga/a": ["c1", "c2", 3, null],
            "mihon-77|/manga/b": [],
            "badkey": ["c9"]
          },
          "readNumbers": {
            "mihon-77|/manga/a": [1000, 2500, 3000.0, "4", null, true]
          }
        }
        """.trimIndent()

    /** What the Kotlin app adds: the `boundlessKmp` object. */
    val kmpTail: String = """"boundlessKmp": {"format": 1, "historyBankedMs": 98765}"""
}
