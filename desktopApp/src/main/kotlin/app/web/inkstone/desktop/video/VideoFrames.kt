package app.web.inkstone.desktop.video

import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.flow.StateFlow

/** A player whose frames the desktop surface pulls once a display frame and draws under the app's own controls. */
internal interface VideoFrames {
    /** The newest frame, or the last one when no new frame is due. */
    fun frame(): ImageBitmap?

    /** Words to draw under the picture when the player does not draw them itself. */
    val cue: StateFlow<String?>

    /** How wide the surface is in pixels, so frames need not be larger. */
    fun viewWidth(px: Int) {}
}
