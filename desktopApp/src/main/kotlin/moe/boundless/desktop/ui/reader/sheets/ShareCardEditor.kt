package moe.boundless.desktop.ui.reader.sheets

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import moe.boundless.core.model.reader.NovelReaderSettings
import moe.boundless.core.model.reader.novel.ExcerptCard
import moe.boundless.desktop.platform.LocalWindowFrame
import moe.boundless.desktop.reader.PageImages
import moe.boundless.desktop.ui.LocalNotices
import moe.boundless.desktop.ui.reader.ReaderText
import moe.boundless.desktop.ui.reader.novel.NovelLook
import moe.boundless.desktop.ui.reader.novel.ShareCardPicture
import moe.boundless.feature.reader.ShareCardRequest
import moe.boundless.ui.app.reader.MintShareCardEditor

/**
 * The Share as Card editor on the desktop: the shared editor draws the choices and [ShareCardPicture] the card. The preview is the
 * card at twice its size; Share asks where to keep the card three times its size as a PNG, since a desktop has no share sheet.
 */
@Composable
internal fun ShareCardEditor(
    request: ShareCardRequest,
    settings: NovelReaderSettings,
    onClose: () -> Unit,
    animate: Boolean,
) {
    val frame = LocalWindowFrame.current
    val notices = LocalNotices.current
    var failed by remember { mutableStateOf(false) }
    MintShareCardEditor(
        request = request,
        settings = settings,
        preview = { choice -> ShareCardPicture.render(request, choice, PREVIEW_SCALE) },
        onShare = { choice ->
            val bytes = ShareCardPicture.png(ShareCardPicture.render(request, choice, ExcerptCard.SHARE_SCALE.toFloat()))
            if (bytes == null) {
                failed = true
            } else {
                failed = false
                val saved = PageImages.saveAs(frame.parent, bytes, CARD_NAME)
                if (saved != null) {
                    notices(ReaderText.imageSaved(saved.fileName.toString()))
                    onClose()
                }
            }
        },
        onClose = onClose,
        failed = failed,
        fontFamily = { NovelLook.familyOf(it) },
        animate = animate,
    )
}

private const val PREVIEW_SCALE = 2f
private const val CARD_NAME = "Inkstone card.png"
