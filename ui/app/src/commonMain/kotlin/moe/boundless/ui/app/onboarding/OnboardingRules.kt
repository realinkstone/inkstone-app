package moe.boundless.ui.app.onboarding

/** The pages of the first run introduction, in order. Mint is dark only, so there is no display mode page. */
public enum class OnboardingStep {
    Welcome,
    Accent,
    Icon,
    Sidebar,
    Finish,
}

/** The rules of the introduction that need no screen. Pure, so a test pins them. */
internal object OnboardingRules {
    /** The pages shown: the icon page only where the app icon can change, the sidebar page only where a sidebar can be dressed. */
    fun steps(
        offersIcons: Boolean,
        offersSidebar: Boolean,
    ): List<OnboardingStep> =
        OnboardingStep.entries.filter {
            (it != OnboardingStep.Icon || offersIcons) &&
                (it != OnboardingStep.Sidebar || offersSidebar)
        }

    /** The page after [index], or null on the last one. */
    fun next(
        index: Int,
        count: Int,
    ): Int? = if (index + 1 < count) index + 1 else null

    /** Whether Skip is offered: on every page but the last. */
    fun skipOffered(
        index: Int,
        count: Int,
    ): Boolean = index < count - 1

    /** The widest the column gets on a large window, in dp. */
    const val MAX_WIDTH_DP: Int = 620

    /** The counter of a page: two digits of the page and of the count, as the ledger numbers its rows. */
    fun counter(
        index: Int,
        count: Int,
    ): String = "${(index + 1).toString().padStart(2, '0')} / ${count.toString().padStart(2, '0')}"
}

/** The test tags of the introduction. */
public object OnboardingTags {
    public const val ROOT: String = "onboarding"
    public const val SKIP: String = "onboarding_skip"
    public const val CONTINUE: String = "onboarding_continue"
    public const val PROGRESS: String = "onboarding_progress"

    public fun page(step: OnboardingStep): String = "onboarding_page_${step.name.lowercase()}"

    public fun sidebar(id: String): String = "onboarding_sidebar_$id"
}
