package moe.boundless.kmp.backup

import android.content.Context
import moe.boundless.data.backup.importers.flutter.FlutterAppData
import java.io.File

/**
 * What the Flutter version of the app left in this install: its shared preferences (`FlutterSharedPreferences`, every key under
 * `flutter.`) and its store files in `files/stores`. Nothing is written. The app ids are the same, so the files are already here.
 */
internal class AndroidFlutterAppData(
    context: Context,
) : FlutterAppData {
    private val app = context.applicationContext
    private val stores = File(app.filesDir, "stores")

    // Opened on first use: asking for a preferences file that is not there only reads, and nothing is created.
    private val prefs by lazy { app.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE) }

    override fun isPresent(): Boolean {
        val file = File(app.applicationInfo.dataDir, "shared_prefs/$PREFERENCES.xml")
        val inPrefs = file.isFile && prefs.all.keys.any { it.startsWith(PREFIX) }
        val inFiles = stores.isDirectory && stores.listFiles { f -> f.isFile && f.name.endsWith(".json") }?.isNotEmpty() == true
        return inPrefs || inFiles
    }

    override fun preference(key: String): String? = prefs.getString(PREFIX + key, null)

    override fun preferenceKeys(): Set<String> =
        prefs.all
            .filter {
                it.value is String && it.key.startsWith(PREFIX)
            }.keys
            .mapTo(HashSet()) { it.removePrefix(PREFIX) }

    // The file a save leaves, then the copy it set aside as previous, then the one it kept when the store left the preferences.
    override fun blob(key: String): String? =
        listOf(File(stores, "$key.json"), File(stores, "spare/$key.json.prev"), File(stores, "spare/$key.json.legacy"))
            .firstNotNullOfOrNull { file ->
                file.takeIf { it.isFile }?.let { runCatching { it.readText() }.getOrNull() }?.takeIf { it.isNotBlank() }
            }

    private companion object {
        const val PREFERENCES = "FlutterSharedPreferences"
        const val PREFIX = "flutter."
    }
}
