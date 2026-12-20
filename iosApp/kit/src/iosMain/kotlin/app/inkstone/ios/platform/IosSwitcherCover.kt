package app.inkstone.ios.platform

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.useContents
import moe.boundless.core.model.design.AppearanceMode
import platform.CoreGraphics.CGAffineTransformMakeScale
import platform.CoreGraphics.CGPointMake
import platform.CoreGraphics.CGRectMake
import platform.QuartzCore.CAShapeLayer
import platform.UIKit.UIApplication
import platform.UIKit.UIBezierPath
import platform.UIKit.UIColor
import platform.UIKit.UIUserInterfaceStyle
import platform.UIKit.UIView
import platform.UIKit.UIViewAutoresizingFlexibleBottomMargin
import platform.UIKit.UIViewAutoresizingFlexibleHeight
import platform.UIKit.UIViewAutoresizingFlexibleLeftMargin
import platform.UIKit.UIViewAutoresizingFlexibleRightMargin
import platform.UIKit.UIViewAutoresizingFlexibleTopMargin
import platform.UIKit.UIViewAutoresizingFlexibleWidth
import platform.UIKit.UIWindow
import platform.UIKit.UIWindowScene
import kotlin.math.PI

/**
 * A plain sheet over the window while the app is not in front, so the app switcher's snapshot shows nothing of what was open: the
 * page of the app's own theme (paper in light, sumi in dark, black for AMOLED) with the Inkstone mark in the middle. It is a UIKit
 * view and not a Compose one, because the system takes the snapshot before Compose would draw another frame. Main thread only.
 */
@OptIn(ExperimentalForeignApi::class)
internal object IosSwitcherCover {
    private var cover: UIView? = null

    /** The saved appearance, kept current by the startup. System follows the window. */
    var mode: AppearanceMode = AppearanceMode.System

    fun show() {
        if (cover != null) return
        val window = window() ?: return
        val dark =
            when (mode) {
                AppearanceMode.System -> window.traitCollection.userInterfaceStyle == UIUserInterfaceStyle.UIUserInterfaceStyleDark
                AppearanceMode.Light -> false
                AppearanceMode.Dark, AppearanceMode.Amoled -> true
            }
        val page =
            when {
                mode == AppearanceMode.Amoled -> 0x000000
                dark -> SUMI
                else -> PAPER
            }
        val sheet =
            UIView(frame = window.bounds).apply {
                backgroundColor = color(page)
                autoresizingMask = UIViewAutoresizingFlexibleWidth or UIViewAutoresizingFlexibleHeight
                userInteractionEnabled = true
            }
        sheet.addSubview(mark(window, dark))
        window.addSubview(sheet)
        cover = sheet
    }

    fun hide() {
        cover?.removeFromSuperview()
        cover = null
    }

    // The mark as Ink draws it: the cream drop (with a faint ink edge on paper) and the vermilion seal, on a 36 by 46 box.
    private fun mark(
        window: UIWindow,
        dark: Boolean,
    ): UIView {
        val scale = MARK_HEIGHT / BOX_HEIGHT
        val width = BOX_WIDTH * scale
        val (midX, midY) = window.bounds.useContents { size.width / 2 to size.height / 2 }
        val view = UIView(frame = CGRectMake(midX - width / 2, midY - MARK_HEIGHT / 2, width, MARK_HEIGHT))
        view.autoresizingMask =
            UIViewAutoresizingFlexibleLeftMargin or UIViewAutoresizingFlexibleRightMargin or
            UIViewAutoresizingFlexibleTopMargin or UIViewAutoresizingFlexibleBottomMargin
        val fit = CGAffineTransformMakeScale(scale, scale)
        val drop =
            UIBezierPath.bezierPath().apply {
                moveToPoint(CGPointMake(15.0, 0.0))
                addCurveToPoint(CGPointMake(0.0, 31.0), controlPoint1 = CGPointMake(4.0, 15.0), controlPoint2 = CGPointMake(0.0, 24.0))
                addArcWithCenter(CGPointMake(15.0, 31.0), radius = 15.0, startAngle = PI, endAngle = 0.0, clockwise = false)
                addCurveToPoint(CGPointMake(15.0, 0.0), controlPoint1 = CGPointMake(30.0, 24.0), controlPoint2 = CGPointMake(26.0, 15.0))
                closePath()
                applyTransform(fit)
            }
        val seal =
            UIBezierPath.bezierPathWithOvalInRect(CGRectMake(18.0, 26.0, 18.0, 18.0)).apply { applyTransform(fit) }
        view.layer.addSublayer(
            CAShapeLayer().apply {
                path = drop.CGPath
                fillColor = color(PAPER).CGColor
                if (!dark) {
                    strokeColor = color(SUMI_INK, EDGE_ALPHA).CGColor
                    lineWidth = EDGE_WIDTH * scale
                }
            },
        )
        view.layer.addSublayer(
            CAShapeLayer().apply {
                path = seal.CGPath
                fillColor = color(SEAL).CGColor
            },
        )
        return view
    }

    private fun color(
        rgb: Int,
        alpha: Double = 1.0,
    ): UIColor =
        UIColor(
            red = (rgb shr 16 and 0xFF) / 255.0,
            green = (rgb shr 8 and 0xFF) / 255.0,
            blue = (rgb and 0xFF) / 255.0,
            alpha = alpha,
        )

    private fun window(): UIWindow? {
        val windows =
            UIApplication.sharedApplication.connectedScenes
                .filterIsInstance<UIWindowScene>()
                .flatMap { scene -> scene.windows.filterIsInstance<UIWindow>() }
        return windows.firstOrNull { it.keyWindow } ?: windows.firstOrNull()
    }

    // Ink's palette: the light page, the dark page, the ink of light text, and the seal.
    private const val PAPER = 0xF8F3E7
    private const val SUMI = 0x100E0B
    private const val SUMI_INK = 0x1A1712
    private const val SEAL = 0xB5342A
    private const val EDGE_ALPHA = 0.35
    private const val EDGE_WIDTH = 0.8
    private const val MARK_HEIGHT = 52.0
    private const val BOX_WIDTH = 36.0
    private const val BOX_HEIGHT = 46.0
}
