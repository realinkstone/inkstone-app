package moe.boundless.kmp.drive

import android.app.Activity
import android.content.Intent
import android.content.IntentSender
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.CompletableDeferred
import java.lang.ref.WeakReference

/**
 * Lets the Drive store show Google's consent screen, which only an activity can launch. The activity registers itself in `onCreate`;
 * the store asks for a result and waits for it. Without an activity in front the answer is null.
 */
internal object DriveAuthBridge {
    private var launcher: WeakReference<(IntentSender) -> Unit>? = null
    private var pending: CompletableDeferred<Intent?>? = null

    fun attach(activity: ComponentActivity) {
        val registration =
            activity.registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result: ActivityResult ->
                pending?.complete(if (result.resultCode == Activity.RESULT_OK) result.data else null)
                pending = null
            }
        val start: (IntentSender) -> Unit = { sender -> registration.launch(IntentSenderRequest.Builder(sender).build()) }
        launcher = WeakReference(start)
        keep = start
        // The lambda holds the activity's launcher, so it goes with the activity: a destroyed one is not kept alive by this object.
        activity.lifecycle.addObserver(
            object : DefaultLifecycleObserver {
                override fun onDestroy(owner: LifecycleOwner) {
                    if (keep !== start) return
                    keep = null
                    launcher = null
                    pending?.complete(null)
                    pending = null
                }
            },
        )
    }

    // The registration lambda is held strongly here so the weak reference above stays valid for as long as the activity lives.
    private var keep: ((IntentSender) -> Unit)? = null

    /** Shows the consent screen for [sender] and returns what it sent back, or null when it was dismissed or there is no activity. */
    suspend fun resolve(sender: IntentSender): Intent? {
        val start = launcher?.get() ?: return null
        val answer = CompletableDeferred<Intent?>()
        pending = answer
        start(sender)
        return answer.await()
    }
}
