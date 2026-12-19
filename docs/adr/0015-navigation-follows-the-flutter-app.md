# 0015. Navigation follows the Flutter app

Status: accepted. Supersedes [ADR 0012](0012-navigation.md).

## Context

ADR 0012 gave the apps three tabs (Browse, Sources, Settings), one back stack per tab, and a bar or a rail chosen by the
window's size class. It was written before the Library existed and without a decision about what the rebuilt app's navigation
should be. The owner has now decided: the navigation of the Kotlin apps follows the Flutter app. The Flutter shell
(`lib/navigation/root_shell.dart`, `shell_tabs.dart`, `app_router.dart`, `deep_link_handler.dart`, `quick_actions_service.dart`,
`lib/state/preferences/nav_layout_store.dart`, `lib/platform/macos/mac_root_shell.dart`) has five tabs, lets the reader reorder
and hide them, docks a sidebar on wide windows, keeps one navigator for every pushed screen, and has a root back guard, links
and shortcuts. Each of those is a behavior a reader of the Flutter app already depends on.

## Decision

**Five root tabs, in this order: Library, Browse, Search, History, More.** Library is where the app lands, wherever the reader
moves it. More is the Settings hub. The installed sources list, the repository catalog and the per source settings are pages
reached from More (the Flutter routes `/settings/sources`, `/settings/sources/browse-repo` and `/settings/sources/:id`), not
a tab. The Browse and Search empty states that say "Install a source" open that page.

**The layout is the reader's** (`NavLayout`, stored by `NavLayoutPreferences`). The reader reorders the tabs and hides them,
except Library and More, which are always shown. Three switches ride with it: hide the tab bar while scrolling, the floating
Continue Reading button on the Library, and Confirm Before Exiting (Android). A link or a shortcut that asks for a hidden tab
lands on Library. The sidebar has its own `SidebarPreference`: automatic, always or never.

**A tab bar holds five tabs** (`NavLayout.BAR_CAPACITY`): iOS folds a sixth into a system More list beside ours, which breaks the
bar, and past five a phone bar cannot keep its labels. So the Navigation page never adds a tab to a full bar. Turning one on asks
which shown tab it replaces (`ReplaceTab`), the two trade places in one write, and every write leaves the layout within the bar.
The shell draws `barTabs()` whatever an older layout holds. A Mac and the Windows app dock the sidebar, which has room for every
tab, and keep the plain switch.

**One rule decides the chrome in every window** (`SidebarLayout` and `ShellChrome` in `core/model`, fed the window size in dp
or points). A window with a shortest side under 600 or a width under 700, which is every phone and a narrow split screen, has
a tab bar and nothing else. A wider window docks the sidebar at 1000 and above under Automatic, from 700 under Always, and
never under Never; where it is not docked it slides over from the leading edge and the tab bar stays, except on an iPad,
where the collapsed split view has the system's sidebar button and no bar (see Consequences). A Mac window always docks it.
Android and Apple draw what the rule says and do not decide for themselves.

**Every pushed screen covers the whole shell.** The series page, a source's browse feed, categories, the Sources pages, the
Navigation page, the profile, comments and the reader are pushed over the tab bar and the sidebar, as the Flutter app's one
shared navigator does. On Android the root `NavHost` starts at the tab scaffold and every destination is a sibling of it. The
`NavHost` composes only the front destination, so the shell holder and the effect that performs its requests (a link, a
shortcut, a notification tap) are hosted above the `NavHost`, where they run whatever is in front; a request made with a pushed
screen showing pops to the tabs or pushes at once. On Apple each tab has its own `NavigationStack`, the tab bar is hidden on a
pushed screen, and a docked sidebar collapses while a screen is pushed. A tab keeps its scroll position and its state while
another is in front.

**Back is the Flutter root guard.** A pushed screen pops. With the tabs in front, back closes a slid over sidebar first, then
yields to a screen that holds it (the Library with titles selected), then, on Android with Confirm Before Exiting on, asks
"Press back again to exit" and leaves on a second press within two seconds. With the switch off it leaves the app from any
tab at once. There is no walk back to Library (`RootBackPolicy`). On Android that order is two handlers: the scaffold's, on while
the sidebar is open or the switch is on, and the Library's, on while titles are selected and the sidebar is closed, so the
selection is cleared whether or not the switch is on, and a press with the sidebar open closes only the sidebar.

**Links and shortcuts are data.** `AppLinkParser` reads every `boundless://` shape the Flutter handler accepts, and the two
web paths the site's association files list, into a sealed `AppLink`. `LinkRouter` decides what each does given the layout and
who is signed in. Two mailboxes, `AppLinkRequests` and `TabSwitchRequests`, carry a link or a shortcut from a platform entry
point to the shell holder, including one that arrives before the shell exists. Intent filters, App Links, URL types, universal
links and home screen shortcuts per tab are UI layer wiring, and a tap on the new chapters notification is the link
`boundless://library`.

**Search is a tab.** It asks every installed source at once, a few at a time and never past a paused rate lane, and groups the
answers per source (`feature/search`). The search inside one source's browse screen stays.

## Consequences

- ADR 0012 is superseded. What it decided that still holds: type safe routes named for where they go on Android, one typed
  path per tab on Apple, screens that navigate through a request in their state (`NavRequest`), the callback for a cross tab
  action, the window deciding and never the device, and the `AdaptiveGrid` rule. What changes: the tab set, the per tab graphs on
  Android (a single root graph instead), the bar versus rail choice (the sidebar rule above), the iPad rule (see below) and
  reselecting a tab, which no longer pops it, because a pushed screen hides the bar and there is nothing to pop.
- The Android adaptive navigation suite is used for the bar and the docked sidebar, and a modal drawer for the slid over one.
  The Material rail is not used: the Flutter app has none on a tablet.
- On Apple, iPad and Mac use `NavigationSplitView` and the `TabView` is for phones and narrow windows. An iPad window whose sidebar
  is not docked is the split view collapsed, so the system's sidebar button and edge swipe slide the sidebar over the page and no tab
  bar stands beside it (the Flutter app keeps its bar there), and Hide Tab Bar While Scrolling has no effect on it. Android keeps
  the bar and adds a modal drawer. Whether the collapsed iPad window should draw a bar after all is an open question for the owner.
  On a Mac the sidebar is always docked by the rule, and the reader can still hide it with the system toggle (View, Hide Sidebar):
  that is the window's own state and writes no preference.
- An iPad window under 700 pt wide, or with a shortest side under 600 pt, shows the tab bar and any other iPad window shows the
  split view, so a window resized across that line swaps one for the other and the screen models of the tab in front are rebuilt (their paths are kept). ADR 0012 refused that
  swap and kept the split view at every width, and named this exact change as the one a future decision would make. The Flutter
  shell avoids the swap with one widget tree and SwiftUI cannot. A store of screen models keyed by route is the answer if a
  device check shows the loss matters.
- Back on Android no longer leaves a non start tab for Library first. Anyone who liked that has Confirm Before Exiting.
- Two more places ask Koin for a type outside a module definition, both for the two mailboxes: the Android activity, and the
  Apple link and shortcut handlers through `Services`. ARCHITECTURE.md lists them.
- The owner listed the layout preferences, the sidebar preference, the link parser and the tab switch mailbox as shared tasks.
  The architect built and tested them, with most of the shell holder, in the baseline commit (the task list holds only
  `shell-vm` and `search-vm`), because the two shells, the Library and History tabs and the links all depend on them, and the
  pre flight native compile of the baseline is where a Kotlin/Native problem in them would show first, not a task in wave 11.
- The universal link paths are the two the website serves (`/u/NAME` and `/series/THREAD`). The Flutter handler ignores every
  web link, so these two are new behavior and their screens (public profile, comment thread) are later slices; until then the
  shell shows the More tab for a profile and drops a thread.
