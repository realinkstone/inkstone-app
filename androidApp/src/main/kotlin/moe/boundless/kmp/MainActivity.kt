package moe.boundless.kmp

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.ViewTreeObserver
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.core.app.ActivityCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import app.inkstone.ui.app.InkstoneApp
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import moe.boundless.core.preferences.AppLanguagePreferences
import moe.boundless.data.local.folders.FolderScanner
import moe.boundless.feature.shell.AppLinkRequests
import moe.boundless.feature.shell.TabSwitchRequests
import moe.boundless.kmp.community.FriendsLinkRequests
import moe.boundless.kmp.community.GuildLinkRequests
import moe.boundless.kmp.community.GuildLinks
import moe.boundless.kmp.navigation.AppShell
import moe.boundless.kmp.navigation.IntentOffer
import moe.boundless.kmp.navigation.LaunchIntents
import moe.boundless.kmp.navigation.ShellKeyMap
import moe.boundless.kmp.navigation.ShellKeys
import moe.boundless.kmp.onboarding.OnboardingHost
import moe.boundless.kmp.security.LockOverlay
import moe.boundless.kmp.security.ScreenshotRules
import moe.boundless.kmp.settings.AppLanguageContext
import moe.boundless.kmp.ui.BoundlessTheme
import moe.boundless.kmp.ui.images.UpscaleCoversProvider
import moe.boundless.kmp.ui.theme.LookEnvironmentSource
import moe.boundless.kmp.ui.theme.primeLookEnvironment
import moe.boundless.kmp.webview.BrowserOverlay
import moe.boundless.ui.app.ProvideAppLanguage
import org.koin.android.ext.android.inject
import org.koin.core.context.GlobalContext

/**
 * The only activity. The manifest lists the configuration changes a fold, a rotation and a split screen make, so none of them
 * recreates it and every screen keeps its state. It is `singleTask`, so a link, a shortcut or the tap on the new chapters
 * notification reaches the running activity through [onNewIntent].
 *
 * It does two things besides hosting the shell. It offers what an intent carries to the two mailboxes of `feature/shell`, the link
 * text and the tab a home screen shortcut names; the shell holder takes them from there whatever page is in front. And it wires the
 * look: the environment source tells the look service what the OS says, and the theme draws with the look the service resolves.
 * The application owns that service and the lock gate, so the activity takes them from there and asks Koin for nothing more. It never reads the layout.
 */
class MainActivity : ComponentActivity() {
    private val appLinks: AppLinkRequests by inject()
    private val tabRequests: TabSwitchRequests by inject()
    private val folderScanner: FolderScanner by inject()
    private val languages: AppLanguagePreferences by inject()
    private val shellKeys = ShellKeys()

    @OptIn(ExperimentalComposeUiApi::class)
    // The chosen language in the configuration, so the app's own Android strings follow it as the shared pages do.
    override fun attachBaseContext(newBase: Context) {
        val tag =
            runCatching {
                runBlocking {
                    GlobalContext
                        .get()
                        .get<AppLanguagePreferences>()
                        .language
                        .first()
                }
            }.getOrNull()
        super.attachBaseContext(if (AppLanguageContext.systemOwned) newBase else AppLanguageContext.wrap(newBase, tag))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // A new choice redraws the activity in it; the screens keep their saved state.
        lifecycleScope.launch {
            AppLanguageContext.adoptSystemChoice(this@MainActivity, languages)
            languages.language.drop(1).collect { tag ->
                if (!AppLanguageContext.handToSystem(this@MainActivity, tag)) recreate()
            }
        }
        enableEdgeToEdge()
        HighRefreshRate.request(this)
        // The first environment goes in before the first frame, so a dark phone on the System display does not draw one light frame.
        val app = application as BoundlessApplication
        app.deviceAuth.attach(this)
        moe.boundless.kmp.drive.DriveAuthBridge
            .attach(this)
        // The Screenshots setting: the window is secure while the guard says so, which blocks screenshots, recording and the thumbnail.
        // Hide in App Switcher also keeps the system's snapshot of the app out of the recents, before any Compose cover is drawn.
        lifecycleScope.launch {
            combine(app.screenshotGuard.secure, app.screenshotGuard.hideInSwitcher) { secure, hide -> secure to hide }
                .collect { (secure, hide) ->
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) setRecentsScreenshotEnabled(!hide)
                    if (ScreenshotRules.flagSecure(secure, hide, Build.VERSION.SDK_INT)) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    }
                }
        }
        primeLookEnvironment(this, app.lookEnvironment)
        // Read before the first frame so a chosen language never flashes the device's first.
        val firstLanguage = runBlocking { languages.language.first() }
        val inkstoneHost =
            moe.boundless.kmp.inkstone
                .AndroidInkstoneHost(applicationContext)
        setContent {
            val language by languages.language.collectAsStateWithLifecycle(firstLanguage)
            // Above the theme on purpose: the theme overrides the night bit this reads.
            LookEnvironmentSource(app.lookEnvironment)
            val look by app.lookService.look.collectAsStateWithLifecycle()
            ProvideAppLanguage(language) {
                BoundlessTheme(look) {
                    // Covers ask for their sharper copy through this, when Upscale Covers is on.
                    UpscaleCoversProvider {
                        // Test tags become resource ids for the whole tree, so the benchmarks find a node by its tag.
                        LockOverlay(gate = app.appLockGate) {
                            // Inkstone's own screens over the engine. The Boundless shell and onboarding are no longer shown.
                            InkstoneApp(host = inkstoneHost, dark = androidx.compose.foundation.isSystemInDarkTheme())
                            // A security check, a login or a page the web view host shows the reader, over the whole app.
                            BrowserOverlay(app.browserSurface)
                        }
                    }
                }
            }
        }
        // The permission dialog is a system screen the app asks for itself, so it is no absence for Lock After "Always".
        val gate = app.appLockGate
        ActivityCompat.setPermissionCompatDelegate(
            object : ActivityCompat.PermissionCompatDelegate {
                override fun requestPermissions(
                    activity: Activity,
                    permissions: Array<out String>,
                    requestCode: Int,
                ): Boolean {
                    gate.expectAbsence()
                    return false
                }

                override fun onActivityResult(
                    activity: Activity,
                    requestCode: Int,
                    resultCode: Int,
                    data: Intent?,
                ): Boolean = false
            },
        )
        releaseWindowBackground()
        // An activity created again after a rotation, a process death or Recents must not replay its first link or shortcut.
        offer(intent, recreated = LaunchIntents.isReplay(hasSavedState = savedInstanceState != null, flags = intent?.flags ?: 0))
    }

    // The window paints its boot color under the app until the first frame is drawn; after that the app paints every pixel itself, and a
    // layer the app covers still costs a full screen fill on every frame, which a mid range GPU feels.
    private fun releaseWindowBackground() {
        val decor = window.decorView
        decor.viewTreeObserver.addOnDrawListener(
            object : ViewTreeObserver.OnDrawListener {
                private var released = false

                override fun onDraw() {
                    if (released) return
                    released = true
                    decor.post {
                        window.setBackgroundDrawable(null)
                        decor.viewTreeObserver.removeOnDrawListener(this)
                    }
                }
            },
        )
    }

    // The system pickers and screens this app opens itself: a document picker, a consent screen, the share sheet. Each marks a short
    // absence the lock does not count when Lock After is "Always".
    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun startActivityForResult(
        intent: Intent,
        requestCode: Int,
        options: Bundle?,
    ) {
        (application as BoundlessApplication).appLockGate.expectAbsence()
        super.startActivityForResult(intent, requestCode, options)
    }

    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun startIntentSenderForResult(
        intent: IntentSender,
        requestCode: Int,
        fillInIntent: Intent?,
        flagsMask: Int,
        flagsValues: Int,
        extraFlags: Int,
        options: Bundle?,
    ) {
        (application as BoundlessApplication).appLockGate.expectAbsence()
        super.startIntentSenderForResult(intent, requestCode, fillInIntent, flagsMask, flagsValues, extraFlags, options)
    }

    override fun startActivity(
        intent: Intent,
        options: Bundle?,
    ) {
        if (intent.action == Intent.ACTION_CHOOSER) (application as BoundlessApplication).appLockGate.expectAbsence()
        super.startActivity(intent, options)
    }

    override fun onStart() {
        super.onStart()
        folderScanner.resumed()
    }

    override fun onDestroy() {
        (application as BoundlessApplication).deviceAuth.detach(this)
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        offer(intent, recreated = false)
    }

    // Every key passes here before any view, which is how the sidebar's chords work with nothing focused.
    // Lint marks the super call restricted to the library group, but overriding it in an app is the supported way to see keys first.
    @SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            val key = ShellKeyMap.of(event.keyCode, controlPressed = event.isCtrlPressed)
            if (key != null && shellKeys.offer(key)) return true
        }
        return super.dispatchKeyEvent(event)
    }

    private fun offer(
        intent: Intent?,
        recreated: Boolean,
    ) {
        val offer = LaunchIntents.read(intent?.dataString, intent?.getStringExtra(LaunchIntents.EXTRA_TAB), recreated)
        // A guild link is Community's own: the shell opens the page, and the general link parser never sees it.
        FriendsLinkRequests.offerIfFriends(offer?.link)
        val guild = GuildLinks.slug(offer?.link)
        if (guild != null) {
            GuildLinkRequests.offer(guild)
            LaunchIntents.deliver(offer?.tab?.let { IntentOffer(link = null, tab = it) }, appLinks, tabRequests)
        } else {
            LaunchIntents.deliver(offer, appLinks, tabRequests)
        }
    }
}
