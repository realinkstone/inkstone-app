package moe.boundless.kmp.ui.images

import android.content.Context
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.crossfade
import coil3.toBitmap
import kotlinx.coroutines.launch
import moe.boundless.core.images.ImageRef
import moe.boundless.ui.app.LocalCoverPixels

/**
 * The longest side, in pixels, a hidden cover is decoded at. Small enough that nothing of the picture is left but color and
 * rough shapes, whatever the Android version: the blur effect below does not exist before Android 12, so the decode itself is
 * what hides the cover.
 */
internal const val BLURRED_DECODE_PX: Int = 24

/** Keeps the decoded picture of a hidden cover apart from a sharp one of the same reference in the memory cache. */
internal const val BLURRED_CACHE_EXTRA: String = "blurred"

private val BlurRadius = 8.dp

/**
 * A cover, loaded at the size it is drawn (Coil measures the layout), with a neutral placeholder while it loads, when it
 * failed and when [ref] is null. [blurred] is for a title the content settings hide behind a blur: the picture is decoded at
 * [BLURRED_DECODE_PX] and, where the platform can, blurred on top, so it is hidden on every Android version. The caller
 * gives it its shape and aspect ratio through [modifier]. Pass [contentDescription] only when the cover says something its
 * card does not.
 */
@Composable
internal fun CoverImage(
    ref: ImageRef?,
    blurred: Boolean,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
) {
    if (ref == null || LocalInspectionMode.current) {
        ImagePlaceholderBox(modifier)
        return
    }
    val context = LocalContext.current
    val placeholder = rememberImagePlaceholder()
    // The size it is drawn at decides whether a sharper copy is worth making; a hidden cover is never made sharper.
    var drawn by remember { mutableStateOf(IntSize.Zero) }
    var sharperFailed by remember(ref) { mutableStateOf(false) }
    val sharper = if (blurred || sharperFailed) null else rememberSharperCover(ref, drawn)
    val upscaler = LocalUpscaleCovers.current?.service
    val scope = rememberCoroutineScope()
    val report = LocalCoverPixels.current
    val picture: Any = sharper ?: ref
    val model: Any =
        when {
            blurred -> {
                remember(ref) { blurredCoverRequest(context, ref) }
            }

            // Whoever asks for the pixels reads them, which a hardware bitmap does not allow.
            report != null -> {
                remember(picture) {
                    ImageRequest
                        .Builder(context)
                        .data(picture)
                        .allowHardware(false)
                        .build()
                }
            }

            // A cover arrives as a short fade from its placeholder, not a pop.
            else -> {
                remember(picture) {
                    ImageRequest
                        .Builder(context)
                        .data(picture)
                        .crossfade(COVER_FADE_MS)
                        .build()
                }
            }
        }
    AsyncImage(
        model = model,
        contentDescription = contentDescription,
        modifier = (if (blurred) modifier.blur(BlurRadius, BlurredEdgeTreatment.Rectangle) else modifier.onSizeChanged { drawn = it }),
        placeholder = placeholder,
        error = placeholder,
        fallback = placeholder,
        contentScale = ContentScale.Crop,
        onSuccess = { state ->
            report?.invoke(
                state.result.image
                    .toBitmap()
                    .asImageBitmap(),
            )
        },
        onError = {
            // A sharper copy that will not decode is dropped, and the original is shown.
            if (sharper != null && upscaler != null) {
                sharperFailed = true
                scope.launch { upscaler.forget(ref.url) }
            }
        },
    )
}

/**
 * A source's icon, [size] square with rounded corners, loaded at the pixels it covers. A null [ref], a failure and the time
 * before it arrives all show the neutral placeholder.
 */
@Composable
internal fun SourceIcon(
    ref: ImageRef?,
    size: Dp,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
) {
    val shaped = modifier.size(size).clip(RoundedCornerShape(size / 5))
    if (ref == null || LocalInspectionMode.current) {
        ImagePlaceholderBox(shaped)
        return
    }
    val context = LocalContext.current
    val placeholder = rememberImagePlaceholder()
    val sizePx = with(LocalDensity.current) { size.roundToPx() }
    val request =
        remember(ref, sizePx) {
            ImageRequest
                .Builder(context)
                .data(ref)
                .size(sizePx)
                .build()
        }
    AsyncImage(
        model = request,
        contentDescription = contentDescription,
        modifier = shaped,
        placeholder = placeholder,
        error = placeholder,
        fallback = placeholder,
        contentScale = ContentScale.Crop,
    )
}

private fun blurredCoverRequest(
    context: Context,
    ref: ImageRef,
): ImageRequest =
    ImageRequest
        .Builder(context)
        .data(ref)
        .size(BLURRED_DECODE_PX)
        .memoryCacheKeyExtra(BLURRED_CACHE_EXTRA, "1")
        .build()

private const val COVER_FADE_MS = 260
