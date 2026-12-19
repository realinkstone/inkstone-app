# Reading cache

What a reader keeps so a chapter opens at once and still opens offline. Three layers, each with one job.

## Pictures

The page and cover pictures a reader has seen sit in each platform's image cache (Coil on Android, `ImagePipeline` on Apple), held to the
Reading Cache limit of the Storage page (100 MB to 10 GB or no limit, 1 GB by default). The least recently used go first.

## Chapters

The page list of a comic and the text of a novel are kept in `chapterContentEntity` (migration 13), written by `SqlChapterContentCache`
through the source client after every answer a source gives. A reopened chapter is read from here before the source is asked.

| | Fresh | After that |
| --- | --- | --- |
| Comic page list | 30 minutes | Asked of the source first, because the page addresses can be signed and short lived. The old list answers only when the source cannot (offline, down). |
| Novel text | 12 hours | Served at once and asked of the source again behind the reader. |

Other rules: a chapter nobody opened for 45 days is dropped; the table holds at most 8000 rows and 128 MB and the least recently used go
first, down to 80 percent of the cap so the next write does not trim again; one chapter bigger than the whole cap is not kept; a row that
cannot be read is a miss and is deleted; installing, updating, removing a source or changing one of its settings forgets what was kept for
it (`DefaultSourceRuntime.invalidate`). A cache failure never reaches the reader: a read that throws is a miss and a write that throws is a
warning in the error log.

The Storage page lists the kept chapters as Chapter Text and Page Lists, and Clear Reading Cache empties them with the pictures. A graph
with no database (a test) binds `NoChapterContentCache`, which keeps nothing.

## Responses

`ResponseCache` keeps successful source responses in memory for 90 seconds, so leaving a feed and coming back is instant. It is not a
catalog; a pull to refresh empties it.
