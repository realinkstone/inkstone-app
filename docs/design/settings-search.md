# Settings search

Find a setting by name and open the page it lives on. A search icon in the top bar of the More hub opens the Search Settings page.

## Pieces

| Piece | Where | What it holds |
| --- | --- | --- |
| `SettingsSearchIndex`, `SettingsSearchEntry` | `feature/settings/search` | about 230 entries written against the real rows of every page; a label, a section, the destination, a subtitle, hidden aliases, an optional platform |
| `SettingsSearch` | `feature/settings/search` | the match rules and the label runs for the words that hit |
| `SettingsSearchViewModel` | `feature/settings/search` | query, results, the navigation request; takes the `SettingsPlatform` as its one parameter |
| `SettingsDestination` | `feature/settings` | gained Content, SourcePreferences, DownloadQueue, UpcomingSettings and `ReadingSettings(tab)` so a result can open them |
| `SettingsSearchRoute`, `TabsActions.openSettings` | `androidApp` | the page, and the one function that opens a destination for the hub and for search |
| `SettingsSearchView`, `SettingsRoutes` | `apple` | the page, and the destination to route map |

## Rules

- Every word of the query must be somewhere in the label, section, subtitle or aliases, in any case and any order. An entry whose own
  label holds every word comes before one that matches elsewhere; ties keep the order of the index.
- A result opens the page, not the row. Reading settings entries name the tab (General, Comics or Novels) the row is on, worked out
  from the real specs with the General split on, so the tab is right.
- An entry can belong to one platform (Screenshots, Volume Keys, Show Content in Cutout, Confirm Before Exiting are Android only);
  the other platform's search never offers it.
- Left out on purpose: rows that open a link outside the app, the version row, per source settings (their page needs a source id),
  and the creator's Comment Moderation.

## Keeping it honest

`SettingsSearchIndexTest` (Android) reads every `strings_*.xml` and fails for a label that no page shows (the tracker names, which come
from code, are the one allowance), and for a hub row that no entry reaches. A page that renames a row changes its entry; a page that
adds a row adds one. The reading tab of a row is pinned by `GeneralSettingsTest` in the reader module: when the rows General holds
change, the entries of the index change with them.

## Deviations from Flutter

- Entries follow the KMP pages (Frame rate, App Icon, Interface Font, Upcoming settings, Source Safety and the rest exist here), not the
  Flutter list; the Flutter names an older version used are aliases where they differ.
- Results show the words that hit in heavy type on both platforms; Flutter did it in the glass look only.
- No embedded list pane for a split view; the page is pushed on the stack on every window size.
