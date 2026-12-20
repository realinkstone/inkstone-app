package app.inkstone.ui.app.pages

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import app.inkstone.ui.app.InkNavigator
import app.inkstone.ui.app.NavEffect
import app.inkstone.ui.app.readableEnd
import app.inkstone.ui.ink.Ink
import app.inkstone.ui.ink.InkButton
import app.inkstone.ui.ink.InkButtonKind
import app.inkstone.ui.ink.InkChip
import app.inkstone.ui.ink.InkHeadline
import app.inkstone.ui.ink.InkIconButton
import app.inkstone.ui.ink.InkIcons
import app.inkstone.ui.ink.InkKicker
import app.inkstone.ui.ink.InkLoader
import app.inkstone.ui.ink.InkLoading
import app.inkstone.ui.ink.InkPillTabs
import app.inkstone.ui.ink.InkRow
import app.inkstone.ui.ink.InkShapes
import app.inkstone.ui.ink.InkSpace
import app.inkstone.ui.ink.InkSwitch
import app.inkstone.ui.ink.InkText
import moe.boundless.core.model.SourceContentRating
import moe.boundless.feature.sources.settings.SettingsFieldUi
import moe.boundless.feature.sources.settings.SettingsPhase
import moe.boundless.feature.sources.settings.SourceSettingsDestination
import moe.boundless.feature.sources.settings.SourceSettingsEvent
import moe.boundless.feature.sources.settings.SourceSettingsUiState
import moe.boundless.feature.sources.settings.SourceSettingsViewModel
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/**
 * One installed extension's settings: the options it declares itself (cover quality, servers, languages and the like), then
 * Inkstone's own switches for it, its login, and removing it. Same store as Boundless and Sumizuri, so a backup carries them.
 */
@Composable
internal fun SourceSettingsPage(
    sourceId: String,
    nav: InkNavigator,
) {
    val vm = koinViewModel<SourceSettingsViewModel>(key = "settings:$sourceId", parameters = { parametersOf(sourceId) })
    val state by vm.state.collectAsState()
    val send = vm::onEvent
    NavEffect(state.navRequest, { send(SourceSettingsEvent.NavHandled(it)) }) { d ->
        when (d) {
            SourceSettingsDestination.Close -> nav.back()
        }
    }
    LaunchedEffect(state.phase) { if (state.phase == SettingsPhase.Removed) nav.back() }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(end = readableEnd(), bottom = 48.dp)) {
            item {
                Row(Modifier.padding(start = 8.dp, top = 8.dp)) { InkIconButton(InkIcons.Back, "Back", { nav.back() }) }
                val header = state.header
                Row(
                    Modifier.padding(horizontal = InkSpace.Gutter).padding(bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (header != null) {
                        SourceIcon(header.icon, header.name, 52)
                        Spacer(Modifier.width(14.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        InkKicker("Extension settings")
                        Spacer(Modifier.height(6.dp))
                        InkHeadline(header?.name ?: "Extension", "", size = 32)
                        header?.let {
                            BasicText(
                                listOfNotNull(it.language?.uppercase(), "v${it.version}").joinToString(" · "),
                                style = InkText.small(),
                            )
                        }
                    }
                }
            }
            if (state.phase == SettingsPhase.Loading) {
                item { InkLoading("Reading its settings", Modifier.padding(InkSpace.Gutter)) }
                return@LazyColumn
            }
            state.groups.forEachIndexed { index, group ->
                group(group.title ?: if (index == 0) "Its own options" else null)
                group.fields.forEach { field -> item(key = "f:${field.key}") { Field(field, send) } }
            }
            if (state.groups.isEmpty()) {
                item {
                    BasicText(
                        "This extension has no options of its own.",
                        style = InkText.small(),
                        modifier = Modifier.padding(InkSpace.Gutter),
                    )
                }
            }
            inkstoneChoices(state, send)
        }
        PageNote(state.message, Modifier.align(Alignment.BottomCenter)) { send(SourceSettingsEvent.MessageShown(it)) }
    }
}

private fun LazyListScope.group(title: String?) {
    if (title == null) return
    item { InkKicker(title, Modifier.padding(start = InkSpace.Gutter, top = 26.dp, bottom = 6.dp)) }
}

private fun LazyListScope.inkstoneChoices(
    state: SourceSettingsUiState,
    send: (SourceSettingsEvent) -> Unit,
) {
    group("In Inkstone")
    item {
        Toggle("Show in Discover", "Off keeps it installed but out of Discover and Search", state.enabled) {
            send(SourceSettingsEvent.SetEnabled(it))
        }
    }
    item {
        Toggle("Always private", "Nothing read here goes into your history", state.alwaysIncognito) {
            send(SourceSettingsEvent.SetAlwaysIncognito(it))
        }
    }
    item {
        val declared = state.header?.declaredRating
        val picks = listOf(null, SourceContentRating.Safe, SourceContentRating.Mature, SourceContentRating.Restricted)
        val names = listOf("As declared" + (declared?.let { " (${ratingWord(it)})" } ?: ""), "Safe", "Mature", "Restricted")
        Choice(
            "Content rating",
            "How Inkstone treats this extension's titles",
            names,
            picks.indexOf(state.ratingOverride).coerceAtLeast(0),
        ) {
            send(SourceSettingsEvent.SetRatingOverride(picks[it]))
        }
    }
    item {
        val hosts = if (state.declaredHosts.isEmpty()) "It declared no sites" else "It declared: " + state.declaredHosts.joinToString(", ")
        Toggle("Reach any site", hosts, state.allowAllHosts) { send(SourceSettingsEvent.SetAllowAllHosts(it)) }
    }
    state.account?.let { account ->
        group("Account")
        item {
            InkRow(
                title = if (account.loggedIn) "Signed in on the website" else "Sign in on the website",
                subtitle = account.website,
                trailing = {
                    when {
                        account.busy -> {
                            InkLoader(Modifier.padding(end = 8.dp))
                        }

                        account.loggedIn -> {
                            InkButton("Forget", { send(SourceSettingsEvent.ClearSavedLogin) }, kind = InkButtonKind.Ghost)
                        }

                        account.canLogIn -> {
                            InkButton("Sign in", { send(SourceSettingsEvent.LogIn) })
                        }

                        else -> {}
                    }
                },
            )
        }
    }
    item {
        var asking by remember { mutableStateOf(false) }
        Row(Modifier.padding(horizontal = InkSpace.Gutter).padding(top = 28.dp), verticalAlignment = Alignment.CenterVertically) {
            when {
                state.isRemoving -> {
                    InkLoading("Removing")
                }

                asking -> {
                    BasicText("Remove it and its settings?", style = InkText.small(), modifier = Modifier.weight(1f))
                    InkButton("Cancel", { asking = false }, kind = InkButtonKind.Quiet)
                    Spacer(Modifier.width(6.dp))
                    InkButton("Remove", { send(SourceSettingsEvent.Remove) })
                }

                else -> {
                    InkButton("Remove extension", { asking = true }, kind = InkButtonKind.Ghost, icon = InkIcons.Close)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Field(
    field: SettingsFieldUi,
    send: (SourceSettingsEvent) -> Unit,
) {
    when (field) {
        is SettingsFieldUi.Toggle -> {
            Toggle(field.label, null, field.checked) { send(SourceSettingsEvent.SetToggle(field.key, it)) }
        }

        is SettingsFieldUi.Select -> {
            val index = field.options.indexOfFirst { it.value == field.selected }
            Choice(
                field.label,
                null,
                field.options.map { it.label },
                index,
            ) { send(SourceSettingsEvent.SetSelect(field.key, field.options[it].value)) }
        }

        is SettingsFieldUi.MultiSelect -> {
            Column(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
                BasicText(field.label, style = InkText.title(), modifier = Modifier.padding(horizontal = InkSpace.Gutter))
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    Modifier.padding(horizontal = InkSpace.Gutter),
                    horizontalArrangement =
                        androidx.compose.foundation.layout.Arrangement
                            .spacedBy(6.dp),
                    verticalArrangement =
                        androidx.compose.foundation.layout.Arrangement
                            .spacedBy(6.dp),
                ) {
                    field.options.forEach { option ->
                        InkChip(option.label, selected = option.value in field.selected, onClick = {
                            send(SourceSettingsEvent.ToggleMulti(field.key, option.value))
                        })
                    }
                }
            }
        }

        is SettingsFieldUi.Text -> {
            TextField(field, send)
        }
    }
}

/** A text option. It is saved when the box loses focus or Done is pressed, not on every key, since a change reloads the extension. */
@Composable
private fun TextField(
    field: SettingsFieldUi.Text,
    send: (SourceSettingsEvent) -> Unit,
) {
    var typed by remember(field.key, field.value) { mutableStateOf(field.value) }
    val commit = { field.textToCommit(typed)?.let { send(SourceSettingsEvent.SetText(field.key, it)) } }
    val c = Ink.colors
    Column(Modifier.fillMaxWidth().padding(horizontal = InkSpace.Gutter, vertical = 10.dp)) {
        BasicText(field.label, style = InkText.title())
        Spacer(Modifier.height(8.dp))
        BasicTextField(
            value = typed,
            onValueChange = { typed = it },
            singleLine = true,
            textStyle = InkText.body(),
            cursorBrush = SolidColor(c.seal),
            visualTransformation = if (field.secure) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { commit() }),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clip(InkShapes.Pill)
                    .background(c.tile)
                    .border(1.dp, c.hairline, InkShapes.Pill)
                    .padding(horizontal = 16.dp, vertical = 13.dp)
                    .onFocusChanged { if (!it.isFocused) commit() },
            decorationBox = { inner ->
                if (typed.isEmpty()) {
                    val hint = if (field.secure && field.isSet) "Saved. Type to replace it" else field.placeholder.orEmpty()
                    BasicText(hint, style = InkText.body().copy(color = c.muted))
                }
                inner()
            },
        )
        if (field.secure && field.isSet) {
            InkButton("Remove saved value", { send(SourceSettingsEvent.SetText(field.key, "")) }, kind = InkButtonKind.Quiet)
        }
    }
}

@Composable
private fun Toggle(
    title: String,
    summary: String?,
    value: Boolean,
    onChange: (Boolean) -> Unit,
) {
    InkRow(title = title, subtitle = summary, onClick = { onChange(!value) }, trailing = { InkSwitch(value, onChange) })
}

@Composable
private fun Choice(
    title: String,
    summary: String?,
    options: List<String>,
    selected: Int,
    onPick: (Int) -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
        Column(Modifier.padding(horizontal = InkSpace.Gutter)) {
            BasicText(title, style = InkText.title())
            summary?.let { BasicText(it, style = InkText.small()) }
        }
        Spacer(Modifier.height(8.dp))
        InkPillTabs(options, selected, onPick)
    }
}

private fun ratingWord(rating: SourceContentRating): String =
    when (rating) {
        SourceContentRating.Safe -> "safe"
        SourceContentRating.Mature -> "mature"
        SourceContentRating.Restricted -> "restricted"
    }
