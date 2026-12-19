package moe.boundless.data.content

import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import moe.boundless.core.preferences.ParentalControlsPreferences
import moe.boundless.core.preferences.SourceSafetyPreferences
import moe.boundless.core.preferences.TitleOverrideStore
import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * Wiring for content access. It needs the `ContentPreferences` and `ParentalControlsPreferences` and `SourceSafetyPreferences` of
 * `preferencesModule` and the `Clock`; the `TitleOverrideStore` is optional. The account gate is the signed out one until the account
 * slice binds the real answer over it.
 */
public val contentModule: Module =
    module {
        single<AccountGate> { SignedOutAccountGate }
        single { CoverMarkFeed(get(), get(), get(), get()) }
        single<ContentAccess> {
            DefaultContentAccess(
                preferences = get(),
                account = get(),
                parental = get<ParentalControlsPreferences>().settings,
                safety = get<SourceSafetyPreferences>().settings,
                // The ratings the reader raised single titles to ride with the rules, so every surface judges them alike.
                titleRatings = getOrNull<TitleOverrideStore>()?.overrides?.map { it.ratings } ?: flowOf(emptyMap()),
                clock = get(),
            )
        }
    }
