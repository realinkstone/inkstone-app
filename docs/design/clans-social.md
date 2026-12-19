# Clans, friends and the new boards

Extends `clans.md` (tiers, roles, chat, tags, data model are settled there and not repeated). Plan, 2026-11-24. Nothing here is built.
Server work is in `boundless-web`; the apps only read and call the account API.

## 0. Decisions, 2026-11-24

Guild is the user facing word (clans.md says clan; same thing).

- **Created in Discord.** `/guild create` in the Boundless server, run by the bot in `boundless-web`. The app never creates a guild; it
  reads, discovers, applies, manages and leaves. Creation needs the **Guild Founder** perk role (below). The bot makes the guild
  row, a tag, and optionally a Discord role and channel for it, and links the founder's Discord and Boundless accounts (the account
  link already exists for the leaderboard).
- **Perk, two ways.** Founder status comes from a Patreon tier (the ladder in `lib/patreon.js`, threshold set in one table) or from a
  **staff grant** that does not need Patreon: `guild_grants(user_id, granted_by, level, reason, expires_at)`, set with a staff only
  `/guild grant @user level days` (or no expiry). A grant gives the same founder role as the tier it names and is audit logged. A lapsed
  Patreon tier follows `clans.md` 1.3 unless a grant still covers it.
- **Public guilds.** A guild is Public (listed, Open or Request mode, section 1) or Private (Invite only or Closed, unlisted). Public
  guilds show in Discover in the app and in `/guild list` and `/guild info` in Discord.
- **Apply.** From the app (guild page, Apply) or Discord (`/guild apply`), same request row, answered in either place. A decision
  posts to the applicant in both, if they opted in.
- **Roleplay guilds.** A guild can be marked Roleplay. This is a flavour switch, not a separate system: free named ranks and titles
  (the role table in section 4 lets the leader rename any rank), an in character blurb on each member card, and a Roleplay filter in
  Discover. It does not relax any rule: SFW only, the filter, reports and strikes apply in full (`clans.md` 4.2).
- **Leader roles.** The leader makes ranks with any name (Vice Leader, Manager, Recruiter, Scribe), orders them, and picks each rank's
  permission flags from `clans.md` 3. Number of ranks follows the founder level (`clans.md` table).
- **Seasons are monthly.** Reset on the 1st, server time. Top three guilds get a Season No. 1, 2 or 3 frame (gold, silver, bronze) and chip
  for the next month; a member's chip needs them active in the season. Metals are earned only, never bought or granted.
- **Cards are cosmetics.** Profile and guild card frames, banner patterns, tag styles and a few slow effects; drafts in
  `docs/design/clans-cards-draft.md` and the preview page. Built from the real tokens; frame spec lives in `core/model`.
- **Discord and app stay one source of truth.** Every action is a server function; the bot and the apps are two clients of it.

## 1. Join modes

A clan has one mode, set by `manage_info`, changeable any time (a change never kicks anyone).

| Mode | Who can join | Notes |
| --- | --- | --- |
| Open | anyone not banned, not in cooldown | joins at once, still bound by the member cap and slow mode |
| Request | anyone asks, an `invite` role approves | optional question (200 chars, filtered) and a minimum bar |
| Invite only | only by invite link or a direct invite | hidden from search, shown on the board if recognised |
| Closed | nobody | no new members, no requests; for a full or paused clan |

Minimum bar (Open and Request, all optional, all checked by the server): account age in days, chapters read, streak days, adult check
on or off. A person who misses the bar sees which one, never the numbers of other members.

Requests: `clan_requests(kind: request|invite, status: pending|approved|declined|withdrawn|expired)`. Expire after 14 days. One pending
request per person, at most 3 pending across clans. A decline can carry a short reason and blocks a re-ask for 3 days. Officers get one
queue with Approve, Decline and Ban. Invite links are single clan, expire (1 day, 7 days, never), have a use limit, and the leader can
revoke all. A full clan turns Open into Request with a waitlist note rather than refusing silently.

Leaving or removal keeps the 7 day cooldown from `clans.md` 1.2. A kicked member may ask again; a banned one cannot until lifted.

## 2. Friends

Small and private, not a feed. Friend means mutual and accepted. Follow is one way and public-profile only.

- Add by username, from a profile, from a clan member list or from a link. Request, accept, decline, remove, block. Block hides both
  ways, removes the friendship and any pending request, and stops clan invites from that person.
- Privacy per account: who may send requests (everyone, friends of friends, clan members, nobody) and what friends see (currently
  reading, streak, last active, library). Defaults: requests from everyone, friends see streak and currently reading, library hidden.
- What friends get: a Friends board, "friends reading this" on a title page (count and avatars, only where the friend allows it),
  nudges (one tap, once a day per friend, no text), a shared reading list the two edit together, and a Discord presence link.
- No direct messages anywhere, same as clans. Nudge is the only message, from a fixed set.
- Limits: 200 friends, 20 pending outgoing requests. Rate limited per account; a spiking decline rate raises a review flag.

## 3. Boards (new)

All computed on the server from `reading_progress` and `reading_streaks`, never from a number an app sends. Active members only for
clans. Money buys cosmetics and space, never points. The existing four boards (Discord, Chapters, Time, Streak) stay as the global tab.

| Board | Scope | Windows | Rank by |
| --- | --- | --- | --- |
| Global | everyone | today, 7 days, 30 days, all time | existing four categories |
| Friends | mutual friends plus me | week, month, all time | chapters, time, streak |
| Clan inside | members of one clan | week, month, season | contribution points |
| Clans | clan against clan | week, month, season | points per active member, so small clans can win |
| Titles | per title | all time | readers and chapters read, opt in |

Clan points per active member: chapters read (capped per day to blunt scripts), reading time, streak days, and a flat weekly bonus for
being active every day. A cap per member per day stops one reader carrying a clan. Season: monthly, resets points, keeps a hall of past
winners. Ties break by earlier reaching the total.

Anti cheat: points from time need a reader session the server saw open and close; a chapter counts once per account per title per
season; outlier accounts are held for review, not shown, then released or removed. A board row never shows hidden accounts
(`leaderboard_hidden`).

## 4. Clan features beyond clans.md

- Clan page: banner, tag, description, mode, member count and active count, officers, recent milestones, season rank.
- Weekly goal: the clan sets a chapter target, progress bar, reward is a cosmetic (banner frame) never points.
- Shared shelf: a list members add titles to; shows who is reading each. Capped by level.
- Activity feed: joins, goal hit, season rank, no per message content. Retained 30 days.
- Roles per `clans.md` 3. New flags: `manage_requests` (split from `invite`), `manage_goals`, `manage_shelf`.
- Discover: search by name or tag, filter by mode, language, size, activity. Hidden: Invite only, Closed, frozen clans.
- Notifications (opt in each): request answered, invited, friend request, nudge, goal reached, season ended.

## 5. App surfaces

Android (Compose), desktop (Compose) and Apple (SwiftUI), same feature module in `feature/social`, state in view models, three UIs.

- Tab or More entry "Community" with segments Boards, Friends, Clans. Boards reuses the existing Leaderboard screen with a scope
  picker (Global, Friends, my Clan, Clans).
- Clan page, Discover, Requests queue, Invite sheet, Settings (mode, bar, roles), Member list with role actions.
- Friends list, requests, privacy, nudge, find by username.
- Title page: "friends reading" strip.
- Strings in the six languages from the start; the Messages table for server errors.

## 6. Build order

1. Server: tables and functions for friends, clans, members, requests, modes, bars (RLS, `SECURITY DEFINER`, tests in boundless-web).
2. Client: models, repository over the account API, view models with tests, Friends and Friends board.
3. Clans: create, Discover, join by mode, requests queue, roles, member management, clan page.
4. Clan board and Clans board, seasons, anti cheat holds.
5. Goals, shelf, feed, notifications.
6. Chat per `clans.md` 4 (separate review, Data Safety and privacy labels first).

Steps 1 to 4 are the first release. Chat stays a later release as `clans.md` says.

## 7. Open questions

- Roleplay: is "flavour switch" right, or do you want in character posts, character sheets or a roleplay channel in Discord?
- Founder threshold: which Patreon tier, and what levels can a staff grant name?
- Friends first, or guilds first? (Friends is smaller; the guild work depends on the Discord bot side.)
- Does the Discord review for recognition (`clans.md` 2) stay, now that creation already lives in Discord?
