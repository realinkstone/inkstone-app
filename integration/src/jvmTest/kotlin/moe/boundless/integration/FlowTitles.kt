package moe.boundless.integration

/** The series the flow tests put on the site. */
internal object FlowTitles {
    private const val GUTS = "Guts Scans"
    private const val CASCA = "Casca Scans"
    private const val BASE_TIME = 1_700_000_000_000L

    /**
     * Six chapters in the order a site lists them, newest first: chapter 4 is released twice by two groups, and chapter 5
     * is early access with the countdown a source writes into the name.
     */
    val berserkChapters: List<FlowChapter> =
        listOf(
            FlowChapter("c5", "Chapter 5 (Locked, unlocks in 5h 3m)", 5, GUTS, BASE_TIME + 500_000L),
            FlowChapter("c4", "Chapter 4", 4, GUTS, BASE_TIME + 400_000L),
            FlowChapter("c4b", "Chapter 4", 4, CASCA, BASE_TIME + 450_000L),
            FlowChapter("c3", "Chapter 3", 3, GUTS, BASE_TIME + 300_000L),
            FlowChapter("c2", "Chapter 2", 2, GUTS, BASE_TIME + 200_000L),
            FlowChapter("c1", "Chapter 1", 1, GUTS, BASE_TIME + 100_000L),
        )

    val berserk = FlowTitle("berserk", "Berserk", listOf("Action", "Drama"), chapters = berserkChapters)
    val vagabond = FlowTitle("vagabond", "Vagabond", listOf("Action", "Drama"), chapters = berserkChapters.takeLast(2))
    val monster = FlowTitle("monster", "Monster", listOf("Drama"), chapters = berserkChapters.takeLast(1))
    val pluto = FlowTitle("pluto", "Pluto", listOf("Drama"), chapters = berserkChapters.takeLast(1))
    val akira = FlowTitle("akira", "Akira", listOf("Action"), chapters = berserkChapters.takeLast(1))

    /** Declared for readers of 16 and over, which the app rates mature. */
    val oldboy = FlowTitle("oldboy", "Oldboy", listOf("Action"), age = 16, chapters = berserkChapters.takeLast(1))

    /** Declared for readers of 18 and over, which the app rates restricted. */
    val gantz = FlowTitle("gantz", "Gantz", listOf("Action"), age = 18, chapters = berserkChapters.takeLast(1))

    /** Five safe series: three pages of two, two and one. */
    val standard: List<FlowTitle> = listOf(berserk, vagabond, monster, pluto, akira)

    /** Three safe series, a mature one and a restricted one. */
    val gated: List<FlowTitle> = listOf(berserk, vagabond, oldboy, gantz, monster)
}
