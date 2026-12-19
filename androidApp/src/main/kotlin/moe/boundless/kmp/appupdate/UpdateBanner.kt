package moe.boundless.kmp.appupdate

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.boundless.core.model.design.TextRole
import moe.boundless.feature.settings.updates.AppUpdatesEvent
import moe.boundless.feature.settings.updates.AppUpdatesViewModel
import moe.boundless.kmp.R
import moe.boundless.kmp.ui.tag
import moe.boundless.kmp.ui.theme.panel
import org.koin.compose.viewmodel.koinViewModel

/** The running app's version name, empty when the platform will not say. */
internal fun appVersionName(context: Context): String =
    runCatching {
        context.packageManager
            .getPackageInfo(context.packageName, 0)
            .versionName
            .orEmpty()
    }.getOrDefault("")

/**
 * The silent check at launch and the banner it can raise (the Flutter update banner): a slim card over the top of the tabs that
 * names the newer release, gets it (downloads and installs it in the GitHub build, opens the Play listing in the Play build), and stays away for that release once dismissed. [visible] is false while a pushed page is
 * in front, so the reader never has it over a page.
 */
@Composable
internal fun UpdateBannerHost(
    visible: Boolean,
    modifier: Modifier = Modifier,
) {
    val viewModel = koinViewModel<AppUpdatesViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(Unit) { viewModel.onEvent(AppUpdatesEvent.CheckAtLaunch(appVersionName(context))) }
    val update = state.banner
    val progress by AppInstaller.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { AppInstaller.cleanup(context) }
    AnimatedVisibility(
        visible = visible && update != null,
        modifier = modifier,
        enter = fadeIn() + slideInVertically { -it },
        exit = fadeOut() + slideOutVertically { -it },
    ) {
        // The exit still draws the last update, so the card does not change its words while it leaves.
        val shown = remember(update) { update }
        if (shown != null) {
            val theme = MaterialTheme.panel
            Surface(
                color = theme.surfaceSolid,
                shape = theme.shapes.card,
                shadowElevation = 6.dp,
                modifier =
                    Modifier
                        .statusBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .fillMaxWidth()
                        .border(1.dp, theme.border, theme.shapes.card)
                        .tag(UpdateTags.BANNER),
            ) {
                Row(
                    modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(Icons.Outlined.SystemUpdate, contentDescription = null, tint = theme.accent.tint)
                    Column(Modifier.weight(1f)) {
                        Text(
                            stringResource(R.string.updates_banner_title),
                            style = theme.typography.style(TextRole.RowLabel),
                            color = theme.text,
                        )
                        Text(
                            when (progress) {
                                is UpdateProgress.Downloading -> {
                                    stringResource(
                                        R.string.updates_banner_downloading,
                                        (progress as UpdateProgress.Downloading).percent,
                                    )
                                }

                                UpdateProgress.NeedsPermission -> {
                                    stringResource(R.string.updates_banner_allow)
                                }

                                UpdateProgress.Installing -> {
                                    stringResource(R.string.updates_banner_installing)
                                }

                                UpdateProgress.Failed -> {
                                    stringResource(R.string.updates_banner_failed)
                                }

                                UpdateProgress.Idle -> {
                                    stringResource(R.string.updates_banner_body, shown.version)
                                }
                            },
                            style = theme.typography.style(TextRole.RowSubtitle),
                            color = theme.textMuted,
                        )
                    }
                    TextButton(
                        onClick = { AppInstaller.start(context, shown) },
                        enabled = progress !is UpdateProgress.Downloading && progress !is UpdateProgress.Installing,
                        modifier = Modifier.tag(UpdateTags.VIEW),
                    ) {
                        Text(
                            stringResource(
                                if (progress is UpdateProgress.Failed) R.string.updates_banner_retry else R.string.updates_banner_update,
                            ),
                            color = theme.accent.tint,
                        )
                    }
                    IconButton(
                        onClick = { viewModel.onEvent(AppUpdatesEvent.DismissBanner) },
                        modifier = Modifier.tag(UpdateTags.DISMISS),
                    ) {
                        Icon(
                            Icons.Outlined.Close,
                            contentDescription = stringResource(R.string.updates_banner_dismiss),
                            tint = theme.textMuted,
                        )
                    }
                }
            }
        }
    }
}

/** The test tags of the update banner and the About row. */
internal object UpdateTags {
    const val BANNER = "update_banner"
    const val VIEW = "update_banner_view"
    const val DISMISS = "update_banner_dismiss"
    const val ROW = "update_check_row"
    const val DIALOG = "update_dialog"
}
