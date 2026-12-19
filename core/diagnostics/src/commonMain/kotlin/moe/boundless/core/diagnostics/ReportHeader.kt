package moe.boundless.core.diagnostics

/** The lines at the top of a report that only the platform knows: the app and its build, the OS, the device and the locale. */
public fun interface ReportHeader {
    public fun lines(): List<String>
}
