package moe.boundless.data.local

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SourceContentRating
import moe.boundless.core.model.SourceMedium
import moe.boundless.data.sources.runtime.BuiltInSourcePart
import moe.boundless.data.sources.runtime.SourceClient

/** Local Files as a built in source: present in the installed list once a title was imported, served by [LocalSourceClient]. */
internal class LocalBuiltInSource(
    library: LocalLibrary,
    private val client: LocalSourceClient,
) : BuiltInSourcePart {
    override val records: Flow<List<InstalledSource>> = library.observeHasTitles().map { has -> if (has) listOf(RECORD) else emptyList() }

    override fun clientFor(sourceId: String): SourceClient? = if (sourceId == LOCAL_SOURCE_ID) client else null

    private companion object {
        val RECORD =
            InstalledSource(
                id = LOCAL_SOURCE_ID,
                name = "Local Files",
                version = "1",
                repoUrl = "",
                medium = SourceMedium.Both,
                description = null,
                website = null,
                iconUrl = null,
                rating = SourceContentRating.Safe,
                language = null,
                sha256 = null,
                hosts = emptyList(),
                settingsSchema = emptyList(),
                builtIn = true,
            )
    }
}
