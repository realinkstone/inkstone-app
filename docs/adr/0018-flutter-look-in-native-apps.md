# 0018. The Flutter look in the native apps

Status: accepted. Supersedes the "own design language" decision of [ADR 0009](0009-design-system-and-liquid-glass.md). Amends one line
of [ADR 0008](0008-performance.md).

## Context

The Compose and SwiftUI apps show stock Material 3 and stock SwiftUI. Only the reader chrome looks like the Flutter app. ADR 0009
chose each platform's own design language and limited shared tokens to meaning (a content rating color), not pixels. The owner has now
decided: match the Flutter LOOK on the Library, History, Browse, Search, Sources, Series, More and Settings screens, and keep the
NATIVE controls and behavior. The reference for every value is the Dart tree of release line 3.3.12+153
(a local checkout). The design is `docs/design/flutter-look.md`.

## Decision

**The look is copied, the controls stay native.**

Copied from Flutter:

- Themes: dark, light, AMOLED, accent palettes, the Normal and Liquid Glass looks.
- Panel and glass surfaces, cards, rows, chips, badges, buttons.
- The type face (Bricolage Grotesque), scale, spacing and radii.
- Icons by role, empty and error states, section headers.
- Cover cards, badges and progress tracks.

Native:

- Scrolling, bounce, overscroll, refresh and swipe actions.
- Navigation transitions, back gestures, the tab bar, nav bar, rail and sidebar.
- Haptics, system sheets, menus, pickers, alerts and share sheets.
- Switch, Slider, Stepper, text fields and the search field of iOS.
- Dynamic Type and Android font scale, VoiceOver and TalkBack.

Out of scope: the reader chrome and quick sheet, the Flutter floating bubble tab bar, the Mac Cinema layout, ambient particles, tilt
depth, cover fly and wavy progress, the Glass Finish tuning screen, the app icon picker, the loading indicator style, the in app
Interface Text Size, onboarding, profile and comments.

**Tokens are shared pixels.** They live in `moe.boundless.core.model.design` in `:core:model`: pure Kotlin, no dependency, colors as `Int`
ARGB. Accent palettes, surface roles, radii, the type scale, metrics, status tones, the glass recipe and the ambient field are data
there, and their values equal the Dart literals. Each platform converts them to its color type once per look change, never per frame.

**Two looks, one rule set** (design section 4.3). Normal is the same on both platforms: a solid `surfaceSolid`, a 1 point `border`, the
card shadow and top rim, the pill and button radii.

Liquid Glass on Apple is real Liquid Glass or nothing. The kit calls `glassEffect` only through the DesignSystem helpers, tinted by one
color. No material, blurred fill or tint rectangle stands in for glass; where the OS has none, or effects are reduced, the look is
Normal.

1. Glass is never under `opacity`, `blur`, `mask`, a fade or `compositingGroup`. A glass view appears by being inserted or removed.
2. Glass never contains glass. A surface on glass draws its descendants as etched panels (a faint fill and a hairline).
3. Glass shapes that sit together share one `GlassGroup`.
4. No glass in a lazy grid cell or a list row. Covers, badges and rows use opaque fills and hairlines.
5. The system draws navigation bars, toolbars, tab bars and sheets in glass on iOS 26; the app does not wrap them.

Liquid Glass on Android is the painted tier, as in Flutter: a painted fill and rim from the glass recipe, the static ambient backdrop,
the glass radii, and a gradient, rim and shadow on a selected control. There is no backdrop blur and no shader. Rule 1 applies as a
code rule: a painted surface fades by animating the alpha of its fill colors, never `Modifier.alpha` or `graphicsLayer` on its
container. Reduce effects: Apple falls to Normal; Android keeps painted surfaces and drops the ambient backdrop.

**What ADR 0009 keeps.** Apple glass only through the DesignSystem helpers (`glassSurface`, `GlassGroup`), and no blur imitation on
Android. Both are now stated as rules of this look. Everything in ADR 0009 about choosing the platform's design language is replaced.

**The ADR 0008 amendment.** The line "Liquid Glass is used only where the system draws it for us or on a few floating controls" now
reads: Liquid Glass is used where the system draws it, on a few floating controls, and on a few static card surfaces under the glass
budget (at most 6 glass shapes visible on a screen, not counting what the system draws), never on a cell or row that repeats. Every
other performance budget of ADR 0008 holds in both looks.

## Consequences

- The apps look like the Flutter app while scrolling, navigating and editing like their platform.
- A screen is designed once for the look and twice for the native controls.
- A change to a Flutter token is one change in `:core:model`, covered by tests that port the Dart tests.
- Accent ink, glass fills and high contrast follow the contrast rules of the design (4.5 for small text), which the tests assert.
- The Flutter appearance document is kept field for field, so a Flutter backup restores the look.
- Apple below iOS and macOS 26 has no real glass, so Liquid Glass resolves to Normal there and the picker row says why.
