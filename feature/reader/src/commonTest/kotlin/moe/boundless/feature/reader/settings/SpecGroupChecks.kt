package moe.boundless.feature.reader.settings

import moe.boundless.core.model.reader.ReaderSettings
import moe.boundless.feature.reader.platform.ReaderDevice
import kotlin.test.assertTrue

/** The value that moves a row off the one it shows: the other side of a switch, the far end of a range, another option. */
internal fun changingValue(row: SettingRow): SettingValue? =
    when (row) {
        is SettingRow.Toggle -> SettingValue.Flag(!row.value)
        is SettingRow.Slider -> SettingValue.Number(if (row.value != row.max) row.max else row.min)
        is SettingRow.Choice -> row.options.firstOrNull { it.id != row.selected }?.let { SettingValue.Option(it.id) }
        is SettingRow.Action, is SettingRow.TapGrid, is SettingRow.FloatingButtons -> null
    }

/**
 * Applies every plain spec of [group] to a settings value in which its row is shown, and checks that the stored document changed
 * in the spec's own key and nowhere else. [extraKeys] names the keys a spec may also move (a derived legacy key, a seeded grid);
 * the first of them is the one that must move. Specs the device is not offered (those whose engine is not built) are skipped. Returns how many specs were checked, so a group of buttons cannot pass empty.
 */
internal fun <S> assertGroupEditsOwnKeys(
    group: List<SettingSpec<S>>,
    fixtures: List<S>,
    device: ReaderDevice,
    section: String,
    wrap: (S) -> ReaderSettings,
    extraKeys: Map<String, Set<String>> = emptyMap(),
): Int {
    var checked = 0
    for (spec in group) {
        if (!spec.offered(device)) continue
        val (base, row) =
            fixtures.firstNotNullOfOrNull { f -> spec.row(f, device)?.let { f to it } }
                ?: error("no fixture shows ${spec.id}")
        val value = changingValue(row) ?: continue
        val after = spec.apply(base, value)
        val changed = changedKeys(wrap(base), wrap(after), section)
        val allowed = extraKeys[spec.id] ?: setOf(spec.id)
        assertTrue(allowed.first() in changed, "${spec.id} did not move ${allowed.first()}: $changed")
        assertTrue(allowed.containsAll(changed), "${spec.id} moved keys beyond $allowed: $changed")
        checked++
    }
    return checked
}
