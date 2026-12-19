package moe.boundless.data.content

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentSettings
import moe.boundless.core.model.security.LockoutState
import moe.boundless.core.model.security.ParentalSettings
import moe.boundless.core.model.security.SourceSafetySettings
import moe.boundless.core.preferences.ContentPreferences
import moe.boundless.core.preferences.ParentalControlsPreferences
import moe.boundless.core.preferences.SourceSafetyPreferences
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import kotlin.test.Test
import kotlin.test.assertSame
import kotlin.time.Clock

class ContentModuleTest {
    private val preferences =
        object : ContentPreferences {
            override val settings: Flow<ContentSettings> = MutableStateFlow(ContentSettings())

            override suspend fun setAction(
                rating: ContentRating,
                action: ContentAction,
            ) = Unit

            override suspend fun setShowAdultSources(enabled: Boolean) = Unit

            override suspend fun setUnrestrictedUnlocked(unlocked: Boolean) = Unit
        }

    @Test
    fun `the module binds the signed out gate and one content access`() =
        runTest {
            val parental =
                object : ParentalControlsPreferences {
                    override val settings: Flow<ParentalSettings> = MutableStateFlow(ParentalSettings())

                    override suspend fun update(change: (ParentalSettings) -> ParentalSettings) = Unit

                    override suspend fun lockout(): LockoutState = LockoutState()

                    override suspend fun setLockout(state: LockoutState) = Unit
                }
            val safety =
                object : SourceSafetyPreferences {
                    override val settings: Flow<SourceSafetySettings> = MutableStateFlow(SourceSafetySettings())

                    override suspend fun update(change: (SourceSafetySettings) -> SourceSafetySettings) = Unit
                }
            val app =
                koinApplication {
                    modules(
                        module {
                            single<ContentPreferences> { preferences }
                            single<ParentalControlsPreferences> { parental }
                            single<SourceSafetyPreferences> { safety }
                            single<Clock> { Clock.System }
                        },
                        contentModule,
                    )
                }

            assertSame(SignedOutAccountGate, app.koin.get<AccountGate>())
            assertSame(app.koin.get<ContentAccess>(), app.koin.get<ContentAccess>())
        }
}
