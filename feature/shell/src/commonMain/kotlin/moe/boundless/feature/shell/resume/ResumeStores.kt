package moe.boundless.feature.shell.resume

import moe.boundless.core.preferences.LibraryContentPreferences
import moe.boundless.data.content.ContentAccess
import moe.boundless.data.library.IncognitoSession
import moe.boundless.data.library.LibraryPages
import moe.boundless.data.library.ReadMarks
import moe.boundless.data.library.ReadingHistory
import moe.boundless.data.sources.runtime.SourceRuntime
import moe.boundless.data.sources.state.InstalledSourceRepository

/** The contracts that continuing to read reads, bundled so the holder's constructor stays short. */
internal class ResumeStores(
    val history: ReadingHistory,
    val readMarks: ReadMarks,
    val pages: LibraryPages,
    val content: ContentAccess,
    val libraryContent: LibraryContentPreferences,
    val installed: InstalledSourceRepository,
    val runtime: SourceRuntime,
    val incognito: IncognitoSession,
)
