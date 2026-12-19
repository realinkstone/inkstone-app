package moe.boundless.feature.settings.permissions

/** The rules of the Permissions page as plain functions: the order of the rows, what a row offers, and what needs the reader. */
public object PermissionRules {
    /** The reports in the order of the page, one per permission: a second report for the same permission is dropped. */
    public fun ordered(reports: List<PermissionReport>): List<PermissionReport> = reports.distinctBy { it.id }.sortedBy { it.id.ordinal }

    /**
     * What a row offers. Nothing once it is on, and nothing for a rule the reader cannot change. The downloads folder is picked again
     * in the app. The system's question comes before its settings, because asking is the shorter way to yes.
     */
    public fun action(report: PermissionReport): PermissionAction =
        when {
            report.status == PermissionStatus.Granted -> PermissionAction.NoAction
            report.status == PermissionStatus.Restricted -> PermissionAction.NoAction
            report.id == PermissionId.DownloadFolder -> PermissionAction.ChooseFolder
            report.canPrompt -> PermissionAction.Allow
            report.canOpenSettings -> PermissionAction.OpenSettings
            else -> PermissionAction.NoAction
        }

    /**
     * Whether a permission in [status] needs the reader. Limited is on, only held back, and Restricted is not the reader's to change, so
     * neither counts.
     */
    public fun needsAttention(status: PermissionStatus): Boolean =
        when (status) {
            PermissionStatus.NotAsked, PermissionStatus.Denied, PermissionStatus.NotReady -> true
            PermissionStatus.Granted, PermissionStatus.Limited, PermissionStatus.Restricted -> false
        }

    /** How many of [items] need the reader. Zero is "everything is set". */
    public fun attention(items: List<PermissionItem>): Int = items.count { needsAttention(it.status) }

    /** The color family of the chip that names [status]. */
    public fun tone(status: PermissionStatus): PermissionTone =
        when (status) {
            PermissionStatus.Granted -> PermissionTone.Good
            PermissionStatus.NotAsked, PermissionStatus.Limited, PermissionStatus.NotReady -> PermissionTone.Caution
            PermissionStatus.Denied -> PermissionTone.Bad
            PermissionStatus.Restricted -> PermissionTone.Neutral
        }

    /** The row for [report]. */
    public fun item(report: PermissionReport): PermissionItem = PermissionItem(report.id, report.status, action(report))

    /** The rows of the page for what the platform [reports] say, in order. */
    public fun items(reports: List<PermissionReport>): List<PermissionItem> = ordered(reports).map(::item)
}
