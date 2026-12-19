package moe.boundless.feature.sources.home

/**
 * What the reader agrees to before a repository is added. Boundless hosts no content and runs no repository, so each address is
 * the reader's own choice, and this is where they say they know it. One text for every platform.
 */
public object RepoTerms {
    /** The statements the reader ticks one by one. Adding is possible only when all are ticked. */
    public val statements: List<String> =
        listOf(
            "I understand that Inkstone does not host, review or control the repositories I add, and is not responsible for any damage or harm to my device, my data or my identity from using their sources.",
            "I understand that Inkstone is not affiliated with any repository, extension or site.",
            "I agree not to use Inkstone to read or watch content that I do not have the rights to.",
        )

    /** The label of the button that adds the repository. */
    public const val ADD_LABEL: String = "Add to Inkstone"
}
