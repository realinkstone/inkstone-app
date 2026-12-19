# Title shares

Plan, 2026-11-26, for 3.6.0. A reader sends a friend a title: a card with the cover, a short synopsis and one line picked from a
fixed set. The friend opens it, reads the synopsis and starts reading or saves it. A share lasts 7 days, then the server deletes it.
There is no free text anywhere, same as nudges (clans-social.md section 2: no direct messages).

## 1. Rules

- Friends only, both ways unblocked. A share to someone who is not a friend is refused.
- A sender may send 30 shares a day and name at most 5 friends in one send.
- The same title to the same friend replaces the earlier share (one row per sender, receiver and title).
- A receiver holds at most 60 shares; the oldest go first.
- A title the source rates Restricted cannot be shared. Mature is sent with its rating and the receiver's app applies the receiver's
  content rules: a card the rules hide is not shown, a blurred one stays blurred.
- A share expires 7 days after it was sent, opened or not. Expired rows are deleted by the daily job and by every list call.
- The text of a card (title, synopsis, source name) is what the sender's source gave, cut to length by the server and passed through
  the server's word filter; a card that fails the filter is refused.
- Receiving can be turned off: friend settings gain `sharesFrom`: `friends` (default) or `nobody`.

## 2. The line

One of a fixed set, stored as its key; the apps own the words and translate them.

| key | words |
| --- | --- |
| must_read | Must read |
| binge | Binge this tonight |
| peak | Peak fiction |
| tissues | Bring tissues |
| twists | The twists. Trust me |
| cozy | Cozy read |
| hype | Believe the hype |
| slow_burn | Slow burn, worth it |
| art | Read it for the art |
| ours | This one is so us |

An unknown key reads as `must_read`.

## 3. Data (server, Supabase)

`title_shares`: `id uuid pk`, `from_user uuid`, `to_user uuid`, `source_id text`, `manga_id text`, `source_name text (<= 60)`,
`title text (<= 200)`, `cover text (<= 600, https only)`, `synopsis text (<= 600)`, `kind text ('comic'|'novel')`,
`rating text ('unknown'|'mature')`, `chapter_count int null`, `line text`, `created_at timestamptz`, `expires_at timestamptz`
(created + 7 days), `opened_at timestamptz null`. Unique `(from_user, to_user, source_id, manga_id)`. Index `(to_user, created_at
desc)` and `(expires_at)`. RLS on, no direct access: every read and write is a `SECURITY DEFINER` function called by the API.

## 4. API (`/social`, same auth, envelope and error shapes as the rest of community-api.md)

- `POST /social/shares` body `{to: [username], sourceId, mangaId, sourceName, title, cover, synopsis, kind, rating, chapterCount,
  line}` -> `{sent: [username], skipped: [{username, reason}]}`; reason is `not_friend`, `blocked`, `not_accepting` or `full`.
  Errors: 422 `invalid` (field), 422 `restricted`, 422 `filtered`, 429 `rate_limited`.
- `GET /social/shares?box=in|out&offset=0` -> `{items: [Share], total, more, unopened}` newest first, 20 a page.
  `Share = {id, from: Person, to: Person, sourceId, mangaId, sourceName, title, cover, synopsis, kind, rating, chapterCount, line,
  createdAt, expiresAt, openedAt}` (times in epoch milliseconds, `Person` as elsewhere).
- `POST /social/shares/:id/open` (receiver) -> 204. Sets `opened_at` once.
- `POST /social/shares/:id/remove` -> 204. The receiver dismisses it or the sender takes it back; either deletes the row.
- `GET /social/state` gains `counts.shares`: unopened shares.
- `GET/POST /social/settings` gain `sharesFrom`.

## 5. Apps

- `core/model/community`: `TitleShare`, `ShareLine`, `ShareBox`, `ShareDraft`.
- `data/social`: `SharesRepository` (send, list, open, remove).
- `feature/social`: `ShareSendViewModel` (pick friends and a line for a title), `ShareInboxViewModel` (Shared With You and Sent),
  `ShareCardViewModel` (one opened card: mark opened, Start Reading, Add to Library, Open Title, Remove). A title whose source the
  receiver does not have offers Find in My Sources, which searches every source for the title.
- UI: a Share With a Friend action on the title page (not for local files, not for Restricted titles, signed in only); a Shared With
  You row at the top of the Friends segment with a count of unopened cards; the card: cover, title, who sent it, their line in large
  type, days left, the synopsis, then Start Reading, Add to Library and Open Title. Comics and novels alike.
