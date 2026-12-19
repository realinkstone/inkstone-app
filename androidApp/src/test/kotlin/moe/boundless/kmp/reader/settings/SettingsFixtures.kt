package moe.boundless.kmp.reader.settings

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.reader.ChapterNavigationMode
import moe.boundless.core.model.reader.ChapterNavigationSettings
import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.ComicReadingMode
import moe.boundless.core.model.reader.DualPageSpread
import moe.boundless.core.model.reader.NovelReaderSettings
import moe.boundless.core.model.reader.NovelReadingMode
import moe.boundless.core.model.reader.PerformanceTier
import moe.boundless.core.model.reader.ReaderSettings
import moe.boundless.core.model.reader.SpineStyle
import moe.boundless.core.model.reader.TitleColorFilter
import moe.boundless.core.preferences.SourceSafetyPreferences
import moe.boundless.core.preferences.reader.ReaderPreferences
import moe.boundless.data.library.IncognitoSession
import moe.boundless.data.library.MemoryOpenReaderSafety
import moe.boundless.data.library.OpenReaderSafety
import moe.boundless.data.sources.state.InstalledSourceRepository
import moe.boundless.data.testing.FakeIncognitoSession
import moe.boundless.data.testing.FakeInstalledSourceRepository
import moe.boundless.data.testing.FakeReaderPreferences
import moe.boundless.data.testing.FakeSourceSafetyPreferences
import moe.boundless.feature.reader.platform.ReaderDevice
import moe.boundless.feature.reader.readerFeatureModule
import moe.boundless.feature.reader.settings.ReadingSettingsKind
import moe.boundless.feature.reader.settings.ReadingSettingsSurface
import moe.boundless.feature.reader.settings.ReadingSettingsUiState
import moe.boundless.feature.reader.settings.ReadingSettingsViewModel
import org.koin.core.parameter.parametersOf
import org.koin.dsl.koinApplication
import org.koin.dsl.module

/** A device with the capabilities a test turns on one by one. */
internal class FixtureDevice(
    override val rotationLockIgnored: Boolean = false,
    override val supportsVolumeKeys: Boolean = false,
    override val isLargeWindow: Boolean = false,
    override val supportsEink: Boolean = false,
    override val selectsWithPointer: Boolean = false,
    override val tier: PerformanceTier = PerformanceTier.Standard,
    override val supportsCutoutChoice: Boolean = false,
) : ReaderDevice

/** A tablet with a mouse, e-ink, volume keys and a cutout choice: it offers every row a device can gate. */
internal fun everythingDevice(): FixtureDevice =
    FixtureDevice(
        supportsVolumeKeys = true,
        isLargeWindow = true,
        supportsEink = true,
        selectsWithPointer = true,
        supportsCutoutChoice = true,
    )

/** The title the quick sheet is tested on. */
internal val SHEET_SERIES: SeriesRef = SeriesRef("src", "m1")

/** The sheet of that title. */
internal val SHEET: ReadingSettingsSurface = ReadingSettingsSurface.QuickSheet(SHEET_SERIES)

/** Comic settings in which every row the settings can hide is shown: a paged mode with a spread, Pull, a Prominent spine. */
internal fun openComics(): ComicReaderSettings =
    ComicReaderSettings(
        readingMode = ComicReadingMode.PagedLtr,
        dualPageSpread = DualPageSpread.Always,
        spine = SpineStyle.Prominent,
        chapterNavigation = ChapterNavigationSettings(mode = ChapterNavigationMode.Pull),
    )

/** Novel settings in which the paged only rows are shown. */
internal fun openPagedNovels(): NovelReaderSettings =
    NovelReaderSettings(readingMode = NovelReadingMode.PagedLtr, spine = SpineStyle.Prominent, autoDarkPage = true)

/** Settings with one title that has a colour filter of its own, so the Clear All and Reset buttons are listed. */
internal fun withTitleFilter(base: ReaderSettings = ReaderSettings()): ReaderSettings =
    base.withTitleColorFilter(SHEET_SERIES.sourceId, SHEET_SERIES.mangaId, TitleColorFilter())

/**
 * The state the real holder gives for [kind] on [surface], over fakes, on a [device] and [settings]. The holder is made the way the
 * app makes it (through the Koin module of the feature), and the main dispatcher is held by the test until the first state is out.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun settingsState(
    kind: ReadingSettingsKind,
    surface: ReadingSettingsSurface = ReadingSettingsSurface.Page,
    device: ReaderDevice = FixtureDevice(),
    settings: ReaderSettings = ReaderSettings(),
): ReadingSettingsUiState {
    val dispatcher = StandardTestDispatcher()
    Dispatchers.setMain(dispatcher)
    try {
        val koin =
            koinApplication {
                modules(
                    readerFeatureModule,
                    module {
                        single<ReaderPreferences> { FakeReaderPreferences(settings) }
                        single<ReaderDevice> { device }
                        single<IncognitoSession> { FakeIncognitoSession() }
                        single<SourceSafetyPreferences> { FakeSourceSafetyPreferences() }
                        single<OpenReaderSafety> { MemoryOpenReaderSafety() }
                        single<InstalledSourceRepository> { FakeInstalledSourceRepository(emptyList()) }
                    },
                )
            }.koin
        val holder = koin.get<ReadingSettingsViewModel> { parametersOf(kind, surface) }
        dispatcher.scheduler.runCurrent()
        return holder.state.value
    } finally {
        Dispatchers.resetMain()
    }
}
