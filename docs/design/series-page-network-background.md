# Series Page, Network and Background

Three Settings pages added together (2026-10-22). Flutter sources: `series_page_store.dart`, `network_screen.dart`, `background_screen.dart`.

## Series Page (Appearance, More)

| Piece | Where | What it holds |
| --- | --- | --- |
| `SeriesPageSettings` | `core/model/series` | banner on, range (Full 1.2 or Half 0.6 of the width), look (blur, transition, top opacity, each 0 to 100), scroll link, synopsis default (null follows the platform), opening page (Info, Read, Last used), last page |
| `SeriesPagePreferences`, `SeriesPagePreferencesBlob` | `core/preferences` | DataStore keys and the backup blob `series_page_store_v1` under the Flutter names |
| `SeriesPageViewModel` | `feature/settings/series` | the page; Advanced starts open when the numbers match no named effect |
| `SeriesBanner`, `banner`, `openPane`, `PaneShown` | `feature/series` | what the series page reads; the banner is null when off, no cover, or the content rules blur the cover (even once revealed) |
| `SeriesCoverBanner`, `BannerRecipes` | Android `series/page` | a small decode stretched, a DstIn fade mask, over the hero backdrop and under the details |
| `SeriesCoverBanner`, `SeriesBannerMetrics` | Apple `Features/Series` | the same as the background of the first block, `blur(opaque:)`, a mask |

Rules: Full always moves with the page, only Half can stay pinned and fade (Reduce Motion always moves it). The synopsis is expanded on the Mac only until the reader chooses. A phone opens on the chosen page (Last used reopens the page left on); wide layouts show Info beside the chapters either way. The banner also draws behind the details pane of the two pane layout (the Flutter code does, though its note says it does not).

## Network (More hub, own group after Extensions)

Test Connection (one GET to boundless.moe, any HTTP answer counts, 10 second budget) and Sync Only on Wi-Fi. There is no proxy (owner decision); Secure DNS, Treat This Device as Online and the Security Checks section are not built (nothing reads the offline flag yet, and the checks need a status model and an inbox).

Sync Only on Wi-Fi turns away an Account Sync tap on a known cellular link only (`NetworkPolicy.WifiOnly`): an unknown link, a VPN or no link never locks the reader out. Stored on this device and never in a backup. `AccountViewModel` takes the `NetworkPreferences` and the `DownloadNetwork` that tells the link.

## Background (Android; Apple had it)

`BackgroundViewModel` already existed in `feature/library`. Android now has the page (style, source, preview, three sliders, Restore Defaults) and draws the artwork where the Liquid Glass ambient field would be: `AppShell` provides `LocalAppBackground`, `AmbientBackdrop` draws `ArtworkBackdrop` (page color, the cover softened by a small decode, a wash of the page color) in place of the field. Normal and any look with effects reduced keep their plain page.

## Not done

Glass Finish (dropped by the owner), Cover Panorama, Security Checks, Secure DNS, the Wi-Fi switch on the Account Sync card, iCloud sync (Sync Only on Wi-Fi covers it once it exists).
