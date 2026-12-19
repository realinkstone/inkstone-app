package moe.boundless.data.testing

import kotlinx.coroutines.CompletableDeferred
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SourceContentRating
import moe.boundless.core.model.SourceListing
import moe.boundless.data.sources.install.SourceInstaller
import moe.boundless.data.sources.install.UpdateCheckOutcome
import moe.boundless.data.sources.install.UpdateSweepResult

/**
 * A [SourceInstaller] that changes a [FakeInstalledSourceRepository] the way the real one changes the stores, so a screen
 * sees the installed list move. It refuses a restricted listing while [restrictedUnlocked] is false, as the real install
 * lock does. With a [settings] store a setting write lands in it and a removal clears it, as the real installer does, so
 * a screen that observes the store sees the new value.
 *
 * Every call that a screen runs to completion can be held open by a gate, to look at the busy state or to leave the screen
 * while the call is in flight: [installGate], [removeGate], [checkForUpdateGate], [sweepGate] and [settingGate]. A call is
 * recorded before it waits, so a test sees that it started. A gate is used once: after it completes, later calls pass.
 */
public class FakeSourceInstaller(
    private val installed: FakeInstalledSourceRepository = FakeInstalledSourceRepository(),
    private val settings: FakeSourceSettingsRepository? = null,
) : SourceInstaller {
    /** Whether installing a restricted listing is allowed. */
    public var restrictedUnlocked: Boolean = false

    /** Fails every install with this error while set. */
    public var installFailure: AppError? = null

    /** Fails every remove with this error while set. */
    public var removeFailure: AppError? = null

    /** Fails every setting write with this error while set. */
    public var settingFailure: AppError? = null

    /** Holds an install open until completed. */
    public var installGate: CompletableDeferred<Unit>? = null

    /** Holds a remove open until completed. */
    public var removeGate: CompletableDeferred<Unit>? = null

    /** Holds a single update check open until completed. */
    public var checkForUpdateGate: CompletableDeferred<Unit>? = null

    /** Holds a setting write open until completed. */
    public var settingGate: CompletableDeferred<Unit>? = null

    /** What a single update check answers. */
    public var checkForUpdateResult: Outcome<UpdateCheckOutcome> = Outcome.Success(UpdateCheckOutcome.UpToDate)

    /** What the sweep over every installed source answers. */
    public var sweepResult: UpdateSweepResult = UpdateSweepResult(checked = 0, updated = 0, failed = 0, widenedHostsBySource = emptyMap())

    /** Holds the sweep open until completed. */
    public var sweepGate: CompletableDeferred<Unit>? = null

    /** Each install asked for, as repository address and listing. */
    public val installs: MutableList<Pair<String, SourceListing>> = mutableListOf()

    /** The ids removed, in order. */
    public val removals: MutableList<String> = mutableListOf()

    /** The ids checked for an update, in order. */
    public val updateChecks: MutableList<String> = mutableListOf()

    /** Each setting write, as source id, key and value. */
    public val settingWrites: MutableList<Triple<String, String, String>> = mutableListOf()

    /** How many sweeps ran. */
    public var sweeps: Int = 0
        private set

    override suspend fun install(
        repoUrl: String,
        listing: SourceListing,
    ): Outcome<InstalledSource> {
        installs += repoUrl to listing
        installGate?.await()
        installFailure?.let { return Outcome.Failure(it) }
        if (listing.contentRating == SourceContentRating.Restricted && !restrictedUnlocked) {
            return Outcome.Failure(
                AppError.Blocked("\"${listing.name}\" is a restricted-content source. Unlock restricted content in Settings first."),
            )
        }
        val source =
            InstalledSource(
                id = listing.id,
                name = listing.name,
                version = listing.version,
                repoUrl = repoUrl,
                medium = listing.medium,
                description = listing.description,
                website = listing.website,
                iconUrl = listing.iconUrl,
                rating = listing.contentRating,
                language = listing.language,
                sha256 = listing.sha256,
                hosts = listing.hosts,
                settingsSchema = listing.settingsSchema,
            )
        installed.add(source)
        return Outcome.Success(installed.get(listing.id) ?: source)
    }

    override suspend fun remove(sourceId: String): Outcome<Unit> {
        removals += sourceId
        removeGate?.await()
        removeFailure?.let { return Outcome.Failure(it) }
        settings?.clear(sourceId)
        installed.remove(sourceId)
        return Outcome.Success(Unit)
    }

    override suspend fun checkForUpdate(source: InstalledSource): Outcome<UpdateCheckOutcome> {
        updateChecks += source.id
        checkForUpdateGate?.await()
        return checkForUpdateResult
    }

    override suspend fun checkForUpdates(): UpdateSweepResult {
        sweeps += 1
        sweepGate?.await()
        return sweepResult
    }

    override suspend fun setSetting(
        sourceId: String,
        key: String,
        value: String,
    ): Outcome<Unit> {
        settingWrites += Triple(sourceId, key, value)
        settingGate?.await()
        settingFailure?.let { return Outcome.Failure(it) }
        return settings?.set(sourceId, key, value) ?: Outcome.Success(Unit)
    }
}
