package moe.boundless.feature.tracking

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import moe.boundless.core.common.Outcome
import moe.boundless.data.account.AccountRepository
import moe.boundless.data.tracking.TrackerCallbackInbox
import moe.boundless.data.tracking.TrackerSignInOutcome
import moe.boundless.data.tracking.TrackingService

/**
 * Starts tracking at launch: loads the accounts and links when a Boundless account signs in, drops them when it signs out, and
 * completes each browser sign in the inbox holds, telling how it ended. Started once by the app root.
 */
public class TrackingStarter internal constructor(
    private val inbox: TrackerCallbackInbox,
    private val service: TrackingService,
    private val accounts: AccountRepository,
    private val scope: CoroutineScope,
    private val automation: TrackAutomation? = null,
) {
    private var jobs: List<Job> = emptyList()

    /** Starts listening. A second call does nothing. */
    public fun start() {
        if (jobs.isNotEmpty()) return
        automation?.start()
        jobs =
            listOf(
                scope.launch {
                    accounts.signedIn.collect { signedIn -> if (signedIn) service.load() else service.clear() }
                },
                scope.launch {
                    inbox.callbacks.collect { callback ->
                        val outcome = service.complete(callback)
                        inbox.report(TrackerSignInOutcome(callback.tracker, (outcome as? Outcome.Failure)?.error?.message))
                    }
                },
            )
    }
}
