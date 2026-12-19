package moe.boundless.kmp.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import moe.boundless.core.common.UserMessage
import moe.boundless.kmp.R
import moe.boundless.kmp.sources.LoadingBox
import moe.boundless.kmp.sources.ReadableWidth
import moe.boundless.kmp.sources.pageContainer
import moe.boundless.kmp.ui.components.MessageHost
import moe.boundless.kmp.ui.panel.PageBackdrop
import moe.boundless.kmp.ui.panel.PanelTopBar
import moe.boundless.kmp.ui.panel.popIn
import moe.boundless.kmp.ui.tag
import moe.boundless.kmp.ui.theme.Dimens

/**
 * A page of the More hub that holds a stack of cards: a panel top bar with a back arrow, the cards in a scrolling column at the
 * readable width, and the screen's message. Until the stores are read ([isLoaded]) it shows a spinner, because the controls would
 * show defaults the reader may not have chosen.
 */
@Composable
internal fun SettingsPage(
    title: String,
    onBack: () -> Unit,
    isLoaded: Boolean,
    message: UserMessage?,
    onMessageShown: (Long) -> Unit,
    backTag: String,
    listTag: String,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    PageBackdrop(modifier = modifier) {
        Scaffold(
            containerColor = pageContainer(),
            topBar = {
                PanelTopBar(
                    title = title,
                    navigationIcon = {
                        IconButton(onClick = onBack, modifier = Modifier.tag(backTag)) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.settings_page_back))
                        }
                    },
                )
            },
            snackbarHost = { MessageHost(message = message, onShown = onMessageShown) },
        ) { padding ->
            if (isLoaded) {
                ReadableWidth(modifier = Modifier.padding(padding)) { pageModifier ->
                    Column(
                        modifier =
                            pageModifier
                                .tag(listTag)
                                .popIn()
                                .verticalScroll(rememberScrollState())
                                .padding(
                                    start = Dimens.screenGutter,
                                    top = Dimens.spaceS,
                                    end = Dimens.screenGutter,
                                    bottom = Dimens.spaceXl,
                                ),
                        verticalArrangement = Arrangement.spacedBy(Dimens.sectionGap),
                        content = content,
                    )
                }
            } else {
                LoadingBox(Modifier.padding(padding))
            }
        }
    }
}
