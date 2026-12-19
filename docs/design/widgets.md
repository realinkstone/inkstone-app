# Home Screen widgets

Apple only, like the Flutter app (its Android build never had widgets). Three widgets in the look of the app icon: the accent field, the
glow, the heavy infinity mark and continuous corners.

| Widget | Families |
| --- | --- |
| Streak (`BoundlessStreak`) | small, Lock Screen circular (a ring filling over seven days) and inline |
| Continue Reading (`BoundlessContinueReading`) | small and medium (cover, blurred copy behind, play disc), Lock Screen rectangular |
| Library (`BoundlessLibrary`) | medium (4 covers), large (titled list), extra large on iOS (4 big covers), Lock Screen rectangular |

## Pieces

| Piece | Where | What it holds |
| --- | --- | --- |
| `WidgetSnapshots` | `feature/shell/widgets` | pure choice of what to show: the newest history row the Home Widget level of Source Safety does not hide, the Library titles with new chapters (hidden ones leave the counts too), the streak, the accent |
| `WidgetSnapshotService` | `feature/shell/widgets` | follows history, the Library's new chapters, safety and the accent; publishes a snapshot two seconds after the last change, and only when it differs |
| `WidgetsPlatformBridge`, `WidgetsDelegate` | `shared/appleMain` | Swift supplies the delegate once at launch, which starts the service; the same module lists the Home Widget level on the Source Safety page once there is a delegate |
| `SwiftWidgets`, `WidgetWriter` | `apple/Shared/Sources/Features/Widgets` | fetches the covers through the image pipeline (so a source's headers apply) as 420 pixel JPEGs, writes `widgets.json` last and atomically, asks WidgetKit to reload |
| `WidgetFile`, `WidgetStore` | `apple/Widgets/Shared` | the file model and the container; compiled by the app and the extension so the halves cannot drift |
| views | `apple/Widgets/Views` | the extension: no logic, the views only draw `BoundlessWidgetData` |

## Rules

- The container is `group.moe.boundless.kmp` on iOS and `BU8GGMBSS4.moe.boundless.kmp` on the Mac (a team prefixed name needs no portal
  registration there). They differ from the Flutter app's groups, so the two apps never write over each other.
- A cover file is named by a hash of its address, so a cover that did not change is not fetched again, and covers nothing names are
  removed when the file is written. A cover that could not be fetched is left out and the widget draws the icon tile.
- Deep links are the ones the router already parses: `boundless://series?ext=&manga=`, `boundless://library`, `boundless://profile`.
- Covers keep their color when the system tints the widget (`widgetAccentedRenderingMode(.fullColor)`).
- Without the container (a build signed without the group) `SwiftWidgets()` is nil, nothing is registered, and the Source Safety page
  lists no Home Widget level.

## Not done

- The direct download build (`apple/direct`) compiles the writer but does not embed the extension yet.
- Owner side: the App Groups capability for `moe.boundless.kmp` and `moe.boundless.kmp.widgets` on the developer portal (Xcode
  automatic signing registers it on a signed build).
- No Android widget (the Flutter app had none).
