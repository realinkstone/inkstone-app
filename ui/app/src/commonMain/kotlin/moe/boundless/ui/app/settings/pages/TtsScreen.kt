package moe.boundless.ui.app.settings.pages

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.reader.PageTransfer
import moe.boundless.core.model.tts.Dynamics
import moe.boundless.feature.settings.tts.PackRow
import moe.boundless.feature.settings.tts.PauseKind
import moe.boundless.feature.settings.tts.SkipKind
import moe.boundless.feature.settings.tts.TtsEvent
import moe.boundless.feature.settings.tts.TtsUiState
import moe.boundless.feature.settings.tts.VoiceRow
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.tts_add
import moe.boundless.ui.app.resources.tts_add_character
import moe.boundless.ui.app.resources.tts_add_character_note
import moe.boundless.ui.app.resources.tts_add_word
import moe.boundless.ui.app.resources.tts_auto_advance
import moe.boundless.ui.app.resources.tts_brightness
import moe.boundless.ui.app.resources.tts_brightness_note
import moe.boundless.ui.app.resources.tts_character
import moe.boundless.ui.app.resources.tts_character_name
import moe.boundless.ui.app.resources.tts_character_note
import moe.boundless.ui.app.resources.tts_default
import moe.boundless.ui.app.resources.tts_depth
import moe.boundless.ui.app.resources.tts_depth_note
import moe.boundless.ui.app.resources.tts_dialogue
import moe.boundless.ui.app.resources.tts_downloading_percent
import moe.boundless.ui.app.resources.tts_dynamics
import moe.boundless.ui.app.resources.tts_dynamics_light
import moe.boundless.ui.app.resources.tts_dynamics_medium
import moe.boundless.ui.app.resources.tts_dynamics_off
import moe.boundless.ui.app.resources.tts_dynamics_strong
import moe.boundless.ui.app.resources.tts_from_size
import moe.boundless.ui.app.resources.tts_hear
import moe.boundless.ui.app.resources.tts_in_use
import moe.boundless.ui.app.resources.tts_installed
import moe.boundless.ui.app.resources.tts_installed_of
import moe.boundless.ui.app.resources.tts_narration
import moe.boundless.ui.app.resources.tts_pace
import moe.boundless.ui.app.resources.tts_pace_note
import moe.boundless.ui.app.resources.tts_pack_download
import moe.boundless.ui.app.resources.tts_pack_installed
import moe.boundless.ui.app.resources.tts_pack_not_downloaded
import moe.boundless.ui.app.resources.tts_pack_on_device
import moe.boundless.ui.app.resources.tts_pack_remove
import moe.boundless.ui.app.resources.tts_pause_comma
import moe.boundless.ui.app.resources.tts_pause_dash
import moe.boundless.ui.app.resources.tts_pause_ellipsis
import moe.boundless.ui.app.resources.tts_pause_paragraph
import moe.boundless.ui.app.resources.tts_pause_scene
import moe.boundless.ui.app.resources.tts_pause_sentence
import moe.boundless.ui.app.resources.tts_pause_title
import moe.boundless.ui.app.resources.tts_pauses
import moe.boundless.ui.app.resources.tts_piper_blurb
import moe.boundless.ui.app.resources.tts_presence
import moe.boundless.ui.app.resources.tts_presence_note
import moe.boundless.ui.app.resources.tts_preset
import moe.boundless.ui.app.resources.tts_preset_custom
import moe.boundless.ui.app.resources.tts_pronunciation
import moe.boundless.ui.app.resources.tts_pronunciation_note
import moe.boundless.ui.app.resources.tts_room
import moe.boundless.ui.app.resources.tts_room_note
import moe.boundless.ui.app.resources.tts_said_as
import moe.boundless.ui.app.resources.tts_same_as_narration
import moe.boundless.ui.app.resources.tts_sample
import moe.boundless.ui.app.resources.tts_say_hint
import moe.boundless.ui.app.resources.tts_section_custom
import moe.boundless.ui.app.resources.tts_section_read
import moe.boundless.ui.app.resources.tts_section_voices
import moe.boundless.ui.app.resources.tts_skip_brackets
import moe.boundless.ui.app.resources.tts_skip_headings
import moe.boundless.ui.app.resources.tts_skip_links
import moe.boundless.ui.app.resources.tts_skip_notes
import moe.boundless.ui.app.resources.tts_sounds
import moe.boundless.ui.app.resources.tts_sounds_note
import moe.boundless.ui.app.resources.tts_speed
import moe.boundless.ui.app.resources.tts_speed_note
import moe.boundless.ui.app.resources.tts_stop
import moe.boundless.ui.app.resources.tts_system_blurb
import moe.boundless.ui.app.resources.tts_system_title
import moe.boundless.ui.app.resources.tts_tier_basic
import moe.boundless.ui.app.resources.tts_tier_enhanced
import moe.boundless.ui.app.resources.tts_tier_premium
import moe.boundless.ui.app.resources.tts_title
import moe.boundless.ui.app.resources.tts_use
import moe.boundless.ui.app.resources.tts_use_suggestion
import moe.boundless.ui.app.resources.tts_vocal_sounds
import moe.boundless.ui.app.resources.tts_vocal_sounds_note
import moe.boundless.ui.app.resources.tts_voice
import moe.boundless.ui.app.resources.tts_voice_count
import moe.boundless.ui.app.resources.tts_voices_intro
import moe.boundless.ui.app.resources.tts_voices_note
import moe.boundless.ui.app.resources.tts_warmth
import moe.boundless.ui.app.resources.tts_warmth_note
import moe.boundless.ui.app.resources.tts_what_is_read
import moe.boundless.ui.app.resources.tts_word_hint
import moe.boundless.ui.app.settings.MintDecimalStepperRow
import moe.boundless.ui.app.settings.MintPick
import moe.boundless.ui.app.settings.MintPickRow
import moe.boundless.ui.app.settings.MintSettingsPage
import moe.boundless.ui.app.settings.MintStepperRow
import moe.boundless.ui.mint.MintActionRow
import moe.boundless.ui.mint.MintBody
import moe.boundless.ui.mint.MintChoices
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintLineRow
import moe.boundless.ui.mint.MintProgressBar
import moe.boundless.ui.mint.MintSection
import moe.boundless.ui.mint.MintSpinner
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintTextField
import moe.boundless.ui.mint.MintToggleRow
import moe.boundless.ui.mint.MintTone
import moe.boundless.ui.mint.MonoLabel
import moe.boundless.ui.mint.MonoTabs
import org.jetbrains.compose.resources.stringResource
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class TtsSection { ReadAloud, Voices, Customisation }

/** One group of voices on the Voices page: an engine with its packs, or the voices built into the phone. */
private class VoiceGroup(
    val id: String,
    val title: String,
    val blurb: String,
    val packs: List<PackRow>,
    val voices: List<VoiceRow>,
) {
    val bytes: Long get() = if (packs.size > 1) (packs.minOfOrNull { it.bytes } ?: 0L) else (packs.firstOrNull()?.bytes ?: 0L)
    val installedPacks: Int get() = packs.count { it.installed }
    val downloading: PackRow? get() = packs.firstOrNull { it.downloading }
    val isSystem: Boolean get() = packs.isEmpty()
}

/**
 * The Text to speech page in Mint: Read aloud, Voices and Customisation as tabs. [languageName] words a voice's language code in the
 * reader's language. The back closes an open voice set before it leaves the page.
 */
@Composable
public fun TtsScreen(
    state: TtsUiState,
    onEvent: (TtsEvent) -> Unit,
    onBack: (() -> Unit)?,
    languageName: (String) -> String,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
) {
    var shown by remember { mutableStateOf(TtsSection.ReadAloud) }
    var openGroup by remember { mutableStateOf<String?>(null) }
    val send by rememberUpdatedState(onEvent)
    DisposableEffect(Unit) { onDispose { send(TtsEvent.StopSound) } }
    val inGroup = openGroup != null && shown == TtsSection.Voices
    Box(modifier.fillMaxSize().testTag("tts_screen")) {
        MintSettingsPage(
            stringResource(Res.string.tts_title),
            if (inGroup) {
                {
                    onEvent(TtsEvent.StopSound)
                    openGroup = null
                }
            } else {
                onBack
            },
            Modifier,
            contentPadding,
            animate,
        ) {
            if (!state.isLoaded) {
                Box(Modifier.fillMaxWidth().padding(top = 40.dp), contentAlignment = Alignment.Center) { MintSpinner() }
                return@MintSettingsPage
            }
            val names =
                mapOf(
                    TtsSection.ReadAloud to stringResource(Res.string.tts_section_read),
                    TtsSection.Voices to stringResource(Res.string.tts_section_voices),
                    TtsSection.Customisation to stringResource(Res.string.tts_section_custom),
                )
            MonoTabs(
                TtsSection.entries.toList(),
                shown,
                { names.getValue(it) },
                { shown = it },
                Modifier.padding(vertical = 8.dp),
                scrollable = true,
            )
            when (shown) {
                TtsSection.ReadAloud -> ReadAloud(state, onEvent, animate)
                TtsSection.Voices -> Voices(state, onEvent, openGroup, { openGroup = it }, languageName)
                TtsSection.Customisation -> Customisation(state, onEvent, animate)
            }
        }
    }
}

private fun fixed(
    value: Double,
    decimals: Int,
    signed: Boolean = false,
): String {
    var factor = 1
    repeat(decimals) { factor *= 10 }
    val scaled = (abs(value) * factor).roundToInt()
    val whole = scaled / factor
    val frac = (scaled % factor).toString().padStart(decimals, '0')
    val sign =
        if (value < 0 && scaled != 0) {
            "-"
        } else if (signed) {
            "+"
        } else {
            ""
        }
    return if (decimals == 0) "$sign$whole" else "$sign$whole.$frac"
}

private fun voiceName(
    key: String?,
    state: TtsUiState,
    default: String,
): String = if (key.isNullOrEmpty()) default else state.voices.firstOrNull { it.key == key }?.name ?: default

@Composable
private fun ReadAloud(
    state: TtsUiState,
    onEvent: (TtsEvent) -> Unit,
    animate: Boolean,
) {
    val s = state.settings
    val default = stringResource(Res.string.tts_default)
    val sameAsNarration = stringResource(Res.string.tts_same_as_narration)
    MintSection(stringResource(Res.string.tts_voice))
    val voicePicks = state.voices.map { MintPick(it.key, it.name) }
    MintPickRow(
        stringResource(Res.string.tts_narration),
        listOf(MintPick("", default)) + voicePicks,
        s.narrationVoice?.key ?: "",
        { onEvent(TtsEvent.SetNarration(it.ifEmpty { null })) },
        animate = animate,
    )
    MintPickRow(
        stringResource(Res.string.tts_dialogue),
        listOf(MintPick("", sameAsNarration)) + voicePicks,
        s.dialogueVoice?.key ?: "",
        { onEvent(TtsEvent.SetDialogue(it.ifEmpty { null })) },
        animate = animate,
    )
    MintDecimalStepperRow(
        stringResource(Res.string.tts_speed),
        s.shaping.speed,
        0.5..3.0,
        0.05,
        { onEvent(TtsEvent.SetSpeed(it)) },
        { fixed(it, 2) + "x" },
        note = stringResource(Res.string.tts_speed_note),
        tag = "tts_speed",
    )
    MintActionRow(
        stringResource(if (state.sampling) Res.string.tts_stop else Res.string.tts_sample),
        { onEvent(if (state.sampling) TtsEvent.StopSound else TtsEvent.Sample) },
    )
    MintBody(stringResource(Res.string.tts_voices_note), color = MintColors.Dim)

    MintSection(stringResource(Res.string.tts_pauses))
    Pause(Res.string.tts_pause_comma, s.pauses.commaMs, PauseKind.Comma, onEvent)
    Pause(Res.string.tts_pause_sentence, s.pauses.sentenceMs, PauseKind.Sentence, onEvent)
    Pause(Res.string.tts_pause_paragraph, s.pauses.paragraphMs, PauseKind.Paragraph, onEvent)
    Pause(Res.string.tts_pause_scene, s.pauses.sceneBreakMs, PauseKind.Scene, onEvent)
    Pause(Res.string.tts_pause_title, s.pauses.titleMs, PauseKind.Title, onEvent)
    Pause(Res.string.tts_pause_ellipsis, s.pauses.ellipsisMs, PauseKind.Ellipsis, onEvent)
    Pause(Res.string.tts_pause_dash, s.pauses.dashMs, PauseKind.Dash, onEvent)

    MintSection(stringResource(Res.string.tts_what_is_read))
    Skip(Res.string.tts_skip_notes, s.skip.authorNotes, SkipKind.AuthorNotes, onEvent)
    Skip(Res.string.tts_skip_links, s.skip.links, SkipKind.Links, onEvent)
    Skip(Res.string.tts_skip_headings, s.skip.headings, SkipKind.Headings, onEvent)
    Skip(Res.string.tts_skip_brackets, s.skip.brackets, SkipKind.Brackets, onEvent)
    MintToggleRow(
        stringResource(Res.string.tts_auto_advance),
        s.autoAdvance,
        { onEvent(TtsEvent.SetAutoAdvance(it)) },
        Modifier.testTag("tts_auto_advance"),
    )
}

@Composable
private fun Pause(
    title: org.jetbrains.compose.resources.StringResource,
    ms: Int,
    kind: PauseKind,
    onEvent: (TtsEvent) -> Unit,
) {
    MintStepperRow(
        stringResource(title),
        ms,
        0..2000,
        { onEvent(TtsEvent.SetPause(kind, it)) },
        step = 50,
        tag = "tts_pause_${kind.name.lowercase()}",
        format = { fixed(it / 1000.0, 2) + "s" },
    )
}

@Composable
private fun Skip(
    title: org.jetbrains.compose.resources.StringResource,
    on: Boolean,
    kind: SkipKind,
    onEvent: (TtsEvent) -> Unit,
) {
    MintToggleRow(stringResource(title), on, { onEvent(TtsEvent.SetSkip(kind, it)) }, Modifier.testTag("tts_skip_${kind.name.lowercase()}"))
}

@Composable
private fun voiceGroups(state: TtsUiState): List<VoiceGroup> {
    val piperBlurb = stringResource(Res.string.tts_piper_blurb)
    val systemTitle = stringResource(Res.string.tts_system_title)
    val systemBlurb = stringResource(Res.string.tts_system_blurb)
    val found = mutableListOf<VoiceGroup>()
    val order = mutableListOf<String>()
    for (pack in state.packs) if (pack.engine !in order) order += pack.engine
    for (engine in order) {
        val packs = state.packs.filter { it.engine == engine }
        val first = packs[0]
        found +=
            VoiceGroup(
                engine,
                if (engine == "Piper") "Piper" else first.name,
                if (engine == "Piper") piperBlurb else first.summary,
                packs,
                state.voices.filter { it.engine == engine },
            )
    }
    val system = state.voices.filter { it.builtIn }
    if (system.isNotEmpty()) found += VoiceGroup("system", systemTitle, systemBlurb, emptyList(), system)
    return found
}

@Composable
private fun Voices(
    state: TtsUiState,
    onEvent: (TtsEvent) -> Unit,
    open: String?,
    setOpen: (String?) -> Unit,
    languageName: (String) -> String,
) {
    if (!state.voicesLoaded) {
        Box(Modifier.fillMaxWidth().padding(top = 40.dp), contentAlignment = Alignment.Center) { MintSpinner() }
        return
    }
    val groups = voiceGroups(state)
    val group = groups.firstOrNull { it.id == open }
    if (group == null) {
        MintBody(stringResource(Res.string.tts_voices_intro), color = MintColors.Dim)
        for (g in groups) {
            val installed = g.isSystem || g.installedPacks > 0
            MintActionRow(
                g.title,
                {
                    if (installed || g.packs.size > 1) {
                        setOpen(g.id)
                    } else {
                        g.packs.firstOrNull()?.let { if (!it.downloading) onEvent(TtsEvent.DownloadPack(it.id)) }
                    }
                },
                Modifier.testTag("tts_group_${g.id}"),
                trailing = if (installed) "✓" else null,
                note = tileDetail(g),
            )
            g.downloading?.let { MintProgressBar(it.progress.toFloat(), Modifier.fillMaxWidth().padding(bottom = 6.dp)) }
        }
        return
    }
    MintSection(group.title)
    MintBody(group.blurb, color = MintColors.Dim)
    for (pack in group.packs) PackItem(pack, group.packs.size > 1, onEvent)
    if (group.isSystem) {
        for (tier in listOf("Premium", "Enhanced", "Basic")) {
            val list = group.voices.filter { it.tier == tier }
            if (list.isEmpty()) continue
            MintSection(
                stringResource(
                    when (tier) {
                        "Premium" -> Res.string.tts_tier_premium
                        "Enhanced" -> Res.string.tts_tier_enhanced
                        else -> Res.string.tts_tier_basic
                    },
                ),
            )
            for (voice in list) VoiceItem(voice, onEvent, languageName)
        }
    } else {
        for (voice in group.voices) VoiceItem(voice, onEvent, languageName)
    }
}

@Composable
private fun tileDetail(group: VoiceGroup): String {
    @Composable fun voices(count: Int) = stringResource(Res.string.tts_voice_count, count)
    if (group.isSystem) return voices(group.voices.size)
    group.downloading?.let { return stringResource(Res.string.tts_downloading_percent, (it.progress * 100).toInt()) }
    val size = PageTransfer.size(group.bytes)
    if (group.packs.size > 1) {
        return if (group.installedPacks == 0) {
            voices(group.packs.size) + "  /  " + stringResource(Res.string.tts_from_size, size)
        } else {
            stringResource(Res.string.tts_installed_of, group.installedPacks, group.packs.size)
        }
    }
    val pack = group.packs[0]
    return voices(pack.voiceCount) + "  /  " + if (pack.installed) stringResource(Res.string.tts_installed) else size
}

@Composable
private fun VoiceItem(
    voice: VoiceRow,
    onEvent: (TtsEvent) -> Unit,
    languageName: (String) -> String,
) {
    val detail = listOf(languageName(voice.language), voice.gender).filter { it.isNotEmpty() }.joinToString("  /  ")
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) {
            MintActionRow(
                voice.name,
                { onEvent(TtsEvent.SetNarration(voice.key)) },
                Modifier.testTag("tts_voice_${voice.key}"),
                trailing = if (voice.selected) stringResource(Res.string.tts_in_use) else stringResource(Res.string.tts_use),
                note = detail,
            )
        }
        MintTextAction(
            if (voice.previewing) stringResource(Res.string.tts_stop) else stringResource(Res.string.tts_hear),
            { onEvent(if (voice.previewing) TtsEvent.StopSound else TtsEvent.Preview(voice.key)) },
        )
    }
}

@Composable
private fun PackItem(
    pack: PackRow,
    many: Boolean,
    onEvent: (TtsEvent) -> Unit,
) {
    val size = PageTransfer.size(pack.bytes)
    val percent = (pack.progress * 100).toInt()
    MintLineRow(
        if (many) pack.name else stringResource(if (pack.installed) Res.string.tts_pack_installed else Res.string.tts_pack_not_downloaded),
        note =
            if (pack.downloading) {
                "$percent%"
            } else {
                pack.error ?: if (pack.installed) stringResource(Res.string.tts_pack_on_device, size) else size
            },
    ) {
        MintTextAction(
            if (pack.downloading) {
                "$percent%"
            } else {
                stringResource(
                    if (pack.installed) Res.string.tts_pack_remove else Res.string.tts_pack_download,
                )
            },
            {
                if (pack.installed) {
                    onEvent(TtsEvent.RemovePack(pack.id))
                } else if (!pack.downloading) {
                    onEvent(TtsEvent.DownloadPack(pack.id))
                }
            },
            tone = if (pack.installed) MintTone.Error else MintTone.Bone,
        )
    }
    if (pack.downloading) MintProgressBar(pack.progress.toFloat(), Modifier.fillMaxWidth().padding(bottom = 6.dp))
}

@Composable
private fun Customisation(
    state: TtsUiState,
    onEvent: (TtsEvent) -> Unit,
    animate: Boolean,
) {
    val sh = state.settings.shaping
    MintSection(stringResource(Res.string.tts_character))
    val custom = stringResource(Res.string.tts_preset_custom)
    MintPickRow(
        stringResource(Res.string.tts_preset),
        listOf(MintPick("", custom)) + state.presets.map { MintPick(it.id, it.name) },
        state.presetId ?: "",
        { if (it.isNotEmpty()) onEvent(TtsEvent.ApplyPreset(it)) },
        animate = animate,
    )
    MintDecimalStepperRow(
        stringResource(Res.string.tts_depth),
        sh.depthSemitones,
        -6.0..6.0,
        0.5,
        { onEvent(TtsEvent.SetDepth(it)) },
        { fixed(it, 1, true) + " st" },
        note = stringResource(Res.string.tts_depth_note),
        tag = "tts_depth",
    )
    MintDecimalStepperRow(
        stringResource(Res.string.tts_warmth),
        sh.warmthDb,
        -6.0..9.0,
        0.5,
        { onEvent(TtsEvent.SetWarmth(it)) },
        { fixed(it, 1, true) + " dB" },
        note = stringResource(Res.string.tts_warmth_note),
        tag = "tts_warmth",
    )
    MintDecimalStepperRow(
        stringResource(Res.string.tts_presence),
        sh.presenceDb,
        -4.0..4.0,
        0.5,
        { onEvent(TtsEvent.SetPresence(it)) },
        { fixed(it, 1, true) + " dB" },
        note = stringResource(Res.string.tts_presence_note),
        tag = "tts_presence",
    )
    MintDecimalStepperRow(
        stringResource(Res.string.tts_brightness),
        sh.brightnessDb,
        -6.0..6.0,
        0.5,
        { onEvent(TtsEvent.SetBrightness(it)) },
        { fixed(it, 1, true) + " dB" },
        note = stringResource(Res.string.tts_brightness_note),
        tag = "tts_brightness",
    )
    MintStepperRow(
        stringResource(Res.string.tts_room),
        sh.roomPercent,
        0..100,
        { onEvent(TtsEvent.SetRoom(it)) },
        note = stringResource(Res.string.tts_room_note),
        step = 5,
        tag = "tts_room",
        format = { "$it%" },
    )
    MintStepperRow(
        stringResource(Res.string.tts_pace),
        sh.paceVariancePercent,
        0..10,
        { onEvent(TtsEvent.SetPace(it)) },
        note = stringResource(Res.string.tts_pace_note),
        tag = "tts_pace",
        format = { "$it%" },
    )
    MonoLabel(stringResource(Res.string.tts_dynamics), Modifier.padding(top = 10.dp, bottom = 6.dp), MintColors.Body)
    val dynamicsNames =
        mapOf(
            Dynamics.Off to stringResource(Res.string.tts_dynamics_off),
            Dynamics.Light to stringResource(Res.string.tts_dynamics_light),
            Dynamics.Medium to stringResource(Res.string.tts_dynamics_medium),
            Dynamics.Strong to stringResource(Res.string.tts_dynamics_strong),
        )
    MintChoices(Dynamics.entries.toList(), sh.dynamics, { dynamicsNames.getValue(it) }, { onEvent(TtsEvent.SetDynamics(it)) })
    MintBody(stringResource(Res.string.tts_character_note), color = MintColors.Dim)

    MintSection(stringResource(Res.string.tts_sounds))
    MintToggleRow(
        stringResource(Res.string.tts_vocal_sounds),
        state.settings.vocalSounds,
        { onEvent(TtsEvent.SetVocalSounds(it)) },
        Modifier.testTag("tts_vocal_sounds"),
        note = stringResource(Res.string.tts_vocal_sounds_note),
    )
    val dialogue = stringResource(Res.string.tts_dialogue)
    val voicePicks = state.voices.map { MintPick(it.key, it.name) }
    for (character in state.settings.characters) {
        MintPickRow(
            character.name,
            listOf(MintPick("", dialogue)) + voicePicks,
            character.voice?.key ?: "",
            { onEvent(TtsEvent.SetCharacterVoice(character.name, it.ifEmpty { null })) },
            animate = animate,
        )
        MintTextAction(
            stringResource(Res.string.tts_pack_remove),
            { onEvent(TtsEvent.RemoveCharacter(character.name)) },
            tone = MintTone.Error,
        )
    }
    var character by remember { mutableStateOf("") }
    MintBody(stringResource(Res.string.tts_add_character), Modifier.padding(top = 10.dp), color = MintColors.Bone)
    MintBody(stringResource(Res.string.tts_add_character_note), color = MintColors.Dim)
    MintTextField(character, { character = it }, placeholder = stringResource(Res.string.tts_character_name))
    MintTextAction(
        stringResource(Res.string.tts_add),
        {
            onEvent(TtsEvent.AddCharacter(character))
            character = ""
        },
        enabled = character.isNotBlank(),
    )
    MintBody(stringResource(Res.string.tts_sounds_note), color = MintColors.Dim)

    MintSection(stringResource(Res.string.tts_pronunciation))
    for (entry in state.words) {
        MintLineRow(entry.match, note = stringResource(Res.string.tts_said_as, entry.say)) {
            MintTextAction(stringResource(Res.string.tts_pack_remove), { onEvent(TtsEvent.RemoveWord(entry.id)) }, tone = MintTone.Error)
        }
    }
    var word by remember { mutableStateOf("") }
    var say by remember { mutableStateOf("") }
    MintBody(stringResource(Res.string.tts_add_word), Modifier.padding(top = 10.dp), color = MintColors.Bone)
    MintTextField(
        word,
        {
            word = it
            onEvent(TtsEvent.Suggest(it))
        },
        placeholder = stringResource(Res.string.tts_word_hint),
    )
    MintTextField(say, { say = it }, placeholder = stringResource(Res.string.tts_say_hint))
    val suggestion = state.suggestion
    if (suggestion != null && say.isEmpty()) {
        MintTextAction(stringResource(Res.string.tts_use_suggestion, suggestion), { say = suggestion })
    }
    MintTextAction(
        stringResource(Res.string.tts_add),
        {
            onEvent(TtsEvent.AddWord(word, say))
            word = ""
            say = ""
        },
        enabled = word.isNotBlank() && say.isNotBlank(),
    )
    MintBody(stringResource(Res.string.tts_pronunciation_note), color = MintColors.Dim)
}
