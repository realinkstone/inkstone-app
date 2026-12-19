package moe.boundless.desktop.app

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.runDetached
import moe.boundless.data.account.AccountRepository
import moe.boundless.feature.settings.account.AccountAutoSync
import org.koin.core.Koin
import java.awt.KeyboardFocusManager
import java.beans.PropertyChangeListener

/**
 * What the account needs once the object graph is up, as the Android application does at launch: the stored session is read (the
 * content rules lift the mature floor for a signed in reader, so this cannot wait for the Account page), the read marks begin to go
 * and come on their own, and they are brought again whenever the window comes to the front.
 *
 * The token is refreshed by the repository when it is next asked for, so nothing here renews it: a session within a minute of its
 * end is traded for a new one on the first call that needs it.
 */
internal class AccountStartup(
    private val accounts: AccountRepository,
    private val autoSync: AccountAutoSync,
    private val errorLog: ErrorLog,
    private val scope: CoroutineScope,
) {
    private var listener: PropertyChangeListener? = null

    constructor(koin: Koin, scope: CoroutineScope) : this(koin.get(), koin.get(), koin.get(), scope)

    /** Reads the session, starts the sync and listens for the window coming forward. A second call does nothing. */
    fun start() {
        if (listener != null) return
        scope.launch {
            runDetached(onFailure = { log("The account could not be restored.", it) }) { accounts.restore() }
        }
        autoSync.start()
        val coming =
            PropertyChangeListener { change ->
                // The active window goes from none to one when the app is brought to the front from another program.
                if (change.oldValue == null && change.newValue != null) autoSync.foregrounded()
            }
        listener = coming
        KeyboardFocusManager.getCurrentKeyboardFocusManager().addPropertyChangeListener(ACTIVE_WINDOW, coming)
    }

    /** Stops listening. The sync itself ends with the scope of the app. */
    fun stop() {
        listener?.let { KeyboardFocusManager.getCurrentKeyboardFocusManager().removePropertyChangeListener(ACTIVE_WINDOW, it) }
        listener = null
    }

    private fun log(
        text: String,
        failure: Exception,
    ) {
        errorLog.record("$text ${failure.message ?: failure}", LogLevel.Warning)
    }

    private companion object {
        const val ACTIVE_WINDOW = "activeWindow"
    }
}
