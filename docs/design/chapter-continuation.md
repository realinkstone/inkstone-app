# Chapter continuation

How a reader moves on to the next or the previous chapter, and what it shows on the way. The same on iPhone, iPad, Mac and Android, for
comics and novels.

## The orb

A pull past either end of a chapter draws one orb at the edge the finger comes from (`ChapterPullHint.swift`, `ChapterPullHint.kt`).

- It starts as a glass circle with an arrow and grows into a pill as the pull goes on. The width is `PullOrb.width(progress)`: an ease
  out curve from 54 to 256 points, so the first inch already grows it.
- A ring fills around the arrow with the pull. The name of the chapter slides in beside it late (`PullOrb.labelOpacity`, from 38 to 82
  percent of the pull). The words are `PullToChange.caption` and `PullToChange.title`: "Next chapter", then "Release to open" once
  letting go would open it, over the chapter's name or the plain words when the name is not known.
- Once armed it pops (a 1.06 spring), the arrow becomes a check, the ring closes and the pill glows in the accent colour. The haptic
  tick is the one the pull already gave.
- It pops in under the finger. Let go armed, it swells to 1.22 and fades as if it were the chapter; let go short, it shrinks away.
  Reduce Motion turns the springs into plain fades.
- The ring sits on the side the finger comes from, so the pill grows away from the edge. Left and right are physical, whatever the
  reading direction or the language.

The geometry, the words and the thresholds are shared Kotlin (`ChapterPull.kt`); the platforms only draw.

## Where the pull comes from

- A scrolling novel or a strip: the stretch of the list past its end (`PullEdges`).
- A paged list swiped past its first or last screen.
- The page curl: a drag past the first or last page. `CurlGesture` made with `edgeOnRelease` keeps the drag (`edgeDrag()`) and the host
  feeds it to the same pull accumulator, so the orb follows the finger; the chapter opens when the finger lifts, never in the middle of
  the drag. Easing back to where the drag began gives the pull back.

## What a release does

The curl now reports the real length of the drag (`CurlRelease.Edge.distance`, in dp or points) and the reader judges it with the same
rule as every other pull (`EdgeRules`, `ChapterEdges.pagedOverscroll`): Pull opens the chapter at the threshold of the Pull Sensitivity
setting, and the orb is armed at exactly that length. A fast flick past the edge counts as 120, firmer than any threshold.

Before this the curl sent a fixed 70 whatever the drag, so with the default Normal sensitivity (80) a swipe past the last page never
opened the next chapter, and Auto Advance never went back.

## Chapter names

`ReaderChapter` has `nextLabel` and `previousLabel`. A comic carries the next label in `ComicChapter`; a novel now carries both in
`NovelText`, so its orb shows the name too.

## The title card

When the reader moves into another chapter by a pull, a tap, a key, the buttons or Auto Advance (and by scrolling into the next chapter of a
stitched strip), a card names it: "Now reading", the chapter's name, and a thin bar that slides from the place the reader left to the place
reached, with "3 of 120" beside it (`ChapterArrival`, `ChromeArrivalHost` on Apple, `ArrivalHost` on Android). It lands from the side the
reader travelled, springs in, stays 2.1 seconds, slides out the top and is cleared by `ArrivalShown(id)`. On Apple it is glass, so it
only moves and scales and never fades; Android fades its content as well. Reduce Motion shows it without the motion.

It is on by default, in comics and novels, with a switch Show Chapter Title Card in the comic Reading Behavior settings
(`chapterTitleCard`). It replaces the old comic only Show Chapter Change Popup (`chapterChangeToast`, off by default, never in novels), whose
stored value is ignored. Skipped read chapters still get their toast.
