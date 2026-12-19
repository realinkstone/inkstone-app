package moe.boundless.feature.backup.drive

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import moe.boundless.core.common.IdSequence
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.common.UserMessage
import moe.boundless.core.model.backup.DriveAutoBackupSettings
import moe.boundless.core.model.backup.DriveBackupEvery
import moe.boundless.core.preferences.DriveAutoBackupPreferences
import moe.boundless.core.preferences.DriveBackupPreferences

/** Everything the Google Drive backup page shows. */
public data class DriveBackupUiState(
    val isLoaded: Boolean = false,
    /** False on a build that cannot reach Google Drive. */
    val supported: Boolean = true,
    /** The signed in account, or null. */
    val account: DriveAccount? = null,
    /** The backup in Drive, or null when there is none or it has not been read yet. */
    val latest: DriveFile? = null,
    val busy: Busy = Busy.None,
    val message: UserMessage? = null,
    /** True when this build keeps imported files and can send them to Drive. */
    val localAvailable: Boolean = false,
    /** The choice to send the files of Local Files with the backup and bring them back with a restore. */
    val includeLocalFiles: Boolean = false,
    /** The titles of Local Files on this device, or null when none. */
    val localOnDevice: LocalFilesSummary? = null,
    /** What Drive holds of Local Files, or null when nothing. */
    val localInDrive: LocalFilesSummary? = null,
    /** Which title is going to or coming from Drive, while a pass over the local files runs. */
    val progress: String? = null,
    /** Automatic backup to Drive: on or off, how often, and when it last went. */
    val autoBackup: DriveAutoBackupSettings = DriveAutoBackupSettings(),
) {
    /** What the page is waiting on. */
    public enum class Busy { None, SigningIn, BackingUp, Restoring }

    /** The buttons can be used: signed in, and nothing is running. */
    val canAct: Boolean get() = account != null && busy == Busy.None
}

/** What the reader can do on the Google Drive backup page. */
public sealed interface DriveBackupEvent {
    /** Reads the account and the backup in Drive again. */
    public data object Refresh : DriveBackupEvent

    public data object SignIn : DriveBackupEvent

    public data object SignOut : DriveBackupEvent

    public data object BackUp : DriveBackupEvent

    public data object Restore : DriveBackupEvent

    public data class SetIncludeLocalFiles(
        val value: Boolean,
    ) : DriveBackupEvent

    /** Turns automatic backup to Drive on or off. */
    public data class SetAutoEnabled(
        val value: Boolean,
    ) : DriveBackupEvent

    /** Chooses how often the automatic backup goes. */
    public data class SetAutoEvery(
        val every: DriveBackupEvery,
    ) : DriveBackupEvent

    public data object DismissMessage : DriveBackupEvent
}

/** The Google Drive backup page: sign in, back up now, restore. */
public class DriveBackupViewModel internal constructor(
    private val service: DriveBackupService,
    private val preferences: DriveBackupPreferences,
    private val autoPreferences: DriveAutoBackupPreferences? = null,
) : ScreenViewModel<DriveBackupUiState, DriveBackupEvent>() {
    private val mutableState =
        MutableStateFlow(DriveBackupUiState(supported = service.supported, localAvailable = service.canIncludeLocalFiles))
    override val state: StateFlow<DriveBackupUiState> = mutableState.asStateFlow()
    private val ids = IdSequence()

    init {
        refresh()
        viewModelScope.launch {
            preferences.includeLocalFiles.collect { value -> mutableState.update { it.copy(includeLocalFiles = value) } }
        }
        autoPreferences?.let { auto ->
            viewModelScope.launch { auto.settings.collect { value -> mutableState.update { it.copy(autoBackup = value) } } }
        }
    }

    override fun onEvent(event: DriveBackupEvent) {
        when (event) {
            DriveBackupEvent.Refresh -> refresh()
            DriveBackupEvent.SignIn -> signIn()
            DriveBackupEvent.SignOut -> signOut()
            DriveBackupEvent.BackUp -> backUp()
            DriveBackupEvent.Restore -> restore()
            is DriveBackupEvent.SetIncludeLocalFiles -> viewModelScope.launch { preferences.setIncludeLocalFiles(event.value) }
            is DriveBackupEvent.SetAutoEnabled -> viewModelScope.launch { autoPreferences?.update { it.copy(enabled = event.value) } }
            is DriveBackupEvent.SetAutoEvery -> viewModelScope.launch { autoPreferences?.update { it.copy(every = event.every) } }
            DriveBackupEvent.DismissMessage -> mutableState.update { it.copy(message = null) }
        }
    }

    private fun refresh() {
        viewModelScope.launch {
            val account = service.account()
            val latest = if (account == null) null else (service.latest() as? Outcome.Success)?.value
            mutableState.update { it.copy(isLoaded = true, account = account, latest = latest) }
            readLocal(account != null)
        }
    }

    private fun signIn() {
        if (mutableState.value.busy != DriveBackupUiState.Busy.None) return
        mutableState.update { it.copy(busy = DriveBackupUiState.Busy.SigningIn) }
        viewModelScope.launch {
            when (val result = service.signIn()) {
                is Outcome.Success -> {
                    val latest = (service.latest() as? Outcome.Success)?.value
                    mutableState.update { it.copy(busy = DriveBackupUiState.Busy.None, account = result.value, latest = latest) }
                    readLocal(signedIn = true)
                }

                is Outcome.Failure -> {
                    done(result.error.message, error = true)
                }
            }
        }
    }

    private fun signOut() {
        viewModelScope.launch {
            service.signOut()
            mutableState.update { it.copy(account = null, latest = null, localInDrive = null) }
        }
    }

    private fun backUp() {
        if (!mutableState.value.canAct) return
        mutableState.update { it.copy(busy = DriveBackupUiState.Busy.BackingUp) }
        viewModelScope.launch {
            when (val result = service.backUp()) {
                is Outcome.Success -> {
                    mutableState.update { it.copy(latest = result.value) }
                    val local = if (mutableState.value.includeLocalFiles && service.canIncludeLocalFiles) sendLocal() else null
                    readLocal(signedIn = true)
                    done("Backed up to Google Drive.${local?.first.orEmpty()}", error = local?.second == true)
                }

                is Outcome.Failure -> {
                    done(result.error.message, error = true)
                }
            }
        }
    }

    private fun restore() {
        if (!mutableState.value.canAct) return
        mutableState.update { it.copy(busy = DriveBackupUiState.Busy.Restoring) }
        viewModelScope.launch {
            when (val result = service.restore()) {
                is Outcome.Success -> {
                    val added = result.value.summary?.totalAdded ?: 0
                    val local = if (mutableState.value.includeLocalFiles && service.canIncludeLocalFiles) fetchLocal() else null
                    readLocal(signedIn = true)
                    done(
                        (
                            if (added ==
                                0
                            ) {
                                "Restored. Nothing new to add."
                            } else {
                                "Restored. Added $added."
                            }
                        ) + local?.first.orEmpty(),
                        error =
                            local?.second == true,
                    )
                }

                is Outcome.Failure -> {
                    done(result.error.message, error = true)
                }
            }
        }
    }

    private suspend fun sendLocal(): Pair<String, Boolean> =
        when (val sent = service.backUpLocalFiles { text -> mutableState.update { it.copy(progress = text) } }) {
            is Outcome.Failure -> {
                " Local files were not sent: ${sent.error.message}" to true
            }

            is Outcome.Success -> {
                val r = sent.value
                when {
                    r.failed > 0 -> " Local files: ${r.done} sent, ${r.failed} not sent (${r.firstError})." to true
                    r.done == 0 -> " Local files were already up to date." to false
                    else -> " Local files: ${r.done} sent." to false
                }
            }
        }

    private suspend fun fetchLocal(): Pair<String, Boolean> =
        when (val got = service.restoreLocalFiles { text -> mutableState.update { it.copy(progress = text) } }) {
            is Outcome.Failure -> {
                " Local files were not restored: ${got.error.message}" to true
            }

            is Outcome.Success -> {
                val r = got.value
                when {
                    r.failed > 0 -> " Local files: ${r.done} restored, ${r.failed} not restored (${r.firstError})." to true
                    r.done == 0 && r.unchanged == 0 -> " Google Drive holds no local files." to false
                    r.done == 0 -> " Local files are already here." to false
                    else -> " Local files: ${r.done} restored." to false
                }
            }
        }

    private suspend fun readLocal(signedIn: Boolean) {
        if (!service.canIncludeLocalFiles) return
        val onDevice = service.localOnDevice()?.takeIf { it.titles > 0 }
        val inDrive = if (signedIn) service.localInDrive() else null
        mutableState.update { it.copy(localOnDevice = onDevice, localInDrive = inDrive) }
    }

    private fun done(
        text: String,
        error: Boolean,
    ) {
        mutableState.update {
            it.copy(busy = DriveBackupUiState.Busy.None, progress = null, message = UserMessage(ids.next(), text, isError = error))
        }
    }
}
