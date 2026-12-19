package moe.boundless.kmp.reader.comic

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

/** Whether a vertical fold or hinge splits the window of the reader, which Dual Page on Foldables pairs pages across. */
internal object FoldWatcher {
    fun verticalFold(context: Context): Flow<Boolean> {
        val activity =
            generateSequence(context) { (it as? ContextWrapper)?.baseContext }.filterIsInstance<Activity>().firstOrNull()
                ?: return flowOf(false)
        return WindowInfoTracker
            .getOrCreate(activity)
            .windowLayoutInfo(activity)
            .map { info -> info.displayFeatures.any { it is FoldingFeature && it.orientation == FoldingFeature.Orientation.VERTICAL } }
            .distinctUntilChanged()
    }
}
