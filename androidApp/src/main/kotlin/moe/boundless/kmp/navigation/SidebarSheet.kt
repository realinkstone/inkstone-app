package moe.boundless.kmp.navigation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuOpen
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.navigation.AppTab
import moe.boundless.core.model.navigation.SidebarLayout
import moe.boundless.kmp.R
import moe.boundless.kmp.ui.tag
import moe.boundless.kmp.ui.theme.Dimens

/**
 * The sidebar that slides over the page (design 12.4): the shown tabs in the reader's order, and a pin button that docks it for
 * good. A row selects its tab and the caller closes the sidebar. The width is the Flutter sidebar's, 220 dp.
 */
@Composable
internal fun SidebarSheet(
    tabs: List<AppTab>,
    selected: AppTab,
    onSelect: (AppTab) -> Unit,
    onPin: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val title = stringResource(R.string.nav_sidebar)
    ModalDrawerSheet(
        modifier = modifier.width(SidebarLayout.WIDTH.dp).tag(NavigationTags.SIDEBAR_DRAWER).semantics { paneTitle = title },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = Dimens.spaceS),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onPin, modifier = Modifier.tag(NavigationTags.SIDEBAR_PIN)) {
                Icon(Icons.Outlined.PushPin, contentDescription = stringResource(R.string.nav_pin_sidebar))
            }
        }
        for (tab in tabs) {
            NavigationDrawerItem(
                label = { Text(stringResource(tab.labelRes())) },
                selected = tab == selected,
                onClick = { onSelect(tab) },
                modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding).tag(NavigationTags.drawerRow(tab)),
                icon = { Icon(tab.icon(tab == selected), contentDescription = null) },
            )
        }
    }
}

/** The button at the top of the docked sidebar that puts it away. The reader gets it back with an edge drag or a press and hold. */
@Composable
internal fun CollapseSidebarButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    IconButton(onClick = onClick, modifier = modifier.tag(NavigationTags.SIDEBAR_COLLAPSE)) {
        Icon(Icons.AutoMirrored.Outlined.MenuOpen, contentDescription = stringResource(R.string.nav_collapse_sidebar))
    }
}
