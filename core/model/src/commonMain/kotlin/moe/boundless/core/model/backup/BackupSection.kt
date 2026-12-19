package moe.boundless.core.model.backup

/** What one [BackupSectionId] owns in a file: its [label], the top level payload keys and the keys of the `stores` map. */
public data class BackupSection(
    val id: BackupSectionId,
    /** The Flutter title of the section, `&` included. */
    val label: String,
    /** Top level payload keys this section owns. */
    val payloadKeys: List<String> = emptyList(),
    /** Keys under the payload's `stores` map this section owns. */
    val storeKeys: List<String> = emptyList(),
) {
    /** Whether the section holds records (a payload key) and not only settings blobs. */
    val isDataGroup: Boolean get() = payloadKeys.isNotEmpty()
}
