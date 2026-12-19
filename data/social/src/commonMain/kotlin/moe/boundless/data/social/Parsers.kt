package moe.boundless.data.social

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import moe.boundless.core.model.community.Bars
import moe.boundless.core.model.community.BoardEntry
import moe.boundless.core.model.community.FriendRow
import moe.boundless.core.model.community.Guild
import moe.boundless.core.model.community.GuildCard
import moe.boundless.core.model.community.GuildLeader
import moe.boundless.core.model.community.GuildMember
import moe.boundless.core.model.community.GuildRequest
import moe.boundless.core.model.community.JoinMode
import moe.boundless.core.model.community.Look
import moe.boundless.core.model.community.LookFrame
import moe.boundless.core.model.community.LookPattern
import moe.boundless.core.model.community.Medal
import moe.boundless.core.model.community.Perm
import moe.boundless.core.model.community.Person
import moe.boundless.core.model.community.PersonAt
import moe.boundless.core.model.community.Rank
import moe.boundless.core.model.community.ReadingNow
import moe.boundless.core.model.community.RequestState
import moe.boundless.core.model.community.SeasonMine
import moe.boundless.core.model.community.SeasonResult
import moe.boundless.core.model.community.TagStyle
import moe.boundless.core.model.community.ViewerRank
import moe.boundless.core.model.community.ViewerState
import moe.boundless.core.model.community.WeeklyGoal

private val FALLBACK_LOOK = Look(LookPattern.Lines, "#444444", "#222222", LookFrame.Plain, TagStyle.Plain)

/** A look, or null when the object holds no colours. An unknown word falls back to the plainest choice. */
internal fun parseLook(row: JsonObject?): Look? {
    row ?: return null
    val c0 = row.text("c0") ?: return null
    val c1 = row.text("c1") ?: return null
    return Look(
        pattern = LookPattern.of(row.text("pattern")),
        c0 = c0,
        c1 = c1,
        frame = LookFrame.of(row.text("frame")),
        tagStyle = TagStyle.of(row.text("tagStyle")),
    )
}

/** A person, or null when the row has no username. */
internal fun parsePerson(row: JsonObject?): Person? {
    row ?: return null
    val username = row.say("username") ?: return null
    return Person(
        username = username,
        displayName = row.say("displayName") ?: username,
        accent = row.say("accent"),
        portrait = row.say("portrait"),
        frame = parseLook(row["frame"].asObject()),
    )
}

internal fun parsePersonAt(row: JsonObject): PersonAt? {
    // The row is the person with an `at` beside it, or a person and an `at` side by side.
    val person = parsePerson(row["person"].asObject() ?: row) ?: return null
    return PersonAt(person, row.moment("at") ?: 0L)
}

internal fun parseFriendRow(row: JsonObject): FriendRow? {
    val person = parsePerson(row) ?: return null
    val reading = row["readingNow"].asObject()
    val title = reading?.say("title")
    return FriendRow(
        person = person,
        readingNow = title?.let { ReadingNow(it, reading.chapterText()) },
        streak = row.small("streak"),
        lastActiveMillis = row.moment("lastActive"),
    )
}

/** A chapter that the server may send as a number or as text. */
internal fun JsonObject.chapterText(key: String = "chapter"): String? {
    val primitive = this[key] as? JsonPrimitive ?: return null
    if (primitive.content == "null") return null
    return primitive.content.takeIf(String::isNotBlank)
}

internal fun parseCard(row: JsonObject?): GuildCard? {
    row ?: return null
    val slug = row.say("slug") ?: return null
    val name = row.say("name") ?: return null
    return GuildCard(
        slug = slug,
        name = name,
        tag = row.say("tag") ?: slug.uppercase(),
        look = parseLook(row["look"].asObject()) ?: FALLBACK_LOOK,
        mode = JoinMode.of(row.text("mode")),
        listed = row.flag("listed") ?: true,
        roleplay = row.flag("roleplay") ?: false,
        language = row.say("language"),
        members = row.small("members") ?: 0,
        active = row.small("active") ?: 0,
        full = row.flag("full") ?: false,
        seasonRank = row.small("seasonRank"),
        medal = Medal.of(row.text("medal")),
    )
}

internal fun parsePerms(
    row: JsonObject,
    key: String = "perms",
): Set<Perm> = row.words(key).mapNotNull { Perm.of(it) }.toSet()

/** The founder level as a number: a word means at least one, and "none" or an empty word means zero. */
internal fun founderLevel(element: JsonElement?): Int {
    val primitive = element as? JsonPrimitive ?: return 0
    primitive.intOrNull?.let { return it }
    val word = primitive.content.trim().lowercase()
    return when (word) {
        "", "none", "null", "0" -> 0
        else -> word.toIntOrNull() ?: 1
    }
}

internal fun parseViewer(row: JsonObject?): ViewerState {
    row ?: return ViewerState(false, null, RequestState.None, null, false, emptyList(), false)
    val rank = row["rank"].asObject()
    return ViewerState(
        member = row.flag("member") ?: false,
        rank = rank?.let { ViewerRank(it.text("name").orEmpty(), it.small("position") ?: 0, parsePerms(it)) },
        request = RequestState.of(row.text("request")),
        cooldownUntilMillis = row.moment("cooldownUntil"),
        canApply = row.flag("canApply") ?: false,
        barChecks = barChecks(row),
        waitlist = row.flag("waitlist") ?: false,
    )
}

internal fun parseGuild(row: JsonObject?): Guild? {
    row ?: return null
    val card = parseCard(row) ?: return null
    val bars = row["bars"].asObject()
    val goal = row["weeklyGoal"].asObject()
    return Guild(
        card = card,
        description = row.text("description").orEmpty(),
        question = row.say("question"),
        bars = Bars(bars?.small("accountDays"), bars?.small("chapters"), bars?.small("streakDays")),
        founderLevel = founderLevel(row["founderLevel"]),
        weeklyGoal = goal?.small("target")?.let { WeeklyGoal(it, goal.small("done") ?: 0) },
        leadership =
            row.items("leadership").mapNotNull { item ->
                val person = parsePerson(item["person"].asObject()) ?: return@mapNotNull null
                GuildLeader(person, item.text("rankName").orEmpty())
            },
        viewer = parseViewer(row["viewer"].asObject()),
    )
}

internal fun parseRank(row: JsonObject): Rank? {
    val id = row.say("id") ?: row.small("id")?.toString() ?: return null
    return Rank(
        id = id,
        name = row.text("name").orEmpty(),
        position = row.small("position") ?: 0,
        color = row.say("color"),
        perms = parsePerms(row),
        members = row.small("members") ?: 0,
    )
}

internal fun parseMember(row: JsonObject): GuildMember? {
    val person = parsePerson(row["person"].asObject() ?: row) ?: return null
    return GuildMember(person, row.text("rankName").orEmpty(), row.small("position") ?: 0, row.say("activeState"))
}

internal fun parseRequest(row: JsonObject): GuildRequest? {
    val id = row.say("id") ?: row.small("id")?.toString() ?: return null
    val person = parsePerson(row["person"].asObject()) ?: return null
    return GuildRequest(
        id = id,
        person = person,
        answer = row.say("answer"),
        level = row.small("level") ?: 0,
        chapters = row.small("chapters") ?: 0,
        streakDays = row.small("streakDays") ?: 0,
        accountDays = row.small("accountDays") ?: 0,
        atMillis = row.moment("at") ?: 0L,
    )
}

/** A board row. One with no position or no name is dropped. */
internal fun parseBoardEntry(row: JsonObject?): BoardEntry? {
    row ?: return null
    val position = row.small("position")?.takeIf { it > 0 } ?: return null
    val name = row.say("name") ?: return null
    val value = row.whole("value") ?: return null
    return BoardEntry(
        position = position,
        name = name,
        username = row.say("username"),
        slug = row.say("slug"),
        avatar = row.say("avatar") ?: row.say("avatarUrl"),
        accent = row.say("accent"),
        value = value,
        valueLabel = row.text("valueLabel") ?: value.toString(),
        secondary = row.say("secondary"),
        medal = Medal.of(row.text("medal")),
    )
}

internal fun parseSeason(root: JsonObject): SeasonResult? {
    val season = root.say("season") ?: return null
    val mine = root["mine"].asObject()
    return SeasonResult(
        season = season,
        winners = root.items("winners").mapNotNull { parseCard(it) },
        mine =
            mine?.small("rank")?.let {
                SeasonMine(
                    rank = it,
                    medal = Medal.of(mine.text("medal")),
                    chapters = mine.small("chapters") ?: 0,
                    activeDays = mine.small("activeDays") ?: 0,
                    shareOfPoints = mine.decimal("shareOfPoints") ?: 0.0,
                )
            },
    )
}
