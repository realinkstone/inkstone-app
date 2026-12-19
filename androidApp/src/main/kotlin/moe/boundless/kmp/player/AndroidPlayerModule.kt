package moe.boundless.kmp.player

import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import moe.boundless.kmp.player.engine.PlayerHub
import moe.boundless.kmp.player.engine.VideoCache
import moe.boundless.kmp.player.progress.PlayerPrefs
import moe.boundless.kmp.player.progress.WatchProgress
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module

/** The video player's parts: what it remembers, its disk cache, and the one player of the process. */
@androidx.annotation.OptIn(UnstableApi::class)
internal val androidPlayerModule =
    module {
        single { WatchProgress(androidContext()) }
        single { PlayerPrefs(androidContext()) }
        single { VideoCache(androidContext(), get(), StandaloneDatabaseProvider(androidContext())) }
        single { PlayerHub(androidContext(), get(), get()) }
    }
