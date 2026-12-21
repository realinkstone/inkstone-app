package app.inkstone.ui.app.settings

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.inkstone.ui.app.InkImage
import app.inkstone.ui.app.InkNavigator
import app.inkstone.ui.app.InkPage
import app.inkstone.ui.app.InkSettings
import app.inkstone.ui.app.InkstoneHost
import app.inkstone.ui.app.LocalInkstoneHost
import app.inkstone.ui.app.pages.PageNote
import app.inkstone.ui.app.readableEnd
import app.inkstone.ui.ink.Ink
import app.inkstone.ui.ink.InkButton
import app.inkstone.ui.ink.InkButtonKind
import app.inkstone.ui.ink.InkCard
import app.inkstone.ui.ink.InkHeadline
import app.inkstone.ui.ink.InkIconButton
import app.inkstone.ui.ink.InkIcons
import app.inkstone.ui.ink.InkKicker
import app.inkstone.ui.ink.InkLoading
import app.inkstone.ui.ink.InkPalette
import app.inkstone.ui.ink.InkPillTabs
import app.inkstone.ui.ink.InkRow
import app.inkstone.ui.ink.InkShapes
import app.inkstone.ui.ink.InkSpace
import app.inkstone.ui.ink.InkSwitch
import app.inkstone.ui.ink.InkText
import app.inkstone.ui.ink.inkClickable
import app.inkstone.ui.ink.inkPressScale
import kotlinx.coroutines.launch
import moe.boundless.core.common.UserMessage
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.design.AppearanceMode
import moe.boundless.core.model.downloads.AutoDownloadScope
import moe.boundless.core.model.downloads.ComicExportFormat
import moe.boundless.core.model.downloads.DownloadStatus
import moe.boundless.core.model.downloads.MeteredPolicy
import moe.boundless.data.downloads.DownloadedTitle
import moe.boundless.feature.backup.screen.BackupEvent
import moe.boundless.feature.backup.screen.BackupFlow
import moe.boundless.feature.backup.screen.BackupRequest
import moe.boundless.feature.backup.screen.BackupViewModel
import moe.boundless.feature.backup.screen.RestoreAvailability
import moe.boundless.feature.backup.screen.RunPhase
import moe.boundless.feature.downloads.folder.DownloadsFolderEvent
import moe.boundless.feature.downloads.folder.DownloadsFolderViewModel
import moe.boundless.feature.downloads.screen.DownloadQueueEvent
import moe.boundless.feature.downloads.screen.DownloadQueueViewModel
import moe.boundless.feature.downloads.screen.DownloadsEvent
import moe.boundless.feature.downloads.screen.DownloadsPending
import moe.boundless.feature.downloads.screen.DownloadsViewModel
import moe.boundless.feature.downloads.screen.QueueRow
import moe.boundless.feature.reader.settings.ReadingSettingsEvent
import moe.boundless.feature.reader.settings.ReadingSettingsKind
import moe.boundless.feature.reader.settings.ReadingSettingsViewModel
import moe.boundless.feature.reader.settings.SettingRow
import moe.boundless.feature.settings.appearance.AppearanceEvent
import moe.boundless.feature.settings.appearance.AppearanceViewModel
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import kotlin.math.roundToInt

/** One settings page, chosen from You. */
@Composable
internal fun SettingsPage(
    section: InkSettings,
    nav: InkNavigator,
) {
    when (section) {
        InkSettings.Appearance -> AppearancePage(nav)
        InkSettings.Comics -> ReadingPage(ReadingSettingsKind.Comics, section, nav)
        InkSettings.Novels -> ReadingPage(ReadingSettingsKind.Novels, section, nav)
        InkSettings.General -> ReadingPage(ReadingSettingsKind.General, section, nav)
        InkSettings.Downloads -> DownloadsPage(nav)
        InkSettings.Backup -> BackupPage(nav)
    }
}

// ---- The frame every settings page shares ----

/** The back button, the page's head, then [content]. [message] is the page's notice, shown at its foot until [onShown]. */
@Composable
private fun SettingsFrame(
    section: InkSettings,
    nav: InkNavigator,
    message: UserMessage? = null,
    onShown: (Long) -> Unit = {},
    content: LazyListScope.() -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(end = readableEnd(), bottom = 48.dp)) {
            item {
                Row(Modifier.padding(start = 8.dp, top = 8.dp)) { InkIconButton(InkIcons.Back, "Back", { nav.back() }) }
                Column(Modifier.padding(horizontal = InkSpace.Gutter).padding(bottom = 12.dp)) {
                    InkKicker("Settings")
                    Spacer(Modifier.height(8.dp))
                    InkHeadline(section.title, "", size = 36)
                    Spacer(Modifier.height(6.dp))
                    BasicText(section.note, style = InkText.small())
                }
            }
            content()
        }
        PageNote(message, Modifier.align(Alignment.BottomCenter), onShown)
    }
}

/** Space above a page's first block when it is not a group, so it sits where a group's label would. */
private fun LazyListScope.lead() {
    item { Spacer(Modifier.height(14.dp)) }
}

private fun LazyListScope.group(title: String) {
    item { InkKicker(title, Modifier.padding(start = InkSpace.Gutter, top = 26.dp, bottom = 6.dp)) }
}

@Composable
private fun ToggleRow(
    title: String,
    summary: String?,
    value: Boolean,
    enabled: Boolean = true,
    onChange: (Boolean) -> Unit,
) {
    InkRow(
        title = title,
        subtitle = summary,
        onClick = if (enabled) ({ onChange(!value) }) else null,
        trailing = { InkSwitch(value, { if (enabled) onChange(it) }) },
        modifier = Modifier.alpha(if (enabled) 1f else 0.45f),
    )
}

@Composable
private fun ChoiceRow(
    title: String,
    summary: String?,
    options: List<String>,
    selected: Int,
    enabled: Boolean = true,
    onPick: (Int) -> Unit,
) {
    Column(Modifier.fillMaxWidth().alpha(if (enabled) 1f else 0.45f).padding(vertical = 10.dp)) {
        Column(Modifier.padding(horizontal = InkSpace.Gutter)) {
            BasicText(title, style = InkText.title())
            summary?.let { BasicText(it, style = InkText.small()) }
        }
        Spacer(Modifier.height(8.dp))
        InkPillTabs(options, selected, { if (enabled) onPick(it) })
    }
}

@Composable
private fun StepperRow(
    title: String,
    summary: String?,
    value: Int,
    range: IntRange,
    format: (Int) -> String = { it.toString() },
    onChange: (Int) -> Unit,
) {
    InkRow(
        title = title,
        subtitle = summary,
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StepButton("−", value > range.first) { onChange(value - 1) }
                BasicText(
                    format(value),
                    Modifier.width(64.dp),
                    style = InkText.figure(20).copy(textAlign = androidx.compose.ui.text.style.TextAlign.Center),
                )
                StepButton("+", value < range.last) { onChange(value + 1) }
            }
        },
    )
}

@Composable
private fun StepButton(
    word: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val c = Ink.colors
    val press = remember { MutableInteractionSource() }
    // A 44 point target around the 36 point ring.
    Box(
        Modifier
            .size(44.dp)
            .clip(CircleShape)
            .clickable(press, null, enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .inkPressScale(press, 0.86f)
                .size(36.dp)
                .clip(CircleShape)
                .background(c.tile)
                .border(1.dp, c.hairline, CircleShape)
                .indication(press, LocalIndication.current)
                .alpha(if (enabled) 1f else 0.3f),
            contentAlignment = Alignment.Center,
        ) { BasicText(word, style = InkText.title()) }
    }
}

@Composable
private fun SliderRow(
    title: String,
    summary: String?,
    value: Double,
    min: Double,
    max: Double,
    step: Double,
    enabled: Boolean,
    onChange: (Double) -> Unit,
) {
    val c = Ink.colors
    var dragging by remember { mutableStateOf<Double?>(null) }
    val shown = dragging ?: value

    fun snap(v: Double): Double {
        val clamped = v.coerceIn(min, max)
        return if (step > 0) (min + ((clamped - min) / step).roundToInt() * step).coerceIn(min, max) else clamped
    }
    Column(Modifier.fillMaxWidth().alpha(if (enabled) 1f else 0.45f).padding(horizontal = InkSpace.Gutter, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                BasicText(title, style = InkText.title())
                summary?.let { BasicText(it, style = InkText.small()) }
            }
            BasicText(numberText(shown, step), style = InkText.figure(18).copy(color = c.seal))
        }
        Spacer(Modifier.height(10.dp))
        val density = LocalDensity.current
        BoxWithConstraints(Modifier.fillMaxWidth().height(28.dp), contentAlignment = Alignment.CenterStart) {
            val width = constraints.maxWidth.toFloat().coerceAtLeast(1f)
            val span = (max - min).takeIf { it > 0 } ?: 1.0

            fun at(x: Float): Double = snap(min + (x / width).coerceIn(0f, 1f) * span)
            val f = ((shown - min) / span).toFloat().coerceIn(0f, 1f)
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(CircleShape)
                    .background(c.hairline),
            )
            Box(
                Modifier
                    .fillMaxWidth(f)
                    .height(3.dp)
                    .clip(CircleShape)
                    .background(c.seal),
            )
            Box(
                Modifier
                    .offset(x = with(density) { (width * f).toDp() } - 8.dp)
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(c.seal)
                    .border(2.dp, c.paper, CircleShape),
            )
            if (enabled) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .pointerInput(width, min, max) { detectTapGestures { onChange(at(it.x)) } }
                        .pointerInput(width, min, max) {
                            detectHorizontalDragGestures(
                                onDragStart = { dragging = at(it.x) },
                                onDragEnd = {
                                    dragging?.let(onChange)
                                    dragging = null
                                },
                                onDragCancel = { dragging = null },
                            ) { change, _ -> dragging = at(change.position.x) }
                        },
                )
            }
        }
    }
}

private fun numberText(
    v: Double,
    step: Double,
): String =
    if (step >= 1.0 || v == kotlin.math.floor(v)) {
        v.roundToInt().toString()
    } else {
        val tenths = (v * 100).roundToInt() / 100.0
        tenths.toString()
    }

private fun humanize(id: String): String =
    id
        .replace(Regex("([a-z])([A-Z])"), "$1 $2")
        .replace('_', ' ')
        .replaceFirstChar { it.uppercase() }

private fun label(id: String): String = READING_LABELS[id] ?: humanize(id)

// ---- Appearance ----

@Composable
private fun AppearancePage(nav: InkNavigator) {
    val vm = koinViewModel<AppearanceViewModel>()
    val state by vm.state.collectAsState()
    val modes =
        listOf(
            Triple(AppearanceMode.System, "System", null),
            Triple(AppearanceMode.Light, "Light", InkPalette.Light),
            Triple(AppearanceMode.Dark, "Dark", InkPalette.Dark),
            Triple(AppearanceMode.Amoled, "Black", InkPalette.Black),
        )
    SettingsFrame(InkSettings.Appearance, nav, state.message, { vm.onEvent(AppearanceEvent.MessageShown(it)) }) {
        group("Theme")
        item {
            Row(Modifier.padding(horizontal = InkSpace.Gutter), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                modes.forEach { (mode, word, palette) ->
                    val chosen = state.settings.mode == mode
                    val press = remember { MutableInteractionSource() }
                    Column(
                        Modifier
                            .weight(1f)
                            .inkPressScale(press, 0.95f)
                            .clip(InkShapes.Card)
                            .border(if (chosen) 2.dp else 1.dp, if (chosen) Ink.colors.seal else Ink.colors.hairline, InkShapes.Card)
                            .clickable(
                                press,
                                LocalIndication.current,
                                role = Role.Button,
                            ) { vm.onEvent(AppearanceEvent.SetDisplayMode(mode)) }
                            .padding(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Swatch(palette)
                        Spacer(Modifier.height(8.dp))
                        BasicText(word, style = InkText.action().copy(color = if (chosen) Ink.colors.seal else Ink.colors.ink))
                    }
                }
            }
        }
        item {
            BasicText(
                "System follows your device. Black turns the page fully black, which saves power on OLED screens.",
                Modifier.padding(horizontal = InkSpace.Gutter, vertical = 14.dp),
                style = InkText.small(),
            )
        }
    }
}

/** A tiny page in [palette]'s colours; System shows light and dark halves. */
@Composable
private fun Swatch(palette: InkPalette?) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(86.dp)
            .clip(InkShapes.Tile)
            .border(1.dp, Ink.colors.hairline, InkShapes.Tile),
    ) {
        if (palette == null) {
            Row(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxSize().background(InkPalette.Light.paper))
                Box(Modifier.weight(1f).fillMaxSize().background(InkPalette.Dark.paper))
            }
            Box(
                Modifier
                    .align(Alignment.Center)
                    .size(14.dp)
                    .clip(CircleShape)
                    .background(InkPalette.Light.seal),
            )
        } else {
            Column(Modifier.fillMaxSize().background(palette.paper).padding(8.dp)) {
                Box(
                    Modifier
                        .fillMaxWidth(0.7f)
                        .height(6.dp)
                        .clip(CircleShape)
                        .background(palette.ink),
                )
                Spacer(Modifier.height(5.dp))
                Box(
                    Modifier
                        .fillMaxWidth(0.45f)
                        .height(6.dp)
                        .clip(CircleShape)
                        .background(palette.seal),
                )
                Spacer(Modifier.height(8.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(26.dp)
                        .clip(InkShapes.Tile)
                        .background(palette.tile),
                )
            }
        }
    }
}

// ---- Reading: the engine's rows, drawn in Ink ----

@Composable
private fun ReadingPage(
    kind: ReadingSettingsKind,
    section: InkSettings,
    nav: InkNavigator,
) {
    val vm =
        koinViewModel<ReadingSettingsViewModel>(key = "reading-$kind", parameters = {
            parametersOf(
                kind,
                moe.boundless.feature.reader.settings.ReadingSettingsSurface.Page,
                kind != ReadingSettingsKind.General,
            )
        })
    val state by vm.state.collectAsState()
    SettingsFrame(section, nav, state.message, { vm.onEvent(ReadingSettingsEvent.MessageShown(it)) }) {
        state.sections.forEach { s ->
            val rows =
                s.rows.filter {
                    it is SettingRow.Toggle || it is SettingRow.Slider || it is SettingRow.Choice ||
                        it is SettingRow.Action
                }
            if (rows.isEmpty()) return@forEach
            group(READING_LABELS["section_${s.id}"] ?: humanize(s.id))
            items(rows, key = { "${s.id}/${it.id}" }) { row -> ReadingRow(row, vm::onEvent) }
        }
    }
}

@Composable
private fun ReadingRow(
    row: SettingRow,
    onEvent: (ReadingSettingsEvent) -> Unit,
) {
    val summary = READING_LABELS["${row.id}_summary"]
    when (row) {
        is SettingRow.Toggle -> {
            ToggleRow(label(row.id), summary, row.value, row.enabled) { onEvent(ReadingSettingsEvent.SetToggle(row.id, it)) }
        }

        is SettingRow.Slider -> {
            SliderRow(label(row.id), summary, row.value, row.min, row.max, row.step, row.enabled) {
                onEvent(ReadingSettingsEvent.SetNumber(row.id, it))
            }
        }

        is SettingRow.Choice -> {
            val words = row.options.map { READING_LABELS["${row.id}_${it.id}"] ?: humanize(it.id) }
            val selected = row.options.indexOfFirst { it.id == row.selected }.coerceAtLeast(0)
            ChoiceRow(
                label(row.id),
                summary,
                words,
                selected,
                row.enabled,
            ) { onEvent(ReadingSettingsEvent.SetChoice(row.id, row.options[it].id)) }
        }

        is SettingRow.Action -> {
            Box(Modifier.padding(horizontal = InkSpace.Gutter, vertical = 8.dp)) {
                InkButton(label(row.id), { onEvent(ReadingSettingsEvent.Run(row.id)) }, kind = InkButtonKind.Ghost, enabled = row.enabled)
            }
        }

        else -> {}
    }
}

// ---- Downloads ----

private val METERED = listOf(MeteredPolicy.Allow, MeteredPolicy.Ask, MeteredPolicy.Never)
private val SCOPES = listOf(AutoDownloadScope.AllLibrary, AutoDownloadScope.OnlyTitlesWithDownloads)
private val FORMATS =
    listOf(
        ComicExportFormat.CbzSingle,
        ComicExportFormat.CbzPerChapter,
        ComicExportFormat.Epub,
        ComicExportFormat.Pdf,
        ComicExportFormat.ImageZip,
    )

@Composable
private fun DownloadsPage(nav: InkNavigator) {
    val vm = koinViewModel<DownloadsViewModel>()
    val state by vm.state.collectAsState()
    val folderVm = koinViewModel<DownloadsFolderViewModel>()
    val folder by folderVm.state.collectAsState()
    val queueVm = koinViewModel<DownloadQueueViewModel>()
    val queue by queueVm.state.collectAsState()
    val host = LocalInkstoneHost.current
    val places = remember(host) { host.downloadPlaces() }
    val s = state.settings
    val on: (DownloadsEvent) -> Unit = vm::onEvent
    // The folder move speaks through the same note as the rest of the page.
    val note = folder.message ?: state.message
    val noteShown: (Long) -> Unit = {
        if (folder.message != null && folder.message === note) {
            folderVm.onEvent(DownloadsFolderEvent.DismissMessage)
        } else {
            on(DownloadsEvent.MessageShown(it))
        }
    }
    SettingsFrame(InkSettings.Downloads, nav, note, noteShown) {
        lead()
        item {
            InkCard(Modifier.fillMaxWidth().padding(horizontal = InkSpace.Gutter)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        BasicText(bytesText(state.totalBytes), style = InkText.figure(28))
                        Spacer(Modifier.height(4.dp))
                        val titles = if (state.titles.size == 1) "1 title downloaded" else "${state.titles.size} titles downloaded"
                        BasicText("$titles · ${state.queueCount} waiting", style = InkText.small())
                    }
                    if (state.failedCount > 0) {
                        BasicText("${state.failedCount} failed", style = InkText.small().copy(color = Ink.colors.danger))
                    }
                }
            }
        }
        if (queue.rows.isNotEmpty()) {
            item {
                Row(
                    Modifier.padding(start = InkSpace.Gutter, end = InkSpace.Gutter, top = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (queue.reorderable.isNotEmpty()) {
                        InkButton(
                            if (queue.isPaused) "Resume all" else "Pause all",
                            { queueVm.onEvent(if (queue.isPaused) DownloadQueueEvent.ResumeAll else DownloadQueueEvent.PauseAll) },
                            kind = InkButtonKind.Ghost,
                        )
                    }
                    if (queue.failedCount > 0) {
                        InkButton("Retry failed", { queueVm.onEvent(DownloadQueueEvent.RetryAllFailed) }, kind = InkButtonKind.Ghost)
                    }
                }
            }
        }
        // Asked here, under the summary, so a delete tapped in the list below is answered in sight.
        state.pending?.let { pending -> item(key = "pending") { PendingCard(pending, on) } }
        if (queue.rows.isNotEmpty()) {
            group("In progress")
            items(queue.rows.take(QUEUE_SHOWN), key = { "q-" + it.key }) { row ->
                QueueLine(
                    row,
                    onOpen = { nav.push(InkPage.Series(row.chapter.series)) },
                    onCancel = { queueVm.onEvent(DownloadQueueEvent.Cancel(row.key)) },
                    onRetry = { queueVm.onEvent(DownloadQueueEvent.Retry(row.key)) },
                )
            }
            val more = queue.rows.size - QUEUE_SHOWN
            if (more > 0) item { InkRow(if (more == 1) "1 more chapter" else "$more more chapters") }
        }
        if (state.titles.isNotEmpty()) {
            group("Downloaded")
            items(state.titles, key = { "t-${it.series.sourceId}/${it.series.mangaId}" }) { title ->
                DownloadedLine(
                    title,
                    onOpen = { nav.push(InkPage.Series(title.series)) },
                    onDelete = { on(DownloadsEvent.AskDeleteTitle(title.series)) },
                )
            }
        }
        group("Folder")
        if (places.isEmpty()) {
            item { InkRow("Current folder", subtitle = folder.current) }
        } else {
            items(places, key = { it.path }) { place ->
                val chosen = folder.current == place.path
                InkRow(
                    title = place.label,
                    subtitle = place.note,
                    onClick = { if (!chosen) folderVm.onEvent(DownloadsFolderEvent.Choose(place.path)) },
                    trailing = {
                        if (chosen) {
                            app.inkstone.ui.ink
                                .InkIcon(InkIcons.Check, tint = Ink.colors.seal)
                        }
                    },
                )
            }
        }
        folder.moving?.let { f ->
            item {
                Column(Modifier.padding(horizontal = InkSpace.Gutter, vertical = 10.dp)) {
                    Progress("Moving downloads · ${(f * 100).roundToInt()}%", (f * 100).roundToInt(), 100)
                }
            }
        }
        group("Automatic")
        item {
            ToggleRow("Download new chapters", "When a title in your library gets one", s.autoDownloadNewChapters) {
                on(DownloadsEvent.SetAutoDownloadNewChapters(it))
            }
        }
        item {
            ChoiceRow(
                "For",
                null,
                listOf("Whole library", "Titles with downloads"),
                SCOPES.indexOf(s.autoDownloadScope).coerceAtLeast(0),
                s.autoDownloadNewChapters,
            ) {
                on(DownloadsEvent.SetAutoDownloadScope(SCOPES[it]))
            }
        }
        item {
            ToggleRow("Only on Wi-Fi", "Automatic downloads wait for Wi-Fi", s.wifiOnlyForAutoDownloads) {
                on(DownloadsEvent.SetWifiOnlyForAutoDownloads(it))
            }
        }
        item {
            StepperRow(
                "Download ahead",
                "Chapters fetched past the one you read",
                s.downloadAhead,
                0..10,
            ) { on(DownloadsEvent.SetDownloadAhead(it)) }
        }
        item {
            ChoiceRow("On mobile data", null, listOf("Allow", "Ask", "Never"), METERED.indexOf(s.meteredPolicy).coerceAtLeast(0)) {
                on(DownloadsEvent.SetMeteredPolicy(METERED[it]))
            }
        }
        cacheRow(host)
        group("Speed")
        item { StepperRow("Titles at once", null, s.maxActiveSeries, 1..5) { on(DownloadsEvent.SetMaxActiveSeries(it)) } }
        item {
            StepperRow(
                "Pages at once",
                "Lower it if a source answers with errors",
                s.pageThreads,
                1..8,
            ) { on(DownloadsEvent.SetPageThreads(it)) }
        }
        item { ToggleRow("Retry failed chapters", null, s.autoRetryFailed) { on(DownloadsEvent.SetAutoRetryFailed(it)) } }
        group("Saving to a file")
        item {
            ChoiceRow(
                "Comic format",
                "Used when you save a title out of Inkstone",
                listOf("CBZ", "CBZ per chapter", "EPUB", "PDF", "Images"),
                FORMATS.indexOf(s.exportFormat).coerceAtLeast(0),
            ) {
                on(DownloadsEvent.SetExportFormat(FORMATS[it]))
            }
        }
        item {
            ToggleRow("Include details", "Title, author and genres inside the file", s.exportIncludeMetadata) {
                on(DownloadsEvent.SetExportIncludeMetadata(it))
            }
        }
        group("Upkeep")
        item {
            Row(Modifier.padding(horizontal = InkSpace.Gutter), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                InkButton("Check files", { on(DownloadsEvent.Verify) }, kind = InkButtonKind.Ghost)
                InkButton("Clean up", { on(DownloadsEvent.CleanUp) }, kind = InkButtonKind.Ghost)
                InkButton("Delete all", { on(DownloadsEvent.AskDeleteAll) }, kind = InkButtonKind.Quiet)
            }
        }
    }
}

// One downloaded title: its size, a tap to open it, and delete.
@Composable
internal fun DownloadedLine(
    title: DownloadedTitle,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
) {
    InkRow(
        title = title.title,
        subtitle = (if (title.chapters == 1) "1 chapter" else "${title.chapters} chapters") + " · " + bytesText(title.bytes),
        onClick = onOpen,
        leading = { SmallCover(title.coverUrl, title.series.sourceId) },
        trailing = { InkIconButton(InkIcons.Close, "Delete downloads of ${title.title}", onDelete, tint = Ink.colors.muted) },
    )
}

// Asks before a delete or a large download, with the two answers.
@Composable
internal fun PendingCard(
    pending: DownloadsPending,
    on: (DownloadsEvent) -> Unit,
) {
    InkCard(Modifier.fillMaxWidth().padding(start = InkSpace.Gutter, end = InkSpace.Gutter, top = 12.dp)) {
        Column {
            BasicText(
                when (pending) {
                    is DownloadsPending.DeleteAll -> "Delete every download? This cannot be undone."
                    is DownloadsPending.DeleteTitle -> "Delete ${pending.chapters} chapters of ${pending.title}?"
                    is DownloadsPending.DownloadAllMissing -> "Download what is missing for ${pending.titles} titles?"
                },
                style = InkText.title(),
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                InkButton("Yes", { on(DownloadsEvent.ConfirmPending) })
                InkButton("Cancel", { on(DownloadsEvent.DismissPending) }, kind = InkButtonKind.Ghost)
            }
        }
    }
}

// One chapter in the queue: where it stands, and cancel, or retry once it failed.
@Composable
internal fun QueueLine(
    row: QueueRow,
    onOpen: () -> Unit,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
) {
    val failed = row.status == DownloadStatus.Failed
    val state =
        when (row.status) {
            DownloadStatus.Downloading -> row.progress?.let { "${(it * 100).roundToInt()}%" } ?: "Starting"
            DownloadStatus.Paused -> "Paused"
            DownloadStatus.Failed -> row.error?.takeIf { it.isNotBlank() }?.let { "Failed: $it" } ?: "Failed"
            else -> "Waiting"
        }
    InkRow(
        title = row.title,
        subtitle = "${row.chapterLabel} · $state",
        onClick = onOpen,
        leading = { SmallCover(row.coverUrl, row.chapter.series.sourceId) },
        trailing = {
            if (failed) {
                InkIconButton(InkIcons.Refresh, "Retry ${row.chapterLabel}", onRetry, tint = Ink.colors.danger)
            } else {
                InkIconButton(InkIcons.Close, "Cancel ${row.chapterLabel}", onCancel, tint = Ink.colors.muted)
            }
        },
    )
}

@Composable
private fun SmallCover(
    url: String?,
    sourceId: String,
) {
    InkImage(
        url?.let { ImageRef(url = it, sourceId = sourceId) },
        Modifier.width(36.dp).aspectRatio(2f / 3f).clip(InkShapes.Cover),
    )
}

private const val QUEUE_SHOWN = 30

/** The cache line: how much the kept pictures and pages take, and a button that throws them away. Nothing where there is none. */
private fun LazyListScope.cacheRow(host: InkstoneHost) {
    group("Cache")
    item(key = "cache") {
        val scope = rememberCoroutineScope()
        var bytes by remember { mutableStateOf<Long?>(null) }
        var clearing by remember { mutableStateOf(false) }
        LaunchedEffect(host) { bytes = host.cacheBytes() }
        InkRow(
            "Clear cache",
            subtitle =
                when {
                    clearing -> "Clearing\u2026"
                    bytes == null -> "Pictures and pages kept so they open faster. Downloads stay."
                    else -> "${bytesText(bytes ?: 0L)} of pictures and pages kept so they open faster. Downloads stay."
                },
            trailing = {
                InkButton(
                    "Clear",
                    {
                        if (!clearing) {
                            clearing = true
                            scope.launch {
                                host.clearCache()
                                bytes = host.cacheBytes()
                                clearing = false
                            }
                        }
                    },
                    kind = InkButtonKind.Ghost,
                    enabled = !clearing && bytes != 0L,
                )
            },
        )
    }
}

private fun bytesText(bytes: Long): String =
    when {
        bytes >= 1L shl 30 -> "${(bytes / (1L shl 30).toDouble() * 10).roundToInt() / 10.0} GB"
        bytes >= 1L shl 20 -> "${bytes / (1L shl 20)} MB"
        bytes > 0 -> "${bytes / 1024} KB"
        else -> "Nothing yet"
    }

// ---- Backup and restore ----

@Composable
private fun BackupPage(nav: InkNavigator) {
    val vm = koinViewModel<BackupViewModel>()
    val state by vm.state.collectAsState()
    val host = LocalInkstoneHost.current
    val choose = host.rememberFileChooser { vm.onEvent(BackupEvent.FilePicked(it)) }
    LaunchedEffect(state.request?.requestId) {
        val r = state.request ?: return@LaunchedEffect
        when (r) {
            is BackupRequest.ShareFile -> host.shareFile(r.path, r.name)
        }
        vm.onEvent(BackupEvent.RequestHandled(r.requestId))
    }
    val sched = state.schedule
    SettingsFrame(InkSettings.Backup, nav, state.message, { vm.onEvent(BackupEvent.MessageShown(it)) }) {
        lead()
        item {
            Row(Modifier.padding(horizontal = InkSpace.Gutter), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                InkButton("Back up now", { vm.onEvent(BackupEvent.StartExport) }, icon = InkIcons.Download, modifier = Modifier.weight(1f))
                InkButton("Restore", choose, kind = InkButtonKind.Ghost, icon = InkIcons.Refresh, modifier = Modifier.weight(1f))
            }
        }
        item {
            BasicText(
                "Backups are files you keep: nothing goes to a cloud. Restore reads backups from Inkstone, Boundless, " +
                    "Sumizuri, Mihon and Tachiyomi (.tachibk), Mangayomi and Paperback.",
                Modifier.padding(horizontal = InkSpace.Gutter, vertical = 12.dp),
                style = InkText.small(),
            )
        }
        if (state.flow !is BackupFlow.Idle) item { FlowCard(state.flow, vm::onEvent) }
        group("Automatic backups")
        item {
            ToggleRow("Back up on a schedule", "Kept on this device; share any of them below", sched.enabled) {
                vm.onEvent(BackupEvent.SetAutoBackup(it))
            }
        }
        item {
            val choices = sched.intervalChoices()
            ChoiceRow(
                "Every",
                null,
                choices.map { intervalWord(it) },
                choices.indexOf(sched.intervalHours).coerceAtLeast(0),
                sched.enabled,
            ) {
                vm.onEvent(BackupEvent.SetInterval(choices[it]))
            }
        }
        item {
            ChoiceRow(
                "Keep",
                null,
                state.keepChoices.map {
                    if (it <=
                        0
                    ) {
                        "All"
                    } else {
                        "$it"
                    }
                },
                state.keepChoices.indexOf(sched.keepCount).coerceAtLeast(0),
                sched.enabled,
            ) {
                vm.onEvent(BackupEvent.SetKeep(state.keepChoices[it]))
            }
        }
        item {
            ToggleRow("Safety copy before a restore", "A backup of what you have now, made first", sched.safetySnapshot) {
                vm.onEvent(BackupEvent.SetSafetySnapshot(it))
            }
        }
        if (state.snapshots.isNotEmpty()) {
            group("On this device")
            items(state.snapshots, key = { it.fileName }) { snap ->
                InkRow(
                    title = snap.fileName,
                    subtitle = bytesText(snap.sizeBytes),
                    trailing = {
                        Row {
                            InkIconButton(
                                InkIcons.Refresh,
                                "Restore this backup",
                                { vm.onEvent(BackupEvent.RestoreSnapshot(snap.fileName)) },
                            )
                            InkIconButton(
                                InkIcons.Close,
                                "Delete this backup",
                                { vm.onEvent(BackupEvent.DeleteSnapshot(snap.fileName)) },
                                tint = Ink.colors.muted,
                            )
                        }
                    },
                )
            }
        }
    }
}

private fun intervalWord(hours: Int): String =
    when {
        hours % 168 == 0 -> if (hours == 168) "Week" else "${hours / 168} weeks"
        hours % 24 == 0 -> if (hours == 24) "Day" else "${hours / 24} days"
        else -> "${hours}h"
    }

@Composable
private fun FlowCard(
    flow: BackupFlow,
    onEvent: (BackupEvent) -> Unit,
) {
    val c = Ink.colors
    InkCard(Modifier.fillMaxWidth().padding(InkSpace.Gutter)) {
        Column {
            when (flow) {
                is BackupFlow.ChoosingExport -> {
                    BasicText("What to back up", style = InkText.heading(22))
                    Spacer(Modifier.height(8.dp))
                    flow.groups.forEach { g ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            BasicText(
                                g.label,
                                Modifier.weight(1f),
                                style = InkText.body().copy(color = if (g.unavailable) c.muted else c.ink),
                            )
                            InkSwitch(g.selected, { if (!g.unavailable) onEvent(BackupEvent.ToggleExportGroup(g.section)) })
                        }
                    }
                    Actions("Continue", { onEvent(BackupEvent.ContinueExport) }, onEvent)
                }

                BackupFlow.AskingExportPassword -> {
                    ExportPassword(onEvent)
                }

                is BackupFlow.Exporting -> {
                    Progress("Writing the backup", flow.done, flow.total)
                }

                BackupFlow.Opening -> {
                    InkLoading("Reading the file")
                }

                is BackupFlow.AskingPassword -> {
                    PasswordAsk(flow.wrong, onEvent)
                }

                is BackupFlow.ChoosingRestore -> {
                    BasicText("Restore from ${originName(flow.origin)}", style = InkText.heading(22))
                    flow.notes.forEach { BasicText(it, style = InkText.small()) }
                    Spacer(Modifier.height(8.dp))
                    flow.rows.forEach { r ->
                        val available = r.availability == RestoreAvailability.Available
                        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                BasicText(r.label, style = InkText.body().copy(color = if (available) c.ink else c.muted))
                                r.preview?.let { p -> BasicText("${p.toAdd} new · ${p.toUpdate} updated", style = InkText.small()) }
                                if (!available) BasicText("Not in this file", style = InkText.small())
                            }
                            if (available) InkSwitch(r.selected, { onEvent(BackupEvent.ToggleRestoreSection(r.section)) })
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    if (flow.canRestore) {
                        Actions(
                            "Restore",
                            { onEvent(BackupEvent.ConfirmRestore) },
                            onEvent,
                        )
                    } else {
                        Actions(null, {}, onEvent)
                    }
                }

                is BackupFlow.SnapshotFailed -> {
                    BasicText("The safety copy failed", style = InkText.heading(22))
                    BasicText(flow.message, style = InkText.small())
                    Actions("Restore anyway", { onEvent(BackupEvent.RestoreWithoutSnapshot) }, onEvent)
                }

                is BackupFlow.Restoring -> {
                    BasicText(if (flow.cancelling) "Stopping…" else "Restoring", style = InkText.heading(22))
                    flow.rows.forEach { r -> RunLine(r.label, r.phase, r.done, r.total) }
                    if (!flow.cancelling) InkButton("Stop", { onEvent(BackupEvent.Cancel) }, kind = InkButtonKind.Quiet)
                }

                is BackupFlow.Finished -> {
                    BasicText("Restored", style = InkText.heading(22))
                    BasicText("${flow.summary.totalAdded} items added", style = InkText.small())
                    flow.summary.notes.forEach { BasicText(it, style = InkText.small()) }
                    flow.rows.forEach { r -> RunLine(r.label, r.phase, r.done, r.total) }
                    Spacer(Modifier.height(8.dp))
                    InkButton("Done", { onEvent(BackupEvent.DismissResult) })
                }

                BackupFlow.Idle -> {}
            }
        }
    }
}

@Composable
private fun Actions(
    primary: String?,
    onPrimary: () -> Unit,
    onEvent: (BackupEvent) -> Unit,
) {
    Spacer(Modifier.height(8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (primary != null) InkButton(primary, onPrimary)
        InkButton("Cancel", { onEvent(BackupEvent.Cancel) }, kind = InkButtonKind.Ghost)
    }
}

@Composable
private fun Progress(
    title: String,
    done: Int,
    total: Int,
) {
    val c = Ink.colors
    BasicText(title, style = InkText.title())
    Spacer(Modifier.height(8.dp))
    val f = if (total > 0) done.toFloat() / total else 0f
    Box(
        Modifier
            .fillMaxWidth()
            .height(4.dp)
            .clip(CircleShape)
            .background(c.hairline),
    ) {
        Box(Modifier.fillMaxWidth(f).height(4.dp).background(c.seal))
    }
}

@Composable
private fun RunLine(
    label: String,
    phase: RunPhase,
    done: Int,
    total: Int,
) {
    val c = Ink.colors
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        BasicText(label, Modifier.weight(1f), style = InkText.body())
        BasicText(
            when (phase) {
                RunPhase.Running -> if (total > 0) "$done / $total" else "WORKING"
                else -> phase.name.uppercase()
            },
            style = InkText.kicker().copy(color = if (phase == RunPhase.Failed) c.danger else c.muted),
        )
    }
}

@Composable
private fun PasswordAsk(
    wrong: Boolean,
    onEvent: (BackupEvent) -> Unit,
) {
    var text by remember { mutableStateOf("") }
    BasicText("This backup is locked", style = InkText.heading(22))
    if (wrong) BasicText("That password did not open it.", style = InkText.small().copy(color = Ink.colors.danger))
    Spacer(Modifier.height(10.dp))
    app.inkstone.ui.ink
        .InkSearchField(text, { text = it }, "Password", Modifier.fillMaxWidth(), secure = true)
    Actions("Open", { onEvent(BackupEvent.PasswordEntered(text)) }, onEvent)
}

private fun originName(origin: moe.boundless.core.model.backup.BackupOrigin): String =
    when (origin) {
        moe.boundless.core.model.backup.BackupOrigin.Mihon -> "Mihon"
        moe.boundless.core.model.backup.BackupOrigin.Paperback -> "Paperback"
        moe.boundless.core.model.backup.BackupOrigin.Sumizuri -> "Sumizuri"
        moe.boundless.core.model.backup.BackupOrigin.Mangayomi -> "Mangayomi"
        moe.boundless.core.model.backup.BackupOrigin.BoundlessKmp -> "an Inkstone backup"
        else -> "a Boundless backup"
    }

@Composable
private fun ExportPassword(onEvent: (BackupEvent) -> Unit) {
    var text by remember { mutableStateOf("") }
    BasicText("Lock the file with a password?", style = InkText.heading(22))
    BasicText(
        "Without one, anyone with the file can read your library. Inkstone and Boundless open a locked file; other apps cannot.",
        style = InkText.small(),
    )
    Spacer(Modifier.height(10.dp))
    app.inkstone.ui.ink
        .InkSearchField(text, { text = it }, "Password (optional)", Modifier.fillMaxWidth(), secure = true)
    Actions(
        if (text.isEmpty()) "Save without a password" else "Save locked",
        { onEvent(BackupEvent.ConfirmExport(text.ifEmpty { null })) },
        onEvent,
    )
}
