# 0009. Design system and Liquid Glass

Status: accepted. Partly superseded by [ADR 0018](0018-flutter-look-in-native-apps.md): the native apps now take the Flutter look and
share tokens as pixels, so "own design language" and "shared tokens are limited to meaning" no longer hold. The Apple DesignSystem
helper rule and no blur imitation on Android still do.

## Decision

Use each platform's own design language, not one shared look.

- **Apple:** build with the current SDK so navigation bars, toolbars, tab bars, sheets, lists and controls adopt the
  system Liquid Glass without code. Custom glass (`glassEffect`) is used only for small floating elements such as chips
  and overlay controls, wrapped in one `GlassEffectContainer` when several sit together so they blend and render in one
  pass. Every use goes through `apple/Shared/Sources/DesignSystem`: `glassSurface` for one element and `GlassGroup` for the
  container (`GlassEffectContainer` exists only on iOS and macOS 26). Both fall back before iOS and macOS 26, to a blurred
  material and to a plain container. Deployment targets stay iOS 17 and macOS 14.
- **Android:** Material 3 with dynamic color. Android has no system glass material, so none is imitated: a blur
  imitation costs frames and battery for a look the platform does not use. Material 3 Expressive components are adopted
  as they become stable.

## Consequences

- Each platform looks right to its users and gets OS design updates for free.
- Shared tokens are limited to meaning (for example content rating colors), not pixels.
- Screens are designed twice, which is cheap because they are thin layouts over shared state.
