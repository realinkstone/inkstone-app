package moe.boundless.core.preferences.backup

import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentSettings
import moe.boundless.core.model.library.LibraryContentSettings
import moe.boundless.core.preferences.ContentPreferences
import moe.boundless.core.preferences.LibraryContentPreferences
import moe.boundless.core.preferences.reader.obj
import moe.boundless.core.preferences.reader.text

/**
 * `content_settings_store_v1` over [ContentPreferences] (the browse actions and the adult sources switch) and
 * [LibraryContentPreferences] (the library actions). The genre rules and the two tag options have no home yet and ride in the
 * retained blob.
 *
 * A backup cannot unlock anything (backup design 12): `unrestrictedUnlocked` is an entitlement of the account, so it is never
 * read from a file and never kept, and `showAdultSources` is applied only while restricted content is unlocked on this device.
 */
internal class ContentSettingsBlob(
    private val content: ContentPreferences,
    private val library: LibraryContentPreferences,
    retained: RetainedBlobs,
) : MappedBlob(StoreKeys.CONTENT, retained, FIELDS, dropped = setOf("unrestrictedUnlocked")) {
    override suspend fun currentFields(): JsonObject {
        val browse = content.settings.first()
        val shelf = library.actions.first()
        return buildJsonObject {
            putJsonObject("libraryRatingActions") { putActions(shelf.unknownAction, shelf.matureAction, shelf.restrictedAction) }
            putJsonObject("browseRatingActions") { putActions(browse.unknownAction, browse.matureAction, browse.restrictedAction) }
            put("showAdultSources", browse.showAdultSources)
        }
    }

    override suspend fun apply(incoming: JsonObject) {
        val browseDefaults = ContentSettings()
        val libraryDefaults = LibraryContentSettings()
        val browse = incoming.obj("browseRatingActions")
        val shelf = incoming.obj("libraryRatingActions")
        for (rating in ContentRating.entries) {
            val name = BlobNames.contentRating.of(rating)
            content.setAction(rating, action(browse, name, browseDefaults.configuredAction(rating)))
            library.setAction(rating, action(shelf, name, libraryDefaults.configuredAction(rating)))
        }
        if (content.settings.first().unrestrictedUnlocked) {
            content.setShowAdultSources(incoming.flag("showAdultSources", browseDefaults.showAdultSources))
        }
    }

    private fun action(
        actions: JsonObject?,
        rating: String,
        default: ContentAction,
    ): ContentAction = BlobNames.contentAction.read(actions?.text(rating), default)

    private fun JsonObjectBuilder.putActions(
        unknown: ContentAction,
        mature: ContentAction,
        restricted: ContentAction,
    ) {
        put(BlobNames.contentRating.of(ContentRating.Unknown), BlobNames.contentAction.of(unknown))
        put(BlobNames.contentRating.of(ContentRating.Mature), BlobNames.contentAction.of(mature))
        put(BlobNames.contentRating.of(ContentRating.Restricted), BlobNames.contentAction.of(restricted))
    }

    private companion object {
        val FIELDS = setOf("libraryRatingActions", "browseRatingActions", "showAdultSources")
    }
}

private fun LibraryContentSettings.configuredAction(rating: ContentRating): ContentAction =
    when (rating) {
        ContentRating.Unknown -> unknownAction
        ContentRating.Mature -> matureAction
        ContentRating.Restricted -> restrictedAction
    }
