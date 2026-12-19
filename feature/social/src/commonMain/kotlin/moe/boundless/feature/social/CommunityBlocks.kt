package moe.boundless.feature.social

import moe.boundless.core.model.community.JoinStatus
import moe.boundless.data.social.CommunityError

/** How a refusal from the server shows as a door state, so the guild page and the apply sheet tell cooldowns and bans the same way. */
public object CommunityBlocks {
    /** The door state a refusal means, or null when it is not about the door (a filter, a limit, a network fault). */
    public fun statusFor(error: CommunityError): JoinStatus? =
        when (error) {
            is CommunityError.Cooldown -> error.untilMillis?.let { JoinStatus.Cooldown(it) }
            is CommunityError.Banned -> JoinStatus.Banned
            is CommunityError.BarsNotMet -> JoinStatus.BarsNotMet(error.checks.filterNot { it.met }.ifEmpty { error.checks })
            is CommunityError.Pending -> JoinStatus.Pending
            is CommunityError.Full -> JoinStatus.Waitlisted
            else -> null
        }
}
