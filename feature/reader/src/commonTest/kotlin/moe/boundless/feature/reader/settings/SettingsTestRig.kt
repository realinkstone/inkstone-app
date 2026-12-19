package moe.boundless.feature.reader.settings

import androidx.lifecycle.ViewModelStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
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
import moe.boundless.core.preferences.reader.ReaderSettingsJson
import moe.boundless.data.testing.FakeIncognitoSession
import moe.boundless.data.testing.FakeInstalledSourceRepository
import moe.boundless.data.testing.FakeReaderPreferences
import moe.boundless.data.testing.testInstalled
import moe.boundless.feature.reader.SRC
import moe.boundless.feature.reader.host
import moe.boundless.feature.reader.platform.PageUpscaling
import moe.boundless.feature.reader.platform.ReaderDevice

/** A device with every capability a flag can give, so a test turns one off to see its row go. */
internal class TestDevice(
    override val rotationLockIgnored: Boolean = false,
    override val supportsVolumeKeys: Boolean = false,
    override val isLargeWindow: Boolean = false,
    override val supportsEink: Boolean = false,
    override val selectsWithPointer: Boolean = false,
    override val supportsPageCurl: Boolean = false,
    override val tier: PerformanceTier = PerformanceTier.Standard,
    override val pageUpscaling: PageUpscaling = PageUpscaling.Unavailable,
    override val supportsCutoutChoice: Boolean = false,
    override val isDesktop: Boolean = false,
) : ReaderDevice

/** A tablet running Android with a mouse: it offers every row a device can gate. */
internal fun everythingDevice(): TestDevice =
    TestDevice(
        supportsVolumeKeys = true,
        isLargeWindow = true,
        supportsEink = true,
        selectsWithPointer = true,
        supportsPageCurl = true,
        supportsCutoutChoice = true,
    )

/** Comic settings in which every row the settings can hide is shown: a paged mode with a spread, Pull, a Prominent spine. */
internal fun openComics(): ComicReaderSettings =
    ComicReaderSettings(
        readingMode = ComicReadingMode.PagedLtr,
        dualPageSpread = DualPageSpread.Always,
        spine = SpineStyle.Prominent,
        chapterNavigation = ChapterNavigationSettings(mode = ChapterNavigationMode.Pull),
    )

/** Novel settings in which the paged only rows are shown; the Scroll only row is shown by the defaults. */
internal fun openPagedNovels(): NovelReaderSettings =
    NovelReaderSettings(readingMode = NovelReadingMode.PagedLtr, spine = SpineStyle.Prominent, autoDarkPage = true)

internal val SHEET_SERIES: SeriesRef = SeriesRef(SRC, "m1")

/** The sheet of the open title. */
internal val SHEET: ReadingSettingsSurface = ReadingSettingsSurface.QuickSheet(SHEET_SERIES)

/** A holder over fakes, with the main dispatcher under the test's control. */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun settingsRig(
    kind: ReadingSettingsKind = ReadingSettingsKind.Comics,
    device: ReaderDevice = TestDevice(),
    surface: ReadingSettingsSurface = ReadingSettingsSurface.Page,
    incognito: FakeIncognitoSession = FakeIncognitoSession(),
    sources: FakeInstalledSourceRepository = FakeInstalledSourceRepository(listOf(testInstalled(SRC))),
    initial: ReaderSettings = ReaderSettings(),
    splitGeneral: Boolean = false,
    block: suspend TestScope.(ReadingSettingsViewModel, FakeReaderPreferences) -> Unit,
) {
    val dispatcher = StandardTestDispatcher()
    Dispatchers.setMain(dispatcher)
    try {
        runTest(dispatcher) {
            val preferences = FakeReaderPreferences(initial)
            val store = ViewModelStore()
            val viewModel = store.host { ReadingSettingsViewModel(kind, preferences, device, incognito, sources, surface, splitGeneral) }
            testScheduler.runCurrent()
            try {
                block(viewModel, preferences)
            } finally {
                store.clear()
            }
        }
    } finally {
        Dispatchers.resetMain()
    }
}

/** The row with this id anywhere in the state, or null. */
internal fun ReadingSettingsViewModel.row(id: String): SettingRow? =
    state.value.sections
        .flatMap { it.rows }
        .firstOrNull { it.id == id }

/** The ids of the sections in the state, in order. */
internal fun ReadingSettingsViewModel.sectionIds(): List<String> = state.value.sections.map { it.id }

/** The stored keys of [section] (`comics` or `novels`) whose value differs between two settings, from the stored document itself. */
internal fun changedKeys(
    before: ReaderSettings,
    after: ReaderSettings,
    section: String,
): Set<String> {
    val a = storedEntries(ReaderSettingsJson.encode(before), section)
    val b = storedEntries(ReaderSettingsJson.encode(after), section)
    return (a.keys + b.keys).filter { a[it] != b[it] }.toSet()
}

/**
 * The top level entries of the object stored under [section], as key to raw value text. The stored text is compact, so a
 * scan that tracks string and nesting depth is enough, and no JSON library has to reach the feature module.
 */
internal fun storedEntries(
    text: String,
    section: String,
): Map<String, String> {
    val open = text.indexOf("\"$section\":{") + section.length + 3
    check(open >= section.length + 3) { "no $section in the stored document" }
    val entries = LinkedHashMap<String, String>()
    var i = open + 1
    var depth = 1
    var key: String? = null
    var valueStart = -1
    var inString = false
    var stringStart = 0
    while (i < text.length && depth > 0) {
        val c = text[i]
        when {
            inString -> {
                if (c == '\\') {
                    i++
                } else if (c == '"') {
                    inString = false
                }
            }

            c == '"' -> {
                inString = true
                stringStart = i
            }

            c == '{' || c == '[' -> {
                depth++
            }

            c == '}' || c == ']' -> {
                depth--
            }
        }
        if (!inString && depth == 1 && c == ':' && key == null) {
            key = text.substring(stringStart + 1, i - 1)
            valueStart = i + 1
        }
        if (key != null && ((depth == 1 && c == ',') || depth == 0)) {
            entries[key] = text.substring(valueStart, i)
            key = null
        }
        i++
    }
    return entries
}
