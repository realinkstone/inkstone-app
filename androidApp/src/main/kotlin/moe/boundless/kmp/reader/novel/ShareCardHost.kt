package moe.boundless.kmp.reader.novel

import android.app.Activity
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.model.reader.NovelFont
import moe.boundless.core.model.reader.NovelReaderSettings
import moe.boundless.core.model.reader.novel.ExcerptCard
import moe.boundless.feature.reader.ShareCardRequest
import moe.boundless.kmp.R
import moe.boundless.kmp.navigation.rememberReduceMotion
import moe.boundless.kmp.ui.MintHost
import moe.boundless.ui.app.reader.MintShareCardEditor
import moe.boundless.ui.app.reader.ShareCardChoice
import org.koin.mp.KoinPlatform

/**
 * The Share as Card editor (design 11.5) in Mint: the shared editor draws the choices and Android draws the card. The preview is the
 * card at 360 dp. Share writes the card at three times its size as a PNG in the cache directory and hands it to the system share
 * sheet; Android has no Save.
 */
@Composable
internal fun ShareCardHost(
    request: ShareCardRequest,
    settings: NovelReaderSettings,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val density = LocalDensity.current.density
    val scope = rememberCoroutineScope()
    val dispatchers = remember { KoinPlatform.getKoin().get<DispatcherProvider>() }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val chooser = stringResource(R.string.reader_novel_share_chooser)
    val animate = !rememberReduceMotion()

    fun contentOf(choice: ShareCardChoice) =
        ShareCardContent.of(request, ShareCardState(choice.template, choice.font, choice.page, choice.name))

    val families = remember(context) { HashMap<NovelFont, FontFamily>() }
    MintHost {
        MintShareCardEditor(
            fontFamily = { font -> families.getOrPut(font) { FontFamily(NovelFontFaces.typeface(context, font)) } },
            request = request,
            settings = settings,
            preview = { choice ->
                ShareCardRenderer.render(ShareCardRenderer.prepare(context, contentOf(choice)), density).asImageBitmap()
            },
            onShare = { choice ->
                if (!busy) {
                    busy = true
                    failed = false
                    val prepared = ShareCardRenderer.prepare(context, contentOf(choice))
                    scope.launch {
                        val intent =
                            withContext(dispatchers.io) {
                                val bitmap = ShareCardRenderer.render(prepared, ExcerptCard.SHARE_SCALE.toFloat())
                                val file = ShareCardSharer.write(context, bitmap, System.currentTimeMillis())
                                bitmap.recycle()
                                file?.let { ShareCardSharer.intent(context, it, chooser) }
                            }
                        busy = false
                        if (intent == null) {
                            failed = true
                        } else {
                            if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            context.startActivity(intent)
                            onClose()
                        }
                    }
                }
            },
            onClose = onClose,
            busy = busy,
            failed = failed,
            animate = animate,
        )
    }
}
