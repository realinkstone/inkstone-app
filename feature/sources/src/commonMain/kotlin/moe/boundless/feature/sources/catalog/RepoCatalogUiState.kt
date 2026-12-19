package moe.boundless.feature.sources.catalog

import moe.boundless.core.common.ScreenError
import moe.boundless.core.common.UserMessage
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.SourceContentRating
import moe.boundless.core.model.SourceMedium
import moe.boundless.feature.sources.MediumFilter

/** Where a listed source stands on this device. */
public enum class ListingInstallStatus {
    NotInstalled,
    Installed,

    /** The repository lists a different version, or the same version republished, than the one installed. */
    UpdateAvailable,

    /** Its install or update is running. */
    Installing,
}

/** One source a repository lists, as a row of the catalog. */
public data class ListingRow(
    val id: String,
    val name: String,
    val version: String,
    val description: String?,
    val medium: SourceMedium,
    val rating: SourceContentRating,
    val language: String?,
    val icon: ImageRef?,
    val status: ListingInstallStatus,
    /** The version on the device, for "Installed v1.2" and "Update from v1.2". Null when not installed. */
    val installedVersion: String?,
    /** The language heading to show above this row, set on the first row of each language group. Null otherwise. */
    val groupTitle: String? = null,
    /** How many rows the group under [groupTitle] holds. Zero when there is no heading. */
    val groupCount: Int = 0,
    /**
     * True when the source on the device came from another repository than this catalog's. The row reads [ListingInstallStatus.Installed]
     * and offers no install or update: the reader removes the installed one first. The UI says "Installed from another repository".
     */
    val installedFromOtherRepo: Boolean = false,
)

/** How a repository's catalog is ordered. The listing's own safe-first, A to Z order is [Off]. */
public enum class LanguageOrder {
    /** One list, safe first and then A to Z. */
    Off,

    /** English, then Multi, then every other language A to Z. */
    Alphabetical,

    /** English, then Multi, then every other language with the most sources first. */
    ByCount,
}

/** How far the repository's manifest has got. */
public enum class CatalogPhase {
    Loading,
    Ready,
    Failed,
}

/** Everything the catalog of one repository shows. */
public data class RepoCatalogUiState(
    val repoUrl: String,
    val repoName: String,
    val phase: CatalogPhase = CatalogPhase.Loading,
    /** The rows after the content gate, the medium filter and the search, safe first and then A to Z. */
    val rows: List<ListingRow> = emptyList(),
    /** How many sources the repository lists that the reader may see, before the medium filter and the search. */
    val totalListed: Int = 0,
    /** How many restricted listings the gate keeps out, for the hint that says where to unlock them. */
    val hiddenRestricted: Int = 0,
    val query: String = "",
    val mediumFilter: MediumFilter = MediumFilter.All,
    val languageOrder: LanguageOrder = LanguageOrder.Off,
    /** Set when [phase] is [CatalogPhase.Failed]. */
    val error: ScreenError? = null,
    val message: UserMessage? = null,
)

/** What the reader can do on a repository's catalog. */
public sealed interface RepoCatalogEvent {
    /** The search text: matches a source's name, description and capabilities, ignoring case. */
    public data class QueryChanged(
        val text: String,
    ) : RepoCatalogEvent

    /** Shows only sources of the chosen medium. */
    public data class MediumFilterChanged(
        val filter: MediumFilter,
    ) : RepoCatalogEvent

    /** Groups the list under language headings in the chosen order. */
    public data class LanguageOrderChanged(
        val order: LanguageOrder,
    ) : RepoCatalogEvent

    /** Installs, or updates when the row says an update is available. */
    public data class Install(
        val sourceId: String,
    ) : RepoCatalogEvent

    /** Fetches the manifest again. Also what Retry sends. */
    public data object Refresh : RepoCatalogEvent

    /** The view showed the message with this id once. */
    public data class MessageShown(
        val id: Long,
    ) : RepoCatalogEvent
}
