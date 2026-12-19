package moe.boundless.feature.reader

import moe.boundless.core.common.Outcome
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.reader.NetworkClass
import moe.boundless.core.model.reader.PerformanceTier
import moe.boundless.core.preferences.reader.TextReplaceRules
import moe.boundless.core.preferences.reader.TextReplaceRunner
import moe.boundless.data.downloads.DownloadQueue
import moe.boundless.data.downloads.DownloadedChapters
import moe.boundless.data.tracking.TrackingService
import moe.boundless.data.translation.translationDataModule
import moe.boundless.feature.reader.open.ReaderOpener
import moe.boundless.feature.reader.platform.AlwaysOpenGate
import moe.boundless.feature.reader.platform.AutoDeleteDownloads
import moe.boundless.feature.reader.platform.DownloadAheadQueue
import moe.boundless.feature.reader.platform.DownloadNowQueue
import moe.boundless.feature.reader.platform.DownloadedPages
import moe.boundless.feature.reader.platform.DownloadedPagesFromStore
import moe.boundless.feature.reader.platform.NetworkClassSource
import moe.boundless.feature.reader.platform.NoAccountProgress
import moe.boundless.feature.reader.platform.NoAutoDelete
import moe.boundless.feature.reader.platform.NoDownloadAhead
import moe.boundless.feature.reader.platform.NoDownloadNow
import moe.boundless.feature.reader.platform.NoDownloadedPages
import moe.boundless.feature.reader.platform.NoHandoff
import moe.boundless.feature.reader.platform.NoReadingPresence
import moe.boundless.feature.reader.platform.NoTrackers
import moe.boundless.feature.reader.platform.PageWarmer
import moe.boundless.feature.reader.platform.ReaderDevice
import moe.boundless.feature.reader.platform.ReaderSeams
import moe.boundless.feature.reader.platform.TrackingProgress
import moe.boundless.feature.reader.replace.ReaderReplace
import moe.boundless.feature.reader.session.ReaderServices
import moe.boundless.feature.reader.settings.ReadingSettingsKind
import moe.boundless.feature.reader.settings.ReadingSettingsSurface
import moe.boundless.feature.reader.settings.ReadingSettingsViewModel
import moe.boundless.feature.reader.translation.ReaderTranslation
import org.koin.core.module.Module
import org.koin.dsl.module

/** Warms nothing. The default until a platform binds a real one, so the graph resolves and a test needs no pipeline. */
internal object NoPageWarmer : PageWarmer {
    override suspend fun warm(
        ref: ImageRef,
        targetWidthPx: Int,
    ): Outcome<Unit> = Outcome.Success(Unit)
}

/** A connection of unknown kind, which every gate allows. */
internal object UnknownNetwork : NetworkClassSource {
    override val current: NetworkClass = NetworkClass.Other
    override val changes = kotlinx.coroutines.flow.emptyFlow<NetworkClass>()

    override suspend fun refresh(): NetworkClass = NetworkClass.Other
}

/** A standard phone with no e-ink and a lockable rotation. */
internal object StandardDevice : ReaderDevice {
    override val tier: PerformanceTier = PerformanceTier.Standard
    override val isLargeWindow: Boolean = false
    override val supportsEink: Boolean = false
    override val rotationLockIgnored: Boolean = false
}

/**
 * The chapter is the one parameter: `parametersOf(chapterRef)` with a `ChapterRef`. The three platform seams have defaults here
 * and each app root lists its own module after this one to replace them (the page warmer, the network class, the device).
 */
public val readerFeatureModule: Module =
    module {
        includes(translationDataModule)
        single { ReaderTranslation(get(), get(), get(), get(), get(), get(), get()) }
        single<PageWarmer> { NoPageWarmer }
        single {
            moe.boundless.feature.reader.listen.ReadAloudService(
                get(),
                get(),
                getOrNull<moe.boundless.data.tts.ListenEngines>() ?: moe.boundless.data.tts.NoListenEngines,
                getOrNull<moe.boundless.data.tts.VoicePlayground>() ?: moe.boundless.data.tts.NoVoicePlayground,
            )
        }
        single<NetworkClassSource> { UnknownNetwork }
        single<ReaderDevice> { StandardDevice }
        factory {
            val downloads: DownloadedPages =
                getOrNull() ?: getOrNull<DownloadedChapters>()?.let { DownloadedPagesFromStore(it) } ?: NoDownloadedPages
            ReaderServices(
                opener =
                    ReaderOpener(
                        installed = get(),
                        content = get(),
                        runtime = get(),
                        readMarks = get(),
                        history = get(),
                        downloads = downloads,
                        library = getOrNull(),
                    ),
                preferences = get(),
                chapterList = get(),
                readMarks = get(),
                history = get(),
                recorder = get(),
                incognito = get(),
                openSafety = get(),
                safety = get(),
                marks = get(),
                warmer = get(),
                network = get(),
                device = get(),
                seams =
                    ReaderSeams(
                        presence = getOrNull() ?: NoReadingPresence,
                        handoff = getOrNull() ?: NoHandoff,
                        account = getOrNull() ?: NoAccountProgress,
                        source = getOrNull() ?: moe.boundless.data.sources.runtime.SourceProgressSink.None,
                        trackers = getOrNull() ?: getOrNull<TrackingService>()?.let { TrackingProgress(it, getOrNull()) } ?: NoTrackers,
                        autoDelete = getOrNull() ?: getOrNull<DownloadQueue>()?.let { AutoDeleteDownloads(it) } ?: NoAutoDelete,
                        gate = getOrNull() ?: AlwaysOpenGate,
                        downloads = downloads,
                        ahead = getOrNull() ?: getOrNull<DownloadQueue>()?.let { DownloadAheadQueue(it, get()) } ?: NoDownloadAhead,
                        now =
                            getOrNull() ?: getOrNull<DownloadQueue>()?.let { queue ->
                                getOrNull<DownloadedChapters>()?.let { DownloadNowQueue(queue, it) }
                            } ?: NoDownloadNow,
                    ),
                tracer = get(),
                dispatchers = get(),
                errorLog = getOrNull() ?: moe.boundless.core.common.NoErrorLog,
                translation = getOrNull(),
                replace =
                    getOrNull<TextReplaceRules>()?.let { rules ->
                        getOrNull<TextReplaceRunner>()?.let { ReaderReplace(rules, it, get()) }
                    },
                statistics = getOrNull(),
                // Reading aloud needs the stored settings and the dictionary; a graph without them has no Read Aloud.
                readAloud =
                    if (getOrNull<moe.boundless.core.preferences.reader.TtsSettingsStore>() != null &&
                        getOrNull<moe.boundless.core.preferences.reader.PronunciationDictionary>() != null
                    ) {
                        get<moe.boundless.feature.reader.listen.ReadAloudService>()
                    } else {
                        null
                    },
            )
        }
        factory { params -> ReaderViewModel(chapter = params.get(), services = get(), clock = get()) }
        // The kind is the first parameter and the surface the optional second: `parametersOf(Comics)` is the page of More,
        // `parametersOf(Comics, ReadingSettingsSurface.QuickSheet(seriesRef))` the sheet of an open reader.
        factory { params ->
            ReadingSettingsViewModel(
                kind = params.get<ReadingSettingsKind>(),
                preferences = get(),
                device = get(),
                incognito = get(),
                sources = get(),
                surface = params.getOrNull<ReadingSettingsSurface>() ?: ReadingSettingsSurface.Page,
                splitGeneral = params.getOrNull<Boolean>() ?: false,
                replaceRules = getOrNull(),
            )
        }
    }
