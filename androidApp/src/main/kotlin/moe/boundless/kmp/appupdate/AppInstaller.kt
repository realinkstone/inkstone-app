package moe.boundless.kmp.appupdate

import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import moe.boundless.core.model.updates.UpdateAsset
import moe.boundless.core.model.updates.UpdateInfo
import moe.boundless.kmp.BuildConfig
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** Where an update stands while the app gets it. */
internal sealed interface UpdateProgress {
    data object Idle : UpdateProgress

    data class Downloading(
        val percent: Int,
    ) : UpdateProgress

    /** The reader has to allow this app to install apps; the settings page is open and tapping Update again carries on. */
    data object NeedsPermission : UpdateProgress

    data object Installing : UpdateProgress

    data object Failed : UpdateProgress
}

/**
 * Gets the newer release onto the phone without sending the reader to a browser.
 *
 * The GitHub APK build ([BuildConfig.SELF_UPDATE]) downloads the APK that fits the phone's processor from the release, checks it against
 * the release's SHA256SUMS.txt, and hands it to the system installer, which asks the reader to confirm. The Play build cannot do that (Play
 * does not allow an app to install its own update), so it opens its Play listing, where the reader presses Update.
 */
internal object AppInstaller {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutableState = MutableStateFlow<UpdateProgress>(UpdateProgress.Idle)
    private var job: Job? = null
    private var downloaded: File? = null

    val state: StateFlow<UpdateProgress> = mutableState.asStateFlow()

    /** Starts the update, or carries it on from the permission page. Does nothing while a download or an install is running. */
    fun start(
        context: Context,
        update: UpdateInfo,
    ) {
        if (!BuildConfig.SELF_UPDATE) {
            openStore(context)
            return
        }
        val app = context.applicationContext
        if (state.value is UpdateProgress.Downloading || state.value is UpdateProgress.Installing) return
        val ready = downloaded?.takeIf { it.exists() }
        if (ready != null) {
            install(app, ready)
            return
        }
        job =
            scope.launch {
                runCatching { fetch(app, update) }
                    .onSuccess { install(app, it) }
                    .onFailure {
                        downloaded = null
                        mutableState.value = UpdateProgress.Failed
                    }
            }
    }

    /** Clears what an earlier update left in the cache. */
    fun cleanup(context: Context) {
        if (state.value is UpdateProgress.Idle) File(context.cacheDir, DIR).deleteRecursively()
    }

    internal fun onInstallFailed() {
        mutableState.value = UpdateProgress.Failed
    }

    private fun openStore(context: Context) {
        val app = context.applicationContext
        val id = app.packageName
        val market = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$id")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            app.startActivity(market)
        } catch (e: ActivityNotFoundException) {
            app.startActivity(
                Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse("https://play.google.com/store/apps/details?id=$id"),
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

    // Downloads the APK that fits this phone and checks it against the release's SHA256SUMS.txt. Throws on anything off.
    private fun fetch(
        context: Context,
        update: UpdateInfo,
    ): File {
        val apk = chooseApk(update.assets) ?: error("no apk in the release")
        val sums = update.assets.firstOrNull { it.name == SUMS_NAME } ?: error("no checksums in the release")
        val expected =
            readText(sums.url)
                .lineSequence()
                .map { it.trim().split(Regex("\\s+"), limit = 2) }
                .firstOrNull { it.size == 2 && it[1].removePrefix("*").trim() == apk.name }
                ?.get(0)
                ?.lowercase() ?: error("no checksum for ${apk.name}")
        val dir = File(context.cacheDir, DIR).apply { mkdirs() }
        val target = File(dir, apk.name)
        val part = File(dir, "${apk.name}.part")
        mutableState.value = UpdateProgress.Downloading(0)
        val digest = MessageDigest.getInstance("SHA-256")
        open(apk.url).inputStream.use { input ->
            part.outputStream().use { out ->
                val buffer = ByteArray(BUFFER)
                var total = 0L
                var shown = -1
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    out.write(buffer, 0, read)
                    digest.update(buffer, 0, read)
                    total += read
                    val percent = if (apk.size > 0) (total * 100 / apk.size).toInt().coerceIn(0, 100) else 0
                    if (percent != shown) {
                        shown = percent
                        mutableState.value = UpdateProgress.Downloading(percent)
                    }
                }
            }
        }
        val actual = digest.digest().joinToString("") { "%02x".format(it) }
        if (actual != expected) {
            part.delete()
            error("checksum mismatch")
        }
        target.delete()
        check(part.renameTo(target)) { "could not keep the download" }
        downloaded = target
        return target
    }

    // The APK for this phone's processor, or the universal one.
    private fun chooseApk(assets: List<UpdateAsset>): UpdateAsset? {
        val apks = assets.filter { it.name.endsWith(".apk") }
        for (abi in Build.SUPPORTED_ABIS) {
            val tag =
                when (abi) {
                    "arm64-v8a" -> "arm64"
                    "armeabi-v7a" -> "arm32"
                    "x86_64" -> "x86_64"
                    else -> null
                } ?: continue
            apks.firstOrNull { it.name.endsWith("-$tag.apk") }?.let { return it }
        }
        return apks.firstOrNull { it.name.endsWith("-universal.apk") }
    }

    private fun open(url: String): HttpURLConnection {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = TIMEOUT
        connection.readTimeout = TIMEOUT
        connection.instanceFollowRedirects = true
        connection.setRequestProperty("User-Agent", "Inkstone-Android")
        check(connection.responseCode == HttpURLConnection.HTTP_OK) { "http ${connection.responseCode}" }
        return connection
    }

    private fun readText(url: String): String = open(url).inputStream.use { it.readBytes().decodeToString() }

    /** Hands a verified APK to the system installer, or opens the page where the person allows Inkstone to install apps. */
    internal fun install(
        context: Context,
        file: File,
    ) {
        if (!context.packageManager.canRequestPackageInstalls()) {
            mutableState.value = UpdateProgress.NeedsPermission
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            return
        }
        runCatching {
            val installer = context.packageManager.packageInstaller
            val id = installer.createSession(PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL))
            installer.openSession(id).use { session ->
                file.inputStream().use { input ->
                    session.openWrite("boundless.apk", 0, file.length()).use { out ->
                        input.copyTo(out)
                        session.fsync(out)
                    }
                }
                val result = Intent(context, InstallResultReceiver::class.java).setPackage(context.packageName)
                // Mutable, because the system adds the status and the confirm screen to this intent.
                val pending =
                    PendingIntent.getBroadcast(
                        context,
                        id,
                        result,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
                    )
                session.commit(pending.intentSender)
            }
            mutableState.value = UpdateProgress.Installing
        }.onFailure { mutableState.value = UpdateProgress.Failed }
    }

    private const val DIR = "updates"
    private const val SUMS_NAME = "SHA256SUMS.txt"
    private const val BUFFER = 64 * 1024
    private const val TIMEOUT = 20_000
}

/** The system's answer to the install session: it asks the reader to confirm the update, or says it failed. */
internal class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm =
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(Intent.EXTRA_INTENT)
                    }
                confirm?.let { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }

            PackageInstaller.STATUS_SUCCESS -> {
                // The app is replaced and restarts; nothing to show.
            }

            else -> {
                AppInstaller.onInstallFailed()
            }
        }
    }
}
