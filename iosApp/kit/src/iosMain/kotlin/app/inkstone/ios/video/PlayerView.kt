package app.inkstone.ios.video

import kotlinx.cinterop.ExperimentalForeignApi
import platform.AVFoundation.AVLayerVideoGravityResizeAspect
import platform.AVFoundation.AVPlayer
import platform.AVFoundation.AVPlayerLayer
import platform.AVKit.AVRoutePickerView
import platform.CoreGraphics.CGRectMake
import platform.QuartzCore.CATransaction
import platform.UIKit.UIColor
import platform.UIKit.UIView

/** The picture: an AVPlayerLayer that follows the view's size, and the AirPlay button the player presses for its menu. */
@OptIn(ExperimentalForeignApi::class)
internal class PlayerView(
    player: AVPlayer,
) : UIView(frame = CGRectMake(0.0, 0.0, 0.0, 0.0)) {
    private val picture: AVPlayerLayer = AVPlayerLayer.playerLayerWithPlayer(player)
    val routes: AVRoutePickerView = AVRoutePickerView(frame = CGRectMake(0.0, 0.0, 1.0, 1.0))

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
