# Merge Duplicates

The Library tab's More menu opens a page that finds saved titles that are one book and joins them into one card. It ports the Flutter
tool of the same name.

## What counts as a duplicate

Two saved titles are one book when their normalised titles are equal and nothing tells them apart. The normaliser is the Flutter one
(`core/model/.../duplicates/TitleIdentity.kt`): case, accents, width, punctuation, bracket tags such as `(Manhwa)`, a leading article
and a trailing year fold away. A sequel, a number, an edition (`Colored`, `Raw`, a language, `Official`) or a novel tag keeps two titles
apart. A title under three letters never matches. A novel and a comic of one name are never joined; a title that does not say which it
is joins either. The comparison is on words only, so there is no cover or tracker evidence yet.

Groups pick a keeper: a source over a local file, an installed source over one that is gone, then the most read, the most history, a
tracker link, the earliest added and the smallest key (`DuplicateFinder.kt`).

## What a merge does

Nothing is deleted. Each title that goes in becomes a linked source of the keeper, the way Link Another Source does it
(`libraryLinkedSourceEntity`). Its chapters, read marks, history, downloads and tracker links stay under its own key, and the Sources
sheet opens it. Two copies on one site are labelled "(other copy)". Links the merged title already had move to the keeper.

The keeper gains the shelves, the pin and the earliest add date of the titles that went in, and takes a tracker score it lacked. Its
update time moves so account sync sends the change.

The merged card is removed on this device only. No tombstone is written, so account sync never retires its cloud row, and a pull skips a
cloud row that is a linked copy here and has no card (`DefaultLibrarySync`). Other devices keep both cards until they merge locally. A
Replace push retires the row, which is the Replace promise.

## Undo

The newest merge is held whole in `libraryMergeLedgerEntity` (migration 12), written in the same transaction as the merge. Undo puts each
title back with its shelves and its own links, and takes from the keeper the links, shelves, pin, score and add date the merge gave it.
What was read, linked or filed since stays. A second merge replaces the held one.

## Where it lives

- `core/model`: title identity, finder, request and receipt types.
- `data/library`: `DuplicateMerger` over `SqlDuplicateMerger`, with `MergeSnapshot` for the ledger.
- `feature/library`: `MergeDuplicatesViewModel`, opened by `LibraryEvent.OpenMergeDuplicates`.
- Apple `Features/MergeDuplicates`, Android `library/duplicates`.
