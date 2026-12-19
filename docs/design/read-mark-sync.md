# Read mark sync

The account keeps each chapter's read or unread state in step on its own. The manual Push and Pull on the Account Sync page stay for a full merge or replace of the library.

## What goes and what comes

A chapter the reader finishes, marks by hand or marks in bulk goes to `reading_progress` a few seconds later: `completed` true for read, false for unread, `page_index` 0 and the time the reader did it as `updated_at`. The reading time column is left out, so a push never lowers a total another device counted. A mark that a backup, a tracker, another device or a prune makes is not sent, so nothing echoes.

The app brings what other devices did when it comes to the front and every five minutes. Rows with an `updated_at` after the cursor (looking back five minutes for clocks that disagree) are applied: a read is stored as a backfilled mark, an unread removes the mark only when it is newer than the mark here. A row that stopped on a page of a chapter is a chapter in progress, not an unread, and is skipped.

## Rules

- The first run only sets the cursor to now. It never rewrites a library made before.
- A chapter changed here and not yet sent is not overwritten by a pull.
- Signing out or switching account drops what waits and the cursor.
- Sync Automatically (default on) and Sync Only on Wi-Fi gate it. Both are on the Account Sync page.
- Failures go to the error log. The next mark or the next visit tries again.

## Where it lives

`ReadMarks.changes` and `ReadMarks.applyRemote` in `data/library`, `ReadStateCloud` in `data/account/sync`, `AccountAutoSync` in `feature/settings/account`, `AccountSyncPreferences` in `core/preferences`. Android starts it in `BoundlessApplication`, Apple in `BoundlessApp` through `Services.accountAutoSync()`.

## Not built

Marks wait in memory only, so an unread made offline before the app is killed is lost. Reading time and shelf removals still go only through Push.
