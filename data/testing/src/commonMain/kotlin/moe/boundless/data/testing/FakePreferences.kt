package moe.boundless.data.testing

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentSettings
import moe.boundless.core.model.account.AccountSyncSettings
import moe.boundless.core.model.icloud.ICloudSettings
import moe.boundless.core.model.migration.MigrationOptions
import moe.boundless.core.model.network.NetworkSettings
import moe.boundless.core.model.panorama.CoverPanoramaSettings
import moe.boundless.core.model.reader.PageThumbAspect
import moe.boundless.core.model.reader.PageThumbSize
import moe.boundless.core.model.series.SeriesPageSettings
import moe.boundless.core.model.translation.TranslationSettings
import moe.boundless.core.preferences.AccountSyncPreferences
import moe.boundless.core.preferences.AppPreferences
import moe.boundless.core.preferences.ChapterListPreferences
import moe.boundless.core.preferences.ChapterListSettings
import moe.boundless.core.preferences.ContentPreferences
import moe.boundless.core.preferences.CoverPanoramaPreferences
import moe.boundless.core.preferences.DiscordPresencePreferences
import moe.boundless.core.preferences.ICloudPreferences
import moe.boundless.core.preferences.MigrationPreferences
import moe.boundless.core.preferences.NetworkPreferences
import moe.boundless.core.preferences.SeriesPagePreferences
import moe.boundless.core.preferences.TranslationPreferences
import moe.boundless.core.preferences.UpdatePreferences

/** In-memory [AppPreferences]. */
public class FakeAppPreferences(
    lastRepoUrl: String? = null,
    autoUpdate: Boolean = true,
) : AppPreferences {
    private val repo = MutableStateFlow(lastRepoUrl)
    private val auto = MutableStateFlow(autoUpdate)
    private val launchReport = MutableStateFlow<String?>(null)
    override val lastRepoUrl: Flow<String?> = repo
    override val autoUpdateSourcesOnLaunch: Flow<Boolean> = auto
    override val pendingLaunchReport: Flow<String?> = launchReport

    override suspend fun setLastRepoUrl(url: String) {
        repo.value = url
    }

    override suspend fun setAutoUpdateSourcesOnLaunch(enabled: Boolean) {
        auto.value = enabled
    }

    override suspend fun setPendingLaunchReport(report: String?) {
        launchReport.value = report
    }
}

/** In-memory [ContentPreferences]. */
public class FakeContentPreferences(
    initial: ContentSettings = ContentSettings(),
) : ContentPreferences {
    private val state = MutableStateFlow(initial)
    override val settings: Flow<ContentSettings> = state

    override suspend fun setAction(
        rating: ContentRating,
        action: ContentAction,
    ) {
        state.value = state.value.withAction(rating, action)
    }

    override suspend fun setShowAdultSources(enabled: Boolean) {
        state.value = state.value.copy(showAdultSources = enabled)
    }

    override suspend fun setUnrestrictedUnlocked(unlocked: Boolean) {
        state.value = state.value.copy(unrestrictedUnlocked = unlocked)
    }
}

/** In-memory [ChapterListPreferences]. */
public class FakeChapterListPreferences(
    initial: ChapterListSettings = ChapterListSettings(),
) : ChapterListPreferences {
    private val state = MutableStateFlow(initial)
    override val settings: Flow<ChapterListSettings> = state

    override suspend fun setHideRead(enabled: Boolean) {
        state.value = state.value.copy(hideRead = enabled)
    }

    override suspend fun setMergeDuplicates(enabled: Boolean) {
        state.value = state.value.copy(mergeDuplicates = enabled)
    }

    override suspend fun setNewestFirst(enabled: Boolean) {
        state.value = state.value.copy(newestFirst = enabled)
    }

    override suspend fun setGrid(enabled: Boolean) {
        state.value = state.value.copy(grid = enabled)
    }

    override suspend fun setPageThumbSize(size: PageThumbSize) {
        state.value = state.value.copy(pageThumbSize = size)
    }

    override suspend fun setPageThumbAspect(aspect: PageThumbAspect) {
        state.value = state.value.copy(pageThumbAspect = aspect)
    }
}

/** In-memory [SeriesPagePreferences]. */
public class FakeSeriesPagePreferences(
    initial: SeriesPageSettings = SeriesPageSettings(),
    override val expandsSynopsisByDefault: Boolean = false,
) : SeriesPagePreferences {
    private val state = MutableStateFlow(initial)
    override val settings: Flow<SeriesPageSettings> = state

    override suspend fun update(change: (SeriesPageSettings) -> SeriesPageSettings) {
        state.value = change(state.value)
    }

    override suspend fun current(): SeriesPageSettings = state.value

    override suspend fun setLastPane(page: Int) {
        if (SeriesPageSettings.isReopenable(page)) state.value = state.value.copy(lastPane = page)
    }
}

/** In-memory [NetworkPreferences]. */
public class FakeNetworkPreferences(
    initial: NetworkSettings = NetworkSettings(),
) : NetworkPreferences {
    private val state = MutableStateFlow(initial)
    override val settings: Flow<NetworkSettings> = state

    override suspend fun update(change: (NetworkSettings) -> NetworkSettings) {
        state.value = change(state.value)
    }

    override suspend fun current(): NetworkSettings = state.value
}

/** In-memory [CoverPanoramaPreferences]. */
public class FakeCoverPanoramaPreferences(
    initial: CoverPanoramaSettings = CoverPanoramaSettings(),
) : CoverPanoramaPreferences {
    private val state = MutableStateFlow(initial)
    override val settings: Flow<CoverPanoramaSettings> = state

    override suspend fun update(change: (CoverPanoramaSettings) -> CoverPanoramaSettings) {
        state.value = change(state.value)
    }

    override suspend fun current(): CoverPanoramaSettings = state.value
}

/** In-memory [MigrationPreferences]. */
public class FakeMigrationPreferences(
    initial: MigrationOptions = MigrationOptions(),
) : MigrationPreferences {
    private val state = MutableStateFlow(initial)
    override val options: Flow<MigrationOptions> = state

    override suspend fun update(change: (MigrationOptions) -> MigrationOptions) {
        state.value = change(state.value)
    }

    override suspend fun current(): MigrationOptions = state.value
}

/** In-memory [UpdatePreferences]. */
public class FakeUpdatePreferences(
    dismissed: String? = null,
) : UpdatePreferences {
    private val state = MutableStateFlow(dismissed)
    override val dismissedVersion: Flow<String?> = state

    override suspend fun dismiss(version: String) {
        state.value = version
    }
}

/** In-memory [DiscordPresencePreferences]. */
public class FakeDiscordPresencePreferences(
    enabled: Boolean = true,
) : DiscordPresencePreferences {
    private val state = MutableStateFlow(enabled)
    override val enabled: Flow<Boolean> = state

    override suspend fun setEnabled(enabled: Boolean) {
        state.value = enabled
    }
}

/** In-memory [AccountSyncPreferences]. */
public class FakeAccountSyncPreferences(
    initial: AccountSyncSettings = AccountSyncSettings(),
) : AccountSyncPreferences {
    private val state = MutableStateFlow(initial)
    override val settings: Flow<AccountSyncSettings> = state

    override suspend fun update(change: (AccountSyncSettings) -> AccountSyncSettings) {
        state.value = change(state.value)
    }

    override suspend fun current(): AccountSyncSettings = state.value
}

/** In-memory [ICloudPreferences]. */
public class FakeICloudPreferences(
    initial: ICloudSettings = ICloudSettings(),
) : ICloudPreferences {
    private val state = MutableStateFlow(initial)
    override val settings: Flow<ICloudSettings> = state

    override suspend fun update(change: (ICloudSettings) -> ICloudSettings) {
        state.value = change(state.value)
    }

    override suspend fun current(): ICloudSettings = state.value
}

/** A [TranslationPreferences] held in memory. */
public class FakeTranslationPreferences(
    initial: TranslationSettings = TranslationSettings(),
) : TranslationPreferences {
    private val state = MutableStateFlow(initial)
    override val settings: Flow<TranslationSettings> = state

    override suspend fun update(change: (TranslationSettings) -> TranslationSettings) {
        state.value = change(state.value)
    }

    override suspend fun current(): TranslationSettings = state.value
}
