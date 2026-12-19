# Clans

Reading groups with a tag, roles, a clan board and, for qualifying clans, a text chat. Proposal, 2026-10-29. Nothing here is built.
Server side lives in `boundless-web` (Supabase migrations, `lib/`, `routes/`) and the Discord bot; the apps read it through the account API.

## 1. Who can do what

The founder's Patreon tier (`profiles.patreon_tier`, `patreon_status = 'active'`) is the clan's level. The ladder is the existing one in
`lib/patreon.js`: Reader $1, Supporter $2.99, Champion $5, Sponsor $25, Benefactor $100.

| | Supporter | Champion | Sponsor | Benefactor |
| --- | --- | --- | --- | --- |
| Create a clan | yes | yes | yes | yes |
| Members before recognition | 20 | 20 | 20 | 20 |
| Members once recognised (each step reviewed) | 30 | 50 | 100 | 200 |
| Account Sync titles for each active member (`clan` source) | 300 | 500 | 1000 | 2000 |
| Custom roles | 2 | 4 | 8 | 10 |
| Chat | review path only | review path only | yes, 3 channels | yes, 6 channels |
| Tag and banner | 3 to 4 letters, flat colour | plus gradient | plus icon | plus featured on the board |

Reader tier cannot create a clan. Joining needs no tier.

### 1.1 Sync limits are not a sum

`lib/sync-limits.js` already takes the highest limit that applies, never a sum. A clan becomes one more candidate there:
`{ source: 'clan', detail: <founder tier>, limit }` for an active member of a clan in good standing. A member who pays for a larger tier
keeps it; the clan never adds to a personal tier. The clan numbers sit one to two steps below the founder's own personal limit
(Supporter personal 1000, clan 300) so a founder paying $2.99 does not hand 20 people what $1 each would buy. A title row is about 300
bytes, so even 2000 titles is under 1 MB per member: the limits are about donor incentives, not server cost. All five numbers are
tunable in one table.

### 1.2 Active member

A member is active when `reading_streaks.last_read_date` is within the last 7 days in their own saved time zone (the server already
keeps this). Perks and board points count active members only. Leaving or being removed starts a 7 day cooldown before joining another
clan, so nobody hops between clans to collect perks.

### 1.3 When the founder lapses

The clan is never deleted. After a 14 day grace period the clan level drops to the lowest tier it qualifies for (members above the
cap keep their seat, no new joins), chat becomes read only unless the review path still holds, and the sync perk ends (nothing already
synced is removed, as with a lapsed personal pledge). Leadership can pass to the Vice Leader or any officer at any time, and the new
leader's tier then sets the level.

## 2. Recognition and the 20 member cap

A new clan holds up to 20. To grow it asks for recognition from the clan page. The server attaches its own numbers and posts them to a
Discord review thread, where staff approve or decline with a button:

- members now and the cap asked for;
- active members over the last 14 days (needs at least 60 percent of members);
- chapters read by the clan in the last 14 days;
- open reports and strikes on the clan and its officers;
- the founder's tier and account age.

An approval sets the cap for that step; the next step is reviewed again. A declined clan can ask again after 14 days. Recognised clans
get a badge, the clan board and the larger cap of their level (table above).

## 3. Roles and permissions

Ranks from the top: Leader, Vice Leader, Officer, Elder, Member. One Leader, at most 2 Vice Leaders. Custom roles (limit by level)
slot into the order. A member can act only on ranks below their own, never on their own rank or above.

Permissions are bit flags on the role:

| Flag | Meaning |
| --- | --- |
| `invite` | invite, approve and decline join requests |
| `kick` | remove a member from the clan |
| `ban` | ban from the clan and from joining again |
| `mute` | time out a member in chat, with a longest duration set on the role |
| `lockdown` | pause posting in a channel or the whole clan for ranks below a chosen one, for a set time |
| `delete_messages` | delete other members' messages |
| `pin` | pin messages |
| `announce` | post in announcement channels |
| `links` | post links |
| `mention_all` | use `@everyone` |
| `manage_info` | name, description, tag, banner |
| `manage_roles` | create and assign roles below one's own rank |
| `manage_channels` | create, rename, order channels within the level's limit |
| `view_audit` | read the audit log |

Defaults: Leader has everything. Vice Leader has everything except leader only actions. Officer has invite, kick, mute (1 hour),
lockdown (1 hour), delete_messages, pin, announce. Elder has invite, mute (10 minutes), pin. Member has none. Leader only, never delegated: delete the
clan, transfer leadership, change the founder link. Boundless staff can act on any clan and no clan role reaches another person's
private data.

## 4. Chat

### 4.1 Who has it

A clan has chat when it is recognised and either (a) its founder is Sponsor or Benefactor, or (b) it has passed the activity review: at
least 15 active members for 4 weeks running, no open strikes, approved in Discord like a recognition. Path (b) gets one chat channel
and one announcements channel; path (a) gets the channel count in the table. Members chat whatever their own tier.

To post an account needs to be at least 7 days old, have some reading history, not be under Parental Controls, and pass the adult
check. Adults only is a gate in one server function (`clan_chat_allowed`), so it can start on and be relaxed later, or the reverse.

### 4.2 Rules the server enforces

- Safe for work only. No NSFW content or conversation of any kind: nothing sexual, graphic or gory, no describing or sharing explicit
  material. Naming a title is fine; describing or sharing explicit content from it is not. This holds in every clan, whatever its
  level, and a clan cannot opt out, rename a channel to get round it or carry an NSFW name, tag or description. The filter blocks
  what it can, reports for it go to the top of the moderation queue, and a confirmed breach is a strike plus a 24 hour mute on the
  first offence.
- Text only. No uploads. Links off unless the role has `links`. No direct messages, no threads.
- A message is filtered before it is stored: slurs, sexual content, phone numbers, emails and addresses, invites to other servers,
  spam patterns. A blocked message is refused with the reason, never stored.
- Rate limit of 1 message per 2 seconds and 20 per minute, duplicates dropped, slow mode for the first 24 hours of a membership.
- Every message has Report and every person has Block. A report keeps the message and the 10 before it even if the author deletes it
  and shows in the moderation panel. Several distinct reporters hide the message until a person has looked.
- Strikes belong to the account: three strikes end chat everywhere. A clan that keeps drawing strikes loses chat, and the Leader
  answers for officers' actions.
- Every kick, ban, mute, delete and role change is written to an audit log the Leader, Vice Leader and staff can read.
- Push notifications for @mentions only.
- Messages are kept 30 days, then deleted. Reported messages and their context are kept in a sealed moderation store for 14 days
  after the report is closed, then deleted.
- The Data Safety form (Play) and privacy labels (Apple) must name user generated chat before it ships, and the report path and
  support contact must be visible in the app.

### 4.3 Restrictions

Clan roles use their permissions (section 3); staff can do all of it on any clan. Every action is written to the audit log with who,
whom, why and how long.

| Action | Who | Effect |
| --- | --- | --- |
| Mute | `mute`, up to the role's longest time | the member cannot post until it ends |
| Kick | `kick` | removed from the clan; may ask to rejoin |
| Ban | `ban` | removed and blocked from joining again, until lifted |
| Chat lockdown | `lockdown` | nobody below the chosen rank can post in a channel or the whole clan until it ends or is lifted; the Leader can lock indefinitely |
| Slow mode | `manage_channels` | a wait between messages in a channel |
| Disband | Leader only, with a confirmation | the clan ends: members lose its perks, the tag is released after 30 days, messages go with the 30 day retention, the Leader waits 30 days before founding another |
| Freeze | staff | chat locked and no new members, tag hidden, while a review runs |
| Remove tag, disband, suspend | staff | for a clan that breaks the rules; a staff disband also stops its founder from founding another until staff lift it |
| Chat ban | staff, or three strikes | the account cannot use clan chat anywhere |

A lockdown, a freeze and a disband can all be applied while a report is still open, so harm stops first and review follows.

## 5. Tags

A tag is 3 to 4 characters shown beside the name on profiles, comments, the clan board and in chat, drawn with the existing custom icon
system (gradient, icon) by level. Names, tags and descriptions go through the same filter and report flow as comments. Staff words,
lookalikes of staff and of other clans' tags are refused. A tag can be taken away by staff and the clan asked to pick another.

## 6. Boards

Clan boards are computed on the server from `reading_progress` and `reading_streaks` (never from a number an app sends), by active
members only, over a week, a month and a monthly season that resets so small clans can win. Money buys space, tags and cosmetics, never
points. The board reads through the same path as `lib/reading-leaderboard.js`.

## 7. Data model

All writes go through `SECURITY DEFINER` functions that check the caller's permission and run the filter. Tables are readable by
members through RLS and writable by nobody directly (the same rule `reading_streaks` follows since 2026-10-29).

`clans` (id, name, tag, description, banner, founder_id, leader_id, recognised, member_cap, chat_path, created_at),
`clan_members` (clan_id, user_id, role_id, joined_at, left_at), `clan_roles` (id, clan_id, name, colour, position, permissions bigint),
`clan_requests` (join requests and invites), `clan_channels`, `clan_messages` (channel_id, author_id, body, created_at, deleted_at),
`clan_reports`, `clan_audit`, `clan_bans`, `clan_mutes`, `clan_reviews` (recognition and chat reviews with their numbers).
Realtime is needed only for open chats; start by polling every few seconds while a chat is open, then move to Supabase Realtime for
chat enabled clans once it pays for itself (see the realtime handoff note: it waits on donor revenue).

## 8. Order of work

1. Clans, roles, tags, join requests, the 20 member cap, the clan board, the sync perk, the Discord review flow.
2. Chat for chat enabled clans, with the filter, reports, audit and retention job.
3. Seasons, clan streaks and weekly goals, shared shelf.

## 9. Open questions

- Adults only for chat from day one, or off until the first reports? (Gate is one function.)
- The exact numbers in the table: clan sync limits, cap steps, channel counts, custom role limits.
- Is the review path (b) for chat wanted from day one, or only after the first clans are recognised?
- Where staff approve: a Discord thread with buttons, as proposed, or the website's admin panel.
