package moe.boundless.kmp.security

import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import androidx.core.content.ContextCompat
import kotlinx.coroutines.suspendCancellableCoroutine
import moe.boundless.feature.security.DeviceAuth
import java.lang.ref.WeakReference
import kotlin.coroutines.resume

/**
 * The device's own authentication on Android, over the platform [BiometricPrompt] (API 28 and up), which needs no fragment host.
 * The prompt is shown on the activity in front, which [attach] hands over. Below API 28, with no activity, with nothing enrolled or
 * for any refusal it returns false, and the PIN pad stays the way in.
 */
internal class AndroidDeviceAuth(
    private val context: Context,
    private val biometricName: String,
) : DeviceAuth {
    private var activity: WeakReference<Activity>? = null

    /** The activity the prompt is shown on, while it is alive. */
    fun attach(activity: Activity) {
        this.activity = WeakReference(activity)
    }

    /** Forgets [activity] if it is the one attached. */
    fun detach(activity: Activity) {
        if (this.activity?.get() === activity) this.activity = null
    }

    override suspend fun biometricName(): String = biometricName

    override suspend fun canUseBiometric(): Boolean =
        runCatching {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return@runCatching hasBiometricHardware()
            val manager = context.getSystemService(BiometricManager::class.java) ?: return@runCatching false
            manager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS
        }.getOrDefault(false)

    override suspend fun authenticate(
        reason: String,
        allowDeviceCredential: Boolean,
    ): Boolean {
        val host = activity?.get() ?: return false
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
        return suspendCancellableCoroutine { continuation ->
            val signal = CancellationSignal()
            continuation.invokeOnCancellation { signal.cancel() }
            val callback =
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        if (continuation.isActive) continuation.resume(true)
                    }

                    override fun onAuthenticationError(
                        errorCode: Int,
                        errString: CharSequence,
                    ) {
                        if (continuation.isActive) continuation.resume(false)
                    }
                }
            runCatching {
                val builder = BiometricPrompt.Builder(host).setTitle(reason)
                // The device credential as a fallback came with Android 10; on Android 9 the prompt keeps its cancel button.
                if (allowDeviceCredential && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        builder.setAllowedAuthenticators(
                            BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL,
                        )
                    } else {
                        @Suppress("DEPRECATION")
                        builder.setDeviceCredentialAllowed(true)
                    }
                } else {
                    builder.setNegativeButton(host.getString(android.R.string.cancel), ContextCompat.getMainExecutor(host)) { _, _ ->
                        if (continuation.isActive) continuation.resume(false)
                    }
                }
                builder.build().authenticate(signal, ContextCompat.getMainExecutor(host), callback)
            }.onFailure { if (continuation.isActive) continuation.resume(false) }
        }
    }

    private fun hasBiometricHardware(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
            (
                context.packageManager.hasSystemFeature(PackageManager.FEATURE_FINGERPRINT) ||
                    context.packageManager.hasSystemFeature(PackageManager.FEATURE_FACE) ||
                    context.packageManager.hasSystemFeature(PackageManager.FEATURE_IRIS)
            )
}
