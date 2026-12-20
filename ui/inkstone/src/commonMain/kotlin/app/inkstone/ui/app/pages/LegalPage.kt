package app.inkstone.ui.app.pages

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.inkstone.ui.app.InkLegal
import app.inkstone.ui.app.InkLinks
import app.inkstone.ui.app.InkNavigator
import app.inkstone.ui.app.LocalInkstoneHost
import app.inkstone.ui.app.readableEnd
import app.inkstone.ui.ink.InkButton
import app.inkstone.ui.ink.InkButtonKind
import app.inkstone.ui.ink.InkHeadline
import app.inkstone.ui.ink.InkIconButton
import app.inkstone.ui.ink.InkIcons
import app.inkstone.ui.ink.InkKicker
import app.inkstone.ui.ink.InkPillTabs
import app.inkstone.ui.ink.InkSpace
import app.inkstone.ui.ink.InkText

private class Section(
    val heading: String,
    val body: String,
)

private const val UPDATED = "19 December 2026"

private fun sections(doc: InkLegal): List<Section> =
    when (doc) {
        InkLegal.Disclaimer -> {
            listOf(
                Section(
                    "A reader, not a library",
                    "Inkstone is a free, open source app for reading and watching. It hosts no manga, comics, novels, " +
                        "videos, covers or other works, and none are built into it. It comes with no extensions and no " +
                        "repositories.",
                ),
                Section(
                    "Extensions are yours to add",
                    "What you see in Inkstone comes from extensions you install, from repositories you choose to add. " +
                        "Extensions are small programs written by third parties. Each one reads a site you could open in a " +
                        "browser, and every request goes straight from your device to that site. Inkstone does not run, " +
                        "review, endorse or control those repositories, extensions or sites, and is not affiliated with any of them.",
                ),
                Section(
                    "Your responsibility",
                    "Only add repositories you trust, and only read or watch what you have the right to. The laws on " +
                        "this differ from country to country, and following them is up to you.",
                ),
            )
        }

        InkLegal.Copyright -> {
            listOf(
                Section(
                    "What Inkstone holds",
                    "The app is code and its own artwork. It stores no copyrighted works on any server, and it ships " +
                        "with no extensions, repositories or links to any site that offers them.",
                ),
                Section(
                    "Where a work lives",
                    "Anything you see in the app is served by the site an extension reads, to your device. To have a work " +
                        "removed, contact that site or its host: removing it there removes it everywhere, Inkstone included. " +
                        "Extensions and repositories are published by others, and notices about them go to whoever publishes them.",
                ),
                Section(
                    "Notices about the app",
                    "If you believe the app's own code or artwork infringes your rights, send a notice under the DMCA (17 " +
                        "U.S.C. § 512) or your local law through the contact on the copyright page of the project website. " +
                        "Include the work, where it appears in the app, your contact details, a statement of good faith " +
                        "belief and a statement that the notice is accurate, signed. We answer valid notices promptly.",
                ),
            )
        }

        InkLegal.Terms -> {
            listOf(
                Section(
                    "Use",
                    "Inkstone is free software under the GNU General Public License, version 3. You may use, study, " +
                        "share and change it under that licence.",
                ),
                Section(
                    "No warranty",
                    "The app is provided as is, with no warranty of any kind. Its authors are not liable for any damage " +
                        "or loss that comes from using it, or from any repository, extension or site you use with it.",
                ),
                Section(
                    "Third parties",
                    "Repositories, extensions and sites have their own owners and terms. By adding one you accept that " +
                        "Inkstone has no say over it, and you agree not to use the app to reach content you have no right to.",
                ),
                Section("Changes", "These terms can change with a new version of the app. The version you use shows its own."),
            )
        }

        InkLegal.Privacy -> {
            listOf(
                Section(
                    "No account, no tracking",
                    "Inkstone has no account, shows no ads and sends no analytics. Your library, history, downloads and " +
                        "settings stay on this device until you export a backup.",
                ),
                Section(
                    "What leaves your device",
                    "Requests go straight from your device to the repositories you add and the sites your extensions read. " +
                        "Those sites see your address and what you ask for, as they would in a browser, and their own " +
                        "privacy policies apply.",
                ),
                Section("Backups", "A backup is a file you save where you choose. Inkstone never uploads it."),
            )
        }
    }

/** One legal page: a serif title and plain sections. */
@Composable
internal fun LegalPage(
    doc: InkLegal,
    nav: InkNavigator,
) {
    val host = LocalInkstoneHost.current
    // The four papers are one tap apart, whichever one was opened.
    var shown by remember(doc) { mutableStateOf(doc) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(end = readableEnd(680.dp), bottom = 40.dp)) {
            item {
                Row(Modifier.padding(start = 8.dp, top = 8.dp)) { InkIconButton(InkIcons.Back, "Back", { nav.back() }) }
                Column(Modifier.padding(horizontal = InkSpace.Gutter)) {
                    InkKicker("Legal · updated $UPDATED")
                    Spacer(Modifier.height(8.dp))
                    InkHeadline(shown.title, "")
                    Spacer(Modifier.height(16.dp))
                }
                InkPillTabs(InkLegal.entries.map { it.title }, InkLegal.entries.indexOf(shown), { shown = InkLegal.entries[it] })
                Spacer(Modifier.height(12.dp))
            }
            items(sections(shown), key = { it.heading }) { s ->
                Column(Modifier.padding(horizontal = InkSpace.Gutter, vertical = 12.dp)) {
                    BasicText(s.heading, style = InkText.title())
                    Spacer(Modifier.height(6.dp))
                    BasicText(s.body, style = InkText.body())
                }
            }
            if (shown == InkLegal.Copyright) {
                item {
                    InkButton(
                        "Copyright page on the website",
                        { host.openUrl(InkLinks.COPYRIGHT) },
                        Modifier.padding(InkSpace.Gutter),
                        kind = InkButtonKind.Ghost,
                        icon = InkIcons.Globe,
                    )
                }
            }
        }
    }
}
