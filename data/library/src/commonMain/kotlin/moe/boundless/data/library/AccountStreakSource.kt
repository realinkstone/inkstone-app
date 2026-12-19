package moe.boundless.data.library

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import moe.boundless.core.model.library.AccountStreak

/** The reading streak the signed in account holds on the server, which the Stats tab and the widgets show in place of a count made here. */
public interface AccountStreakSource {
    /** The account's streak, or null while nobody is signed in or it has not been read yet. */
    public val streak: Flow<AccountStreak?>

    /** Reads the streak again. A failure keeps what was read before. */
    public suspend fun refresh()
}

/** The source of a reader with no account: there is no streak but the one counted here. */
public object NoAccountStreak : AccountStreakSource {
    override val streak: Flow<AccountStreak?> = flowOf(null)

    override suspend fun refresh() {}
}
