package moe.boundless.core.model.community

internal fun look(
    c0: String = "#223344",
    c1: String = "#334455",
    frame: LookFrame = LookFrame.Edge,
    pattern: LookPattern = LookPattern.Lines,
    tagStyle: TagStyle = TagStyle.Plain,
) = Look(pattern, c0, c1, frame, tagStyle)

internal fun person(username: String = "ann") = Person(username, username.uppercase(), "#ff6b1a", null, null)

internal fun card(
    mode: JoinMode = JoinMode.Open,
    full: Boolean = false,
) = GuildCard("tag", "Name", "TAG", look(), mode, true, false, "en", 10, 5, full, null, null)

internal fun viewer(
    member: Boolean = false,
    rank: ViewerRank? = null,
    request: RequestState = RequestState.None,
    cooldown: Long? = null,
    canApply: Boolean = true,
    checks: List<BarCheck> = emptyList(),
    waitlist: Boolean = false,
) = ViewerState(member, rank, request, cooldown, canApply, checks, waitlist)

internal fun guild(
    viewer: ViewerState = viewer(),
    mode: JoinMode = JoinMode.Open,
    full: Boolean = false,
) = Guild(card(mode, full), "d", null, Bars(null, null, null), 0, null, emptyList(), viewer)
