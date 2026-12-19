# Text Replacement

Find and replace rules for novel text (the Flutter `TextReplaceRulesScreen`, `text_replace_engine.dart`,
`text_replace_rules_store.dart`). A rule finds text in a chapter and shows something else: an ad line removed, a name fixed.
The source and downloaded chapters are never changed, only what the reader lays out.

## Model (`core/model/reader/replace`)

- `TextReplaceRule`: id, pattern, replacement, optional name and group, `isRegex`, `applyToContent`, `applyToTitle`,
  `enabled`, `order`, `includeSources`, `excludeSources`, `failing`, `updatedAt`. Limits: pattern 500, replacement 2000, name 80,
  group 40, 200 rules (the constants end in `_LIMIT` because `NAME_MAX` is a Darwin macro and breaks the Objective-C header).
- `TitleReplaceOverride`: what one title switched off, every rule (`all`) or the listed ones. Keyed `sourceId|mangaId`.
  These are the exceptions: per title in the reader sheet, per source in the rule editor (Only These Sources, Except These Sources).
- `TextReplaceEngine`: `select` (enabled, not failing, content or title, source in or out, title switch, run order),
  `validate` (what cannot be saved: empty, too long, bad pattern, a pattern that matches empty text), `apply`.
  Patterns are multiline regular expressions; the replacement takes `$1` to `$9`, `${12}` and `$$`. Plain rules replace text as typed.
- `TextReplaceDocument`: the rules, the record of deleted ids and the title switches, with every edit as a function returning a new
  document and the Flutter merge (per rule timestamp, deletions win over older rules, a rule with no timestamp is never removed).

A pass is bounded to 3 s. The engine reads through a guarded text that asks the clock, which stops a pattern on the JVM and in
Kotlin/Native. Android's regular expression engine copies the text into native code and cannot be stopped, so
`TextReplaceRunner` also abandons a pass from outside: the reader gets the original text, the rule that was running is flagged
`failing` and skipped until it is edited or switched on again, and the worker is left to finish alone.

## Storage (`core/preferences`)

`TextReplaceRules` (interface) over the DataStore key `text_replace_rules_store_v1`, in the Flutter shape (`rules`, `removed`,
`titleOff`), so a Flutter backup restores as it is. `TextReplaceRulesBlob` is the backup adapter and merges by id and time. Rules
that a restore or the Flutter import left in the retained blobs before this store existed are taken over at the first read.

## Reader (`feature/reader`)

The rules run on the raw chapter text before `ProseText.paragraphs`, as in Flutter, so `^`, `$` and single line breaks behave as
the source wrote them (`ReaderViewModel.loadBody`, `ChapterStepper.publish`). `ReaderReplace` keeps the source text of the last
four chapters with the rules they were processed under. `NovelReplace` (on the lane) follows the rules while a novel is open:
when the rules that apply to the open title change (an edit, a sheet switch, a rule flagged for running too long) the chapter is
laid out again at the same share of its characters, and the chapter name follows the rules for names. A chapter with a
translation on screen is left alone. `ReaderUiState.replace` carries the rules that apply to the title for the quick sheet, with
`SetReplaceAll`, `SetReplaceRule` and `OpenTextReplace` (which closes the sheet and asks for `ReaderDestination.TextReplace`).

## Pages

- Text Replacement page (`TextReplaceViewModel`, Android `TextReplaceRoute` and `RuleEditor`, Apple `TextReplaceView` and
  `RuleEditorSheet`): rules by group with a switch each, the editor with a Try It box, Run Earlier and Run Later, Delete, the two
  source pickers; the menu has Enable All, Disable All, Export Rules, Import Rules and Delete All.
- Reading settings, Novels: a Text Replacement row with how many rules are on, before the Highlights section.
- Quick settings sheet of a novel: Apply Replacement Rules for the title, a switch per rule that applies to its source, Manage Rules.
- Settings search: Text Replacement, Add Rule, Export Rules, Import Rules, Apply Replacement Rules.

## Not done

Seen on no device or simulator yet. The Android regular expression dialect differs a little from Dart's (a lone `{` or `[^]` is an
error there), so a rule written for Flutter that Android refuses shows "Not a valid pattern" when it is opened.
