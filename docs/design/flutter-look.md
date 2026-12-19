# Flutter look parity

Status: built (2026-10-19), device checks pending. The task list is a local checkout (21 tasks); the device checks of section 10 are the table in [performance/look.md](../performance/look.md).

The native apps (Compose on Android, SwiftUI on iOS and macOS) show stock Material 3 and stock SwiftUI. Only the reader chrome looks like
the Flutter app. This document says how the native apps take the Flutter look on the Library, History, Browse, Search, Sources, Series,
More and Settings screens, while the controls and behavior stay native. Section numbers are cited by the tasks.

## 1. Decisions and scope

The owner decided: match Flutter's LOOK, keep NATIVE controls and behavior.

| Copied from Flutter | Stays native |
| --- | --- |
| Themes: dark, light, AMOLED, accent palettes, Normal and Liquid Glass looks | Scrolling, bounce, overscroll, refresh, swipe actions |
| Panel and glass surfaces, cards, rows, chips, badges, buttons | Navigation transitions, back gestures, the tab bar, nav bar, rail and sidebar |
| Type face (Bricolage Grotesque), scale, spacing, radii | Haptics, system sheets, menus, pickers, alerts, share sheets |
| Icons by role, empty and error states, section headers | Switch, Slider, Stepper, text fields, the search field of iOS |
| Cover cards, badges, progress tracks | Dynamic Type and Android font scale, VoiceOver and TalkBack |

Out of scope: the reader chrome and the reader quick sheet; the Flutter floating bubble tab bar; the Mac Cinema layout (icon rail, poster
hover card); ambient particles, tilt depth, cover fly, wavy progress; the Glass Finish tuning screen and its presets; the app icon picker;
loading indicator weight and style; the in app Interface Text Size; onboarding; profile and comments.

ADR 0009 chose each platform's own design language and limited shared tokens to meaning, not pixels. That half is superseded: tokens are
now shared pixels. Task `look-tokens` writes ADR 0018 and marks ADR 0009 as partly superseded. Two ADR 0009 rules stay: Apple glass only through the
DesignSystem helpers, and no blur imitation on Android (the Android glass is painted, section 4.3). One ADR 0008 line is amended: glass is
allowed on a few static card surfaces under the glass budget of section 8, still never on a cell that repeats.

The Dart reference is a local checkout (release/3.3.12-152, build 153), as CONTEXT-PACK says. The checkout the
brief named, a local checkout, is master and 331 commits behind it: it calls the looks "v3 UI" and "v4 UI (Beta)", has no
`onAccent`, and its Mono accent is not flipped by surface. All values below come from the onboarding tree. `batch-oct18` differs from it
only in the series screen and the tab bar.

## 2. Where the Flutter look comes from

Shared by every screen (tokens and components):

| Piece | Flutter source (lib/) |
| --- | --- |
| Accent palettes, surface tokens | theme/panel_tokens.dart |
| Radii, type scale | theme/panel_radii.dart, theme/panel_type.dart |
| Status tones | theme/status_tones.dart, models/manga_status.dart, widgets/catalog/rating_pill.dart |
| Look choice, display mode, effects, font | state/app_theme.dart |
| Glass tiers and recipes | widgets/settings/glass_surface.dart, services/glass_performance.dart |
| Card, segmented, row, group, sheet | widgets/settings/panel_card.dart, panel_segmented.dart, settings_row.dart, panel_sheet_shell.dart |
| Page backdrop | widgets/chrome/ambient_liquid_backdrop.dart |
| Pills, buttons, states | widgets/chrome/filter_pill.dart, gradient_button.dart, empty_state.dart, error_state.dart, tab_header.dart |
| Cover cards and badges | widgets/catalog/poster_card.dart, poster_badges.dart |

Per screen (the restyle plans of section 7 cover these): library_screen.dart with library_continue_rail.dart; history_screen.dart;
browse_screen.dart and browse/*; search_screen.dart and search/*; settings/sources/*; browse/installed_source_series_screen.dart with
widgets/series_info/*; settings_screen.dart; settings/appearance_screen.dart and the other settings pages.

Two facts shape the plan. The Flutter app draws two looks from one widget tree: every component branches on `chromeFinish`, flat (labelled
Normal) or glass (labelled Liquid Glass). And glass never sits on glass: a `GlassPlacement` (none, layer, surface) turns a nested panel
into an etched one, and a grid cell never carries a shader.

## 3. Token model

### 3.1 Placement

A package `moe.boundless.core.model.design` in `:core:model`: pure Kotlin, no dependency, colors as `Int` ARGB (the convention of
`Color(argb:)` in ChromeStyle.swift and `luminanceOf` in the reader enums). No new Gradle module: `core:model` is already exported to Swift
and nothing new needs wiring. Files, one top level type each: `Argb` (lerp, luminance, contrast, HSL, `liftToContrast`), `AccentPalette`,
`AccentPalettes`, `SurfaceTokens`, `PanelRadii`, `PanelType`, `TextRole`, `Metrics`, `StatusTones`, `GlassRecipe`, `AmbientField`; then
`AppearanceSettings`, `LookEnvironment`, `ResolvedLook` and `LookResolver` (task `look-settings-model`). Swift reads `Int32`, Compose reads
`Int`; each platform converts to its color type once per look change, never per frame.

### 3.2 Accent palettes

`AccentPalette(id, displayName, tint, brand[4], accent[2], onAccent)`. `onAccent` is white except Mono on a dark surface. The loading ring
`spin` is not ported. Order is the Flutter grid order.

| id | Name | tint | brand (4 stops) | accent (2 stops) |
| --- | --- | --- | --- | --- |
| boundless | Default | 4B3AED | 241D57 4B3AED 3D6FE0 17AACB | 4B3AED 17AACB |
| nova | Nova | E8732A | 3A1808 E8732A F2954A FFC66D | E8732A FFC66D |
| monochrome | Mono (dark UI) | E6E6EB | FFFFFF E8E8ED C7C7CF A3A3AD | F4F4F7 CFCFD7, onAccent 0B0B0F |
| monochrome | Mono (light UI, `monochromeInk`) | 2A2A31 | 000000 18181C 383840 5C5C66 | 0F0F13 383840 |
| reverse | Reverse | 5B4FE0 | 241D57 5B4FE0 9FB8E8 F5F8FC | 5B4FE0 9FB8E8 |
| blossom | Blossom | E0447B | 4A0E2E E0447B F2789F FFD6E8 | E0447B FFD6E8 |
| ember | Ember | D62828 | 1A0800 D62828 FF6B1A FFC93F | D62828 FFC93F |
| mint | Mint | 12A37E | 052E26 12A37E 4DDBAB CFF7E7 | 12A37E CFF7E7 |
| royal | Royal | 8A3FE8 | 1F0A33 8A3FE8 C08AF2 F0C674 | 8A3FE8 F0C674 |
| void | Void | 5C5C66 | 000000 18181C 383840 5C5C66 | 18181C 383840 |
| materialYou | Wallpaper | 8E8E93 (placeholder) | 1C1C1E 3A3A3C 636366 8E8E93 | 48484A 8E8E93 |

All colors are 0xFF alpha. Rules (task `look-tokens`):

- `forSurface(dark)`: only Mono changes, dark UI takes the silver palette, light UI takes `monochromeInk`.
- Wallpaper is offered on Android 12 and newer and on macOS only. Its palette is `fromSeed(seed)` with `minSaturation` 0.4, or 0 when the
  seed's HSL saturation is under 0.12 (a gray keeps its gray). Android's seed is the dynamic color scheme's `primary`; macOS's is the
  system accent. A stored Wallpaper id on a device with no seed shows Default and keeps the id (round trip).
- `fromSeed(seed, id, displayName = "Cover", minSaturation = 0.4)`: HSL lightness clamped to 0.32 to 0.68, saturation raised to the
  minimum; tint is that color; brand is lerp(black, tint, 0.55), tint, lerp(tint, white, 0.3), lerp(tint, white, 0.6); accent is tint and
  lerp(tint, white, 0.45). The seed itself is averaged on the platform (images never pass through Kotlin): decode a 32 px wide copy, weight
  each pixel by 0.15 plus its saturation, average. Used by the series page.
- `accentInk(tint, surface)`: tint pulled toward `text` in tenths until its contrast against `background` is 4.5 (the Flutter
  `cinemaInk`). All small text in the accent color uses it. White text on a bright accent fill is a Flutter fact kept as is; section 9
  adds a high contrast switch.

### 3.3 Surface roles

`SurfaceTokens(background, surfaceSolid, text, textMuted, border, borderStrong)`, ARGB.

| Role | Dark | AMOLED | Light |
| --- | --- | --- | --- |
| background | FF0A0B11 | FF000000 | FFF3F3FA |
| surfaceSolid | FF14161F | FF0D0F18 | FFFFFFFF |
| text | FFE9EBF5 | FFE9EBF5 | FF14161F |
| textMuted | FF868DA5 | FF868DA5 | FF5B5F72 |
| border | 17FFFFFF | 17FFFFFF | 21241D57 |
| borderStrong | 29FFFFFF | 29FFFFFF | 38241D57 |

`isDark` is text luminance greater than background luminance. Derived: `rim` (card top highlight, a 1 line inside the top edge) white 8% dark,
white 70% light; `cardShadow` black 75% dark, 14163C at 28% light, offset (0, 10), blur 26, spread -16; `glassInk(a)` white at `a` on dark,
black at `a` on light.

### 3.4 Radii

| Name | Normal (dp or pt) | Liquid Glass `glassRadius = r * 3 + 8` | Used for |
| --- | --- | --- | --- |
| pill | 3 | 17 | pills, tags, segment thumb, badges |
| button | 4 | 20 | buttons, inputs, tabs, chapter rows |
| tile | 6 | 26 | setting groups, notes, covers (Normal), history card |
| card | 8 | 32 | panel card, sheets, grid ground |
| big | 10 | 38 | CTA blocks |

Liquid Glass shapes are continuous corners (superellipse). SwiftUI uses `.continuous`; Compose uses `RoundedCornerShape`, which is an
accepted approximation. Poster covers are a fixed 16 in Liquid Glass. Row icon marks are a 30 square at radius 10.

### 3.5 Type

Face: Bricolage Grotesque, weights 400, 500, 600, 700, bundled (OFL, files copied from `assets/fonts/` of the Dart tree). `uiFont = system`
swaps in the platform face. Georgia only for the optional section numeral.

| Role | Size | Weight | Line | Tracking | Color | Apple `relativeTo` |
| --- | --- | --- | --- | --- | --- | --- |
| section (display number) | 32 | 500 | 1.15 | -0.32 | text | largeTitle |
| h1 (Library title in Liquid Glass) | 25 | 700 | 1.25 | -0.4 | text | title2 |
| lede | 20 | 700 | 1.25 | 0 | text | title3 |
| title | 18 | 700 | 1.25 | 0 | text | headline |
| body | 16 | 400 | 1.5 | 0 | textMuted | body |
| ui (button label) | 15 | 700 | 1.2 | 0 | onAccent | subheadline |
| rowLabel | 15 | 400 (500 in Liquid Glass, tracking -0.15) | 1.5 (1.3 in Liquid Glass) | 0 | text | subheadline |
| rowSubtitle | 12.5 | 400 | 1.5 (1.35 in Liquid Glass) | 0 | textMuted | caption |
| meta | 13 | 400 | 1.5 | 0 | textMuted | footnote |
| caps (eyebrow) | 12 | 700 | 1.4 | 1.32 (0.11 em) | accentInk | caption |
| cardTitle | 12.5 | 600 (700 and -0.1 in Liquid Glass) | 1.25 | 0 | text | caption |
| cardMeta | 11 | 400 | 1.5 | 0 | textMuted | caption2 |
| badge | 9 to 10.5 | 700 to 800 | 1 | 0 to 0.3 | tone | caption2 |

`caps 12`, `meta 13`, `ui 15`, `body 16`, `title 18`, `lede 20`, `h1 25`, `section 32` are the Flutter `PanelType` sizes; Flutter defines
styles only for eyebrow, title, body, button label and the two Georgia faces, and every other row above is the title or body style at that
size (lede and meta have no call site in this slice). Sizes are at the default content size; Apple scales them with Dynamic Type through
`relativeTo`, Android through `sp`.

### 3.6 Metrics

Screen gutter 20. Tab header padding (20, 12, 20, 4). Section gap 22 (12 to 32). Eyebrow to group gap 10. Settings row padding 14 by
12 in Normal, 16 by 13 in Liquid Glass; icon badge 28 at radius 4 with a 16 glyph, icon to label gap 12 (30 mark, gap 13 in Liquid Glass);
flat divider 1 `border`, glass divider 0.5 `glassInk(0.10)` inset past the mark. Panel card padding 20. Grid gaps 12 across and 16 down
(12 for compact). Chip row padding (20, 0, 20, 10), chip gap 8, chip padding 14 by 8. Button padding 20 by 14. Cover aspect 2:3.
Readable width 720 (existing `Dimens.readableMaxWidth`).

### 3.7 Status tones

`safeGreen` 3DBE6C, `cautionOrange` E8A33D, `dangerRed` F1595E, `completedBlue` 4A90E2, unknown rating 9AA0A6. Rating Safe, Mature,
Restricted map to green, orange, red; status Ongoing, Completed, Hiatus, Cancelled map to green, blue, orange, red. These replace the
system `.green .blue .orange .red` of `StatusBadge` and the Android `BadgeColors`.

### 3.8 Glass recipe constants

One table, used by both platforms where the platform can express it. Painted glass is the Android tier.

| Surface | Painted fill (surfaceSolid at) | Wash strength | Tone layer |
| --- | --- | --- | --- |
| GlassSurface (frost 6) | 0.72 | 0.10 (0.26 with an explicit accent) | none |
| GlassTile (frost 4) | 0.68 | 0.10 (0.30 strong) | none |
| GlassFill (frost 3) | 0.66 | accent 0.70 painted, 0.34 real; neutral 0.10 | none |
| GlassPane (frost 16) | 0.92 | 0.10 | black 0.38 dark, white 0.55 light |
| Sheet (frost 18) | 0.92 | 0.12 | black 0.42 dark, white 0.50 light |

Painted fill alpha is `lerp(0.6, 0.92, clamp(frost / 16))`. The rim is a stroke of 2 clipped to the inner half (1 visible), a diagonal
gradient top left to bottom right of `glassInk` at 0.28, 0.06, 0.14. The wash is the accent brand stops 2 to 4 (the near black first stop
is dropped), top left to bottom right, at the strength above. A light Mono fill uses wash 0.88 real and 0.94 painted. Ink on a wash:
white, except Mono, which takes whichever of white and 0B0B0F contrasts more with the blend (`inkOnWash`). A selected control in Liquid
Glass is a gradient tint to `accent.last`, a 0.5 rim of white at 0.22, and a tint shadow (blur 12, y 3, alpha 0.3). The Flutter
`GlassLook` sliders (frost, thickness, tint, edge light, saturation) are not ported; defaults only.

### 3.9 Ambient field

A static frame of the Flutter backdrop, so real or painted glass has color to sit on. Base `background`. Four blobs, one per brand stop,
each a radial gradient of radius `0.32 * min(w, h) + 330`, peak alpha 0.058, falloff 1, 0.76, 0.32, 0.08, 0 at stops 0, 0.25, 0.5, 0.75,
1. Blob i is centered at x = 0.5 w + cos(t 2 pi + i pi / 2) 0.3 w, y = 0.55 h + sin((t 2 pi + i pi / 2) 0.7 + i) 0.32 h, with t = 0.2.
`AmbientField.centers(w, h, t)` is shared and tested against the Dart `ambient_field_continuity_test`.

### 3.10 Appearance settings

`AppearanceSettings` keeps the Flutter document `app_theme_store_v1` field for field, so a Flutter backup restores the look. The backup
registry already files that key (and `glass_tuning_store_v1`) under Appearance.

| Field | Values | Default | Used by this slice |
| --- | --- | --- | --- |
| accentId | the ten ids | boundless | yes |
| appearanceMode | system, light, dark, amoled | dark | yes |
| chromeFinish | flat, glass (labels Normal, Liquid Glass) | flat | yes |
| reduceVisualEffects | bool | false | yes |
| uiFont | bricolage, system | bricolage | yes |
| dynamicCoverAccentEnabled | bool | true | yes (series) |
| uiTextScale | 0.85 to 1.30 step 0.05 | 1.0 | stored only, the OS scale rules |
| systemAccentSeed | ARGB | none | Wallpaper accent |
| ambientEffectId, iconVariantId, browseLayout, sourcesLayout, tiltSensitivity, sidebarPreference, onboardingComplete, coverFlyEnabled, progressWeight, progressStyle, launchFlip, mac* | as Flutter | as Flutter | kept in the retained blob, not read |

A first run on a Mac with no stored document starts at Liquid Glass and AMOLED (the Flutter `migrateMacLook` for a fresh install).

### 3.11 Resolver

`resolveLook(settings, env): ResolvedLook` is a pure function.

```
LookEnvironment(platform, systemDark, systemAccentSeed, supportsLiquidGlass, lowPower, thermalCritical, reduceTransparency, highContrast)
dark     = light:false, dark and amoled:true, system:env.systemDark
surface  = !dark: light, amoled: amoled, else dark         (system dark is dark, never amoled)
accent   = palette(id) or Default; Wallpaper: fromSeed(env seed) or Default; then forSurface(dark)
reduced  = settings.reduceVisualEffects or env.lowPower or env.thermalCritical
tier     = finish flat: Flat
           Android: Painted
           Apple: Real if supportsLiquidGlass and not reduced and not reduceTransparency, else Flat
ambient  = tier != Flat and not reduced
```

`ResolvedLook` carries surface, accent, dark, tier, ambient, font choice and the flags the screens read. It is the only thing the UI
layers see. Apple below iOS and macOS 26 has no real glass, so Liquid Glass resolves to Flat there and the picker row says why.

## 4. Platform consumption

### 4.1 Compose theme layer (`ui/theme`)

`BoundlessTheme(look: ResolvedLook = ResolvedLook.Default, content)` replaces the current dynamic color theme; the default keeps the 108 existing
call sites and previews compiling. It builds, once per look change, an M3 `ColorScheme`, `Shapes`
and `Typography`, and a `PanelTheme` object in a `staticCompositionLocalOf` (it changes rarely; a change recomposes the tree once).

| M3 role | From |
| --- | --- |
| background, surface | background |
| surfaceContainer, surfaceContainerLow..Highest | surfaceSolid, blended 0, 0.5 toward background, then 0.04 and 0.08 of text over it |
| onBackground, onSurface | text |
| onSurfaceVariant | textMuted |
| outline, outlineVariant | borderStrong, border over background |
| primary, onPrimary | accent.tint, onAccent |
| inversePrimary | the tint of the other surface's palette (`forSurface(!dark)`), which the reader chrome reads |
| primaryContainer, onPrimaryContainer | tint at 0.22 over surfaceSolid, accentInk |
| secondaryContainer (nav indicator, chips) | tint at 0.14 over surfaceSolid |
| tertiary | accent.accent.last |
| error | dangerRed |

Shapes map extraSmall to extraLarge to pill, button, tile, card, big (Normal) or their glass radii (Liquid Glass). Typography maps the
roles of 3.5 onto M3 styles with the bundled Bricolage `FontFamily`. `PanelTheme` adds what M3 lacks: `accent` (tint, brand, accent
brushes built once), `border`, `borderStrong`, `rim`, `tier`, `isDark`, `accentInk`, the radii and the metrics.

- Dark override. The theme wraps its content in a `LocalConfiguration` copy with the night bit of `uiMode` set from the resolved look, so
  `isSystemInDarkTheme()` (which the reader chrome calls) follows the app's display mode with no reader edit.
- System bars: edge to edge, icon contrast from `isDark`, navigation bar transparent. AMOLED uses 000000.
- `LookEnvironmentSource` feeds `LookEnvironmentHub.update` from `isSystemInDarkTheme`, `dynamicDarkColorScheme(context).primary` (API 31+),
  `PowerManager.isPowerSaveMode` and thermal status (API 29+).
- Top bars: `TopAppBar` stays, with transparent container and the `title` text style. `NavigationBar` stays, indicator `secondaryContainer`,
  selected icon `accentInk`.

### 4.2 SwiftUI environment layer (`DesignSystem/Look`)

A `Look` struct (Equatable) holds ready `Color`s, gradients and numbers converted once from the Kotlin `ResolvedLook`. `LookStore`
(`@MainActor @Observable`) subscribes to `Services.look()`, built like the screen models. `EnvironmentValues.look` and
`EnvironmentValues.glassPlacement` are set at the root by `.boundlessLook()`:

- `.preferredColorScheme` from the display mode (nil for System), `.tint(accent.tint)`, `.background(background)`, the default font.
- The system color scheme is read by a view above that modifier (the scene root), then pushed into the environment feeder with the
  thermal state, Low Power Mode, Reduce Transparency, Increase Contrast and the OS version. Reading it below the override would see the
  override.
- `PanelFont.role(.title)` returns `Font.custom(name, size:, relativeTo:)` per the table of 3.5, so Dynamic Type scales it. Fonts are
  registered once with `CTFontManagerRegisterFontURLs` (the novel fonts' precedent), off the main thread, before first use.
- The kit reads `@Environment(\.look)`; a cell receives only the values it draws. No `AnyView`.

### 4.3 The two looks

Normal is the same on both platforms: solid `surfaceSolid`, 1 `border`, the card shadow and top rim of 3.3, pill and button radii.

Liquid Glass on Apple is real Liquid Glass or nothing. The kit calls `glassEffect` only through the DesignSystem helpers
(`panelSurface`, `GlassGroup`), tinted by one color (accent brand stop 2 at the wash strength of 3.8). No `.ultraThinMaterial`, no blurred
fill, no tint rectangle stands in for glass. Where the OS has no real glass, or effects are reduced, the look is Normal. Rules:

1. Glass is never under `opacity`, `blur`, `mask`, a fade or `compositingGroup`. A glass view appears and disappears by being inserted or
   removed, or through the glass transition API, not by fading a parent.
2. Glass never contains glass. `GlassPlacement.surface` makes every descendant draw as an `EtchedPanel` (`glassInk(0.05)` fill, 1 hairline
   of `glassInk(0.12)`, glass radius). Rows on a glass card are etched content.
3. Several glass shapes that sit together share one `GlassGroup` (a `GlassEffectContainer`).
4. No glass in a lazy grid cell or a list row. Covers, badges and rows use opaque fills and hairlines, as the Flutter poster does.
5. The system draws navigation bars, toolbars, tab bars and sheets in glass on iOS 26; the app does not wrap them.

Liquid Glass on Android is the painted tier, as in Flutter, where Android has always been painted by default. A surface is a painted fill
and rim from 3.8, the page has the static ambient backdrop, shapes use the glass radii, and a selected control has the gradient, rim and
shadow of 3.8. There is no backdrop blur and no shader, so ADR 0008 holds and no frame is spent. Rule 1 applies as a code rule: fade a
painted surface by animating the alpha of its fill colors (the kit's `visibility`), never `Modifier.alpha` or `graphicsLayer` on its
container. Rule 2 applies unchanged.

Reduce effects: Apple falls to Normal; Android keeps painted surfaces but drops the ambient backdrop. OS Reduce Motion is honored on top
of it for every animation the kit adds.

## 5. Component kit and map

Android lives in `androidApp/.../ui/panel/`, Apple in `apple/Shared/Sources/DesignSystem/Panel/`. Each is look aware: it reads the
resolved look and draws Normal or Liquid Glass itself, so a screen never branches on the look.

| Flutter | Compose | SwiftUI | Notes |
| --- | --- | --- | --- |
| PanelTheme, PanelTextStyles | `PanelTheme`, `PanelType` | `Look`, `PanelFont` | 4.1, 4.2 |
| PanelCard | `PanelCard` | `PanelCard` | Normal draws 3.3; in Liquid Glass it is a `GlassSurface` |
| GlassSurface, GlassPane | `GlassSurface`, `GlassPane` (painted) | `panelSurface(.card)`, `GlassPane` | pane is for custom floating menus only |
| GlassTile, GlassLayer | `GlassTile` | `GlassTile` in a `GlassGroup` | no shared layer needed on Android |
| GlassFill, EtchedPanel | `Modifier.glassFill`, `EtchedPanel` | `glassFill`, `EtchedPanel` | |
| PanelSegmented | `PanelSegmented` (selectable group, `Role.RadioButton`) | native segmented `Picker` with `.tint` | Android draws the accent gradient; Apple keeps the system control |
| FilterPill | `FilterPill` | `FilterPill` (Button) | selected: accent gradient or glass fill; idle: bordered surface |
| GradientButton | `GradientButton` | `GradientButtonStyle` (Normal), `.glass` prominent tinted (Liquid Glass) | disabled: 0.5 content |
| SecondaryTextButton | `SecondaryTextButton` | `.borderless` with ink | |
| SectionEyebrow | `SectionEyebrow` | `SectionEyebrow` | caps, `accentInk`, optional info button |
| SettingsGroup, SettingsRow, SettingsIconMark | `SettingsGroup`, `SettingsRow`, `SettingsIconMark` | same names | row content slots keep native controls |
| SettingsMenuRow, option picker | `SettingsMenuRow` over `DropdownMenu` | `SettingsMenuRow` over `Menu` | value text plus unfold mark |
| PanelSwitch, slider block | M3 `Switch` and `Slider` with `panelSwitchColors` | `Toggle`, `Slider` with `.tint` | native controls, accent colors |
| SettingsSwatchRow | `SwatchRow` | `SwatchRow` | accent grid: 44 swatch, check ring |
| PosterCard, CornerBadgeStack | `PosterCover`, `CornerBadgeStack`, `PosterCaption` | same | section 7.1 |
| RatingPill, status chip, count chip, pinned chip | `RatingPill`, `StatusChip`, `CountChip`, `PinnedChip` | `RatingPill`, `StatusChip`, `CountChip`, `PinnedChip` | replace `Badges.kt` and `BadgeCapsule` internals |
| EmptyState, InlineEmptyState, ErrorState | same names over `StateLayout` | `EmptyStateView`, `InlineEmptyState`, `ErrorStateView` | no `ContentUnavailableView` |
| TabHeader | `PanelTopBar` (a `TopAppBar` slot) | `.panelTitle(_:)` leading toolbar item | |
| BrandMark | `BrandMark` (`ic_launcher_art`) | `BrandMark` (`BrandLogo` image) | the logo, the app icon's own art, on a tile with corner 22%; the boot splash, the Android system splash and the iOS launch screen show the same tile |
| PanelSheetShell | `PanelSheet` (`ModalBottomSheet`) | `.panelSheet()` | Normal: surfaceSolid, top radius 8; Liquid Glass: painted (Android) or the system sheet (Apple) |
| AmbientLiquidBackdrop, GlassPageBackdrop | `AmbientBackdrop`, `PageBackdrop` | same | static, 3.9 |
| Library progress track | `ProgressTrack` | `ProgressTrack` | 3 to 4 high, radius 2, tint on `glassInk(0.18)` |

Icons follow role, not pixel: Android uses the Material icon Flutter uses (`material-icons-extended` is already a dependency); Apple
uses the SF Symbol of the same meaning. Hub rows and their badge colors:

| Row | Material | SF Symbol | Color |
| --- | --- | --- | --- |
| Appearance | palette | paintpalette | 4B3AED |
| Library Updates | notifications | bell | D62828 |
| Reading Settings | menu_book | book | 4B3AED |
| Content | shield | shield | 17AACB |
| Sources | extension | puzzlepiece.extension | 12A37E |
| Navigation | view_carousel | rectangle.3.group | accent tint |
| Backup (when present) | cloud_upload | icloud.and.arrow.up | 4B7BEC |
| Network, iCloud Sync (later) | language, cloud_queue | globe, cloud | 2E9BD6, 4B7BEC |

## 6. Appearance settings that must work

Each is a field of 3.10, edited on the new Appearance page (7.4), applied app wide at once, persisted, and carried by backup.

| Setting | Effect |
| --- | --- |
| Accent Color | nine swatches plus Wallpaper where offered; every tint, gradient, selected state and the reader chrome accent |
| Display | System follows the OS; Light, Dark; AMOLED is Dark with background 000000 and surfaceSolid 0D0F18 |
| UI Theme | Normal or Liquid Glass; Liquid Glass shows "Requires iOS 26 or macOS 26" when unsupported and stays Normal |
| Reduce Visual Effects | no ambient backdrop; Apple glass off; honors OS Reduce Motion in addition |
| Interface Font | Default (Bricolage) or System (SF, Roboto or the device face) |
| Dynamic Cover Accent | the series page tints itself from the cover (7.3) |

AMOLED on Android also makes the navigation bar and sheet scrims true black. Display mode applies to the whole window, including the
reader's own chrome through the configuration override (4.1) and `preferredColorScheme` (4.2). The Flutter confirm dialog before enabling
Liquid Glass is dropped; the page states the cost in one line instead.

## 7. Restyle plan per screen group

For each group: what changes against the native screen as it is today. Existing accessibility identifiers, `Modifier.tag` values and
content descriptions are kept. Strings stay in resources (`strings_look.xml`, the `.xcstrings` of the feature).

### 7.1 Library and History

Today: Android `TopAppBar`, M3 `FilterChip`, M3 `LinearProgressIndicator`, plain `Card`s; Apple `List` and `NavigationStack` titles,
`GlassChip` strips, system text styles.

Library:

- Header. Transparent top bar over the page backdrop, left title in `title` (Liquid Glass: `h1`) with `BrandMark` 28 and a gap of 10, the
  count line as `rowSubtitle` under it. Search, sort, filter and overflow stay native toolbar actions in the muted ink; the active filter
  uses `accentInk`. Apple moves the title to a leading toolbar item.
- Chips. Category and progress chips become `FilterPill`, one row each, 12.5 semibold label, `textMuted` idle and `onAccent` selected.
- Grid cell `PosterCover` over the existing cell contract. Cover 2:3, radius 6 (Liquid Glass 16), hairline rim (white 0.13 dark, black 0.08
  light), opaque image. Title `cardTitle`, 2 lines; meta `cardMeta`. Selection: tint scrim at 0.35 plus a 2 tint ring in Liquid Glass.
  No blurred shadow per cell (section 8).
- Badges. `CornerBadgeStack` with inset 6 (8 in Liquid Glass) and gap 4; corner choices stay the existing `LibraryLook` rules. Chips: dark
  pill black 0.65 to 0.7, radius 3, text 9 to 10 bold; the status chip adds a 1 border in the status tone; Liquid Glass chips are capsules
  of black 0.58 with a white 0.14 border. Unread count uses the accent gradient. The pinned chip is a 22 circle.
- Continue row. A shelf card of radius 8 (26 in Liquid Glass) holding a cover of radius 6 (12) with a `border` rim (`glassInk(0.12)`) and a
  small shadow (black 0.32 dark, 0.14 light, blur 8, y 3; a few cards, so allowed), title 14.5 bold with tracking -0.2, a 4 high
  `ProgressTrack`, a "New" pill in the accent.
- List rows share the History row recipe below.
- Empty state: the shared `EmptyState` described at the end of this section, action `GradientButton`. Filter, sort and assign sheets use `PanelSheet`; the selection bar is a
  `PanelCard` strip. Categories page rows are `SettingsRow`s; drag reorder stays native.

History:

- `PanelTopBar` title "History", then per day bucket a `SectionEyebrow` and its rows grouped as one card: Normal is a radius 6 bordered
  group with 1 dividers on `surfaceSolid`, the first and last row carrying the card's corners (Flutter's `_CardEdgeClip`). Liquid Glass keeps
  the grouping with etched rows (Apple) or a painted tile (Android). History is a long lazy list, so no glass card wraps it.
- Row: cover 32 by 44 radius 4 (Liquid Glass 40 by 56 radius 12), title 15 (16 bold with tracking -0.2), second line chapter label and
  "n% read" at 12.5, relative time as 12 muted (Liquid Glass: an uppercase 10 caps line with the source), a `StatusChip`-style percent chip.
  Swipe to remove stays the native swipe, `dangerRed` action. Undo is the kit toast. Clear history stays a native alert.

Shared empty and error states (all screens): the icon tile is 64 (80 on a tablet) at radius 6 on `surfaceSolid` with a 1 border and a 28
muted glyph; Liquid Glass uses the 30 etched mark scaled to the tile in the accent tint. Gap 22, `title` centered, gap 10, `body` centered,
gap 26, `GradientButton`. Horizontal padding 32, max width 480 on a tablet. `ErrorState`: 32 muted icon, `title` at 16, 12.5 message, 16 gap,
Retry as a secondary text button.

### 7.2 Browse, Search and Sources

Today: Android source `Card` tiles with M3 pills, `FilterChip` rows, `TextField` search, `ListItem` source rows; Apple `LazyVGrid`,
`Form` sections, `.searchable`.

- Browse home. Source tiles become `PanelCard`s (Liquid Glass: `GlassTile` in one `GlassGroup`), a 56 icon at radius 6 (squircle 14 in
  Liquid Glass), name 15 semibold, language 12 muted, then a medium `RatingPill`-style outline pill and the rating pill (fill tone at 0.14,
  1 border in the tone, radius 3, 10.5 bold). Locked sources keep their lock and state description.
- Feed and medium chips become `FilterPill` (the source switcher pill has a 14 favicon with a 6 gap). Source browse grids reuse
  `PosterCover`, title 12.5, subtitle 11 muted. Tag filter is a `PanelSheet`. Loading footer is a tinted native indicator.
- Search. The field is a `PanelCard`-shaped input: radius 4 (Liquid Glass 20), `surfaceSolid`, 1 border, text 15, vertical padding 12,
  prefix search icon 20 in `textMuted` (22 in the accent tint in Liquid Glass), the options button at the end. Android styles its own
  `TextField` container; Apple keeps `.searchable` and tints the cursor and prefix with the accent. Suggestions and recents are a
  `PanelCard` (Liquid Glass `GlassSurface` at radius tile). Per source results: a source header (14 favicon, 15 bold name, count) and a
  poster grid or rail. Options sheet and switches are native controls in `SettingsRow`s.
- Sources. Installed and repository rows are `SettingsRow`-like rows in a group: 40 source icon at radius 6, name 15 bold plus
  `RatingPill`, subtitle "Comic or Novel, language, version" at 12.5, trailing `GradientButton` (Install, Update) or a muted check with
  "Installed". Add repository is a panel input plus `GradientButton`. Launch report is a `PanelCard` with a caution tone icon. Source
  settings pages are `SettingsGroup`s with native controls. Confirm dialogs stay native.

### 7.3 Series

Today: Android `SeriesHeaderBlock`, `SeriesPanes` and `ChapterRowItem` on stock M3 `Surface`, `ListItem` and buttons; Apple `SeriesView`
with system text and `Color.accentColor` chips. The structure stays: one scrolling page with the native toolbar on a phone, and the existing
two panes (details beside chapters, each scrolling alone) on a wide window, with the backdrop behind the details pane. The Flutter three
page pager with a bottom dock is not copied.

- Backdrop. The cover, scaled to the width and 340 tall below the top inset, blurred, fading into `background` through a vertical gradient
  (the Flutter banner into ground). Liquid Glass puts `AmbientBackdrop` below it. Blur is on the cover image only, never over glass.
- Dynamic accent. With `dynamicCoverAccentEnabled`, the page provides a local `PanelTheme` (and `Look` on Apple) built from
  `fromSeed(coverSeed)`; the rest of the app keeps the chosen accent. No seed yet means the global accent, then a quiet 200 ms switch.
- Hero. Cover as the poster cover (radius 6, Liquid Glass 16) with a soft shadow (one large cover may carry one). Title 18 bold; Liquid Glass
  24 bold, tracking -0.6, line 1.1, white with a soft black shadow (blur 16) over the backdrop; byline 12.5 in white at 0.72; facts as caps
  11.5 w700 tracking 1.1 in white at 0.86. Navigation buttons are 44 round scrims of black at 0.32 with a 19 glyph in the accent tint lifted
  to 7:1 on black; they stay native toolbar buttons given a scrim on iOS 17 and 18 and system glass buttons on 26.
- Actions. Continue Reading is a full width `GradientButton`: play icon 20, title 15 bold, subtitle 12, padding 20 by 14 (16 in Liquid
  Glass); loading shows a native indicator in the ink. Add to library and secondary actions are native buttons tinted by the page accent.
- Tags and synopsis. Genre tags are 11.5 pills (radius 3, 1 border) with an expand control; synopsis is `body` with a native expand.
- Chapters header. "Chapters" `title` at 17 with the count, filter and sort as native icon buttons, the Chapters or Volumes switch (the
  existing control) as `PanelSegmented` on Android and a segmented `Picker` on Apple.
- Chapter rows. Normal: `PanelCard` at radius 4, padding 12 (12 by 9 compact). Liquid Glass: radius 26, padding 16, 13, 10, 13, drawn as an
  etched panel (`glassInk(0.05)` fill, `glassInk(0.12)` hairline) on Apple and as a painted `GlassTile` on Android, which is a plain fill. A
  chapter list is long and lazy, so never a real glass shape per row (rules 2 and 4). Read rows dim their content to 0.55 (the content,
  never a glass layer). The resume row has a tint rim. Status and download icons are 16, muted. Swipe actions and menus stay native; mark
  read uses the accent.
- Sheets (filter, chapter question, link source) are `PanelSheet`; dialogs stay native.

### 7.4 More and every Settings screen

Today: Android `LazyColumn` of `SectionCard` and `ListItem` rows; Apple `Form(.grouped)` with `Section`s.

- Hub. `PanelTopBar` "Settings" (the Mac title is the same). Per group a `SectionEyebrow` and a `SettingsGroup`: radius 6 with a 1 border
  and 1 dividers (Liquid Glass: one static `GlassSurface` at radius 26, etched rows, 0.5 dividers). Rows use 3.6 metrics, the badge colors
  of section 5, chevron 20 in `textMuted`. The Content card becomes a group whose rating rows put a `PanelSegmented` (Show, Blur, Hide)
  under the label; the locked reason stays as the subtitle. Switch rows use the native `Switch` or `Toggle` tinted with the accent
  (`checkedTrack` = tint, thumb = onAccent).
- Apple settings pages move from `Form` to a `ScrollView` of `SettingsGroup`s. A `Form` cannot be wrapped by a glass card, and one code
  path serves both looks. Pages: More, Navigation, Library Updates, Sources, Source settings, Categories, Reading Settings (rows only; the
  reader quick sheet and chrome are untouched) and, when they have landed, Backup pages. Long editable lists (Categories reorder, tab
  order) keep `List` with etched row backgrounds so native editing survives.
- Android pages swap `SectionCard`, `ListItem` and the three duplicated `SettingsRow` composables (`settings`, `sources/settings`,
  `navsettings`) for the kit. Navigation settings keeps its drag reorder.
- Appearance (new page, both platforms, a row in the hub): `PanelTopBar` "Appearance"; sections Accent Color (swatch grid with a "Dynamic
  Cover Accent" switch), Display (4 segment `PanelSegmented`), UI Theme (Normal, Liquid Glass; the unsupported note), Interface (Reduce
  Visual Effects switch, Interface Font segmented). A live preview card at the top shows a heading, a pill, a `GradientButton` and a
  segmented control in the current look, so a change is visible at once. Backup and restore of the document needs no UI.

## 8. Performance rules

Budgets of ADR 0008 hold: every scroll frame at the display rate in both looks, library page unchanged, cold start within 20 ms of today
(fonts load lazily).

Compose:

- Tokens are `@Immutable`; `PanelTheme` is built once per look change. Brushes, `Shape`s and `TextStyle`s come from that object, never
  from `remember` inside an item.
- Painted glass uses `drawWithCache`: path, brush and stroke built when size or look changes, then drawn with no allocation. No
  `Modifier.shadow` and no `RenderEffect` in a cell. No `Modifier.alpha` or `graphicsLayer` on a glass container (4.3).
- Lazy lists keep `key` and `contentType`; cells take stable parameters; a color never enters a lambda as a fresh `Color`. Run
  `scripts/check-compose-stability.sh` and `scripts/check-lazy-items.sh` after each Android task.
- The ambient backdrop is one `drawWithCache` layer, drawn once, not animated, absent when effects are reduced.

SwiftUI:

- `Look` is a value; views read `@Environment(\.look)` and receive plain values. Colors are converted once. No `AnyView`; `Equatable`
  cells stay `Equatable`.
- Glass budget: at most 6 glass shapes visible on a screen, not counting what the system draws (bars, sheets); none in a cell or row; all
  siblings in one `GlassGroup`. A screen that needs more uses etched content.
- No blurred `.shadow` per grid cell; no `.drawingGroup` over glass. The ambient backdrop is a single gradient layer.
- Fonts register once, off the main thread.

Both: no per frame allocation in drawing code; gradients keyed by (accent id, tier, surface); reduced effects remove the backdrop and the
press animations. The macrobenchmark and the 10,000 title scroll are rerun by the orchestrator in both looks.

## 9. Accessibility and Dynamic Type

- Type scales: Apple `Font.custom(_:size:relativeTo:)` per 3.5; Android `sp`, and the layouts never fix a height around text (the Flutter
  `FilterPill` lesson). Chips and rows grow; two line titles stay two lines; icon tiles may stay fixed. The in app text size is not ported.
- Contrast. Text and muted text pass 4.5 against background and surfaceSolid in all three surfaces; tests assert it. Hairline borders are
  decorative and never the only cue to a control or its state. Accent colored small text uses `accentInk` (4.5); the raw tints fail it
  (Default is 2.9 on Dark). White on an accent gradient is the Flutter look and measures 3.0 to 6.7 at the start stop and 1.2 to 2.8 at the
  light end for every accent but Void (Mint 1.16, Blossom 1.31, Nova 1.55). With Increase Contrast or high contrast text on, the ink is
  whichever of white and 0B0B0F contrasts more with the mid stop (`accentFillInk`). A selected state also shows a check or a weight
  change, never color alone.
- Selected state is exposed: `selectableGroup` and `Role.RadioButton` on Android; `.isSelected` on Apple. Segmented and pills keep a 48 dp
  or 44 pt target. Row icons are decorative (`contentDescription = null`, `accessibilityHidden`).
- Reduce Transparency and Increase Contrast resolve to Normal with solid surfaces on Apple. Reduce Motion removes the kit's animations.
- A badge that carries meaning (status, rating) keeps its text label and accessibility label; the color is extra.
- VoiceOver and TalkBack order and the existing identifiers are unchanged. Tests that read visible strings are updated with the strings.

## 10. Test plan

Pure, on the JVM (`jvmTest` and `commonTest`):

- Token values equal the Dart tests: panel tokens, `fromSeed` cases, `liftToContrast`, `inkOnWash`, `glassFillStrength`, text scale
  normalization, status tones, the glass radius function, painted opacity, ambient centers.
- Resolver matrix: modes x finish x platform x environment (OS dark, low power, thermal, reduce transparency, supports glass, seed
  present or not) against a table; Mono flip; Wallpaper fallback; Mac fresh install.
- Contrast property tests over every palette and surface (accentInk at 4.5; tokens text at 4.5).
- Store: Flutter `app_theme_store_v1` fixtures round trip, unknown fields kept, a bad enum takes the default, the Wallpaper id kept with no
  seed; the blob adapter registers in `PreferenceBlobs`; a Flutter backup restore changes the look.
- `AppearanceViewModel` and `LookService` with fakes; the hub gains an Appearance row.
- Android JVM: color scheme, shapes and typography mapping from tokens; the configuration override; painted-glass numbers.
- Swift unit tests (`apple/Tests/LookTests`): `Look` conversion, font role table equals 3.5, `GlassPlacement` resolution, the glass budget
  helper, supported or unsupported OS branching with injected availability.

Compile and static: every kit file has previews for Normal and Liquid Glass across dark, light and AMOLED (`PreviewLooks` on Android, a
`#Preview` matrix on Apple). Under the heavy lock the orchestrator runs the Android compile and assemble with `-PcomposeReports=true`,
both gate scripts, `xcodebuild` for iOS and macOS, and `xcrun swift-format`. Implementers do not drive devices.

Device checks (the orchestrator, per screen group, with Flutter reference captures from the same device):

1. Honor phone, iPhone and iPad simulators, a Mac: Library, History, Browse, Search, Sources, Series, More, Appearance in Normal and Liquid
   Glass x Dark, Light, AMOLED x accents Default, Nova, Mono. Side by side with the Flutter screens.
2. Appearance changes apply at once and survive a restart; restoring a Flutter backup changes the look.
3. Font scale 1.3 and Dynamic Type AX3; Reduce Transparency, Increase Contrast, Reduce Motion, Low Power Mode, battery saver.
4. Library grid scroll at the display rate on the Honor in both looks (benchmark module), and the glass budget on a busy screen on a
   10,000 title library.
5. The reader still opens and its chrome follows the new accent and display mode.
6. iOS 17 and 18 (no glass) show Normal with the explanation; iOS 26 and macOS 26 show real glass.

## 11. Tasks

21 tasks, in `flutter-look-tasks.json`. The four shared logic tasks (1 to 4) are reviewed (REVIEW: yes in the description); the rest are
mechanical or UI only.

| # | Id | Kind | Review | After |
| --- | --- | --- | --- | --- |
| 1 | look-tokens | shared | yes | none |
| 2 | look-settings-model | shared | yes | 1 |
| 3 | look-appearance-store | shared | yes | 2 |
| 4 | look-appearance-feature | shared | yes | 3 |
| 5 | look-android-theme | android-ui | no | 4 |
| 6 | look-apple-env | apple-ui | no | 4 |
| 7 | look-android-surfaces | android-ui | no | 5 |
| 8 | look-apple-surfaces | apple-ui | no | 6 |
| 9 | look-android-content-kit | android-ui | no | 7 |
| 10 | look-apple-content-kit | apple-ui | no | 8 |
| 11 | look-android-library-history | android-ui | no | 9 |
| 12 | look-apple-library-history | apple-ui | no | 10 |
| 13 | look-android-browse-search-sources | android-ui | no | 9 |
| 14 | look-apple-browse-search-sources | apple-ui | no | 10 |
| 15 | look-android-series | android-ui | no | 9 |
| 16 | look-apple-series | apple-ui | no | 10 |
| 17 | look-android-more-settings | android-ui | no | 9 |
| 18 | look-apple-more-settings | apple-ui | no | 10 |
| 19 | look-android-appearance-screen | android-ui | no | 17 |
| 20 | look-apple-appearance-screen | apple-ui | no | 18 |
| 21 | look-integration | shared | no (tests and documents) | all |

At most two run at once. A schedule that keeps both lanes busy: (1), (2), (3), (4), then pairs (5, 6), (7, 8), (9, 10), (11, 12),
(13, 14), (15, 16), (17, 18), (19, 20), then (21). The Android and Apple halves of one step never touch the same file. Two hotspots to
serialize against other work: the Backup UI tasks (`android-backup`, `apple-backup`) edit the More hub, `Routes.swift` and
`BoundlessApplication.kt`; run them before tasks 17 and 18 or rebase, and tasks 17 and 18 re-skin any Backup pages that exist. Task 4
also edits `shared` (`Screens`, `Services`) and `feature/settings` tests.

## 12. Open questions, with recommended answers

1. Which Dart tree is the reference? Recommend the onboarding tree (CONTEXT-PACK's), 3.3.12+153. `Boundless Reader` master is old.
2. Apple below 26 has no real glass; what does Liquid Glass do? Recommend resolve to Normal and say so on the Appearance page. Never a
   material or blur stand in.
3. Real backdrop blur on Android (a Flutter "Maximum" tier)? Recommend not in this slice; painted only. Revisit with the benchmark module
   after parity ships.
4. Animate the ambient backdrop? Recommend static (3.9). The Flutter field steps at 4 fps and dozes; native heat and battery matter more.
5. Fresh install defaults? Recommend the Flutter defaults: Dark, Normal, Default accent; Mac fresh install Liquid Glass and AMOLED. The
   native apps followed the system before; System stays a choice.
6. Android dynamic color (Material You) today? Recommend it becomes the Wallpaper accent swatch only; the default is the Boundless accent.
7. Bundle Bricolage Grotesque (OFL)? Recommend yes, four weights, both platforms; License text added to the About page later.
8. White ink on bright accent fills? Recommend keep the Flutter look and switch ink under Increase Contrast (section 9).
9. Port the in app Interface Text Size? Recommend no; the OS scale is the native control. The field is stored and round tripped.
10. Copy the series page pager with its dock? Recommend no; it is navigation structure. Look only (7.3).
11. Restyle the native tab bar, rail and sidebar? Recommend tint and indicator colors only (4.1, 4.2); the Flutter bubble bar is a shell
    decision for another slice.
12. Mac Cinema look (icon rail, poster style, hover card)? Recommend defer; only the fresh install default of 3.10 ships here.
13. Gradient on the selected segment on Apple? Recommend no: the system segmented control with the accent tint; Android draws the gradient.
14. Settings pages from `Form` to cards on Apple? Recommend yes, for one code path in both looks (7.4).
15. The glass budget of 6? Recommend 6 as a starting number; the orchestrator lowers it if the iPhone shows hitching.
16. Blurred drop shadow under every cover? Recommend none in grids and lists (section 8); a hairline rim carries the cover edge.
17. Appearance extras (ambient effect, tilt, icon picker, loading indicator style)? Recommend later slices; the icon picker is next, since
    the icon assets already exist on Apple.
18. Reading Settings pages live in the reader packages; restyle them? Recommend rows and sections only, through the kit; chrome and quick
    sheet untouched.
19. A token export from Dart for an automatic parity test? Recommend not now: the literal values are in section 3, copied from the Dart
    tests, and the reviewer diffs them. Add a generated fixture only if a value drifts.
