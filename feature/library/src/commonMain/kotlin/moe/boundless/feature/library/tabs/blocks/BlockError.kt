package moe.boundless.feature.library.tabs.blocks

/** What can go wrong in a script. Each problem has its words, with the pieces of the script they name filled in as {0}, {1}. */
public enum class Problem(
    public val template: String,
) {
    NotNumber("\"{0}\" is not a number"),
    NeedList("This needs a list, such as library or reads"),
    NoQuote("The text at {0} has no closing quote"),
    Symbol("\"{0}\" at {1} is not part of a formula"),
    Empty("The formula is empty"),
    Unexpected("\"{0}\" at {1} was not expected"),
    Expected("\"{0}\" was expected at {1}"),
    TooSoon("The formula stops too soon"),
    Inputs("{0}() needs {1} inputs"),
    CountList("Count a list with count(), or turn it into a series with countBy()"),
    DivZero("A division by zero"),
    RemZero("A remainder of a division by zero"),
    UnknownName("\"{0}\" at {1} is not a name the script knows"),
    UnknownFunction("{0}() at {1} is not a function the script knows"),
    NeedSeries("This needs a list, such as library, reads or a series"),
    NoContext("The reading of the profile is not there yet"),
    TitlesOf("titlesOf() takes reads, such as reads(30)"),
    TitleKeys("Titles are counted by {0}"),
    ReadKeys("Reads are counted by {0}"),
    CountBy("countBy() takes library, titles or reads"),
    SortTitles("Titles are sorted by name, added, unread, rating, chapters or last"),
    Sort("sort() takes titles, reads or a series"),
}

/** Something a script could not do, said so the person can mend it, with the place in the script once it is known (such as view.row[1].chart). */
public class ScriptError(
    public val problem: Problem,
    public val args: List<Any>,
    public val at: String,
) : Exception(problem.name) {
    public constructor(problem: Problem, vararg args: Any) : this(problem, args.toList(), "")

    /** The same error at a place, unless it already knows one deeper in. */
    public fun placed(place: String): ScriptError = if (at.isEmpty()) ScriptError(problem, args, place) else this

    /** The words of the problem, with its pieces in. */
    public val text: String
        get() = args.foldIndexed(problem.template) { index, text, arg -> text.replace("{$index}", arg.toString()) }
}
