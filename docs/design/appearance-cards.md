# Library Cards and Card Badges

Two pages reached from Settings, Appearance, More. They edit the Library's own preferences (`LibrarySettings`, the Flutter
`LibraryPreferencesStore`); the Library, History rows and the badges of a cover read the same values, so a choice shows at once.

## Pieces

| Piece | Where | What it holds |
| --- | --- | --- |
| `PosterBadgeKind`, `PosterBadgeCorner`, `LibraryBadges` | `core/model/library` | nine badge kinds, four corners, the switches, the corners the reader moved (only those), the Flutter default table |
| `CardProgressStyle`, `ContinueRailStyle`, `LibrarySettings` | `core/model/library` | progress style (bar or round badge), rail style, extra card info, Browse grid scale 0.6 to 1.5 |
| `DataStoreLibraryPreferences`, `BadgeCornerCodec` | `core/preferences` | one key per field, corners as `Kind=Corner;...` |
| `LibraryPreferencesBlob` | `core/preferences/backup` | the Flutter names (`showTrackerScoreBadge`, `badgeCorners`, `progressStyle`, `browseGridScale`...); the rail style stays Kotlin only |
| `CardInfo` | `feature/library` | status, chapter count and score of the extra line |
| `CardBadgesViewModel`, `LibraryCardsViewModel` | `feature/settings/cards` | the two pages |
| `CornerPlan`, `CoverBadgeRules`, `CoverBadges`, `ProgressRing` | `androidApp/.../library/home` | corners, which chips show, the cover |
| `LibraryCardBadges`, `LibraryCoverMarks`, `LibraryCardInfoText` | `apple/.../Features/Library` | the same on Apple |

## Rules

- A badge sits in the corner Card Badges gives it, else the Flutter default: status and pin top left, downloaded and score top
  right, rating and source bottom left, new chapters, unread and in library bottom right. Left and right follow the layout direction.
- Chips of one corner stack away from the edge in the order written. When new chapters and unread share a corner only new chapters
  show while a title has some; in different corners both show.
- The tracker score and the source name are off by default. The score comes from the Library's `trackerScore` column.
- A compact cover lifts its bottom corners over its title band (measured), as the Flutter card does, and keeps every badge.
- The progress style is the reader's choice: a thin bar with the readout chip, or a round badge centred above the bottom chips.
- A setting no screen draws yet is not offered (`CardSettingsOffers`); every setting of the two pages is drawn now.
- The Continue Reading row has three looks. Cards: the lifted shelf card. Covers: a 104 by 156 cover (120 by 180 from 600 wide)
  with a shadow, a 40 high fade and the bar on its foot, the accent "+N New" pill top right, the title on two lines and the percent
  under it. Compact: a 72 by 100 cover with a 3 high bar, a dark "+N New" chip and a one line title. The pill follows the New
  Chapters badge switch. The count rides on `ContinueCard.newChapters`, so a title that is not on the loaded page still has it.

## Not built

- A custom grid extent and column count, upscale covers, the chapter grid.
