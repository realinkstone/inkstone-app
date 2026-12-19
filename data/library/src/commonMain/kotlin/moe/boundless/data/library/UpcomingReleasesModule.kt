package moe.boundless.data.library

import moe.boundless.data.library.upcoming.SqlUpcomingReleases
import moe.boundless.data.library.upcoming.UpcomingReleases
import org.koin.core.module.Module
import org.koin.dsl.module

/** Binds `UpcomingReleases` over the release estimates of the saved titles. It needs the database, the dispatchers and the error log. */
internal val upcomingReleasesModule: Module =
    module {
        single<UpcomingReleases> { SqlUpcomingReleases(database = get(), dispatchers = get(), errorLog = get()) }
    }
