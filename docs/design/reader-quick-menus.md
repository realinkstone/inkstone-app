# Reader quick menus

Two buttons of the comic reader open a small menu when held, and Live Translation shows how far it has come.

## The menus

**Auto play** (the dock's play disc and the Auto Scroll floating button). Start or Pause, Slow, Medium and Fast, and a step faster or slower. A strip is a speed in points per second (20 to 600, presets 40, 80, 140); a paged comic is seconds between turns (1 to 60, presets 12, 6, 3). A paged comic whose interval is Off shows Off and Start waits for a speed. The speed is written to the comic settings (`ReaderEvent.SetAutoPlaySpeed`) and a run in progress follows it at once.

**Translation** (the translate button of the capsule). Status and progress, the whole chapter switch, Translate all pages now, and the language pages translate into. The list is the target first, then the device language, English, the packs on the device, then the rest; packs missing wear a download mark and choosing one asks to download it as translating always does (`SetTranslationTarget`, `OpenTranslationMenu`, `TranslateChapterNow`). A novel's button keeps its own sheet.

## Progress

`TranslationUi.progress` counts the pages that want a translation (the whole chapter while it is on, else the pages asked for by hand) and how many are done, working or failed, from the page service's entries. A page already in the target language counts as done. The translate button wears a ring that fills and turns while work runs, and a pill under the capsule says "Translating 12 of 30", then "Translated 30 pages" for a moment.

## Looks

Android: a `DropMenu` that grows out of the held button in the chrome's own surface, a few one tap rows, a tap outside puts it away (`AutoPlayPopup`, `TranslationPopup`). Apple: `Button` with `.contextMenu` (a hold on iOS, a right click on the Mac), so the menu is the system's and takes the glass of the OS (`ChromeQuickMenus.swift`). `Menu` with `primaryAction` was tried and fires the tap action on a held press in the simulator.

## Not built

Novel auto scroll has no menu. Per language pack download size and progress are not shown (the OS and ML Kit give none).
