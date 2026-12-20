package app.inkstone.ui.app.pages

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.inkstone.ui.app.InkNavigator
import app.inkstone.ui.app.InkPage
import app.inkstone.ui.app.InkSettings
import app.inkstone.ui.app.LocalInkstoneHost
import app.inkstone.ui.app.readableEnd
import app.inkstone.ui.app.update.UpdateRows
import app.inkstone.ui.ink.InkCard
import app.inkstone.ui.ink.InkIcon
import app.inkstone.ui.ink.InkIcons
import app.inkstone.ui.ink.InkKicker
import app.inkstone.ui.ink.InkMark
import app.inkstone.ui.ink.InkPageHead
import app.inkstone.ui.ink.InkRow
import app.inkstone.ui.ink.InkSpace
import app.inkstone.ui.ink.InkText

/** Settings: history, the links of the project and what this build is. */
@Composable
internal fun YouPage(nav: InkNavigator) {
    val host = LocalInkstoneHost.current
    val updates = remember(host) { host.appUpdates() }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(end = readableEnd(), bottom = 32.dp)) {
            item {
                InkPageHead(
                    kicker = "Settings",
                    lead = "Make it",
                    seal = "yours.",
                    modifier = Modifier.padding(top = 20.dp, bottom = 20.dp),
                )
            }
            item {
                InkKicker("Reading", Modifier.padding(start = InkSpace.Gutter, bottom = 4.dp))
                InkRow(
                    "History",
                    subtitle = "Every chapter you opened",
                    onClick = { nav.push(InkPage.History) },
                    leading = { InkIcon(InkIcons.History) },
                )
            }
            item { InkKicker("Settings", Modifier.padding(start = InkSpace.Gutter, top = 24.dp, bottom = 4.dp)) }
            items(InkSettings.entries.toList(), key = { it.name }) { s ->
                InkRow(s.title, subtitle = s.note, onClick = { nav.push(InkPage.Settings(s)) }, leading = { InkIcon(settingsIcon(s)) })
            }
            item {
                InkRow(
                    "Content",
                    subtitle = "Restricted sources, mature and explicit titles",
                    onClick = { nav.select(app.inkstone.ui.app.InkTab.Extensions) },
                    leading = { InkIcon(InkIcons.Eye) },
                )
            }
            item {
                InkKicker("Inkstone", Modifier.padding(start = InkSpace.Gutter, top = 24.dp, bottom = 4.dp))
                updates?.let { UpdateRows(it) }
                InkRow("Website", subtitle = "inkstone.web.app", onClick = {
                    host.openUrl(app.inkstone.ui.app.InkLinks.WEBSITE)
                }, leading = { InkIcon(InkIcons.Globe) })
                InkRow(
                    "Build an extension",
                    subtitle = "The guide and the contract",
                    onClick = { host.openUrl(app.inkstone.ui.app.InkLinks.DOCS) },
                    leading = { InkIcon(InkIcons.Extensions) },
                )
                InkRow(
                    "Source code",
                    subtitle = "GPL-3.0",
                    onClick = { host.openUrl(app.inkstone.ui.app.InkLinks.SOURCE_CODE) },
                    leading = { InkIcon(InkIcons.Code) },
                )
            }
            item {
                InkKicker("Credits", Modifier.padding(start = InkSpace.Gutter, top = 24.dp, bottom = 4.dp))
                InkRow(
                    "A fork of Boundless Reader",
                    subtitle = "A heavily optimised, minimalist alternative, on the same extensions",
                    leading = { InkIcon(InkIcons.Read) },
                )
                InkRow(
                    "No cloud, 100% local",
                    subtitle = "Your library, history, settings and backups stay on this device",
                    leading = { InkIcon(InkIcons.Download) },
                )
            }
            item { InkKicker("Legal", Modifier.padding(start = InkSpace.Gutter, top = 24.dp, bottom = 4.dp)) }
            items(
                app.inkstone.ui.app.InkLegal.entries
                    .toList(),
                key = { "legal-" + it.name },
            ) { doc ->
                InkRow(doc.title, subtitle = doc.note, onClick = { nav.push(InkPage.Legal(doc)) }, leading = { InkIcon(InkIcons.Chapters) })
            }
            item {
                InkCard(Modifier.fillMaxWidth().padding(InkSpace.Gutter)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        InkMark(size = 40.dp)
                        Spacer(Modifier.width(14.dp))
                        Column {
                            BasicText("Inkstone ${updates?.currentVersion ?: host.appVersion().orEmpty()}", style = InkText.heading(24))
                            Spacer(Modifier.height(2.dp))
                            BasicText(
                                "A fork of Boundless Reader, made lighter and simpler. No cloud: everything stays on this device. " +
                                    "Hosts no content and ships with no extensions. What you read comes from repositories you add.",
                                style = InkText.small(),
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun settingsIcon(s: InkSettings) =
    when (s) {
        InkSettings.Appearance -> InkIcons.Discover
        InkSettings.Comics -> InkIcons.Pages
        InkSettings.Novels -> InkIcons.TypeSize
        InkSettings.General -> InkIcons.Chapters
        InkSettings.Downloads -> InkIcons.Download
        InkSettings.Backup -> InkIcons.Refresh
    }
