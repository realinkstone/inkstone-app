package moe.boundless.kmp.settings

import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import kotlinx.coroutines.flow.first
import moe.boundless.core.preferences.AppLanguagePreferences
import java.util.Locale

/**
 * The app's chosen language on Android. From Android 13 the system keeps it (the app's own Languages page and the system's App
 * languages page both set it) and redraws the app itself; before that the activity's context carries it and the activity is recreated.
 */
internal object AppLanguageContext {
    /** Whether the system holds the choice (Android 13 and later). */
    val systemOwned: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    /** [base] with [tag] as its language, or [base] itself for the device's. */
    fun wrap(
        base: Context,
        tag: String?,
    ): Context {
        if (tag.isNullOrBlank()) return base
        val configuration = Configuration(base.resources.configuration)
        configuration.setLocales(LocaleList(Locale.forLanguageTag(tag)))
        return base.createConfigurationContext(configuration)
    }

    /** Saves a choice made on the system's App languages page, the latest word since every choice here is handed to it at once. */
    suspend fun adoptSystemChoice(
        context: Context,
        preferences: AppLanguagePreferences,
    ) {
        if (!systemOwned) return
        val system = systemTag(context)
        if (system != preferences.language.first()) preferences.setLanguage(system)
    }

    /** Hands [tag] to the system, which redraws the app in it; false before Android 13, where the caller recreates the activity. */
    fun handToSystem(
        context: Context,
        tag: String?,
    ): Boolean {
        if (!systemOwned) return false
        if (systemTag(context) != tag) {
            context.getSystemService(LocaleManager::class.java).applicationLocales = LocaleList.forLanguageTags(tag.orEmpty())
        }
        return true
    }

    private fun systemTag(context: Context): String? =
        if (systemOwned) {
            context
                .getSystemService(LocaleManager::class.java)
                .applicationLocales
                .toLanguageTags()
                .ifBlank { null }
        } else {
            null
        }
}
