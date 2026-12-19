package moe.boundless.desktop.ui.reader.comic

import moe.boundless.core.model.reader.BorderCrop
import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.CropInsets

/** Whether and how a page loses its border. */
internal sealed interface CropPlan {
    /** The page is shown whole. */
    data object Off : CropPlan

    /** [percent] off every edge. */
    data class Fixed(
        val percent: Double,
    ) : CropPlan

    /** The border is scanned per page, and [fallbackPercent] shows until the scan lands. */
    data class Auto(
        val fallbackPercent: Double,
    ) : CropPlan

    /** The rules that pick a plan. */
    companion object {
        /**
         * The plan for a long strip or a paged layout. Crop Borders is the paged switch and Crop in Long Strip is the strip's own,
         * which follows Crop Borders until it is set, so a save from before the split crops both.
         */
        fun of(
            settings: ComicReaderSettings,
            strip: Boolean,
        ): CropPlan =
            when {
                !(if (strip) settings.cropLongStrip else settings.cropBorders) -> Off
                settings.autoDetectCropAmount -> Auto(settings.cropAmount)
                else -> Fixed(settings.cropAmount)
            }
    }
}

/** A crop as a draw: scale the page by [scale] about the point ([pivotX], [pivotY]), fractions of the box, and clip to the box. */
internal data class CropDraw(
    val scale: Double,
    val pivotX: Double,
    val pivotY: Double,
)

/** The crop arithmetic over the shared [BorderCrop]. */
internal object CropMath {
    /** The draw of a fixed percent crop about the centre, or null when there is nothing to crop. */
    fun fixed(percent: Double): CropDraw? {
        val scale = BorderCrop.fixedPercentScale(percent)
        return if (scale <= 1.0) null else CropDraw(scale, 0.5, 0.5)
    }

    /** The draw of a scanned crop, or null for a page with no border on either axis. */
    fun scanned(insets: CropInsets): CropDraw? {
        val transform = BorderCrop.transformFor(insets)
        if (transform.scale <= 1.0) return null
        // The shared anchors run from -1 (left, top) to 1 (right, bottom), as a Flutter Alignment does.
        return CropDraw(transform.scale, (transform.alignX + 1) / 2, (transform.alignY + 1) / 2)
    }

    /** The draw while the scan runs or when it came back empty: the fixed fallback. */
    fun draw(
        plan: CropPlan,
        scan: CropInsets?,
    ): CropDraw? =
        when (plan) {
            CropPlan.Off -> null
            is CropPlan.Fixed -> fixed(plan.percent)
            is CropPlan.Auto -> if (scan != null) scanned(scan) else fixed(plan.fallbackPercent)
        }
}
