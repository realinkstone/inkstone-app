# Live Translation

Comic pages and novel chapters translated on the device. Android reads pages with ML Kit and translates with its language packs; iOS (18 and
later) reads with Vision and translates with the Translation framework. The Mac has none, as in Flutter.

## Pieces

| Piece | Where | What it holds |
| --- | --- | --- |
| languages, models, `BubbleGrouper`, `TextCase`, `TextFit`, `TextUnits`, `TranslationPlates` | `core/model/translation` | pure rules: the 59 and 19 languages, lines into bubbles, shouted text calmed, the font size that fits, a chapter cut into units, the plates drawn over a page |
| `TranslationSettings`, `TranslationPreferences` | `core/model`, `core/preferences` | target, page language, Wi-Fi only, novel language and display, titles that open translated (device local) |
| `TranslationCache` | `data/translation` | JSON files under the cache folder: recognized pages, page translations, chapter translations (partial too), series hints; oldest written go first past 24 MB and 32 MB |
| `PageTranslationService`, `TextTranslationService` | `data/translation` | one page or chapter at a time, urgent first, owners release a page that is no longer shown; chapters in batches of 24 units or 2500 characters, persisted every 3 batches |
| `PageTextRecognizer`, `OfflineTranslator` | `data/translation` | the native seams; `NoTranslation` is the quiet default |
| `MlKitTranslation`, `PageFiles`, `BubbleRooms` | `androidApp/.../translation` | ML Kit reading in windows of 2600 px, the bubble color and the empty room found by flooding |
| `SwiftTranslation`, `PageReader`, `TranslationPacks`, `TranslationHost` | `apple/.../Features/Translation` | Vision, the Translation framework through a one pixel hosting view, `ImagePipeline.data(ref:)` for the page bytes |
| `TranslationController`, `NovelTranslationController`, `PackPrompts` | `feature/reader/translation` | which pages are translated, the chapter switch, translating ahead, problems said once, the pack question, the novel paragraphs swapped for the translation or pairs |
| overlay | Android `PageView` + `PlateText` + `PageTranslator`, iOS `TranslationOverlayView` + `PageTranslator` | plates drawn under the page's zoom and crop |
| Live Translation page | `feature/settings/translation`, Settings > Reading | languages, packs, storage |

## Rules

- A page is keyed by its address and source, so the same page is not read again; the Flutter file key used the file's size and time.
- A series remembers what it was read as (`hints`), so only its first page races the scripts.
- Pack questions are asked once per chapter run and not again after a no; asking for a page by hand resets that.
- A translation is not the text a mark was made on: marks are left off a translated novel.

## Not done

- Translate a text selection (the system menu entry of the Flutter prose reader).
- Bilingual shows the original and the translation as consecutive paragraphs, with no muted style on the original.
- The translation sheet has no "Live Translation Settings" row.
- A split half of a wide page and a turned page are left without plates.
- Mac.
