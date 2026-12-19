# Statistics options

The Flutter Statistics page had controls the Stats tab here lacked (`statistics_screen.dart`, `StatisticsPreferencesStore`,
`statistics_rollup.dart`, `reading_time_estimate.dart`): Collect Reading Statistics, a Period (week, month, 3 months, all time),
a Type (all, comics, novels), a Time of Day section and Show Estimated Reading Time Left on a title.

## Model (`core/model/library/Statistics`)

`StatisticsPeriod` (7, 30, 90 days, all), `StatisticsSettings` (the four options, every default what the app did before) and
`ReadingTimeEstimate`: the mean time of a title's own timed chapters when at least three were read, else the mean of every title of
the same medium, times the chapters left. A chapter is timed with 20 seconds on record and read to 80 percent (older rows that carry
no progress count too). The wording is the Flutter one ("About 3h left"), rounded the way Dart rounds (halves go up).

## Storage (`core/preferences`)

`StatisticsPreferences` over four DataStore keys, `StatisticsPreferencesBlob` as the backup adapter under the Flutter key
`statistics_preferences_store_v1` (period and type by their Flutter names). No Settings search entry: no Settings page holds them,
the options are on the Stats tab as in Flutter.

## Reader (`feature/reader`)

`ReadingTime.credit()` asks `collecting()` first. With the switch off no time is added to the history row or to the total that feeds the
leaderboard, but the row itself is still written, as Flutter does. The check reads the setting each time, so switching back on works
without reopening the book (the 180 second idle cap still applies from the last input).

## Stats tab (`feature/library`)

`StatsMath.compute` takes the period and the type. The figures (time read, chapters, top titles, split, habits, averages) use the
rows whose last read time is inside the period and of the chosen type; the streaks and the last two weeks use the rows of the chosen
type over all time, because a streak cut by the window would lie. The banked total (time read from deleted history) joins only for
All Time and All types. `timeOfDay` buckets a row's time into the hour of its last read, which gives `timeOfDayMs` (24 values) and
`busiestHour`. `hasHistory` tells an empty history from a period with nothing in it, so the pickers stay.

Android and Apple draw the pickers as a segmented row each, the Flutter Period and Type, a muted note when collecting is off, the
Time of Day card (24 bars, the busiest brightest, 12 AM / 6 AM / 12 PM / 6 PM under them), a note that says what the period goes by,
and the two switches at the bottom of the page as a settings group.

## Series page (`feature/series`)

`SeriesViewModel` follows the history and the option, and `SeriesUiState.timeLeft` carries the line. Android puts it under the
Chapters count (`ChaptersHeaderModel.timeLeft`), Apple under `ChaptersHeaderBar`. It stays null with the option off, nothing unread,
or too little reading to average.

## Not the same as Flutter

- Flutter kept a session log (`ReadingSessionLogStore`) and rolled Time of Day and the period up from it. This app keeps the history
  row (total time, last read time) only, so a title's whole time falls in the period of its last read, and the hour of the day is the
  hour it was last read. The page says so in a note. It works on the history that exists already; a session log would be the next
  step if the figures need to be exact.
- Sync Statistics (`statistics_sync_store_v1`, the account page) is not built.
- The estimate text is English in the shared model, as it was in Flutter.
- Not seen on a screen yet.
