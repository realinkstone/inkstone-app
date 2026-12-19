package moe.boundless.integration.reader

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.preferences.ChapterListPreferences
import moe.boundless.core.preferences.reader.ReaderPreferences
import moe.boundless.core.preferences.reader.readerPreferencesModule
import moe.boundless.data.reader.NovelMarks
import moe.boundless.data.reader.readerDataModule
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderUiState
import moe.boundless.feature.reader.ReaderViewModel
import moe.boundless.feature.reader.platform.AccountProgressSink
import moe.boundless.feature.reader.platform.PageWarmer
import moe.boundless.feature.reader.platform.TrackerSink
import moe.boundless.feature.reader.readerFeatureModule
import moe.boundless.feature.reader.settings.ReadingSettingsEvent
import moe.boundless.feature.reader.settings.ReadingSettingsKind
import moe.boundless.feature.reader.settings.ReadingSettingsSurface
import moe.boundless.feature.reader.settings.ReadingSettingsUiState
import moe.boundless.feature.reader.settings.ReadingSettingsViewModel
import moe.boundless.integration.RealGraph
import moe.boundless.integration.Screen
import moe.boundless.integration.flowTest
import org.koin.core.module.Module
import org.koin.core.parameter.parametersOf
import org.koin.dsl.module
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** A reader screen: its state holder and the store that ends its life. */
internal typealias ReaderScreen = Screen<ReaderUiState, ReaderEvent>

/** A Reading settings screen, the page of More or the quick sheet of an open reader. */
internal typealias SettingsScreen = Screen<ReadingSettingsUiState, ReadingSettingsEvent>

/**
 * Fetches nothing and remembers what it was asked for, so a flow can say which pages Cache Ahead named and how many warms ran at
 * once. A warm takes [warmTime], which is what makes the overlap visible. Safe to call from any thread.
 */
internal class RecordingWarmer(
    var warmTime: Duration = Duration.ZERO,
) : PageWarmer {
    private val asked = CopyOnWriteArrayList<String>()
    private val running = AtomicInteger()
    private val highest = AtomicInteger()

    /** The addresses warmed, in the order they were asked for. */
    val warmed: List<String> get() = asked.toList()

    /** The most warms that ran at the same time. */
    val peak: Int get() = highest.get()

    override suspend fun warm(
        ref: ImageRef,
        targetWidthPx: Int,
    ): Outcome<Unit> {
        asked += ref.url
        val now = running.incrementAndGet()
        highest.updateAndGet { maxOf(it, now) }
        try {
            if (warmTime > Duration.ZERO) delay(warmTime)
        } finally {
            running.decrementAndGet()
        }
        return Outcome.Success(Unit)
    }
}

/** Where the reader told the account and the trackers a chapter was finished. */
internal class RecordingSinks :
    AccountProgressSink,
    TrackerSink {
    private val progressed = CopyOnWriteArrayList<String>()
    private val finishedChapters = CopyOnWriteArrayList<String>()
    private val tracked = CopyOnWriteArrayList<String>()

    /** `series chapter fraction` of every position pushed to the account. */
    val pushes: List<String> get() = progressed.toList()

    /** `series chapter` of every chapter the account was told was finished. */
    val finished: List<String> get() = finishedChapters.toList()

    /** `series number of total` of every chapter the trackers were told was finished. */
    val trackers: List<String> get() = tracked.toList()

    override suspend fun progress(
        chapter: ChapterRef,
        fraction: Double,
    ) {
        progressed += "${chapter.series.mangaId} ${chapter.chapterId} $fraction"
    }

    override suspend fun finished(chapter: ChapterRef) {
        finishedChapters += "${chapter.series.mangaId} ${chapter.chapterId}"
    }

    override suspend fun finished(
        series: SeriesRef,
        chapterNumber: Double,
        totalChapters: Int,
    ) {
        tracked += "${series.mangaId} ${chapterNumber.toInt()} of $totalChapters"
    }
}

/**
 * The real graph of the integration tests with the reader's three modules listed after the rest, as the app roots list them,
 * and three edges replaced: the page warmer, and the account and tracker sinks, so a flow can read what reached them. Readers
 * are opened the way a view opens them, through Koin with the chapter as the one parameter, and the screens a test opens are
 * ended with the graph.
 */
internal class ReaderGraph(
    val base: RealGraph,
) {
    val warmer = RecordingWarmer()
    val sinks = RecordingSinks()
    private val stores = CopyOnWriteArrayList<ViewModelStore>()

    init {
        base.koin.loadModules(listOf(readerPreferencesModule, readerDataModule, readerFeatureModule))
        // Later definitions replace the quiet defaults of the feature module.
        base.koin.loadModules(
            listOf(
                module {
                    single<PageWarmer> { warmer }
                    single<AccountProgressSink> { sinks }
                    single<TrackerSink> { sinks }
                },
            ),
        )
    }

    val preferences: ReaderPreferences = base.koin.get()
    val chapterList: ChapterListPreferences = base.koin.get()
    val marks: NovelMarks = base.koin.get()

    /** Puts [titles] on the site and installs the source that reads it, the way a reader's installed source stands. */
    suspend fun install(vararg titles: SiteTitle): ReaderSite {
        val site = ReaderSite(titles.toList())
        site.serve(base.network)
        base.install(ReaderSource.published)
        return site
    }

    /** The reader of [chapter], as the route builds it. */
    fun reader(chapter: ChapterRef): ReaderScreen =
        open<ReaderViewModel, ReaderUiState, ReaderEvent> { base.koin.get { parametersOf(chapter) } }

    /** The reader of a chapter of a title of the installed source. */
    fun reader(
        mangaId: String,
        chapterId: String,
    ): ReaderScreen = reader(ChapterRef(SeriesRef(ReaderSource.ID, mangaId), chapterId))

    /** The Reading settings page of More. */
    fun settingsPage(kind: ReadingSettingsKind): SettingsScreen =
        open<ReadingSettingsViewModel, ReadingSettingsUiState, ReadingSettingsEvent> { base.koin.get { parametersOf(kind) } }

    /** The quick settings sheet of the reader of [series]. */
    fun quickSheet(
        kind: ReadingSettingsKind,
        series: SeriesRef,
    ): SettingsScreen =
        open<ReadingSettingsViewModel, ReadingSettingsUiState, ReadingSettingsEvent> {
            base.koin.get { parametersOf(kind, ReadingSettingsSurface.QuickSheet(series)) }
        }

    /** Ends every screen this graph opened. */
    suspend fun leaveAll() {
        stores.forEach { it.clear() }
        // The destroy hook of a reader finishes its writes on its own lane after the store is cleared.
        delay(SETTLE)
    }

    private inline fun <reified VM : ScreenViewModel<S, E>, S : Any, E : Any> open(noinline create: () -> VM): Screen<S, E> {
        val store = ViewModelStore()
        stores += store
        val factory = viewModelFactory { addInitializer(VM::class) { create() } }
        return Screen(ViewModelProvider.create(store, factory)[VM::class], store)
    }

    private companion object {
        val SETTLE = 300.milliseconds
    }
}

/** Runs [block] against a fresh real graph with the reader listed, on real threads and real time, and ends it after. */
internal fun readerTest(
    signedIn: Boolean = false,
    extra: Module? = null,
    budget: Duration = 120.seconds,
    block: suspend CoroutineScope.(ReaderGraph) -> Unit,
) = flowTest(signedIn = signedIn, extra = extra, budget = budget) { base ->
    val graph = ReaderGraph(base)
    try {
        block(graph)
    } finally {
        graph.leaveAll()
    }
}
