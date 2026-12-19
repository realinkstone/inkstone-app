package moe.boundless.feature.tracking

import moe.boundless.core.model.tracking.TrackerId
import moe.boundless.core.security.SecretStore

/**
 * What a browser sign in keeps until the redirect comes back: the PKCE verifier, the OAuth state and when it began. Single use, and
 * good for [EXPIRY_MS] only: a redirect that arrives with nothing pending, with another state or late is not a sign in the reader began.
 */
internal class PendingAuth(
    private val store: SecretStore,
) {
    suspend fun keep(
        tracker: TrackerId,
        verifier: String?,
        state: String?,
        nowMs: Long,
    ) {
        clear(tracker)
        store.put(startedKey(tracker), nowMs.toString())
        verifier?.let { store.put(verifierKey(tracker), it) }
        state?.let { store.put(stateKey(tracker), it) }
    }

    suspend fun verifier(tracker: TrackerId): String? =
        (store.get(verifierKey(tracker)) as? moe.boundless.core.common.Outcome.Success)?.value

    suspend fun state(tracker: TrackerId): String? = (store.get(stateKey(tracker)) as? moe.boundless.core.common.Outcome.Success)?.value

    /** When the pending sign in began, or null when none is pending. */
    suspend fun startedAt(tracker: TrackerId): Long? =
        (store.get(startedKey(tracker)) as? moe.boundless.core.common.Outcome.Success)?.value?.toLongOrNull()

    suspend fun clear(tracker: TrackerId) {
        store.remove(verifierKey(tracker))
        store.remove(stateKey(tracker))
        store.remove(startedKey(tracker))
    }

    private fun startedKey(tracker: TrackerId) = "tracking.started.${tracker.storedName}"

    private fun verifierKey(tracker: TrackerId) = "tracking.pkce.${tracker.storedName}"

    private fun stateKey(tracker: TrackerId) = "tracking.state.${tracker.storedName}"

    internal companion object {
        /** How long a sign in may take from the browser opening to the redirect. */
        const val EXPIRY_MS: Long = 10 * 60 * 1000L

        /** True when a sign in begun at [startedAt] is still within [EXPIRY_MS] at [nowMs]. A clock that went back fails it. */
        fun isFresh(
            startedAt: Long?,
            nowMs: Long,
        ): Boolean = startedAt != null && nowMs - startedAt in 0..EXPIRY_MS

        /** True when a redirect carries the state we sent and, if both name an issuer, the one we expect. */
        fun matches(
            expectedState: String?,
            returnedState: String?,
            returnedIssuer: String?,
            expectedIssuer: String?,
        ): Boolean {
            if (expectedState.isNullOrEmpty()) return false
            if (returnedState != expectedState) return false
            if (returnedIssuer != null && expectedIssuer != null && returnedIssuer != expectedIssuer) return false
            return true
        }
    }
}
