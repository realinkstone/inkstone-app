package moe.boundless.core.model

/** One choice of a [SettingsField.Select] or [SettingsField.MultiSelect]. */
public data class SettingsOption(
    val value: String,
    val label: String,
)

/**
 * A per-source setting a source declares for its reader (a server URL, a password, a feature toggle), rendered
 * as a form control. [Section] is not a value: it only starts a visual group and never reaches the source.
 */
public sealed interface SettingsField {
    public val label: String

    public data class Text(
        val key: String,
        override val label: String,
        val secure: Boolean = false,
        val placeholder: String? = null,
    ) : SettingsField

    public data class Toggle(
        val key: String,
        override val label: String,
        val default: Boolean? = null,
    ) : SettingsField

    public data class Select(
        val key: String,
        override val label: String,
        val options: List<SettingsOption>,
        val default: String? = null,
    ) : SettingsField

    public data class MultiSelect(
        val key: String,
        override val label: String,
        val options: List<SettingsOption>,
        val default: List<String>? = null,
    ) : SettingsField

    public data class Section(
        override val label: String,
    ) : SettingsField
}

/** A run of fields under one optional [title], as split at each [SettingsField.Section]. */
public data class SettingsFieldGroup(
    val title: String?,
    val fields: List<SettingsField>,
)

/**
 * Splits a flat schema at each [SettingsField.Section]. Fields before the first section form an untitled leading
 * group, and groups left with no fields are dropped.
 */
public fun List<SettingsField>.groupedBySection(): List<SettingsFieldGroup> {
    val groups = mutableListOf<SettingsFieldGroup>()
    var title: String? = null
    var fields = mutableListOf<SettingsField>()

    fun closeGroup() {
        if (fields.isNotEmpty()) groups += SettingsFieldGroup(title = title, fields = fields)
        fields = mutableListOf()
    }

    for (field in this) {
        if (field is SettingsField.Section) {
            closeGroup()
            title = field.label
        } else {
            fields += field
        }
    }
    closeGroup()
    return groups
}
