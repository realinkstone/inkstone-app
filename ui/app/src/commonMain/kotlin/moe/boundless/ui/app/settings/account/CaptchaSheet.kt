package moe.boundless.ui.app.settings.account

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.account_captcha_title
import moe.boundless.ui.mint.MintSheet
import org.jetbrains.compose.resources.stringResource

/**
 * The hCaptcha check as a Mint sheet. The platform draws the web page in [web]; the box grows to [challengeHeight] while a picture
 * challenge is open. The sheet takes no drags, so dragged puzzles stay put.
 */
@Composable
public fun CaptchaSheet(
    challengeOpen: Boolean,
    onDismiss: () -> Unit,
    animate: Boolean,
    challengeHeight: Dp = CHALLENGE_HEIGHT,
    web: @Composable () -> Unit,
) {
    MintSheet(
        onDismiss = onDismiss,
        title = stringResource(Res.string.account_captcha_title),
        animate = animate,
        scrolls = false,
    ) {
        Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.width(CHECKBOX_WIDTH).height(if (challengeOpen) challengeHeight else CHECKBOX_HEIGHT)) { web() }
        }
    }
}

private val CHECKBOX_WIDTH = 312.dp
private val CHECKBOX_HEIGHT = 86.dp
private val CHALLENGE_HEIGHT = 520.dp
