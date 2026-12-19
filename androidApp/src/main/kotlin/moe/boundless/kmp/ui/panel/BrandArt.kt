package moe.boundless.kmp.ui.panel

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.imageResource
import moe.boundless.kmp.R

/**
 * The logo for [BrandMark]: the app icon's own art, mipmapped and filtered high so a small mark keeps its page lines. The desktop
 * has its own in `DesktopKitShims`.
 */
@Composable
internal fun brandArt(): Painter {
    val bitmap = ImageBitmap.imageResource(R.drawable.ic_launcher_art)
    return remember(bitmap) {
        bitmap.asAndroidBitmap().setHasMipMap(true)
        BitmapPainter(bitmap, filterQuality = FilterQuality.High)
    }
}
