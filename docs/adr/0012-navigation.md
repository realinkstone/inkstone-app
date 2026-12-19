# 0012. Navigation

Status: superseded by [ADR 0015](0015-navigation-follows-the-flutter-app.md), which makes the navigation follow the Flutter app: five tabs, the Sources pages under More, one chrome rule, one root graph. The text below is kept as written.

## Context

ADR 0001 gives each platform its own UI, so each uses its own navigation. What must still agree is which screens exist,
what each is opened with, how a screen asks to open another, and how the layout adapts: phones, tablets, an Android
foldable (the test device is a Honor foldable on Android 14), iPad, and Mac windows that resize freely.

## Decision

**Tabs.** Browse, Sources, Settings. Library, History and the rest arrive with their slices; a tab with no real screen is not
added.

**Android: Navigation Compose 2.10 with type safe routes, one `NavHost`.** Each route is a `@Serializable` class
named for where it goes (`SourceBrowseDest(sourceId)`, `SeriesDest(sourceId, mangaId)`), apart from the screen composables, which end in
`Route`. Each tab is a nested graph with its own start
destination, so the back stack is kept per tab and switching tabs uses `saveState` and `restoreState`. The shell is a
Material 3 adaptive navigation suite (`NavigationSuiteScaffold`): a bottom bar in the compact width class, a rail in medium
and expanded, chosen from `currentWindowAdaptiveInfo()`. A screen's view model is scoped to its back stack entry through
Koin, with the route arguments as parameters, so it survives rotation and folding and is recreated from the arguments after
process death. The activity handles `orientation`, `screenSize`, `smallestScreenSize`, `screenLayout` and `keyboardHidden`
itself, so folding does not recreate it.

**Apple: `TabView` on iPhone, `NavigationSplitView` on iPad and Mac.** An iPhone shows a `TabView` in every orientation,
decided by idiom: a Plus or a Max reports a regular horizontal size class in landscape and must keep its tab bar. Every iPad
and every Mac shows the split view, whatever the window's size class: at a compact width (Split View, Slide Over, a narrow
Stage Manager window) the system collapses it into a stack with a sidebar button, so the shell never swaps one view tree for
another when a window is resized. The choice is one pure function,
`AppShellStyle.style(isMac:isPhone:isRegularWidth:)`: sidebar for a Mac and for every iPad, tab bar for an iPhone only.
`isRegularWidth` does not change the result; it stays in the signature so that a `TabView` at compact iPad widths, if the
owner ever asks for it, is a change inside that one function. The split view's sidebar lists the tabs and its detail column
is that tab's `NavigationStack`. Each tab has its own typed path (`[AppRoute]` in an `@Observable` `NavigationModel`), and destinations are registered once with
`navigationDestination(for: AppRoute.self)`. Selecting the current tab again pops it to its root. The Mac window has a
minimum size and uses the same split view.

**A screen asks to navigate through its state.** A state holder carries `navRequest: NavRequest<Destination>?` with a unique
id. The view performs the destination (a `navigate` call, a path append) and sends `NavHandled(id)`, which clears it. This
needs no second flow in Swift, is plain data in tests (`assertEquals(Destination, state.navRequest?.destination)`), and a
request survives a recomposition because it stays in the state until handled. A screen never knows a route class or a
`NavigationPath`: the destination types are shared Kotlin (`SourceBrowseDestination.OpenSeries(SeriesRef)`), the mapping to
routes is the shell's.

**Leaving for another tab is a callback, not a destination.** Two actions cross tabs: "Install a source in Sources" from an
empty Browse, and "Open Settings" from the catalog hint when the gate hides everything. A screen cannot switch tabs, so on
Android they are parameters of the routes (`BrowseRoute(onOpenSources)`, `RepoCatalogRoute(onOpenSettings)`) that the shell maps
to a tab switch, and on Apple they select the tab in `NavigationModel`.

**One seam goes nowhere on purpose.** `SeriesDestination.OpenChapter(ChapterRef)` is requested by the series page and handled
by both shells as "do nothing and clear it". The reader slice routes it.

**Layout adapts to the window, not the device.** Android reads the window size class, Apple the size class and the measured
width. Breakpoints: 600 (medium, tablet sized grids and a rail) and 840 (expanded, two pane series page). Grid columns come
from one shared rule, `AdaptiveGrid.columnCount`, with a maximum tile width of 130 (phones) and 180 (from 600).

## Consequences

- The graph is written twice, a few dozen lines each, and the shared destination types keep the two in step.
- Deep links and the cross tab series route are not designed here. The series route is registered in the graph of each tab
  that can open it, which is Browse today; the Library slice registers it again in its own graph.
- A tab's stack is restored on Android by the framework and kept in memory on Apple; process death restore on Apple is not
  covered. On iPad and Mac the detail column shows one stack, so switching sidebar items keeps each tab's path but destroys
  the screen models of the tab left (a feed reloads from page 1). A `ScreenModel` store keyed by route is the fix if it
  matters; it is not built. A window resize changes nothing the shell controls: the same split view stays and the system
  collapses or expands it. At a compact width reaching another tab costs one extra tap, on the sidebar button.
- Because a request is cleared by an event, a view that dies between performing and acknowledging it can perform it twice. The
  destinations are idempotent navigations (opening the same screen on top of itself is filtered by `launchSingleTop` and a
  path check), so this costs nothing visible.
