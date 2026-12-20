package app.inkstone.ios

import app.inkstone.ios.platform.IosDownloadNetwork
import app.inkstone.ios.platform.IosEpubImageTranscoder
import app.inkstone.ios.platform.IosNetworkClassSource
import app.inkstone.ios.platform.IosNotificationsPlatform
import app.inkstone.ios.platform.IosPageWarmer
import app.inkstone.ios.platform.IosPdfRasterizer
import app.inkstone.ios.platform.IosReaderDevice
import moe.boundless.data.downloads.DownloadNetwork
import moe.boundless.data.downloads.export.EpubImageTranscoder
import moe.boundless.data.local.GuardedPdfRasterizer
import moe.boundless.data.local.PdfRasterizer
import moe.boundless.data.tts.AppleListenEngines
import moe.boundless.data.tts.AppleVoicePlayground
import moe.boundless.data.tts.ListenEngines
import moe.boundless.data.tts.NeuralVoicePlatform
import moe.boundless.data.tts.VoicePlayground
import moe.boundless.feature.reader.platform.AssumingOnlineNetworkClassSource
import moe.boundless.feature.reader.platform.NetworkClassSource
import moe.boundless.feature.reader.platform.PageWarmer
import moe.boundless.feature.reader.platform.ReaderDevice
import moe.boundless.feature.security.lock.AppLockGate
import moe.boundless.feature.settings.notifications.NotificationsPlatform
import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * The iPhone's own pieces where the shared modules bind a quiet default, as the Android modules bind theirs: the link for Only on
 * Wi-Fi and the reader, the device and the page warmer of the reader, notifications, Read Aloud, the EPUB picture codec and the PDF
 * pages. Listed last in the graph, so each replaces the default bound before it (the last definition wins).
 */
internal val iosPlatformModule: Module =
    module {
        single<DownloadNetwork> { IosDownloadNetwork(get()) }
        single<NetworkClassSource> { AssumingOnlineNetworkClassSource(IosNetworkClassSource(), get()) }
        single<ReaderDevice> { IosReaderDevice() }
        single<PageWarmer> { IosPageWarmer(get()) }
        single<NotificationsPlatform> { IosNotificationsPlatform(get()) { getOrNull<AppLockGate>() } }
        single { NeuralVoicePlatform() }
        single<ListenEngines> { AppleListenEngines(get()) }
        single<VoicePlayground> { AppleVoicePlayground(get()) }
        single<EpubImageTranscoder> { IosEpubImageTranscoder() }
        single<PdfRasterizer> { GuardedPdfRasterizer(IosPdfRasterizer(), IosPaths.support / "pdf_guard", get()) }
    }
