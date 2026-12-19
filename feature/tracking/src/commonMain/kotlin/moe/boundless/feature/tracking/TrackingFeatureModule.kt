package moe.boundless.feature.tracking

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.data.tracking.TrackingService
import moe.boundless.feature.tracking.screen.TrackCardViewModel
import moe.boundless.feature.tracking.screen.TrackerLibraryViewModel
import moe.boundless.feature.tracking.screen.TrackingViewModel
import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * Binds the [TrackingService] and the starter of tracking. It needs the `TrackingCloud` of `accountDataModule`, the
 * registry and inbox of `trackingDataModule`, the `IncognitoSession` and installed sources (which pause a push in incognito), the `SourceSafetyPreferences`, the `ReadMarks` and `TrackerScores` of `libraryModule`, the `SecretStore`, the
 * `ErrorLog`, the `Clock` and the dispatchers. The root starts the [TrackingStarter] once.
 */
public val trackingFeatureModule: Module =
    module {
        single { AutomatedTrackers(get(), CoroutineScope(SupervisorJob() + get<DispatcherProvider>().default)) }
        single<TrackAutomation> {
            DefaultTrackAutomation(
                service = get(),
                pages = get(),
                library = get(),
                marks = get(),
                history = get(),
                preferences = get(),
                errorLog = get(),
                clock = get(),
                scope = CoroutineScope(SupervisorJob() + get<DispatcherProvider>().default),
            )
        }
        single<TrackingService> {
            val dispatchers: DispatcherProvider = get()
            DefaultTrackingService(
                cloud = get(),
                registry = get(),
                marks = get(),
                scores = get(),
                pending = PendingAuth(get()),
                errorLog = get(),
                clock = get(),
                scope = CoroutineScope(SupervisorJob() + dispatchers.default),
                pushPaused = get<IncognitoPushPause>()::isPaused,
                statusAutomated = get<AutomatedTrackers>()::isOn,
            )
        }
        single { IncognitoPushPause(get(), get(), get(), CoroutineScope(SupervisorJob() + get<DispatcherProvider>().default)) }
        factory {
            TrackingViewModel(
                service = get(),
                registry = get(),
                inbox = get(),
                dispatchers = get(),
                automation = get(),
                preferences = get(),
            )
        }
        factory { params ->
            TrackerLibraryViewModel(
                tracker = params.get(),
                service = get(),
                automation = get(),
                searchHandoff = get(),
                scores = get(),
                dispatchers = get(),
            )
        }
        factory { params -> TrackCardViewModel(series = params.get(), service = get(), dispatchers = get()) }
        single {
            TrackingStarter(
                inbox = get(),
                service = get(),
                accounts = get(),
                scope =
                    CoroutineScope(SupervisorJob() + get<DispatcherProvider>().default),
                automation = get(),
            )
        }
    }
