package moe.boundless.integration

/**
 * A backup file in the shape the Flutter app writes (`backup_service.dart`): the library and category records as their `toJson`
 * methods print them, the history entries, the read chapters keyed `extensionId|mangaId`, and the history store's own banked
 * reading time under `stores`. Times are ISO 8601 strings, a missing optional field is `null`, and a few records carry what the
 * rebuilt app does not store (`linkedSources`, `hasCustomCover`, `readNumbers`) or must drop (a deleted category, a history
 * entry without a chapter id).
 */
internal object DartBackup {
    const val TEXT: String = """
{
  "version": 3,
  "exportedAt": "2026-03-01T12:00:00.000",
  "stores": { "history_store_v1": { "evictedTimeMs": 9000, "entries": [] } },
  "library": [
    {
      "extensionId": "ext", "mangaId": "m1", "sourceLabel": "Source A", "title": "Berserk", "subtitle": "Ongoing",
      "coverUrl": "https://a.example/covers/m1.jpg", "imageHeaders": { "Referer": "https://a.example/" },
      "genres": ["Action", "Drama"], "contentRating": "mature", "status": "Ongoing", "knownChapterCount": 40,
      "newChapterCount": 2, "categoryIds": ["cat-reading", "cat-fav", "cat-gone"], "pinned": false,
      "linkedSources": [{ "extensionId": "other", "mangaId": "x", "sourceLabel": "Other" }],
      "trackerScore": 8.5, "latestChapterAt": "2026-02-20T08:15:00.000Z", "originalCoverUrl": null, "hasCustomCover": false,
      "addedAt": "2026-01-05T09:30:00.000Z", "updatedAt": "2026-02-10T18:45:30.250Z"
    },
    {
      "extensionId": "ext", "mangaId": "m2", "sourceLabel": "Source A", "title": "Vagabond", "subtitle": null,
      "coverUrl": "file:///custom/vagabond.jpg", "imageHeaders": null, "genres": [], "contentRating": null, "status": null,
      "knownChapterCount": null, "newChapterCount": 0, "categoryIds": [], "pinned": false, "linkedSources": [],
      "trackerScore": null, "latestChapterAt": null,
      "originalCoverUrl": "https://a.example/covers/vagabond.jpg", "hasCustomCover": true,
      "addedAt": "2026-01-06T10:00:00.000Z", "updatedAt": "2026-01-06T10:00:00.000Z"
    },
    {
      "extensionId": "src2", "mangaId": "slug:with:colon", "sourceLabel": "Source B", "title": "Colon: The Title",
      "subtitle": "Completed", "coverUrl": null, "imageHeaders": null, "genres": ["Fantasy"], "contentRating": "unknown",
      "status": "Completed", "knownChapterCount": 12, "newChapterCount": 0, "categoryIds": ["cat-fav"], "pinned": false,
      "linkedSources": [], "trackerScore": 0, "latestChapterAt": "2025-12-31T23:59:59.000Z", "originalCoverUrl": null,
      "hasCustomCover": false, "addedAt": "2026-01-07T11:00:00.000Z", "updatedAt": "2026-01-08T12:00:00.000Z"
    },
    {
      "extensionId": "ext", "mangaId": "m4", "sourceLabel": "Source A", "title": "Monster", "subtitle": "Completed",
      "coverUrl": "https://a.example/covers/m4.jpg", "imageHeaders": null, "genres": ["Thriller"], "contentRating": "restricted",
      "status": "Completed", "knownChapterCount": 18, "newChapterCount": 0, "categoryIds": ["cat-reading"], "pinned": true,
      "linkedSources": [], "trackerScore": 9, "latestChapterAt": null, "originalCoverUrl": null, "hasCustomCover": false,
      "addedAt": "2026-01-09T13:00:00.000Z", "updatedAt": "2026-01-09T13:00:00.000Z"
    }
  ],
  "categories": [
    {
      "id": "cat-reading", "name": "Reading", "sortOrder": 0, "deleted": false, "updatedAt": "2026-01-02T10:00:00.000Z",
      "trackUpdates": true, "sortMode": "libraryDefault", "sortDescending": false, "showInLibrary": true, "manualOrder": []
    },
    {
      "id": "cat-fav", "name": "Favorites", "sortOrder": 1, "deleted": false, "updatedAt": "2026-01-03T11:30:00.500Z",
      "trackUpdates": false, "sortMode": "title", "sortDescending": true, "showInLibrary": false,
      "manualOrder": ["src2:slug:with:colon", "ext:m1", "ext:gone"]
    },
    {
      "id": "cat-gone", "name": "Old", "sortOrder": 2, "deleted": true, "updatedAt": "2026-01-04T00:00:00.000Z",
      "trackUpdates": true, "sortMode": "libraryDefault", "sortDescending": false, "showInLibrary": true, "manualOrder": []
    }
  ],
  "history": [
    {
      "extensionId": "ext", "mangaId": "m1", "sourceLabel": "Source A", "title": "Berserk", "subtitle": "Chapter 1",
      "chapterIndex": 39, "chapterId": "c1", "chapterNumber": 1, "progressFraction": 1.0, "timeReadMs": 120000,
      "isNovel": false, "timestamp": "2026-02-01T20:00:00.000Z", "coverUrl": "https://a.example/covers/m1.jpg",
      "updatedAt": "2026-02-01T20:05:00.000Z"
    },
    {
      "extensionId": "ext", "mangaId": "m1", "sourceLabel": "Source A", "title": "Berserk", "subtitle": "Chapter 3.5",
      "chapterIndex": 36, "chapterId": "c3", "chapterNumber": 3.5, "progressFraction": 0.5, "timeReadMs": 45000,
      "isNovel": false, "timestamp": "2026-02-05T21:30:00.000Z", "coverUrl": null,
      "updatedAt": "2026-02-05T21:31:00.000Z"
    },
    {
      "extensionId": "src2", "mangaId": "slug:with:colon", "sourceLabel": "Source B", "title": "Colon: The Title",
      "subtitle": "Volume 2", "chapterIndex": 1, "chapterId": "v2", "chapterNumber": null, "progressFraction": 0.25,
      "timeReadMs": 30000, "isNovel": true, "timestamp": "2026-02-07T07:00:00.000Z", "coverUrl": null,
      "updatedAt": "2026-02-07T07:00:00.000Z"
    },
    {
      "extensionId": "ext", "mangaId": "m2", "sourceLabel": "Source A", "title": "Vagabond", "subtitle": "Chapter 7",
      "chapterIndex": 0, "chapterId": null, "chapterNumber": 7, "progressFraction": 0.1, "timeReadMs": 1000,
      "isNovel": false, "timestamp": "2026-02-08T07:00:00.000Z", "coverUrl": null, "updatedAt": "2026-02-08T07:00:00.000Z"
    }
  ],
  "readChapters": {
    "ext|m1": ["c1", "c2"],
    "ext|m4": ["a01", "a02", "a03", "a04", "a05", "a06", "a07", "a08", "a09", "a10", "a11", "a12", "a13", "a14", "a15", "a16", "a17", "a18"],
    "other|unsaved": ["u1"]
  },
  "readNumbers": { "ext|m1": [1, 2] }
}
"""
}
