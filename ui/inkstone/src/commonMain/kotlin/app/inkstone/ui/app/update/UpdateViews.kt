package app.inkstone.ui.app.update

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import app.inkstone.ui.app.LocalInkstoneHost
import app.inkstone.ui.ink.Ink
import app.inkstone.ui.ink.InkButton
import app.inkstone.ui.ink.InkButtonKind
import app.inkstone.ui.ink.InkIcon
import app.inkstone.ui.ink.InkIcons
import app.inkstone.ui.ink.InkKicker
import app.inkstone.ui.ink.InkMark
import app.inkstone.ui.ink.InkMotion
import app.inkstone.ui.ink.InkRule
import app.inkstone.ui.ink.InkShapes
import app.inkstone.ui.ink.InkSpace
import app.inkstone.ui.ink.InkText
import app.inkstone.ui.ink.inkClickable

/** The words of the update button on this device. */
internal val UpdateAction.buttonLabel: String
    get() =
        when (this) {
            UpdateAction.Restart -> "Restart to update"
            UpdateAction.OpenInstaller, UpdateAction.OpenDiskImage -> "Open installer"
            UpdateAction.Install -> "Install update"
        }

// The line under the title of the ready card: what pressing the button will do.
private val UpdateAction.readyLine: String
    get() =
        when (this) {
            UpdateAction.Restart -> "Downloaded and verified. Inkstone reopens in a few seconds."
            UpdateAction.OpenInstaller -> "Downloaded and verified. Installing asks for your password."
            UpdateAction.OpenDiskImage -> "Downloaded and verified. Drag it into Applications to update."
            UpdateAction.Install -> "Downloaded and verified. Android asks you to confirm."
        }

private val UpdateAction.busyLine: String
    get() = if (this == UpdateAction.Restart) "Closing Inkstone to update." else "Opening the installer."

private val UpdateAction.busyLabel: String
    get() = if (this == UpdateAction.Restart) "Restarting" else "Opening"

/**
 * The card that says an update is ready, low in the corner of the window (above the tab bar on a phone). It shows only once the
 * update is downloaded and verified, and Later puts it away until the next launch.
 */
@Composable
internal fun UpdateReadyCard(
    updates: AppUpdates,
    modifier: Modifier = Modifier,
) {
    val state by updates.state.collectAsState()
    val postponed by updates.postponed.collectAsState()
    val shown = state.takeIf { it is AppUpdateState.Ready || it is AppUpdateState.Installing }
    // The card keeps what it last said while it leaves, so its words do not change on the way out.
    var last by remember { mutableStateOf(shown) }
    LaunchedEffect(shown) { if (shown != null) last = shown }
    AnimatedVisibility(
        visible = shown != null && !postponed,
        modifier = modifier,
        enter =
            slideInVertically(tween(InkMotion.LONG, easing = InkMotion.Enter)) { it / 3 } +
                fadeIn(tween(InkMotion.MEDIUM)) +
                scaleIn(tween(InkMotion.LONG, easing = InkMotion.Enter), initialScale = 0.96f),
        exit = slideOutVertically(tween(InkMotion.SHORT, easing = InkMotion.Exit)) { it / 4 } + fadeOut(tween(InkMotion.SHORT)),
    ) {
        val drawn = shown ?: last ?: return@AnimatedVisibility
        ReadyCard(updates, drawn)
    }
}

@Composable
private fun ReadyCard(
    updates: AppUpdates,
    state: AppUpdateState,
) {
    val c = Ink.colors
    val host = LocalInkstoneHost.current
    val installing = state is AppUpdateState.Installing
    val version = (state as? AppUpdateState.Ready)?.version ?: (state as? AppUpdateState.Installing)?.version.orEmpty()
    val note = (state as? AppUpdateState.Ready)?.note
    val notesUrl = (state as? AppUpdateState.Ready)?.notesUrl
    Box(
        Modifier
            .widthIn(max = 400.dp)
            .fillMaxWidth()
            .shadow(22.dp, InkShapes.Card, ambientColor = c.ink.copy(alpha = 0.18f), spotColor = c.ink.copy(alpha = 0.22f))
            .clip(InkShapes.Card)
            .background(c.tile)
            .semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        // A soft seal glow in the far corner, as on the sidebar's top card.
        Box(
            Modifier.matchParentSize().background(
                Brush.radialGradient(
                    listOf(c.seal.copy(alpha = 0.16f), c.seal.copy(alpha = 0f)),
                    center = Offset(Float.POSITIVE_INFINITY, 0f),
                    radius = 520f,
                ),
            ),
        )
        Box(Modifier.matchParentSize().border(1.dp, c.hairline, InkShapes.Card))
        Column(Modifier.padding(start = 18.dp, end = 14.dp, top = 18.dp, bottom = 14.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                InkMark(size = 34.dp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    InkKicker("Update ready")
                    Spacer(Modifier.height(5.dp))
                    BasicText(
                        buildAnnotatedString {
                            append("Inkstone ")
                            withStyle(InkText.italicSeal()) { append(version) }
                            append(" is ready")
                        },
                        style = InkText.heading(22),
                    )
                    Spacer(Modifier.height(5.dp))
                    BasicText(
                        when {
                            installing -> updates.action.busyLine
                            note != null -> note
                            else -> updates.action.readyLine
                        },
                        style = InkText.small().copy(color = if (note != null) c.seal else c.muted),
                    )
                    if (notesUrl != null) {
                        Row(
                            Modifier
                                .padding(top = 4.dp)
                                .clip(InkShapes.Pill)
                                .inkClickable(role = Role.Button, scale = 0.95f) { host.openUrl(notesUrl) }
                                .padding(end = 6.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            BasicText("What's new", style = InkText.action().copy(color = c.seal))
                            Spacer(Modifier.width(4.dp))
                            InkIcon(InkIcons.Forward, tint = c.seal, size = 14.dp)
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.weight(1f))
                InkButton("Later", { updates.later() }, kind = InkButtonKind.Quiet, enabled = !installing)
                Spacer(Modifier.width(4.dp))
                InkButton(
                    if (installing) updates.action.busyLabel else updates.action.buttonLabel,
                    { updates.installAndRestart() },
                    enabled = !installing,
                )
            }
        }
    }
}

/**
 * The update row of Settings: the running version and where the update stands, with Check now beside it. Once an update is ready
 * its button and What's new sit on a line of their own under it, so the words beside them are never squeezed on a phone.
 */
@Composable
internal fun UpdateRows(updates: AppUpdates) {
    val host = LocalInkstoneHost.current
    val state by updates.state.collectAsState()
    val noted = (state as? AppUpdateState.Ready)?.note != null
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = InkSpace.Gutter, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            InkIcon(InkIcons.Download)
            Column(Modifier.weight(1f)) {
                BasicText("Inkstone ${updates.currentVersion}", style = InkText.title(), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(2.dp))
                BasicText(
                    statusLine(state),
                    style = InkText.small().copy(color = if (noted) Ink.colors.seal else Ink.colors.muted),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            RowAction(updates, state)
        }
        val version = (state as? AppUpdateState.Ready)?.version ?: (state as? AppUpdateState.Installing)?.version
        if (version != null) {
            val ready = state as? AppUpdateState.Ready
            Row(
                // Lined up with the words above, past the icon and its gap.
                Modifier.padding(start = InkSpace.Gutter + 36.dp, end = InkSpace.Gutter, bottom = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                InkButton(
                    if (ready != null) updates.action.buttonLabel else updates.action.busyLabel,
                    { updates.installAndRestart() },
                    enabled = ready != null,
                )
                if (ready != null) InkButton("What's new", { host.openUrl(ready.notesUrl) }, kind = InkButtonKind.Quiet)
            }
        }
        InkRule(Modifier.padding(start = InkSpace.Gutter))
    }
}

private fun statusLine(state: AppUpdateState): String =
    when (state) {
        AppUpdateState.Idle -> "Checks for updates on its own every few hours"
        AppUpdateState.Checking -> "Checking for a newer version"
        AppUpdateState.UpToDate -> "This is the newest version"
        is AppUpdateState.Waiting -> state.reason
        is AppUpdateState.Downloading -> "Downloading Inkstone ${state.version} in the background"
        is AppUpdateState.Ready -> state.note ?: "Inkstone ${state.version} is downloaded and verified"
        is AppUpdateState.Installing -> "Starting the update"
        is AppUpdateState.Failed -> state.message
    }

@Composable
private fun RowAction(
    updates: AppUpdates,
    state: AppUpdateState,
) {
    when (state) {
        is AppUpdateState.Downloading -> {
            ProgressRing(state.progress)
        }

        // Their buttons sit on the line below.
        is AppUpdateState.Ready, is AppUpdateState.Installing -> {}

        is AppUpdateState.Waiting -> {
            InkButton("Download", { updates.checkNow() }, kind = InkButtonKind.Ghost)
        }

        AppUpdateState.Checking -> {
            InkButton("Checking", {}, kind = InkButtonKind.Ghost, enabled = false)
        }

        else -> {
            InkButton(
                if (state is AppUpdateState.Failed) "Try again" else "Check now",
                { updates.checkNow() },
                kind = InkButtonKind.Ghost,
            )
        }
    }
}

/** A small seal ring that fills as the download arrives, and turns while its size is unknown. */
@Composable
private fun ProgressRing(progress: Float?) {
    val c = Ink.colors
    val shown by animateFloatAsState(progress ?: 0.25f, InkMotion.standard(), label = "updateProgress")
    val turn by rememberInfiniteTransition(label = "updateTurn").animateFloat(
        0f,
        360f,
        infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Restart),
        label = "updateTurnAngle",
    )
    val words = progress?.let { "${(it * 100).toInt()}%" } ?: "Downloading"
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.semantics { contentDescription = words },
    ) {
        if (progress != null) BasicText(words, style = InkText.kicker().copy(color = c.text))
        Canvas(Modifier.size(22.dp).rotate(if (progress == null) turn else -90f)) {
            val stroke = 2.5.dp.toPx()
            drawCircle(c.hairline, style = Stroke(stroke))
            drawArc(c.seal, 0f, 360f * shown, useCenter = false, style = Stroke(stroke, cap = StrokeCap.Round))
        }
    }
}
