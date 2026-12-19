package moe.boundless.kmp.shortcuts

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import moe.boundless.core.common.runDetached
import moe.boundless.kmp.MainActivity
import moe.boundless.kmp.settings.appearance.icon.AppIcons

private const val TAG = "ShortcutPublisher"

/** Hands the shortcuts of [ShortcutSpecs] to the launcher. The few lines over `ShortcutManagerCompat.setDynamicShortcuts`. */
internal object ShortcutPublisher {
    /**
     * Replaces the app's dynamic shortcuts with [specs]. The call is a binder transaction, so it runs off the main thread. A launcher
     * that refuses is logged and nothing more: the shortcuts are a convenience, and the next layout change tries again.
     */
    suspend fun publish(
        context: Context,
        specs: List<ShortcutSpec>,
    ) {
        last = specs
        withContext(Dispatchers.IO) {
            runDetached(onFailure = { failure -> Log.w(TAG, "The home screen shortcuts were not published.", failure) }) {
                ShortcutManagerCompat.setDynamicShortcuts(context, specs.map { shortcutOf(context, it) })
            }
        }
    }

    // The shortcuts last published, so a change of the app icon can draw them again in its accent.
    private var last: List<ShortcutSpec> = emptyList()

    /** Publishes the same shortcuts again, for when the look they follow (the chosen app icon) has changed. */
    suspend fun republish(context: Context) {
        if (last.isNotEmpty()) publish(context, last)
    }

    private fun shortcutOf(
        context: Context,
        spec: ShortcutSpec,
    ): ShortcutInfoCompat =
        ShortcutInfoCompat
            .Builder(context, spec.id)
            .setShortLabel(context.getString(spec.labelRes))
            .setIcon(ShortcutIcons.render(context, spec.iconRes, AppIcons.current(context)))
            .setIntent(intentOf(context, spec))
            .build()

    // ACTION_MAIN, like the launcher icon: the tab is the extra, and the activity reads it in onCreate or onNewIntent.
    private fun intentOf(
        context: Context,
        spec: ShortcutSpec,
    ): Intent =
        Intent(Intent.ACTION_MAIN)
            .setClass(context, MainActivity::class.java)
            .putExtra(ShortcutSpecs.EXTRA_TAB, spec.tabExtra)
}
