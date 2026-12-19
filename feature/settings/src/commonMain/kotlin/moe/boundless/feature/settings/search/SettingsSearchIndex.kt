package moe.boundless.feature.settings.search

import moe.boundless.feature.settings.ReadingTab
import moe.boundless.feature.settings.SettingsDestination

/** Which app a setting exists in, for a row that one platform has and the other does not. */
public enum class SettingsPlatform {
    Android,
    Apple,
}

/**
 * Every setting the search can find, written against the rows of the pages themselves. Hand kept: a page that gains or renames a row
 * changes its entry here, and the Android string test fails for a label that no page shows, so an entry cannot go stale unseen.
 * Left out on purpose: rows that open a link outside the app (Contact Support, Join Community, the policies), the version row, the
 * settings of one installed source (their page needs that source's id), and the creator's Comment Moderation.
 */
public object SettingsSearchIndex {
    /** Every entry, in the order results come when two match alike. */
    public val entries: List<SettingsSearchEntry> by lazy { build() }

    /** The entries that exist on [platform]. */
    public fun forPlatform(platform: SettingsPlatform): List<SettingsSearchEntry> =
        entries.filter {
            it.onlyOn == null ||
                it.onlyOn == platform
        }

    private fun build(): List<SettingsSearchEntry> =
        buildList {
            account()
            appearance()
            library()
            reading()
            privacyAndContent()
            sources()
            support()
        }

    private fun MutableList<SettingsSearchEntry>.page(
        section: String,
        destination: SettingsDestination,
        rows: PageRows.() -> Unit,
    ) = PageRows(this, section, destination).rows()

    private fun MutableList<SettingsSearchEntry>.account() {
        add(
            SettingsSearchEntry(
                "Account Sync",
                "Account",
                SettingsDestination.AccountSync,
                "Sign in to your boundless.moe account",
                "profile login",
            ),
        )
        page("Account Sync", SettingsDestination.AccountSync) {
            row("Sign in", "Sync, comments and your profile.", "log in login profile rank shelf")
            row("Create an account", "One account for sync, comments and your profile.", "register sign up")
            row("Edit profile", "Display name and bio.", "username display name bio")
            row("Unrestricted Content", "Unlocked by redeeming a code from the Discord bot.", "redeem code adult")
            row("Discord", "Link or unlink your Discord account.", "roles rank")
            row("Email me about new releases", aliases = "release emails notifications")
            row("Email me news and offers", aliases = "news events marketing newsletter")
            row("Library Sync", "Syncs your saved titles to the cloud.", "cloud")
            row("Push", "Add this device's library to the cloud.")
            row("Push (Replace Cloud)", "Overwrite the cloud with this device.")
            row("Pull (Merge)", "Add what the cloud has that this device is missing.")
            row("Pull (Replace This Device)", "Overwrite this device with the cloud.")
            row("Sign out", aliases = "log out erase")
            row("Delete account", "Permanently deletes your account.")
        }
    }

    private fun MutableList<SettingsSearchEntry>.appearance() {
        add(SettingsSearchEntry("Appearance", "Appearance", SettingsDestination.Appearance, "Accent color, display, theme and font"))
        page("Appearance", SettingsDestination.Appearance) {
            row("Accent Color", aliases = "theme color")
            row("Display", "System, Light, Dark or AMOLED.", "dark mode light mode amoled black theme")
            row("UI Theme", "Normal or Liquid Glass.", "glass liquid flat")
            row("Reduce Visual Effects", aliases = "motion animations battery")
            row("Interface Text Size", aliases = "font size larger smaller")
            row("Interface Font")
            row("Launch Animation")
            row("Loading Indicator Weight")
            row("Loading Indicator Style", aliases = "wavy spinner progress")
            row("Wallpaper", aliases = "background backdrop")
            row("App Icon", aliases = "launcher icon")
            row("Frame rate", "What each screen draws at.", "refresh rate hz fps battery 120 60")
            row("Browse Layout", "List or Top Bar.")
            row("Open Browse On", "All Sources or the list of sources.", "merged catalogue start default")
            row("All Sources in Browse", "One page that merges every source.", "merged catalogue combined duplicates")
        }
    }

    private fun MutableList<SettingsSearchEntry>.library() {
        add(
            SettingsSearchEntry(
                "Navigation",
                "Library",
                SettingsDestination.Navigation,
                "Tabs, the sidebar and the Continue Reading button",
            ),
        )
        page("Navigation", SettingsDestination.Navigation) {
            row("Tabs", "Reorder, hide or show the tabs.", "bottom bar reorder")
            row("Restore Default Tabs")
            row("Tab Bar")
            row("Hide Tab Bar While Scrolling")
            row("Continue Reading Button")
            row("Confirm Before Exiting", "Press back twice to leave the app.", "back twice exit", only = SettingsPlatform.Android)
            row("Sidebar", "Dock it beside the page in a wide window.", "tablet wide")
        }

        add(
            SettingsSearchEntry(
                "Library Updates",
                "Library",
                SettingsDestination.LibraryUpdates,
                "Check for new chapters and choose how to be told",
            ),
        )
        page("Library Updates", SettingsDestination.LibraryUpdates) {
            row("Update All", "Check every title right now.", "refresh check now")
            row("Auto-check for updates", aliases = "automatic background")
            row("Check every", "How often an automatic check may run.", "interval hours")
            row("Notify on new chapters", aliases = "notifications")
            row("One notification per title", aliases = "grouped summary banner")
            row("Skip completed titles")
            row("Skip unread titles")
            row("Categories to check", "Applies to background checks only.", "shelves")
            row("Wi-Fi only", aliases = "mobile data cellular")
            row("Unmetered only", aliases = "metered mobile data")
            row("Smart skip", "Titles not due a chapter are skipped.")
            row("Hide notification content", aliases = "private lock screen generic")
            row("Last check", "When the last update check ran and what it found.")
        }
        add(
            SettingsSearchEntry(
                "Recent Updates",
                "Library",
                SettingsDestination.RecentUpdates,
                "The titles that gained chapters, newest first",
            ),
        )

        add(
            SettingsSearchEntry(
                "Upcoming Releases",
                "Library",
                SettingsDestination.Upcoming,
                "When the next chapters are due, and what to leave out",
            ),
        )
        page("Upcoming Releases", SettingsDestination.UpcomingSettings) {
            row("What to predict")
            row("Look ahead", "Titles expected within a number of days.", "horizon days")
            row("Prediction quality", "Any, Steady or Clockwork.")
            row("Show late titles")
            row("Show stalled and hiatus titles")
            row("Only titles I have started")
            row("Backlog limit", "Leave out titles with a lot unread.")
            row("Pinned titles only")
            row("Shelves", "Leave titles on a shelf out of Upcoming.", "categories")
            row("Sources", "Leave a source's titles out of Upcoming.")
            row("Hidden titles", "Titles you stopped predicting.")
            row("Reset to defaults")
        }

        add(SettingsSearchEntry("Statistics", "Library", SettingsDestination.Statistics, "Time read, streaks and habits"))
        page("Statistics", SettingsDestination.Statistics) {
            row("Time read", aliases = "hours minutes")
            row("Day streak")
            row("Longest streak")
            row("Chapters read")
            row("Habits", aliases = "busiest day")
            row("Comics and novels")
            row("Most read")
        }

        add(SettingsSearchEntry("Downloads", "Library", SettingsDestination.Downloads, "Offline chapters, queue and storage"))
        page("Downloads", SettingsDestination.Downloads) {
            row("Total Storage", "What your downloads take on this device.", "space size")
            row("Download Over Cellular", "Allow, ask first or wait for Wi-Fi.", "mobile data")
            row("Wi-Fi Only for Auto-Downloads")
            row("Concurrent Series", "Titles downloading at once.")
            row("Auto-Download New Chapters")
            row("Auto-Download Scope", "Whole library or downloaded titles.")
            row("Download Ahead", "Next chapters download while you read.")
            row("Download Threads", "Pages downloaded in parallel.")
            row("Request Delay", "Gap between page requests to a source.")
            row("Retry Count", "Attempts for a failed page download.")
            row("Retry Delay", "Wait before retrying a failed page.")
            row(
                "Retry Failed Downloads Automatically",
                "Failed downloads are tried again after 1 minute, then longer.",
                "auto retry again failed error",
            )
            row("Attempts", "How many times a failed download is tried again.", "automatic retries tries")
            row("Delay Between Chapters", "Pause between chapter downloads.")
            row("Verify Downloads", "Checks every chapter still has all its pages.")
            row("Clean Up Orphaned Files", aliases = "leftover storage")
            row("Download All Missing")
            row("Delete All Downloads")
        }
        page("Download Queue", SettingsDestination.DownloadQueue) {
            row("Download Queue", "Chapters waiting and downloading.")
            row("Pause All")
            row("Resume All")
            row("Download on Mobile Data This Session", aliases = "cellular")
        }

        add(
            SettingsSearchEntry(
                "Local Files",
                "Library",
                SettingsDestination.LocalFiles,
                "Read comics and books you bring as files",
                "import cbz epub mobi pdf txt own files",
            ),
        )
        page("Local Files", SettingsDestination.LocalFiles) {
            row("Import Files", "CBZ, EPUB, MOBI, PDF, text or pictures.", "add pick comic book novel")
            row("Import Folder", "A folder of pictures, archives or books.", "add pick directory comic book novel")
            row("Imported titles", "Rename or delete what you imported.")
            row("Storage", "What the imported files take on this device.", "space size")
        }

        add(
            SettingsSearchEntry(
                "Servers",
                "Library",
                SettingsDestination.Servers,
                "Read from a server you host, such as Komga",
                "komga self hosted api key login address library remote",
            ),
        )
        page("Servers", SettingsDestination.Servers) {
            row("Add Server", "Address, API key or username and password.", "komga connect login")
            row("Sync Reading Progress", "Keep your place in step with the server.", "komga progress")
            row("Remove", "Forget a server on this device.", "delete")
        }

        add(
            SettingsSearchEntry(
                "Storage",
                "Library",
                SettingsDestination.Storage,
                "What the app keeps on this device and the Reading Cache limit",
                "reading cache clear cache space disk size limit",
            ),
        )
        page("Storage", SettingsDestination.Storage) {
            row("Reading Cache", "How much disk the pictures you read may keep.", "limit 100 mb 500 mb 1 gb 3 gb 10 gb unrestricted")
            row(
                "Build Whole Catalogue",
                "Reads every page of your sources' lists while the app is open, so All Sources holds more.",
                "all sources merged catalogue crawl background pages titles",
            )
            row("Clear Reading Cache", "Pictures are fetched again when you read them.", "empty delete cache")
            row(
                "Clear Merged Catalogue",
                "The titles All Sources has seen. It fills again as you browse.",
                "all sources catalog empty delete",
            )
            row("Storage Breakdown", "What the app keeps by kind.", "downloads imported size space")
        }

        add(
            SettingsSearchEntry(
                "Library Cards",
                "Appearance",
                SettingsDestination.LibraryCards,
                "How Library titles are laid out and what a card says about progress",
                "grid list compact detailed density progress readout style",
            ),
        )
        page("Library Cards", SettingsDestination.LibraryCards) {
            row("Display", "Grid, List, Compact Grid or Detailed List.", "layout mode")
            row("Grid Density", "How large the covers of the grid are.", "compact medium large size")
            row("Progress Readout", "What a card says about reading progress.", "percent chapters read left")
            row("Progress Style", "A bar along the foot of the cover, or a round badge.", "bottom bar circular badge")
            row("Style", "How the Continue Reading row looks, or turn it off.", "continue reading rail row shelf covers compact cards off")
            row("Upscale Covers", "Sharpens low-resolution cover art in the background.", "ai upscaling sharper covers quality real-esrgan")
            row(
                "Open Downloaded When Offline",
                "Start the Library on Downloaded when you have no connection.",
                "offline downloaded start library no network",
            )
            row(
                "Warn About Duplicates When Adding",
                "Ask before saving a title you already have from another source.",
                "duplicate linked source merge",
            )
        }

        add(
            SettingsSearchEntry(
                "Card Badges",
                "Appearance",
                SettingsDestination.CardBadges,
                "Which badges a cover carries and which corner each one sits in",
                "badge corner chip overlay",
            ),
        )
        page("Card Badges", SettingsDestination.CardBadges) {
            row("Content Rating", "A badge for titles with a rating.", "mature restricted")
            row("Reading Status", "Ongoing, Completed and the rest.", "status badge")
            row("New Chapters", "How many chapters arrived since you last looked.", "new count")
            row("Unread Count", "Chapters you have not finished.", "unread")
            row("Downloaded Count", "Chapters saved on this device.", "offline")
            row("Tracker Score", "The score from your tracker, when a title has one.", "rating anilist mal")
            row("Source Name", "The name of the source a Library title comes from.", "extension")
            row("In Library on Browse and Search", "Marks Browse and Search covers you already saved.", "saved")
            row("Corners", "Which corner each badge sits in.", "top left top right bottom left bottom right position")
            row("Reset Corners", "Puts every badge back in its default corner.", "default")
            row(
                "Show Extra Info on Cards",
                "A line under each Library title with its status, chapter count and tracker score.",
                "text caption",
            )
        }

        add(
            SettingsSearchEntry(
                "Network",
                "Network",
                SettingsDestination.Network,
                "Test the connection and sync only on Wi-Fi",
                "internet wifi mobile data cellular sync offline",
            ),
        )
        page("Network", SettingsDestination.Network) {
            row("Test Connection", "Checks that the app can reach the internet.", "ping latency reachable")
            row("Sync Only on Wi-Fi", "Pause Account Sync on mobile data.", "cellular metered data saver")
            row("Treat This Device as Online", "For when Inkstone wrongly thinks you are offline.", "offline connectivity internet")
            row("Review Security Checks", "See which sites are verified and which need you.", "cloudflare captcha verify browser human")
            row(
                "Open the Browser for Me",
                "Open a check by itself while you are looking at a source that needs it.",
                "cloudflare captcha automatic",
            )
            row(
                "Keep Sites Verified",
                "Quietly renew checks for sites you used recently, while the app is open.",
                "cloudflare renew refresh",
            )
            row(
                "Reset Security Check Memory",
                "Forget which sites need you or could not be verified, so each is tried again.",
                "cloudflare forget retry",
            )
        }

        add(
            SettingsSearchEntry(
                "Live Translation",
                "Reading",
                SettingsDestination.Translation,
                "Translate comic pages and novel chapters on this device",
                "translate translation language ocr",
            ),
        )
        page("Live Translation", SettingsDestination.Translation) {
            row("Translate Into", "The language comic pages and novels are translated into.", "target phone language")
            row("Page Language", "Read comic pages as a language, or detect it automatically.", "source ocr script")
            row("Novel Language", "Read novels as a language, or detect it automatically.", "source")
            row("Show Translation As", "Translated novels, or bilingual with the original above.", "bilingual parallel")
            row("Language Packs", "Download or remove the languages kept on this device.", "download offline model")
            row("Download on Wi-Fi Only", "Each pack is about 30 MB, downloaded once.", "cellular mobile data")
            row("Clear Saved Translations", "Free the space used by translated pages and chapters.", "cache storage")
        }

        add(
            SettingsSearchEntry(
                "Text Replacement",
                "Reading",
                SettingsDestination.TextReplace,
                "Find and replace words in novel text with rules",
                "find replace words novels regex remove ads fix names exceptions",
            ),
        )
        page("Text Replacement", SettingsDestination.TextReplace) {
            row("Add Rule", "Remove ad lines or fix words in novel text with rules.", "find and replace in novels pattern regex")
            row("Export Rules", "Share your rules as a file.", "export text replacement rules backup")
            row("Import Rules", "Add the rules of a rules file.", "import text replacement rules")
            row(
                "Apply Replacement Rules",
                "In the reader settings sheet, per title, with a switch for each rule.",
                "exception exceptions title off",
            )
        }

        add(
            SettingsSearchEntry(
                "Series Page",
                "Appearance",
                SettingsDestination.SeriesPage,
                "The synopsis, the chapter list and which page a title opens on",
                "series title info synopsis chapters opening",
            ),
        )
        page("Series Page", SettingsDestination.SeriesPage) {
            row("Expand Synopsis by Default", "Show the whole synopsis when a series opens.", "description summary")
            row("Open Series On", "Info, Read or the page you left last.", "default page tab")
        }

        add(
            SettingsSearchEntry(
                "Notifications",
                "Notifications",
                SettingsDestination.Notifications,
                "Reading reminders and push notifications",
                "push alerts reminder streak weekly goal",
            ),
        )
        page("Notifications", SettingsDestination.Notifications) {
            row("Notification Settings", "Allow or turn off notifications for Inkstone in the system.", "permission allow")
            row("Push Notifications", "Notify you about things that happen to your account.", "replies comments")
            row("Don't Lose Your Streak", "An evening reminder if you haven't read yet that day.", "streak reminder evening daily")
            row("Remind Me If Behind", "An evening reminder if this week's pace has fallen behind.", "weekly goal reminder behind pace")
            row("Chapters Per Week", "The weekly target the reminder reads against.", "weekly goal target")
        }

        add(
            SettingsSearchEntry(
                "Tracking",
                "Library",
                SettingsDestination.Tracking,
                "Sync progress and scores with AniList, MyAnimeList and more",
            ),
        )
        page("Tracking", SettingsDestination.Tracking) {
            for (name in listOf("AniList", "MyAnimeList", "Kitsu", "MangaUpdates", "MangaBaka", "Shikimori", "Bangumi", "Hardcover")) {
                row(name, "Track reading progress and sync your list.", "tracker connect sign in mal")
            }
        }

        add(
            SettingsSearchEntry(
                "Backup and Restore",
                "Library",
                SettingsDestination.Backup,
                "Export, import and automatic backups",
                "backup",
            ),
        )
        page("Backup and Restore", SettingsDestination.Backup) {
            row("Export Backup", "Everything, or only what you choose.", "save file")
            row("Import Backup", "Boundless, Mihon or Paperback.", "restore mihon tachibk tachiyomi paperback pas4")
            row("Back Up Now", "Writes a snapshot to this device.")
            row("Automatic Backups")
            row("Auto Backup", "Writes a snapshot on its own when one is due.")
            row("Back Up Every", "How often an automatic backup is written.")
            row("Backups Kept", "How many automatic backups to keep.")
            row("Last Backup")
            row("Safety Snapshot Before Restore", "Writes a snapshot before every restore.")
            row("Snapshot History", "Tap a snapshot to restore it.")
        }
    }

    private fun MutableList<SettingsSearchEntry>.reading() {
        add(
            SettingsSearchEntry(
                "Reading Settings",
                "Reading",
                SettingsDestination.ReadingSettings(ReadingTab.Comics),
                "How comics and novels read",
                "reader",
            ),
        )
        reading(ReadingTab.General, "Chapters", "Chapter Order")
        reading(ReadingTab.General, "Chapters", "Skip Filtered Chapters")
        reading(ReadingTab.General, "Chapters", "Skip Duplicated Chapters")
        reading(ReadingTab.General, "Chapters", "Skip Sub-Chapters")
        reading(
            ReadingTab.General,
            "Chapter Navigation",
            "Chapter Navigation",
            aliases = "chapter transition buttons pull auto advance infinite scroll",
        )
        reading(ReadingTab.General, "Chapter Navigation", "Preload Next Chapter")
        reading(ReadingTab.Comics, "Display", "Show Content in Cutout", aliases = "notch display cutout", only = SettingsPlatform.Android)
        reading(ReadingTab.Comics, "Display", "Progress Bar Label")
        reading(ReadingTab.Comics, "Display", "Show Information Bar")
        reading(ReadingTab.Comics, "Display", "Show Progress")
        reading(ReadingTab.Comics, "Display", "Show Clock")
        reading(ReadingTab.Comics, "Display", "Show Battery")
        reading(ReadingTab.Comics, "Display", "Information Bar Layout")
        reading(ReadingTab.Comics, "Display", "Transparent Bar")
        reading(ReadingTab.Comics, "Controls", "Use Custom Tap Grid")
        reading(ReadingTab.Comics, "Controls", "Customize Tap Grid")
        reading(ReadingTab.Comics, "Controls", "Arrow Keys Follow Reading Direction")
        reading(
            ReadingTab.Comics,
            "Controls",
            "Volume Key Scroll Distance",
            aliases = "hardware buttons scroll",
            only = SettingsPlatform.Android,
        )
        reading(ReadingTab.Comics, "Loading and Storage", "Cache Ahead", aliases = "preload pages")
        reading(ReadingTab.Comics, "Loading and Storage", "Sharper Pages", aliases = "upscale quality")
        reading(ReadingTab.Comics, "Loading and Storage", "Upscale Webtoon Pages", aliases = "ai upscaling sharper real-esrgan long strip")
        reading(ReadingTab.General, "E-Ink", "Flash Duration")
        reading(
            ReadingTab.Comics,
            "Reading Mode",
            "Reading Mode",
            aliases = "paged long strip webtoon left to right right to left vertical",
        )
        reading(ReadingTab.Comics, "Reading Mode", "Double Tap Animation Speed")
        reading(ReadingTab.Comics, "Reading Mode", "Auto-Detect Webtoon Chapters")
        reading(ReadingTab.Comics, "Color Filter", "Brightness")
        reading(ReadingTab.Comics, "Color Filter", "Contrast")
        reading(ReadingTab.Comics, "Color Filter", "Saturation")
        reading(ReadingTab.Comics, "Color Filter", "Tint Blend Mode")
        reading(ReadingTab.Comics, "Color Filter", "Grayscale")
        reading(ReadingTab.Comics, "Color Filter", "Invert")
        reading(ReadingTab.Comics, "Color Filter", "Paper Effect")
        reading(ReadingTab.Comics, "Background", "Reader Background", aliases = "black white dim page color")
        reading(ReadingTab.Comics, "Background", "Page Spacing", aliases = "gap gutter")
        reading(ReadingTab.Comics, "Reading Behavior", "Always Show Chapter Transition")
        reading(ReadingTab.General, "Reading Behavior", "Show Chapter Title Card", aliases = "now reading banner chapter popup")
        reading(ReadingTab.General, "Chapter Navigation", "Pull Sensitivity", aliases = "pull to change chapter")
        reading(ReadingTab.General, "Chapter Navigation", "Haptic Feedback", aliases = "pull tick vibration")
        reading(ReadingTab.General, "Reading Behavior", "Auto-Scroll Speed", aliases = "hands free autoscroll")
        reading(ReadingTab.Comics, "Reading Behavior", "Pause When Controls Are Visible")
        reading(ReadingTab.Comics, "Reading Behavior", "Auto Page Turn", aliases = "slideshow timer")
        reading(ReadingTab.General, "Reading Behavior", "Menu Hide Sensitivity")
        reading(ReadingTab.Comics, "Paged", "Split Double Pages", aliases = "wide spread two pages halves")
        reading(ReadingTab.Comics, "Paged", "Dual Page Spread", aliases = "two pages side by side landscape book")
        reading(
            ReadingTab.Comics,
            "Paged",
            "Pair Pages on Unfolded Foldables",
            aliases = "fold hinge dual",
            only = SettingsPlatform.Android,
        )
        reading(ReadingTab.Comics, "Paged", "Separate First Page", aliases = "cover alone")
        reading(ReadingTab.Comics, "Paged", "Smooth Mouse Wheel Scrolling", aliases = "wheel glide strip", only = SettingsPlatform.Android)
        reading(ReadingTab.Comics, "Paged", "Scale Type")
        reading(ReadingTab.Comics, "Paged", "Zoom Start Position")
        reading(ReadingTab.Comics, "Paged", "Crop in Paged Modes", aliases = "crop borders trim margins white edges")
        reading(ReadingTab.Comics, "Paged", "Crop in Long Strip", aliases = "crop borders trim margins webtoon")
        reading(ReadingTab.Comics, "Paged", "Auto-Detect Crop Amount", aliases = "crop borders")
        reading(ReadingTab.Comics, "Paged", "Crop Amount", aliases = "crop borders")
        reading(ReadingTab.Comics, "Paged", "Zoom Into Wide Pages in Paged Modes", aliases = "automatically zoom wide double pages spreads")
        reading(ReadingTab.Comics, "Paged", "Pan Wide Images in Paged Modes", aliases = "pan scroll wide")
        reading(ReadingTab.Comics, "Paged", "Rotate Wide Pages in Paged Modes", aliases = "rotate to fit wide landscape")
        reading(ReadingTab.Comics, "Paged", "Zoom Into Wide Pages in Long Strip", aliases = "automatically zoom wide")
        reading(ReadingTab.Comics, "Paged", "Pan Wide Images in Long Strip", aliases = "pan scroll wide")
        reading(ReadingTab.Comics, "Paged", "Rotate Wide Pages in Long Strip", aliases = "rotate to fit wide landscape")
        reading(ReadingTab.Comics, "Paged", "Long Strip Side Padding")
        reading(ReadingTab.Comics, "Paged", "End of Chapter Alignment")
        reading(ReadingTab.Comics, "Paged", "Allow Pinch Zoom")
        reading(ReadingTab.Comics, "Navigation", "Post-Scroll Tap Cooldown")
        reading(ReadingTab.Comics, "Navigation", "Double Tap to Zoom")
        reading(ReadingTab.Comics, "Navigation", "Disable Zooming Out")
        reading(ReadingTab.Comics, "Navigation", "Bottom Bar Center Slot")
        reading(ReadingTab.Comics, "Navigation", "Show Zoom Buttons")
        reading(ReadingTab.Comics, "Actions", "Floating Buttons")
        reading(ReadingTab.Comics, "Actions", "Show Button Labels")
        reading(
            ReadingTab.Novels,
            "Reading Mode",
            "Reading Mode",
            aliases = "paged long strip webtoon left to right right to left vertical",
        )
        reading(ReadingTab.Novels, "Reading Mode", "Show Reading Status")
        reading(ReadingTab.Novels, "Typography", "Font", aliases = "typeface novels")
        reading(ReadingTab.Novels, "Typography", "Font Size", aliases = "text size novels")
        reading(ReadingTab.Novels, "Typography", "Line Spacing")
        reading(ReadingTab.Novels, "Typography", "Paragraph Spacing")
        reading(ReadingTab.Novels, "Typography", "Margins")
        reading(ReadingTab.Novels, "Typography", "Vertical Margins")
        reading(ReadingTab.Novels, "Typography", "Justify Text", aliases = "align")
        reading(ReadingTab.Novels, "Typography", "First-Line Indent")
        reading(ReadingTab.Novels, "Background", "Page Background")
        reading(ReadingTab.Novels, "Background", "Use a Dark Page in Dark Mode")
        reading(ReadingTab.Novels, "Input and Chapters", "Customize Tap Grid")
        reading(ReadingTab.Novels, "Input and Chapters", "Auto-Scroll Speed", aliases = "hands free autoscroll")
        reading(ReadingTab.Novels, "E-Ink", "Flash Duration")
        reading(ReadingTab.Novels, "Actions", "Highlight Color")
        reading(ReadingTab.Novels, "Actions", "Highlight Style")
        reading(ReadingTab.Novels, "Actions", "Reset Novel Reader Settings")
        reading(ReadingTab.General, "Chapter Navigation", "Skip Chapters Marked Read")
        reading(ReadingTab.General, "Display", "Default Rotation", aliases = "orientation portrait landscape lock")
        reading(ReadingTab.General, "Display", "Full Screen", aliases = "immersive hide status bar")
        reading(ReadingTab.General, "Display", "Keep Screen On", aliases = "wake lock sleep timeout")
        reading(ReadingTab.General, "Display", "Show Page Number", aliases = "page indicator")
        reading(ReadingTab.General, "Page Turning", "Animate Page Transitions")
        reading(ReadingTab.General, "Controls", "Tap Zones", aliases = "tap layout kindle edges l shaped")
        reading(ReadingTab.General, "Controls", "Invert Tap Zones")
        reading(ReadingTab.General, "Controls", "Invert Key Direction")
        reading(ReadingTab.General, "Controls", "Volume Keys", aliases = "hardware buttons page turn", only = SettingsPlatform.Android)
        reading(ReadingTab.General, "Controls", "Tap to Pause Instead of Hold")
        reading(ReadingTab.General, "Controls", "Show Actions on Long Tap")
        reading(ReadingTab.General, "Loading and Storage", "Auto-Delete Read Chapters")
        reading(ReadingTab.General, "Loading and Storage", "Preload Ahead", aliases = "preload wifi")
        reading(ReadingTab.General, "E-Ink", "E-Ink Mode")
        reading(ReadingTab.General, "E-Ink", "Flash on Page Change")
        reading(ReadingTab.General, "E-Ink", "Refresh Every N Pages")
        reading(ReadingTab.General, "E-Ink", "Refresh Color")
        reading(ReadingTab.General, "Color Filter", "Enable Dimmer", aliases = "dim night screen filter")
        reading(ReadingTab.General, "Color Filter", "Dimmer Opacity")
        reading(ReadingTab.General, "Color Filter", "Dimmer Color")
    }

    private fun MutableList<SettingsSearchEntry>.reading(
        tab: ReadingTab,
        group: String,
        label: String,
        aliases: String = "",
        only: SettingsPlatform? = null,
    ) {
        add(SettingsSearchEntry(label, "Reading Settings", SettingsDestination.ReadingSettings(tab), "${tab.name} · $group", aliases, only))
    }

    private fun MutableList<SettingsSearchEntry>.privacyAndContent() {
        add(SettingsSearchEntry("Content", "Content & Family", SettingsDestination.Content, "How covers are shown by rating"))
        page("Content", SettingsDestination.Content) {
            row("Unknown", "How titles without a rating are shown.", "unrated show blur hide")
            row("Mature", "How mature titles are shown.", "adult nsfw show blur hide")
            row("Restricted", "How restricted titles are shown.", "adult nsfw show blur hide")
            row("Show restricted sources in repositories", "Lists restricted sources in a repository's catalog.", "adult")
        }
        add(
            SettingsSearchEntry(
                "Parental Controls",
                "Content & Family",
                SettingsDestination.ParentalControls,
                "Reading hours and a genre blocklist behind a PIN",
                "kids children",
            ),
        )
        page("Parental Controls", SettingsDestination.ParentalControls) {
            row("Reading Hours", "Restrict when Browse, Search and reading are allowed.", "schedule time")
            row("Blocked Genres", "Keywords that hide titles.", "keywords blocklist")
            row("Change PIN")
            row("Disable Parental Controls")
            row("Reset Parental Controls")
            row("Set Up Parental Controls")
        }
        add(
            SettingsSearchEntry(
                "App Lock",
                "Privacy",
                SettingsDestination.AppLock,
                "Ask for a biometric or PIN before Inkstone opens",
                "pin passcode biometric fingerprint face",
            ),
        )
        page("App Lock", SettingsDestination.AppLock) {
            row("Change PIN")
            row("Lock After", "How long you can be away before it asks again.", "grace delay")
            row("Hide in App Switcher", "Covers the app in the recent apps view.", "recent apps thumbnail")
            row(
                "Screenshots",
                "Allow them, block them for mature and incognito, or always.",
                "screen recording secure",
                only = SettingsPlatform.Android,
            )
        }
        add(
            SettingsSearchEntry(
                "Source Safety",
                "Privacy",
                SettingsDestination.SourceSafety,
                "Hide mature titles from outward surfaces and the Library, and set incognito",
            ),
        )
        page("Source Safety", SettingsDestination.SourceSafety) {
            row("Update Notifications", "Hide mature titles in notifications.")
            row("History and Continue", "Hide mature titles in History and Continue Reading.")
            row("Updates Feed", "Hide mature titles in the Updates feed.")
            row("Hide from Library", aliases = "mature unrestricted")
            row("Hide Mature Titles")
            row("Hide Unrestricted Titles")
            row("Hide Sources", "Choose sources whose titles stay out of sight.")
            row("Incognito Mode", "Pauses history for this session.", "private")
            row("Keep Incognito On at Launch")
            row("Incognito for Mature or Unrestricted Titles", "Never, Ask or Always.")
            row("Pause Tracker and Cloud Progress", "While incognito is on.")
        }
        add(
            SettingsSearchEntry(
                "Permissions",
                "Privacy",
                SettingsDestination.Permissions,
                "What Inkstone is allowed to do on this device",
                "allow access system settings check notifications battery camera photos storage",
            ),
        )
        page("Permissions", SettingsDestination.Permissions) {
            row("Notifications", "New chapter alerts and reading reminders.", "permission allow alerts")
            row(
                "Live Updates",
                "Download progress on the lock screen and in the status bar.",
                "live notifications android 16 promoted",
                only = SettingsPlatform.Android,
            )
            row(
                "Live Activities",
                "Download progress on the lock screen and in the Dynamic Island.",
                "live notifications dynamic island",
                only = SettingsPlatform.Apple,
            )
            row(
                "Background Running",
                "Update checks and downloads while the app is closed.",
                "battery optimization doze power saving restricted unrestricted",
                only = SettingsPlatform.Android,
            )
            row(
                "Install Updates",
                "Let Inkstone install a new version itself.",
                "update apk unknown apps sources install",
                only = SettingsPlatform.Android,
            )
            row(
                "Background App Refresh",
                "Update checks while the app is closed.",
                "background battery low power",
                only = SettingsPlatform.Apple,
            )
            row("Mobile Data", "Downloads and updates away from Wi-Fi.", "cellular data roaming", only = SettingsPlatform.Apple)
            row("Download Location", "The folder you chose for saved chapters.", "downloads folder storage files sd card choose again")
            row("iCloud", "Sign in to use iCloud Sync and backups.", "icloud drive sync backup account", only = SettingsPlatform.Apple)
            row(
                "Fingerprint or Face Unlock",
                "Open App Lock without the PIN.",
                "biometric biometrics unlock enroll",
                only = SettingsPlatform.Android,
            )
            row("Face ID or Touch ID", "Open App Lock without the PIN.", "biometric biometrics unlock", only = SettingsPlatform.Apple)
            row("Photos", "Save a page to your photos.", "save image photo library", only = SettingsPlatform.Apple)
            row("Camera", "Take a photo to use as a cover.", "photo cover", only = SettingsPlatform.Apple)
        }
    }

    private fun MutableList<SettingsSearchEntry>.sources() {
        add(SettingsSearchEntry("Sources", "Extensions", SettingsDestination.Sources, "Installed sources and repositories", "extensions"))
        page("Sources", SettingsDestination.Sources) {
            row("Installed sources", aliases = "extensions pin move remove update")
            row("Repositories", "Add a repository and install sources from it.", "repo catalog add install")
            row("Check for updates", "Look for newer versions of your sources.")
        }
        add(SettingsSearchEntry("Source Preferences", "Extensions", SettingsDestination.SourcePreferences, "Updates and saved logins"))
        page("Source Preferences", SettingsDestination.SourcePreferences) {
            row("Update sources on launch", aliases = "automatic extensions")
            row("Clear saved logins and browser data", "Every source forgets its login and solved checks.", "cookies cloudflare")
        }
    }

    private fun MutableList<SettingsSearchEntry>.support() {
        add(
            SettingsSearchEntry(
                "Error Log",
                "Support",
                SettingsDestination.ErrorLog,
                "Problems the app ran into, to share with support",
                "crash report bug logs",
            ),
        )
    }

    // The rows of one page, so a page names its section and destination once.
    private class PageRows(
        private val out: MutableList<SettingsSearchEntry>,
        private val section: String,
        private val destination: SettingsDestination,
    ) {
        fun row(
            label: String,
            subtitle: String? = null,
            aliases: String = "",
            only: SettingsPlatform? = null,
        ) {
            out.add(SettingsSearchEntry(label, section, destination, subtitle, aliases, only))
        }
    }
}
