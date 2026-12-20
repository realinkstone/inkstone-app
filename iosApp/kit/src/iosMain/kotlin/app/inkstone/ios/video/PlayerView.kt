package app.inkstone.ios.video

import kotlinx.cinterop.ExperimentalForeignApi
import platform.AVFoundation.AVLayerVideoGravityResizeAspect
import platform.AVFoundation.AVLayerVideoGravityResizeAspectFill
import platform.AVFoundation.AVPlayer
import platform.AVFoundation.AVPlayerLayer
import platform.AVKit.AVPictureInPictureController
import platform.AVKit.AVRoutePickerView
import platform.CoreGraphics.CGRectMake
import platform.QuartzCore.CATransaction
import platform.UIKit.UIColor
import platform.UIKit.UIView

/**
 * The picture: an AVPlayerLayer that follows the view's size, and the AirPlay button the player presses for its menu. Leaving the app
 * while the video plays carries the picture into the system's small window, which the system draws and controls itself.
 */
@OptIn(ExperimentalForeignApi::class)
internal class PlayerView(
    player: AVPlayer,
) : UIView(frame = CGRectMake(0.0, 0.0, 0.0, 0.0)) {
    private val picture: AVPlayerLayer = AVPlayerLayer.playerLayerWithPlayer(player)
    val routes: AVRoutePickerView = AVRoutePickerView(frame = CGRectMake(0.0, 0.0, 1.0, 1.0))

    // Kept for as long as the view is: the system drops the small window when its controller goes.
    private val small: AVPictureInPictureController? =
        if (AVPictureInPictureController.isPictureInPictureSupported()) {
            AVPictureInPictureController(playerLayer = picture).also { it.canStartPictureInPictureAutomaticallyFromInline = true }
        } else {
            null
        }

    /** Covers the whole view and trims what runs over, instead of showing the whole picture with bars. */
    var fill: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            picture.videoGravity = if (value) AVLayerVideoGravityResizeAspectFill else AVLayerVideoGravityResizeAspect
        }

    init {
        backgroundColor = UIColor.blackColor
        picture.videoGravity = AVLayerVideoGravityResizeAspect
        layer.addSublayer(picture)
        // Nearly invisible but still on screen, which the system needs to open its menu from it.
        routes.alpha = 0.02
        addSubview(routes)
    }

    override fun layoutSubviews() {
        super.layoutSubviews()
        CATransaction.begin()
        CATransaction.setDisableActions(true)
        picture.frame = bounds
        CATransaction.commit()
    }
}
