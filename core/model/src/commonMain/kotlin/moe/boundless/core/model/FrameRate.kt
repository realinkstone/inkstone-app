package moe.boundless.core.model

/** How fast a screen may draw. [Maximum] is unlocked: the display's own top rate. The others lock the rate to that many frames a second. */
public enum class FrameRateChoice(
    /** The name stored in the settings. Never changes. */
    public val storedName: String,
    /** The locked rate in frames a second, or null for [Maximum]. */
    public val hertz: Int?,
) {
    Maximum("max", null),
    Fps120("120", 120),
    Fps90("90", 90),
    Fps60("60", 60),
    Fps30("30", 30),
    ;

    /** Building them. */
    public companion object {
        /** The choice stored as [stored], or null for a name this build does not know. */
        public fun ofStoredName(stored: String?): FrameRateChoice? = entries.firstOrNull { it.storedName == stored }

        /** The choices a display that tops out at [deviceHertz] can offer: Maximum, and every lock it can actually reach. */
        public fun offeredFor(deviceHertz: Int): List<FrameRateChoice> = entries.filter { it.hertz == null || it.hertz <= deviceHertz }
    }
}

/** The parts of the app that can have a frame rate of their own. */
public enum class FrameRateArea(
    /** The name stored in the settings. Never changes. */
    public val storedName: String,
) {
    Library("library"),
    Browse("browse"),
    Search("search"),
    History("history"),
    Series("series"),
    Reader("reader"),
    Settings("settings"),
    ;

    /** Building them. */
    public companion object {
        /** The area stored as [stored], or null for a name this build does not know. */
        public fun ofStoredName(stored: String?): FrameRateArea? = entries.firstOrNull { it.storedName == stored }
    }
}

/** The frame rate of the whole app and the areas that differ from it. Every area follows [base] until it is given its own. */
public data class FrameRateSettings(
    val base: FrameRateChoice = FrameRateChoice.Maximum,
    val areas: Map<FrameRateArea, FrameRateChoice> = emptyMap(),
) {
    /** What [area] draws at: its own choice, or the app's. */
    public fun choiceFor(area: FrameRateArea): FrameRateChoice = areas[area] ?: base

    /** These settings with [area] set to [choice], or following the app again when [choice] is null. */
    public fun with(
        area: FrameRateArea,
        choice: FrameRateChoice?,
    ): FrameRateSettings = copy(areas = if (choice == null) areas - area else areas + (area to choice))

    /** The settings as one text: `max;library=60;reader=30`. */
    public fun encode(): String =
        (
            listOf(base.storedName) +
                areas.map { (area, choice) ->
                    "${area.storedName}=${choice.storedName}"
                }
        ).joinToString(";")

    /** Building them. */
    public companion object {
        /** The settings stored as [stored]. A part this build does not understand is left out, and nothing stored is the defaults. */
        public fun decode(stored: String?): FrameRateSettings {
            if (stored.isNullOrBlank()) return FrameRateSettings()
            val parts = stored.split(';')
            val base = FrameRateChoice.ofStoredName(parts.first()) ?: FrameRateChoice.Maximum
            val areas =
                parts.drop(1).mapNotNull { part ->
                    val area = FrameRateArea.ofStoredName(part.substringBefore('='))
                    val choice = FrameRateChoice.ofStoredName(part.substringAfter('=', ""))
                    if (area != null && choice != null) area to choice else null
                }
            return FrameRateSettings(base, areas.toMap())
        }

        /**
         * The rate to ask the display for, from [choice] on a display with [available] refresh rates: Maximum is the top one; a lock is
         * the closest rate at or below it (the display cannot do more than it has), and when it has none that low, its lowest.
         */
        public fun targetFor(
            choice: FrameRateChoice,
            available: List<Float>,
        ): Float? {
            if (available.isEmpty()) return null
            val hertz = choice.hertz ?: return available.max()
            return available.filter { it <= hertz + TOLERANCE }.maxOrNull() ?: available.min()
        }

        private const val TOLERANCE = 0.5f
    }
}
