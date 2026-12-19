package moe.boundless.kmp.community

import androidx.compose.runtime.Immutable
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.community.Look
import moe.boundless.core.model.community.LookFrame
import moe.boundless.core.model.community.LookPattern
import moe.boundless.core.model.community.Person
import moe.boundless.core.model.community.TagStyle
import moe.boundless.kmp.navigation.ReaderProfileDest

/** The reader a profile page opens on: what the card draws before anything is read. */
@Immutable
internal data class ReaderTarget(
    val username: String,
    val name: String,
    val portrait: String?,
    val accent: String?,
    val friend: Boolean,
    val look: Look?,
) {
    fun toDest(): ReaderProfileDest =
        ReaderProfileDest(
            username = username,
            name = name,
            portrait = portrait,
            accent = accent,
            friend = friend,
            frame = look?.frame?.key,
            c0 = look?.c0,
            c1 = look?.c1,
        )

    companion object {
        fun of(
            person: Person,
            friend: Boolean = false,
        ) = ReaderTarget(person.username, person.displayName, person.portrait, person.accent, friend, person.frame)

        fun of(dest: ReaderProfileDest): ReaderTarget {
            val look =
                dest.frame?.let { key ->
                    Look(LookPattern.Lines, dest.c0 ?: "#4B3AED", dest.c1 ?: "#17AACB", LookFrame.of(key), TagStyle.Plain)
                }
            return ReaderTarget(dest.username, dest.name, dest.portrait, dest.accent, dest.friend, look)
        }
    }
}

/** Where the Community pages lead, as lambdas over the shell. A page never touches the back stack itself. */
@Immutable
internal class CommunityNav(
    val back: () -> Unit,
    val openRequests: () -> Unit = {},
    val openPrivacy: () -> Unit = {},
    val openDiscover: () -> Unit = {},
    val openGuild: (slug: String?) -> Unit = {},
    val openReader: (ReaderTarget) -> Unit = {},
    val openMembers: (slug: String) -> Unit = {},
    val openGuildRequests: (slug: String) -> Unit = {},
    val openRanks: (slug: String) -> Unit = {},
    val openSettings: (slug: String) -> Unit = {},
    val openLook: (slug: String) -> Unit = {},
    val openShares: () -> Unit = {},
    val openSeries: (SeriesRef) -> Unit = {},
    val openSearchFor: (title: String) -> Unit = {},
)
