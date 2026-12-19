package moe.boundless.feature.sources.settings.form

import moe.boundless.core.model.SettingsField
import moe.boundless.core.model.groupedBySection
import moe.boundless.feature.sources.settings.SettingsFieldUi
import moe.boundless.feature.sources.settings.SettingsGroupUi

/** The key the source reads this field back with, or null for a section marker, which holds no value. */
internal fun SettingsField.keyOrNull(): String? =
    when (this) {
        is SettingsField.Text -> key
        is SettingsField.Toggle -> key
        is SettingsField.Select -> key
        is SettingsField.MultiSelect -> key
        is SettingsField.Section -> null
    }

/**
 * The schema with each key once: the first field of a key wins, across sections, before the grouping. A keyed list and a
 * `SetText(key, ...)` event are then never ambiguous. Section markers carry no key and all stay.
 */
internal fun List<SettingsField>.uniqueByKey(): List<SettingsField> {
    val seen = HashSet<String>()
    return filter { field -> field.keyOrNull()?.let(seen::add) ?: true }
}

/** The groups a source's form shows, with the reader's stored [values] (or the declared defaults) in each control. */
internal fun List<SettingsField>.toGroupsUi(values: Map<String, String>): List<SettingsGroupUi> =
    uniqueByKey().groupedBySection().map { group ->
        SettingsGroupUi(title = group.title, fields = group.fields.mapNotNull { it.toUi(values) })
    }

private fun SettingsField.toUi(values: Map<String, String>): SettingsFieldUi? =
    when (this) {
        is SettingsField.Text -> {
            val stored = values[key]
            SettingsFieldUi.Text(
                key = key,
                label = label,
                placeholder = placeholder,
                secure = secure,
                // A secret never enters the state: only whether one is saved.
                value = if (secure) "" else stored.orEmpty(),
                isSet = !stored.isNullOrEmpty(),
            )
        }

        is SettingsField.Toggle -> {
            SettingsFieldUi.Toggle(key = key, label = label, checked = readToggleSetting(values[key], default))
        }

        is SettingsField.Select -> {
            SettingsFieldUi.Select(
                key = key,
                label = label,
                options = options.distinctBy { it.value },
                selected = values[key] ?: default.orEmpty(),
            )
        }

        is SettingsField.MultiSelect -> {
            SettingsFieldUi.MultiSelect(
                key = key,
                label = label,
                options = options.distinctBy { it.value },
                selected = readMultiSelectSetting(values[key], default),
            )
        }

        is SettingsField.Section -> {
            null
        }
    }
