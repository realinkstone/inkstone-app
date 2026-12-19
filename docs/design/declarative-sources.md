# Declarative sources

A source can be written as data instead of a program. The app reads the file, asks the site, finds the parts of each title and answers
the four calls of the source contract natively, with the JSON a script would give, so the client, the reader and the library cannot
tell the two apart. A file is declarative when it is a JSON object with `"format": "boundless-declarative/1"`; anything else is a
JavaScript program as before. The catalog, the installer, the hash check, the host list and the updates treat both the same: a
declarative source is published in a repository like any other and the app still ships with none.

What it gains over a script: no JavaScript to start or run (faster, above all where JavaScript has no JIT), no code at all (a spec can
only ask for what the manifest's hosts allow), and a reason for every failure (`pages` section found no `.reader img`).
What it cannot do: tokens, signatures, anything that needs logic. Those stay scripts.

Every request goes through the request handler the scripts use, so the host check, the pacing of the source's lane, the saved
session and the handling of a site's security check are the same.

## The file

```json
{
  "format": "boundless-declarative/1",
  "baseUrl": "https://site.example.com",
  "headers": { "Referer": "https://site.example.com/" },
  "feeds":   [ { "id": "popular", "title": "Popular", "request": "{baseUrl}/popular?page={page}",
                 "items": ".card", "fields": { "mangaId": "a@href", "title": ".t", "image": "img@data-src" } } ],
  "search":  { "request": "{baseUrl}/search?q={query:url}&page={page}", "items": ".card", "hasNext": "a.next@href",
               "fields": { "mangaId": "a@href", "title": ".t", "image": "img@data-src | absolute" } },
  "details": { "request": "{id}", "fields": { "title": "h1", "image": ".cover@src", "desc": ".desc", "tags": ".genre",
                                              "status": ".status", "completed": ".status" } },
  "chapters": { "request": "{id}/chapters", "items": ".chapters li",
                "fields": { "id": "a@href", "name": "a", "time": "time@datetime | iso" } },
  "pages":   { "request": "{chapterId}", "items": ".reader img", "fields": { "url": "@data-src || @src" } }
}
```

- `request` is an address template, or `{ url, method?, headers?, body? }`. Variables: `{baseUrl}`, `{query}`, `{page}` (from 1), `{feed}`,
  `{tags}` and `{excluded}` (ids, comma separated), `{id}` (a title's id), `{chapterId}`. `{name:url}` makes the value safe for an address.
  A relative address is resolved against `baseUrl`.
- `type` is `html` (the default) or `json`. `items` picks the entries of a list: a CSS selector, or a path to an array.
- `search` is used when there is search text, a `feeds` entry when there is none (the one asked for, else the first), `search` as a last resort.
  The next page is asked while `hasNext` finds something, or, without it, while a page listed anything.
- A title's fields are the ones of `mangaInfo`: `mangaId` (resolved to a full address), `title`, `image`, `desc`, `tags` (every match),
  `status`, `author`, `completed`, `chapters`, `rating`. A chapter's: `id`, `name`, `number` (the first number of the name when left out),
  `time` (milliseconds), `group`, `volume`. A page's: `url`.

## Expressions

    selector@attribute | transform | transform  ||  another way to read the same part

For HTML the selector is CSS (empty is the element itself) and the attribute is `text` (the default), `html`, `ownText` or an attribute's
name. For JSON the part before `@` is a path: `data.name`, `items[0].id`, `$.data`, empty for the value itself. `||` tries the next way when
the first found nothing. Transforms: `trim`, `lower`, `absolute`, `number`, `iso` (ISO 8601 to milliseconds), `regex:PATTERN` (its first
group, or all of it), `replace:FROM=>TO`, `prefix:TEXT`, `suffix:TEXT`.

## Where it lives

`data/sources/.../engine/declarative`: `DeclarativeSpec` (the file and its checks), `Expressions` (the language and the templates),
`DeclarativeSourceEngine` (the four calls), `DeclarativeEngineLoader` and `DispatchingEngineLoader` (which engine a file needs). The HTML
is read with Ksoup (Apache 2.0), a Kotlin Multiplatform port of jsoup.

## Not yet

Per page `headers` and `descramble` recipes, sign in, settings, `getSearchTags`, `getChapterDates`, and a pre-install check that a spec's
selectors still find something. A script remains the way for those.
