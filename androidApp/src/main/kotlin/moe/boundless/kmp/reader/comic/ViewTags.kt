package moe.boundless.kmp.reader.comic

import android.view.View
import androidx.core.view.AccessibilityDelegateCompat
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat

/**
 * Exposes a view to the benchmarks under a tag name. A Compose node gets its `testTag` as the resource id of its accessibility node;
 * a view has no such id, so this sets the same field by hand and `By.res(tag)` finds both alike. [name] may change while the view
 * lives (the first page is tagged as such only once it has a picture).
 */
internal class ResourceNameDelegate(
    var name: String?,
) : AccessibilityDelegateCompat() {
    override fun onInitializeAccessibilityNodeInfo(
        host: View,
        info: AccessibilityNodeInfoCompat,
    ) {
        super.onInitializeAccessibilityNodeInfo(host, info)
        name?.let { info.viewIdResourceName = it }
    }
}

/** Tags this view with [name] and returns the delegate, to rename it later. */
internal fun View.tagAs(name: String?): ResourceNameDelegate {
    val delegate = ResourceNameDelegate(name)
    ViewCompat.setAccessibilityDelegate(this, delegate)
    return delegate
}
