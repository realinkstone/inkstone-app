# Community API contract

The one contract the server (boundless-web), the Discord bot and the three apps build against. Draft 1, 2026-11-24.
Design: `clans.md`, `clans-social.md`, `community-design.html`. Words: Guild in the product, `guild` in code and tables (clans.md says clan).

Base `https://boundless.moe/api/app`, bearer token (`requireBearerAuth`), JSON, `Cache-Control: no-store`. Errors: `{error: code, message}`, codes below.
Ids in the API are public: a guild is `slug` (lowercase tag, unique), a person is `username`. No uuid, email or request id ever leaves the server.
Every write goes through a `SECURITY DEFINER` function and the lib layer; apps never reach tables. Limits are soft in Express, hard in SQL.

## Shapes

```
Person   {username, displayName, accent, portrait|null, frame|null}           (frame: Look, or null for Plain)
Look     {pattern: lines|dots|waves, c0: "#RRGGBB", c1: "#RRGGBB", frame: plain|edge|duo|aurora|sheen|gold|silver|bronze, tagStyle: plain|outline|solid}
GuildCard{slug, name, tag, look: Look, mode: open|request|invite|closed, listed, roleplay, language, members, active, full, seasonRank|null, medal: gold|silver|bronze|null}
Guild    GuildCard + {description, question|null, bars: {accountDays|null, chapters|null, streakDays|null}, founderLevel, weeklyGoal: {target, done}|null,
          leadership: [{person: Person, rankName}], viewer: ViewerState}
ViewerState {member: bool, rank: {name, position, perms: [string]}|null, request: none|pending|declined|banned, cooldownUntil|null, canApply: bool,
          barChecks: [{kind: accountDays|chapters|streakDays, need, have, met}], waitlist: bool}
Rank     {id, name, position, color|null, perms: [string], members}
Perm     invite | manage_requests | kick | ban | manage_info | manage_ranks | manage_goals | manage_shelf | view_audit        (leader-only never listed)
Request  {id, person: Person, answer|null, level, chapters, streakDays, accountDays, at}
Board entries  {position, name, username|null, slug|null, avatar|null, accent, value, valueLabel, secondary|null, medal|null}
```

## Friends (reuses lib/profile-social.js and its rules; mounted at `/social`)

| Route | Notes |
| --- | --- |
| `GET /social/state` | `{incoming:[Person+at], outgoing:[Person+at], counts:{likes,friends,viewsTotal}, nudges:{incoming:[{person,at}]}}` |
| `GET /social/friends?offset=` | own list, 12 a page: `{items:[FriendRow], total, more}`; `FriendRow = Person + {readingNow:{title,chapter}|null, streak|null, lastActive|null}` per that friend's sharing |
| `GET /social/friends/:username?offset=` | another reader's list when they allow it: `{items:[Person], total, more, hidden}` |
| `POST /social/requests` `{username}` | send; same 403 `not_accepting` body as the website |
| `POST /social/requests/cancel`, `/respond {username, accept}`, `/decline-all`, `/friends/remove {username}` | as the website |
| `GET /social/blocks`, `POST /social/blocks {username}`, `/blocks/remove` | |
| `GET /social/settings`, `PUT /social/settings` | existing fields plus `{shareReading, shareStreak, shareLastActive, showInFriendsReading, nudgesFrom: friends|nobody}` |
| `POST /social/nudge {username}` | friends only, once per day per pair, fixed message; push + inbox row; `429 nudge_today` |
| `GET /social/reading?title=<catalog key>` | `{friends:[Person+{chapter}], total}` only friends who share; for the title strip |
| `POST /social/report {username, reason}` | as the website |

New SQL: `social_nudges(sender, recipient, day)`, settings columns above (defaults: reading on, streak on, last active on, strip on, nudges from friends).

## Boards

`GET /leaderboard` (existing) gains `scope=global|friends|guild` (default global); `friends` needs the token and ranks me plus mutual friends; `guild` ranks my guild's
members by guild points. `GET /guilds/board?season=YYYY-MM` (default current): `{season, startsAt, endsAt, total, entries: Board entries (guilds), me|null}`, ranked by
points per active member. `GET /guilds/season/last`: `{season, winners:[3 GuildCard], mine:{rank, medal, chapters, activeDays, shareOfPoints}|null}`; the app
shows the season ended screen once per season (client remembers it).

Points per member per day, computed from `reading_progress`/`reading_streaks` only: chapters read (cap 60 a day) x 1, reading minutes (cap 240) x 0.1, an active day +5. A chapter counts once per account per title per season.
A guild's score is sum of active members' points divided by active members (active = read in the last 7 days in their own time zone). Season is the calendar month in UTC,
scored by a nightly job into `guild_season_scores`; the current month is read live from that table plus today.

## Guilds (`/guilds`)

| Route | Who | Notes |
| --- | --- | --- |
| `GET /guilds?query&mode=open\|request&roleplay=1&language&offset` | any signed in | listed guilds only, 20 a page: `{items:[GuildCard], total, more}` |
| `GET /guilds/mine` | member | `Guild` or `null` |
| `GET /guilds/:slug` | any | `Guild` (unlisted guild only to members or invited) |
| `POST /guilds/:slug/join` | any | open mode only; `409 full` adds to waitlist; `cooldown`, `banned`, `bars_not_met` |
| `POST /guilds/:slug/apply {answer}` | any | request mode; one pending per person, 3 pending total; `409 pending` |
| `POST /guilds/:slug/apply/withdraw` | applicant | |
| `POST /guilds/:slug/leave` | member | starts 7 day cooldown; leader must transfer first (`409 leader`) |
| `GET /guild-invites`, `POST /guild-invites/:token/accept` | any | invite link tokens: expire, use limit, revocable |
| `POST /guilds/:slug/invites {expires:"1d"\|"7d"\|"never", uses}`, `DELETE /guilds/:slug/invites` | invite | create one link, revoke all (revoke needs manage_info) |
| `GET /guilds/:slug/requests?status=pending\|history` | manage_requests | `{items:[Request]}` |
| `POST /guilds/:slug/requests/:id/approve`, `/decline {reason}`, `/ban` | manage_requests | decline blocks a re-ask 3 days |
| `GET /guilds/:slug/members?query&offset` | member | `{items:[Person+{rankName, position, activeState}]}` |
| `POST /guilds/:slug/members/:username/rank {rankId}`, `/remove`, `/ban` | by perm, ranks below own only | |
| `GET /guilds/:slug/ranks`, `PUT /guilds/:slug/ranks` `{ranks:[{id?,name,position,color,perms}]}` | manage_ranks | at most the founder level's rank limit; a rank cannot get a perm its editor lacks |
| `PUT /guilds/:slug/settings {mode, question, bars, roleplay, listed, language, description}` | manage_info | text filtered like comments |
| `PUT /guilds/:slug/look {pattern, c0, c1, frame, tagStyle}` | manage_info | frame must be unlocked (below); contrast checked |
| `PUT /guilds/:slug/goal {target}` , `GET/PUT /guilds/:slug/shelf` | manage_goals, manage_shelf | shelf capped by level |
| `GET /guilds/:slug/activity` | member | 30 days, no message text |
| `POST /guilds/:slug/transfer {username}` | leader | |

Errors: `unauthorized` 401, `forbidden` 403, `not_found` 404, `cooldown` 403 (+`cooldownUntil`), `banned` 403, `bars_not_met` 403 (+`barChecks`), `full` 409, `pending` 409,
`leader` 409, `limit` 429, `filtered` 422 (+`field`), `invalid` 422, `rank_limit` 422.

Frames: `plain`, `edge`, `duo` free. `aurora`, `sheen`, banner patterns `dots` and `waves`, `tagStyle` other than `plain` need the founder level of Supporter or a grant. `gold`, `silver`,
`bronze` are set only by the nightly season job for the month after a top 3 finish (`guild_medals(guild, season, medal)`); never writable through the API.

A guild's `Look` also rides on each member's `Person.frame` only for guild-earned metals (the Season chip), never the guild's pattern.

## Creation, founders, grants (Discord, bot only)

Bot to server over a service route `POST /api/bot/guild/<action>` with the bot secret header (same pattern the existing bot routes use), not the app bearer. Actions:
`create {discordId, name, tag, mode}` (requires a linked account and a founder level), `grant {discordId, level, days|null, reason, by}` (staff), `revoke_grant`, `transfer`,
`apply {discordId, slug, answer}`, `requests {discordId, slug}`, `decide {discordId, requestId, approve|decline, reason}`, `rank {discordId, slug, username, rankName}`,
`list {query}`, `info {slug}`. The same SQL functions as the app routes; `discordId` is mapped to the account through `discord_link_codes`/the existing link, and the same perms apply.
Founder level comes from `profiles.patreon_tier` (status active) or an unexpired row of `guild_grants`, whichever is higher. A founder keeps one guild.

## Tables (migration `20261125000001_guilds.sql`, replay safe, RLS on, no policies, grants revoked like the social tables)

`guilds`, `guild_members(guild, user, rank, joined_at, left_at)`, `guild_ranks`, `guild_requests(kind request|invite, status, answer, decided_by, reason)`, `guild_bans`,
`guild_invites`, `guild_cooldowns(user, until)`, `guild_grants`, `guild_goals`, `guild_shelf`, `guild_activity`, `guild_audit`, `guild_season_scores(season, guild, points, members)`,
`guild_medals`, `social_nudges`. Founder limits table `guild_levels(level, member_cap, ranks, shelf, ...)` tunable in one place. Not applied to production by an agent:
the owner applies it after two local runs and the privilege test, as with the social tables.

## Client rules

Apps read this contract through `data/social` (repositories returning `Outcome`), view models in `feature/social`, three UIs. Strings in `core` only as error codes; the UIs
translate (six languages) and map codes to the Messages table. Season ended is shown once per season. No number is hardcoded; every rank and value is the server's.

## Deviations

Server build, 2026-11-24 (boundless-web: `routes/app-social.js`, `routes/app-guilds.js`, `routes/bot-guild.js`, migrations `20261124000001` and `20261125000001`). Each line is a place where the server differs from, or adds to, the text above.

Friends
- Limits are the website's (500 friends, 20 pending out), not the 200 of `clans-social.md`. Friend errors keep the website's codes (`not_accepting`, `unavailable` for an unknown or hidden person, `standing`, `limit`); only a missing token is `unauthorized`. `GET /social/friends/:username` also carries `hidden: false` when the list is visible.
- `Person.frame` is added by the app routes only (never the website). It is the Look of a guild earned metal, for a current member of last season's medal guild who scored points in it, else `null`.
- `readingNow` is the friend's latest `reading_progress` row from the last 6 hours, titled from `library_entries`; `chapter` is that row's `chapter_id`. `lastActive` is a day (`YYYY-MM-DD`), `streak` is null at 0. The title key of `GET /social/reading` is `<sourceId>|<mangaId>`.
- The five new settings are not "widening": they show things to friends only, so they save without `confirm`. `GET` and `PUT /social/settings` return the thirteen keys; the website's settings API still returns its eight.
- Nudge: `at` of an incoming nudge is the UTC day. Extra answers: `429 nudge_limit` (50 a day), `403 not_accepting` (the friend takes nudges from nobody), `404 unavailable` (not a friend, or blocked). Nudges older than a week are pruned by `social_nudge_prune`.

Boards
- `scope=friends` uses the existing windows (`today`, `7d`, `30d`, `all`) of the leaderboard, not week, month and all time; the category `discord` falls back to `chapters`. A friend who keeps `shareReading` off is left out of chapters and time, one who keeps `shareStreak` off of streak. Zero counts are not ranked, so `me` is null at 0.
- Board entries keep the existing keys (`avatarUrl`, `unit`, `badge`) and add `slug`, `avatar` (same value as `avatarUrl`) and `medal`. On the current season `medal` is the one the guild earned last season; on a past season, that season's.
- `scope=guild` ranks all members with points this season (stored through yesterday plus today); a reader in no guild gets an empty board, not an error. `GET /guilds/board` also takes `limit` and `offset` (default 100).
- Scoring (`lib/guild-points.js`): a chapter row counts on the UTC day it was last updated, and its reading time goes to that day. Points count current members only, from the day they joined; a member who left loses the points in a season that is re-scored. Ties break by points, then active members, then slug (not by who reached the total first). The job scores the running season up to the start of today and re-scores the finished one on the first three days of the month. `guild_member_scores(season, guild, user, points, chapters, active_days)` is a table added for `mine` and for the frames.

Guilds
- Added: `GET /guilds/:slug/audit` (needs `view_audit`), a direct invite by `POST /guilds/:slug/invites {username}` (one use, 7 days) which `GET /guild-invites` then lists with a token, `total` and `more` on the member list, and `system` (`leader`, `default` or null) on a Rank.
- Added error codes: `member` 409 (already in a guild), `taken` 409 (name or tag, from create), `no_founder_level` 403, `has_guild` 409, `not_linked` 404 (bot, no linked account), `unavailable` 503 (migration not applied), `rate_limited` 429. A request that no longer holds (applicant joined elsewhere, is banned or waiting) is `404 not_found`.
- Ranks: `Leader` (position 0) and the default `Member` (position 1000) always exist and may be renamed; custom ranks sit between at positions 1 to 999 and are counted against the level's limit. A rank absent from `PUT ranks` is deleted when it is below the editor, its members fall back to the default rank.
- `guild_levels` holds every number that depends on the founder level: member cap 20 and the recognised cap, custom ranks, shelf, sync titles. The shelf caps (10, 20, 40, 80) are my own; the rest are the numbers of `clans.md`. A staff `recognised` flag on `guilds` selects the larger cap; there is no route for it.
- The 14 day grace of `clans.md` is not built: a lapsed leader leaves the guild at the lowest level, nothing is deleted, and a premium look can no longer be saved until a level returns.
- The waitlist is advisory (a row is recorded, nobody is admitted by it). Frozen guilds (`guilds.frozen`, set by staff) are hidden and refuse joins. `invite` and `closed` guilds are never listed. Reserved slugs: `mine`, `last`, `null`.
- Look contrast: one text colour, white or black, must reach 3:1 on both banner colours. Premium looks are `dots`, `waves`, `aurora`, `sheen` and a tag style other than `plain`.
- Text filter: the comment profanity list plus staff and brand words and their lookalikes (digits, symbols, other scripts, plurals), links, e mail addresses and invisible characters. A refusal is `422 filtered` with the `field`, never the word.
- Write routes answer the refreshed `Guild` (join, apply, withdraw, settings, look, goal, accept) or `{ok: true}`.

Bot
- The secret is `Authorization: Bearer <COMMUNITY_API_TOKEN>`, the same token as `/api/community`. `decide` takes `approve: true|false` or `decision`. `grant` needs `level` (one of the four founder levels), `days` (1 to 3650 or null), `reason`, `by`. The staff check is the bot's; the server records `by`.
- Answers: `create` returns `{ok, slug, name}`, `apply` returns `{ok, guild: {slug, name}}`, `grant` returns `{ok, id, level, days}`, and `decide` returns `{ok, approved, applicantDiscordId, guild: {slug, name}}` (`applicantDiscordId` is null when the applicant has no linked Discord). To give `decide` the guild and the applicant, `guild_request_decide` now also answers `slug`, `name` and `user_id` on success; the lib keeps `user_id` inside the server and the app route still answers `{ok: true}`.

Not scheduled
- `scripts/guild-season-job.js` is not scheduled anywhere; neither migration schedules a cron job.
