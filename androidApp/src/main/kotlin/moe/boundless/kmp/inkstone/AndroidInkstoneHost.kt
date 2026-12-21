package moe.boundless.kmp.inkstone

import android.app.PictureInPictureParams
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.util.Rational
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.app.PictureInPictureModeChangedInfo
import androidx.core.content.FileProvider
import androidx.core.util.Consumer
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import app.inkstone.ui.app.DownloadPlace
import app.inkstone.ui.app.InkstoneHost
import app.inkstone.ui.app.LocalCaptionLift
import app.inkstone.ui.app.watch.InkVideo
import coil3.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.ChapterRef
import moe.boundless.feature.reader.settings.ReadingSettingsKind
import moe.boundless.kmp.player.AndroidInkVideo
import moe.boundless.kmp.player.engine.PlayerHub
import moe.boundless.kmp.reader.ReaderRoute
import moe.boundless.kmp.reader.wiring.ReaderNavigation
import moe.boundless.kmp.reader.wiring.ReaderSavedChapter
import moe.boundless.kmp.ui.MintHost
import moe.boundless.kmp.ui.images.CoverImage
import moe.boundless.ui.app.LocalCoverPixels
import org.koin.compose.koinInject
import java.io.File
import java.io.IOException
import java.util.UUID
import app.inkstone.ui.ink.face.LocalCoverPixels as InkCoverPixels

/** Android's pieces for the Inkstone screens: the cover loader, the system back, the reading engine and the browser. */
internal class AndroidInkstoneHost(
    private val context: Context,
) : InkstoneHost {
    @Composable
    override fun Image(
        ref: ImageRef?,
        blurred: Boolean,
        modifier: Modifier,
    ) {
        // The loader reports the pixels it decoded to the old local; Inkstone's face finder listens on its own.
        val report = InkCoverPixels.current
        CompositionLocalProvider(LocalCoverPixels provides report) {
            CoverImage(ref = ref, blurred = blurred, modifier = modifier)
        }
    }

    @Composable
    override fun Logo(
        ref: ImageRef,
        modifier: Modifier,
    ) {
        AsyncImage(
            model = ref,
            contentDescription = null,
            modifier = modifier,
            contentScale = ContentScale.Fit,
            alignment = Alignment.CenterStart,
        )
    }

    @Composable
    override fun BackHandler(
        enabled: Boolean,
        onBack: () -> Unit,
    ) {
        androidx.activity.compose.BackHandler(enabled, onBack)
    }

    @Composable
    override fun rememberVideo(): InkVideo {
        val hub = koinInject<PlayerHub>()
        val scope = rememberCoroutineScope()
        return remember(hub) { AndroidInkVideo(hub, scope) }
    }

    // PlayerView's shutter colour and subtitle view are marked unstable in media3.
    @OptIn(UnstableApi::class)
    @Composable
    override fun VideoSurface(
        video: InkVideo,
        modifier: Modifier,
        fill: Boolean,
    ) {
        val hub = koinInject<PlayerHub>()
        val activity = LocalActivity.current
        // Video wants the whole screen: sideways (either way round), no system bars, and the screen kept awake.
        DisposableEffect(activity) {
            val window = activity?.window
            val bars = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
            val orientation = activity?.requestedOrientation
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            bars?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            bars?.hide(WindowInsetsCompat.Type.systemBars())
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            onDispose {
                bars?.show(WindowInsetsCompat.Type.systemBars())
                window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                // Upright first, so a phone lying flat does not stay sideways, then rotation is the phone's again.
                val before = orientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                if (before != ActivityInfo.SCREEN_ORIENTATION_PORTRAIT) {
                    window?.decorView?.postDelayed({ activity.requestedOrientation = before }, ROTATION_HANDBACK_MS)
                }
            }
        }
        // Subtitles rise while the player's controls show.
        val lift = with(LocalDensity.current) { LocalCaptionLift.current.toPx() }
        AndroidView(
            factory = { context ->
                PlayerView(context).apply {
                    useController = false
                    setShutterBackgroundColor(android.graphics.Color.BLACK)
                    player = hub.player
                }
            },
            modifier = modifier,
            update = {
                it.subtitleView?.translationY = -lift
                it.resizeMode = if (fill) AspectRatioFrameLayout.RESIZE_MODE_ZOOM else AspectRatioFrameLayout.RESIZE_MODE_FIT
            },
            onRelease = { it.player = null },
        )
    }

    @Composable
    override fun pictureInPicture(
        video: InkVideo,
        playing: Boolean,
    ): Boolean {
        val activity = LocalActivity.current as? ComponentActivity ?: return false
        val supported = remember(activity) { activity.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE) }
        var small by remember(activity) { mutableStateOf(activity.isInPictureInPictureMode) }
        // Set on the way into the small window and cleared when the app is back in front, so closing the window can be told apart.
        var wasSmall by remember(activity) { mutableStateOf(false) }
        val latest by rememberUpdatedState(playing)
        DisposableEffect(activity) {
            val listener =
                Consumer<PictureInPictureModeChangedInfo> {
                    small = it.isInPictureInPictureMode
                    if (small) wasSmall = true
                }
            activity.addOnPictureInPictureModeChangedListener(listener)
            onDispose { activity.removeOnPictureInPictureModeChangedListener(listener) }
        }
        if (supported) {
            // Android 12 and later go into the small window by themselves when the viewer leaves; older ones on the leave hint.
            DisposableEffect(activity, playing) {
                val params =
                    PictureInPictureParams
                        .Builder()
                        .setAspectRatio(Rational(16, 9))
                        .apply {
                            if (Build.VERSION.SDK_INT >=
                                Build.VERSION_CODES.S
                            ) {
                                setAutoEnterEnabled(playing).setSeamlessResizeEnabled(true)
                            }
                        }.build()
                runCatching { activity.setPictureInPictureParams(params) }
                val hint =
                    Runnable {
                        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S &&
                            latest
                        ) {
                            runCatching { activity.enterPictureInPictureMode(params) }
                        }
                    }
                activity.addOnUserLeaveHintListener(hint)
                onDispose {
                    activity.removeOnUserLeaveHintListener(hint)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        runCatching {
                            activity.setPictureInPictureParams(
                                PictureInPictureParams.Builder().setAutoEnterEnabled(false).build(),
                            )
                        }
                    }
                }
            }
        }
        // Closing the small window stops the activity: the video stops with it instead of playing on unseen.
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        DisposableEffect(lifecycle, video) {
            val observer =
                LifecycleEventObserver { _, event ->
                    when (event) {
                        Lifecycle.Event.ON_STOP -> {
                            if (wasSmall) video.pause()
                        }

                        Lifecycle.Event.ON_RESUME -> {
                            wasSmall = false
                        }

                        else -> {}
                    }
                }
            lifecycle.addObserver(observer)
            onDispose { lifecycle.removeObserver(observer) }
        }
        return small
    }

    @Composable
    override fun Reader(
        chapter: ChapterRef,
        onClose: () -> Unit,
        onSettings: (ReadingSettingsKind) -> Unit,
    ) {
        // The page and text renderers are the engine's; their settings open in Inkstone's Settings.
        val saved = remember(chapter) { ReaderSavedChapter(SavedStateHandle()) }
        val navigation =
            remember(onClose, onSettings) {
                ReaderNavigation(
                    close = onClose,
                    openComments = {},
                    openSeries = { onClose() },
                    openReadingSettings = onSettings,
                    openTextReplace = { onSettings(ReadingSettingsKind.Novels) },
                )
            }
        BackHandler(true, onClose)
        MintHost { ReaderRoute(chapter = chapter, saved = saved, navigation = navigation) }
    }

    override fun openUrl(url: String) {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    @Composable
    override fun rememberFileChooser(onPicked: (String) -> Unit): () -> Unit {
        val scope = androidx.compose.runtime.rememberCoroutineScope()
        val launcher =
            androidx.activity.compose.rememberLauncherForActivityResult(
                androidx.activity.result.contract.ActivityResultContracts
                    .OpenDocument(),
            ) { uri ->
                if (uri != null) {
                    scope.launch {
                        val copy = copyToCache(uri)
                        if (copy != null) onPicked(copy.absolutePath)
                    }
                }
            }
        return { launcher.launch(arrayOf("*/*")) }
    }

    override fun shareFile(
        path: String,
        name: String,
    ) {
        val uri =
            runCatching { FileProvider.getUriForFile(context, "${context.packageName}.reader.share", File(path), name) }.getOrNull()
                ?: return
        val send =
            Intent(Intent.ACTION_SEND).apply {
                type = "application/octet-stream"
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = ClipData.newRawUri(name, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        context.startActivity(
            Intent.createChooser(send, "Save or share the backup").apply {
                clipData = send.clipData
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            },
        )
    }

    // Everything in the app's cache folder can be thrown away: covers and pages come back from the network or the downloads.
    override suspend fun cacheBytes(): Long? =
        withContext(Dispatchers.IO) {
            context.cacheDir
                .walkBottomUp()
                .filter { it.isFile }
                .sumOf { it.length() }
        }

    override suspend fun clearCache() {
        withContext(Dispatchers.IO) { context.cacheDir.listFiles()?.forEach { it.deleteRecursively() } }
    }

    override fun downloadPlaces(): List<DownloadPlace> {
        val list =
            mutableListOf(
                DownloadPlace(File(context.filesDir, "downloads").absolutePath, "Inside Inkstone", "Private to the app, removed with it"),
            )
        var cards = 0
        context.getExternalFilesDirs(null).filterNotNull().forEachIndexed { index, dir ->
            val removable = runCatching { Environment.isExternalStorageRemovable(dir) }.getOrDefault(index > 0)
            val path = File(dir, "downloads").absolutePath
            list +=
                if (removable) {
                    cards += 1
                    DownloadPlace(
                        path,
                        if (cards ==
                            1
                        ) {
                            "SD card"
                        } else {
                            "SD card $cards"
                        },
                        "Frees space on the phone; files managers can see it",
                    )
                } else {
                    DownloadPlace(path, "Phone storage", "Visible to file managers under Android/data")
                }
        }
        return list
    }

    override fun appVersion(): String = moe.boundless.kmp.BuildConfig.VERSION_NAME

    // Inkstone's own updates: the GitHub APK build only (see AndroidAppUpdates).
    override fun appUpdates(): app.inkstone.ui.app.update.AppUpdates? =
        moe.boundless.kmp.appupdate.AndroidAppUpdates
            .get(context)

    // Copies a chosen document into the cache, where the backup engine reads it and later deletes it.
    private suspend fun copyToCache(uri: Uri): File? =
        withContext(Dispatchers.IO) {
            val directory = File(context.cacheDir, "backup-import").apply { mkdirs() }
            val target = File(directory, "${UUID.randomUUID()}.tmp")
            try {
                val input = context.contentResolver.openInputStream(uri) ?: return@withContext null
                input.use { source -> target.outputStream().use { sink -> source.copyTo(sink) } }
                target
            } catch (e: IOException) {
                target.delete()
                null
            } catch (e: SecurityException) {
                target.delete()
                null
            }
        }
}

/** How long the screen stays upright after the player closes before the phone's own rotation applies again. */
private const val ROTATION_HANDBACK_MS = 800L
