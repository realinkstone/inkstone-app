package moe.boundless.core.diagnostics

import android.app.ActivityManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Build
import android.os.StatFs
import android.webkit.WebView
import java.util.Locale

/** The report header of an Android install: the app and its build, the OS, the device, the screen and the WebView the sources run in. */
internal class AndroidReportHeader(
    private val context: Context,
) : ReportHeader {
    override fun lines(): List<String> {
        val metrics = context.resources.displayMetrics
        val webView = runCatching { WebView.getCurrentWebViewPackage() }.getOrNull()
        return buildList {
            add("App ID: ${context.packageName}")
            add("App version: ${version()}")
            add("OS: Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
            add("Device brand: ${Build.BRAND}")
            add("Device manufacturer: ${Build.MANUFACTURER}")
            add("Device name: ${Build.DEVICE}")
            add("Device model: ${Build.MODEL}")
            if (webView != null) add("WebView: ${webView.packageName} ${webView.versionName}")
            add(
                "Screen: ${metrics.widthPixels}x${metrics.heightPixels} px @${trim(
                    metrics.density,
                )}x, font scale ${trim(context.resources.configuration.fontScale)}",
            )
            add("Locale: ${Locale.getDefault().toLanguageTag()}")
            memoryLine()?.let { add(it) }
            storageLine()?.let { add(it) }
        }
    }

    private fun memoryLine(): String? =
        runCatching {
            val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val info = ActivityManager.MemoryInfo()
            manager.getMemoryInfo(info)
            val appMb = Runtime.getRuntime().let { (it.totalMemory() - it.freeMemory()) / MB }
            "Memory: ${info.availMem / MB} MB free of ${info.totalMem / MB} MB, low-memory state ${info.lowMemory}, app heap $appMb MB of ${Runtime.getRuntime().maxMemory() / MB} MB"
        }.getOrNull()

    private fun storageLine(): String? =
        runCatching {
            val stat = StatFs(context.filesDir.absolutePath)
            "Storage: ${stat.availableBytes / MB} MB free of ${stat.totalBytes / MB} MB"
        }.getOrNull()

    @Suppress("DEPRECATION")
    private fun version(): String {
        val info = runCatching { context.packageManager.getPackageInfo(context.packageName, 0) }.getOrNull() ?: return "unknown"
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode else info.versionCode.toLong()
        val debuggable = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
        return "${info.versionName} ($code, ${if (debuggable) "debug" else "release"})"
    }

    private companion object {
        const val MB = 1024L * 1024
    }

    private fun trim(value: Float): String =
        if (value ==
            value.toInt().toFloat()
        ) {
            value.toInt().toString()
        } else {
            "%.2f".format(Locale.ROOT, value)
        }
}
