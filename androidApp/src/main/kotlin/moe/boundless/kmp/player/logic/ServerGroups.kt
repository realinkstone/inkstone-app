package moe.boundless.kmp.player.logic

import moe.boundless.kmp.player.model.StreamOption

/** The options of one server, by place in the episode's list. [name] is null for the options whose source names no server. */
internal data class ServerGroup(
    val name: String?,
    val indices: List<Int>,
)

internal object ServerGroups {
    /**
     * The options grouped by server, in the order each server first appears, the same server in any case being one group. Options with
     * no server make one group at the end. Inside a group the options keep the order they were sent in, except that the ones that
     * open a player page (pending) follow the streams.
     */
    fun of(options: List<StreamOption>): List<ServerGroup> {
        val named = LinkedHashMap<String, Pair<String, MutableList<Int>>>()
        val other = mutableListOf<Int>()
        options.forEachIndexed { index, option ->
            val name = ServerPreference.name(option.server)
            if (name == null) {
                other += index
            } else {
                named.getOrPut(name.lowercase()) { name to mutableListOf() }.second += index
            }
        }
        val groups = named.values.map { (name, indices) -> ServerGroup(name, resolvedFirst(options, indices)) }
        return if (other.isEmpty()) groups else groups + ServerGroup(null, resolvedFirst(options, other))
    }

    // A stable split: the streams, then the player pages, each in the order sent.
    private fun resolvedFirst(
        options: List<StreamOption>,
        indices: List<Int>,
    ): List<Int> = indices.filter { !options[it].isPending } + indices.filter { options[it].isPending }
}

internal object ServerFallback {
    /**
     * The option to try after the ones in [tried] would not play: the first untried option of a server that has not been tried, since
     * the other qualities of a dead server tend to fail the same way, else the first untried option. Null when every option was tried.
     * An option with no server counts as a server of its own. A player page that must be opened (pending) is tried only when no
     * untried stream is left, and then by the same rule among the pages.
     */
    fun next(
        options: List<StreamOption>,
        tried: Set<Int>,
    ): Int? {
        val untried = options.indices.filter { it !in tried }
        val pool = untried.filter { !options[it].isPending }.ifEmpty { untried }
        if (pool.isEmpty()) return null
        val triedServers = tried.mapNotNull { ServerPreference.name(options.getOrNull(it)?.server)?.lowercase() }.toSet()
        val fresh =
            pool.firstOrNull { index ->
                val server = ServerPreference.name(options[index].server)?.lowercase()
                server == null || server !in triedServers
            }
        return fresh ?: pool.first()
    }
}
