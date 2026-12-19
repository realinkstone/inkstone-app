package moe.boundless.data.servers

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

/** Where the saved servers are kept: one JSON document in the app's preferences. It never holds a login. */
public interface ServerConfigStore {
    /** The saved servers, in the order they were added. */
    public val configs: Flow<List<ServerConfig>>

    /** Changes the list: [change] gets the list as it is and returns the next one, in one atomic step. */
    public suspend fun update(change: (List<ServerConfig>) -> List<ServerConfig>)
}

internal class DataStoreServerConfigStore(
    private val store: DataStore<Preferences>,
) : ServerConfigStore {
    override val configs: Flow<List<ServerConfig>> = store.data.map { decode(it[KEY]) }.distinctUntilChanged()

    override suspend fun update(change: (List<ServerConfig>) -> List<ServerConfig>) {
        store.edit { preferences ->
            val current = decode(preferences[KEY])
            val next = change(current)
            if (next != current) preferences[KEY] = json.encodeToString(ServerList.serializer(), ServerList(next))
        }
    }

    internal companion object {
        val KEY = stringPreferencesKey("servers_v1")
        private val json = Json { ignoreUnknownKeys = true }

        fun decode(text: String?): List<ServerConfig> {
            if (text.isNullOrBlank()) return emptyList()
            return try {
                json.decodeFromString(ServerList.serializer(), text).servers
            } catch (_: kotlinx.serialization.SerializationException) {
                emptyList()
            } catch (_: IllegalArgumentException) {
                emptyList()
            }
        }
    }
}

@kotlinx.serialization.Serializable
internal data class ServerList(
    val servers: List<ServerConfig>,
)
