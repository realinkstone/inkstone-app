package moe.boundless.kmp.settings.account

import android.annotation.SuppressLint
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebView
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import moe.boundless.core.model.design.TextRole
import moe.boundless.kmp.R
import moe.boundless.kmp.navigation.rememberReduceMotion
import moe.boundless.kmp.ui.MintHost
import moe.boundless.kmp.ui.tag
import moe.boundless.kmp.ui.theme.Dimens
import moe.boundless.kmp.ui.theme.ink
import moe.boundless.kmp.ui.theme.panel
import moe.boundless.ui.mint.MintSheet

// Inkstone has no accounts, so no site key is registered for it. The sheet stays unreachable.
private const val SITE_KEY = ""
private const val ORIGIN = "https://boundless.moe"
private const val BRIDGE = "BoundlessCaptcha"
private val CheckboxWidth = 312.dp
private val CheckboxHeight = 86.dp
private const val CHALLENGE_MAX_DP = 600
private const val CHALLENGE_SCREEN_SHARE = 0.8f

/**
 * The human check of the sign in: hCaptcha's own visible checkbox in a web view, in a Mint sheet. A person ticks it, and its
 * token is handed to [onToken]; any failure is [onFailed]. The sheet grows to hold hCaptcha's picture challenge when it opens. A
 * token is single use, so each press of Sign in shows a fresh sheet and a spent token never reaches the next attempt.
 */
@Composable
internal fun HcaptchaSheet(
    onToken: (String) -> Unit,
    onFailed: () -> Unit,
    onDismiss: () -> Unit,
) {
    var challengeOpen by remember { mutableStateOf(false) }
    var settled by remember { mutableStateOf(false) }
    val screenHeight = LocalConfiguration.current.screenHeightDp
    val challengeHeight = minOf(CHALLENGE_MAX_DP, (screenHeight * CHALLENGE_SCREEN_SHARE).toInt()).dp
    val currentToken by rememberUpdatedState(onToken)
    val currentFailed by rememberUpdatedState(onFailed)

    // The Mint sheet takes no drags, so hCaptcha's dragged puzzles stay put.
    MintHost {
        MintSheet(onDismiss = onDismiss, title = stringResource(R.string.account_captcha_title), animate = !rememberReduceMotion()) {
            Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                Box(
                    modifier =
                        Modifier
                            .width(CheckboxWidth)
                            .height(if (challengeOpen) challengeHeight else CheckboxHeight)
                            .tag("account_captcha"),
                ) {
                    CaptchaWebView(dark = true) { type, value ->
                        when {
                            // A challenge can open and close several times before the check settles, so this is never gated by `settled`.
                            type == "challenge" -> {
                                challengeOpen = value == "open"
                            }

                            settled -> {}

                            type == "token" && value.isNotEmpty() -> {
                                settled = true
                                currentToken(value)
                            }

                            else -> {
                                settled = true
                                currentFailed()
                            }
                        }
                    }
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
@Composable
private fun CaptchaWebView(
    dark: Boolean,
    onEvent: (type: String, value: String) -> Unit,
) {
    val currentEvent by rememberUpdatedState(onEvent)
    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { context ->
            WebView(context).apply {
                setBackgroundColor(Color.TRANSPARENT)
                overScrollMode = View.OVER_SCROLL_NEVER
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.setSupportZoom(false)
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                // The widget runs in an iframe on hcaptcha.com, which keeps its own cookies.
                CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                val main = Handler(Looper.getMainLooper())
                // Every touch that starts here stays here, so no parent takes a drag away from a puzzle piece.
                setOnTouchListener { view, event ->
                    if (event.actionMasked == MotionEvent.ACTION_DOWN) view.parent?.requestDisallowInterceptTouchEvent(true)
                    false
                }
                addJavascriptInterface(CaptchaBridge { type, value -> main.post { currentEvent(type, value) } }, BRIDGE)
                loadDataWithBaseURL(ORIGIN, captchaHtml(dark), "text/html", "utf-8", null)
            }
        },
        onRelease = { webView ->
            webView.removeJavascriptInterface(BRIDGE)
            webView.destroy()
        },
    )
}

/** What the page's script calls. It may arrive on any thread, so the caller moves it to the main one. */
private class CaptchaBridge(
    private val onEvent: (String, String) -> Unit,
) {
    @JavascriptInterface
    fun post(
        type: String,
        value: String,
    ) = onEvent(type, value)
}

// The page of the Flutter solver: explicit render of hCaptcha's checkbox, events to the host, and the `challenge` class that lets the
// page scroll only while the picture challenge is open.
private fun captchaHtml(dark: Boolean): String =
    """
    <!DOCTYPE html>
    <html>
    <head>
    <meta name="viewport" content="width=device-width, initial-scale=1.0">
    <script src="https://js.hcaptcha.com/1/api.js?onload=onLoadHcaptcha&render=explicit" async defer></script>
    <style>html,body{margin:0;padding:0;background:transparent;overscroll-behavior:none;-webkit-tap-highlight-color:transparent;} html:not(.challenge),html:not(.challenge) body{overflow:hidden;}</style>
    </head>
    <body>
    <div id="hcaptcha-widget"></div>
    <script>
      function post(type, value) { $BRIDGE.post(type, value); }
      window.onLoadHcaptcha = function () {
        try {
          hcaptcha.render('hcaptcha-widget', {
            sitekey: '$SITE_KEY',
            theme: '${if (dark) "dark" else "light"}',
            callback: function (token) { post('token', token); },
            'error-callback': function () { post('error', 'challenge-failed'); },
            'expired-callback': function () { post('error', 'expired'); },
            'open-callback': function () { document.documentElement.classList.add('challenge'); post('challenge', 'open'); },
            'close-callback': function () { document.documentElement.classList.remove('challenge'); post('challenge', 'close'); }
          });
        } catch (e) {
          post('error', String(e && e.message ? e.message : e));
        }
      };
    </script>
    </body>
    </html>
    """.trimIndent()
