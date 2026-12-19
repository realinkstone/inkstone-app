package moe.boundless.core.model.navigation

/** The look of the phone's tab bar. Glass is the platform's own bar; the others are the Mint bars, the same everywhere. */
public enum class NavBarStyle {
    Glass,
    Ledger,
    Capsule,
    Index,
    Initials,
    Orbit,
    ;

    public companion object {
        public val Default: NavBarStyle = Glass

        /** The style stored under [name]; an unknown or missing name is the default. */
        public fun ofStored(name: String?): NavBarStyle = entries.firstOrNull { it.name == name } ?: Default
    }
}
