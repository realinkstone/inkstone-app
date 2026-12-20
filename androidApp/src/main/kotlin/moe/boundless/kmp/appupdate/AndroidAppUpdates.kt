package moe.boundless.kmp.appupdate

import android.content.Context
import android.net.ConnectivityManager
import android.os.Build
import app.inkstone.ui.app.update.AppUpdater
import app.inkstone.ui.app.update.AppUpdates
import app.inkstone.ui.app.update.InstallStart
import app.inkstone.ui.app.update.UpdateAction
import app.inkstone.ui.app.update.UpdateFiles
import app.inkstone.ui.app.update.UpdatePlatform
import app.inkstone.ui.app.update.UpdateProblem
import app.inkstone.ui.app.update.UpdateTarget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.withContext
import moe.boundless.core.model.updates.UpdateAsset
import moe.boundless.core.model.updates.UpdateInfo
import moe.boundless.feature.settings.updates.UpdateCenter
import moe.boundless.kmp.BuildConfig
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** The one updater of the Android app. Only the GitHub APK build has one: a store build is updated by its store. */
internal object AndroidAppUpdates {
    @Volatile
    private var updater: AppUpdates? = null

    @Synchronized
    fun get(context: Context): AppUpdates? {
        if (!BuildConfig.SELF_UPDATE) return null
        updater?.let { return it }
        val app = context.applicationContext
        val version = appVersionName(app).ifBlank { return null }
        val center =
            org.koin.mp.KoinPlatform
                .getKoin()
                .get<UpdateCenter>()
        val made =
            AppUpdater(
                currentVersion = version,
                platform = AndroidUpdatePlatform(app),
                releases = center::check,
                scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
            )
        made.start()
        updater = made
        return made
    }
}

/**
 * Downloads the APK for this phone's processor into the app's cache, checks it against the release's SHA256SUMS.txt, and hands
 * it to the system installer through [AppInstaller], which asks the person to confirm. On a metered network nothing downloads
 * until the person asks.
 */
internal class AndroidUpdatePlatform(
    private val context: Context,
) : UpdatePlatform {
    private val directory = File(context.cacheDir, DIR)

    override val action: UpdateAction = UpdateAction.Install

    override fun pick(update: UpdateInfo): UpdateAsset? =
        UpdateFiles.pick(update.assets, UpdateTarget.Android(Build.SUPPORTED_ABIS.toList()))

    override fun mayDownloadQuietly(): Boolean {
        val connectivity = context.getSystemService(ConnectivityManager::class.java) ?: return false
        return !connectivity.isActiveNetworkMetered
    }

    override suspend fun readText(url: String): String =
        withContext(Dispatchers.IO) {
            if (!UpdateFiles.isTrustedUrl(url)) throw IOException("not a GitHub address")
            open(url).let { connection ->
                try {
                    connection.inputStream.use { it.readBytes().decodeToString() }
                } finally {
                    connection.disconnect()
                }
            }
        }

    override suspend fun download(
        asset: UpdateAsset,
        sha256: String,
        onProgress: (Float?) -> Unit,
    ): String =
        withContext(Dispatchers.IO) {
            if (!UpdateFiles.isTrustedUrl(asset.url)) throw IOException("not a GitHub address")
            val name = asset.name.substringAfterLast('/').substringAfterLast('\\')
            if (name.isBlank() || name.startsWith(".")) throw IOException("not a file name")
            directory.mkdirs()
            val target = File(directory, name)
            // An APK verified on an earlier run is kept.
            if (target.isFile && UpdateFiles.matches(sha256Of(target), sha256)) return@withContext target.absolutePath
            val part = File(directory, "$name.part")
            val connection = open(asset.url)
            val digest = MessageDigest.getInstance("SHA-256")
            try {
                val total = asset.size.takeIf { it > 0 } ?: connection.contentLengthLong
                var done = 0L
                connection.inputStream.use { input ->
                    part.outputStream().use { output ->
                        val buffer = ByteArray(BUFFER)
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            digest.update(buffer, 0, read)
                            done += read
                            onProgress(if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else null)
                        }
                    }
                }
            } catch (e: IOException) {
                part.delete()
                throw e
            } finally {
                connection.disconnect()
            }
            if (!UpdateFiles.matches(hex(digest.digest()), sha256)) {
                part.delete()
                throw UpdateProblem("The download did not match its checksum and was deleted. Inkstone tries again later.")
            }
            target.delete()
            if (!part.renameTo(target)) throw IOException("could not keep the download")
            target.absolutePath
        }

    override suspend fun install(file: String): InstallStart =
        withContext(Dispatchers.IO) {
            val apk = File(file)
            if (!apk.isFile) return@withContext InstallStart.Missing
            AppInstaller.install(context, apk)
            when (AppInstaller.state.value) {
                UpdateProgress.NeedsPermission -> InstallStart.NeedsPermission
                UpdateProgress.Installing -> InstallStart.Started
                else -> InstallStart.Failed
            }
        }

    override fun clean(keep: String?) {
        directory.listFiles()?.forEach { if (it.absolutePath != keep) it.delete() }
    }

    private fun open(url: String): HttpURLConnection {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = TIMEOUT
        connection.readTimeout = TIMEOUT
        connection.instanceFollowRedirects = true
        connection.setRequestProperty("User-Agent", "Inkstone-Android")
        val code = connection.responseCode
        if (code != HttpURLConnection.HTTP_OK) {
            connection.disconnect()
            throw IOException("HTTP $code")
        }
        return connection
    }

    private fun sha256Of(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(BUFFER)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return hex(digest.digest())
    }

    private fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }

    private companion object {
        const val DIR = "inkstone-update"
        const val BUFFER = 64 * 1024
        const val TIMEOUT = 20_000
    }
}
