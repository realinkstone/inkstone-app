package moe.boundless.core.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.libraryKey
import okio.FileSystem
import okio.IOException
import okio.Path
import okio.Path.Companion.toPath

/**
 * [CustomCovers] over a folder and the app's DataStore: the pictures are files named for the title and the time they were set, and
 * the DataStore keeps which file is whose, under `custom_covers_store_v1`. A new name for every cover, never the same one reused, is
 * what makes the image caches of both platforms let go of the old picture.
 */
internal class FileCustomCovers(
    private val store: DataStore<Preferences>,
    private val root: Path,
    private val fileSystem: FileSystem,
    private val io: CoroutineDispatcher,
    private val clock: () -> Long,
) : CustomCovers {
    override val covers: Flow<Map<String, String>> =
        store.data
            .map { decode(it[KEY]) }
            .distinctUntilChanged()
            .map { names -> names.mapValues { (_, name) -> address(name) } }

    override suspend fun adopt(
        series: SeriesRef,
        path: String,
    ): Outcome<Unit> =
        withContext(io) {
            try {
                val key = libraryKey(series)
                val name = fileName(key)
                fileSystem.createDirectories(root)
                place(path.toPath(), root / name)
                val old = swap(key, name)
                old?.let { delete(it) }
                Outcome.Success(Unit)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (
                @Suppress("TooGenericExceptionCaught") failure: Exception,
            ) {
                Outcome.Failure(AppError.Storage(SAVE_FAILURE))
            }
        }

    override suspend fun reset(series: SeriesRef) {
        withContext(io) {
            val old = swap(libraryKey(series), null)
            old?.let { delete(it) }
        }
    }

    override suspend fun carry(
        from: SeriesRef,
        to: SeriesRef,
    ) {
        withContext(io) {
            try {
                val names = decode(store.data.first()[KEY])
                val source = names[libraryKey(from)] ?: return@withContext
                val key = libraryKey(to)
                val name = fileName(key)
                fileSystem.createDirectories(root)
                fileSystem.copy(root / source, root / name)
                swap(key, name)?.let { delete(it) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (
                @Suppress("TooGenericExceptionCaught") failure: Exception,
            ) {
                // A cover that could not be carried leaves the new title with its own, which is the original.
            }
        }
    }

    override suspend fun sizeBytes(): Long =
        withContext(io) {
            try {
                fileSystem.listOrNull(root).orEmpty().sumOf { fileSystem.metadataOrNull(it)?.size ?: 0L }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (
                @Suppress("TooGenericExceptionCaught") failure: Exception,
            ) {
                0L
            }
        }

    // Moves the file, and copies it across volumes when a move cannot.
    private fun place(
        source: Path,
        target: Path,
    ) {
        try {
            fileSystem.atomicMove(source, target)
        } catch (e: IOException) {
            fileSystem.copy(source, target)
            runCatching { fileSystem.delete(source) }
        }
    }

    // Records [name] for [key] (or none) and returns the file that was there before.
    private suspend fun swap(
        key: String,
        name: String?,
    ): String? {
        var old: String? = null
        store.edit { preferences ->
            val names = decode(preferences[KEY]).toMutableMap()
            old = if (name == null) names.remove(key) else names.put(key, name)
            preferences[KEY] = encode(names)
        }
        return old?.takeIf { it != name }
    }

    private fun delete(name: String) {
        runCatching { fileSystem.delete(root / name) }
    }

    private fun address(name: String): String = FILE_PREFIX + (root / name).toString()

    // The key made safe for a file name, with its hash so two keys that differ only in a character this drops never share a file.
    private fun fileName(key: String): String {
        val safe = key.map { if (it.isLetterOrDigit() || it == '-' || it == '_') it else '_' }.joinToString("").take(NAME_LIMIT)
        return "$safe-${key.hashCode().toUInt().toString(HEX)}-${clock()}.jpg"
    }

    private fun decode(text: String?): Map<String, String> {
        if (text.isNullOrBlank()) return emptyMap()
        val root = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return emptyMap()
        val names = root["covers"] as? JsonObject ?: return emptyMap()
        return names
            .mapNotNull { (key, value) ->
                (value as? JsonPrimitive)?.takeIf { it.isString && it.content.isNotEmpty() }?.let { key to it.content }
            }.toMap()
    }

    private fun encode(names: Map<String, String>): String =
        buildJsonObject {
            putJsonObject("covers") { names.forEach { (key, name) -> put(key, name) } }
        }.toString()

    private companion object {
        const val STORE_KEY = "custom_covers_store_v1"
        val KEY = stringPreferencesKey(STORE_KEY)
        const val FILE_PREFIX = "file://"
        const val NAME_LIMIT = 48
        const val HEX = 16
        const val SAVE_FAILURE = "That picture could not be saved as the cover."
        val json = Json { ignoreUnknownKeys = true }
    }
}
