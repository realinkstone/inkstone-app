package moe.boundless.kmp.downloads

import moe.boundless.data.downloads.DownloadNetwork
import moe.boundless.data.downloads.DownloadsRoot
import moe.boundless.data.downloads.PageFetcher
import moe.boundless.data.downloads.RetryScheduler
import moe.boundless.data.downloads.export.BookPlatform
import moe.boundless.data.downloads.export.EpubImageTranscoder
import okhttp3.OkHttpClient
import okio.Path.Companion.toPath
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * The Android seams of the downloads: the folder of saved chapters, the OkHttp page fetcher, the link class, the picture re-encoder an
 * EPUB export uses, the type and pages of a PDF book and the WorkManager wake of a failed chapter's retry.
 */
internal val androidDownloadsModule: Module =
    module {
        single { DownloadsRoot((androidContext().filesDir.absolutePath + "/downloads").toPath()) }
        single<PageFetcher> { OkHttpPageFetcher(OkHttpClient.Builder().build()) }
        single<DownloadNetwork> { AssumingOnlineDownloadNetwork(AndroidDownloadNetwork(androidContext()), get()) }
        single<EpubImageTranscoder> { AndroidEpubImageTranscoder() }
        single<BookPlatform> { AndroidBookPlatform(androidContext()) }
        single<RetryScheduler> { WorkManagerRetryScheduler(androidContext()) }
    }
