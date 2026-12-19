package moe.boundless.ui.app.sources

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.SourceContentRating
import moe.boundless.core.model.SourceMedium
import moe.boundless.feature.sources.MediumFilter
import moe.boundless.feature.sources.home.SourcesHomeEvent
import moe.boundless.ui.app.LocalCover
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.srcs_filter_all
import moe.boundless.ui.app.resources.srcs_filter_comics
import moe.boundless.ui.app.resources.srcs_filter_novels
import moe.boundless.ui.app.resources.srcs_medium_both
import moe.boundless.ui.app.resources.srcs_medium_comic
import moe.boundless.ui.app.resources.srcs_medium_novel
import moe.boundless.ui.app.resources.srcs_medium_video
import moe.boundless.ui.app.resources.srcs_override_default
import moe.boundless.ui.app.resources.srcs_override_mature
import moe.boundless.ui.app.resources.srcs_override_safe
import moe.boundless.ui.app.resources.srcs_override_unrestricted
import moe.boundless.ui.app.resources.srcs_rating_mature
import moe.boundless.ui.app.resources.srcs_rating_restricted
import moe.boundless.ui.app.resources.srcs_rating_safe
import moe.boundless.ui.mint.CoverTag
import moe.boundless.ui.mint.Hairline
import moe.boundless.ui.mint.MintChoices
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintFonts
import moe.boundless.ui.mint.MintType
import moe.boundless.ui.mint.MonoLabel
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** Test tags of the Sources pages. */
public object SourcesTags {
    public const val PAGE: String = "srcs_page"
    public const val LIST: String = "sources_list"
    public const val ADD_FIELD: String = "add_repo_field"
    public const val ADD_BUTTON: String = "add_repo_button"
    public const val CHECK_UPDATES: String = "srcs_check_updates"
    public const val TERMS_CONFIRM: String = "repo_terms_confirm"
    public const val SETTINGS_PAGE: String = "srcs_settings_page"
    public const val SETTINGS_REMOVE: String = "srcs_settings_remove"
    public const val CATALOG_PAGE: String = "srcs_catalog_page"
    public const val CATALOG_SEARCH: String = "srcs_catalog_search"
    public const val CATALOG_LIST: String = "catalog_list"

    public fun source(id: String): String = "srcs_source_$id"

    public fun repo(url: String): String = "srcs_repo_$url"

    public fun terms(index: Int): String = "repo_terms_check_$index"

    public fun install(id: String): String = "install_$id"

    public fun rating(choice: SourceContentRating?): String = "srcs_rating_${choice?.name?.lowercase() ?: "default"}"

    public fun settingsText(key: String): String = "srcs_text_$key"

    /** One option of an All, Comics, Novels switch; [prefix] keeps the Sources page and a catalog apart. */
    public fun filter(
        prefix: String,
        filter: MediumFilter,
    ): String = "srcs_filter_${prefix}_${filter.name.lowercase()}"
}

/** Which statements of the terms are ticked, as bits of one number so it survives a rotation. */
internal object RepoTermsChecks {
    fun toggled(
        mask: Int,
        index: Int,
    ): Int = mask xor (1 shl index)

    fun isTicked(
        mask: Int,
        index: Int,
    ): Boolean = mask and (1 shl index) != 0

    /** Whether every one of [count] statements is ticked, which is the only way to add. */
    fun allTicked(
        mask: Int,
        count: Int,
    ): Boolean = count > 0 && mask == (1 shl count) - 1

    fun tickedCount(
        mask: Int,
        count: Int,
    ): Int = (mask and ((1 shl count) - 1)).countOneBits()
}

/**
 * What the add field shows after the holder echoed [echoed] as the address it holds. The field keeps its own text so no character is
 * lost to a state that arrives a moment late. The one thing the echo changes is a successful add: the holder saves the address and
 * empties its copy, and then the box empties too, but only for the text the reader submitted ([submitted]).
 */
internal fun addFieldAfterEcho(
    typed: String,
    submitted: String?,
    echoed: String,
): String = if (echoed.isEmpty() && submitted != null && typed == submitted) "" else typed

/** The events for an edit or a submit of the address [typed]. A submit sends the text first, so the holder adds exactly what shows. */
internal fun addFieldEvents(
    typed: String,
    submit: Boolean,
): List<SourcesHomeEvent> =
    if (submit) {
        listOf(SourcesHomeEvent.AddRepoUrlChanged(typed), SourcesHomeEvent.AddRepo)
    } else {
        listOf(SourcesHomeEvent.AddRepoUrlChanged(typed))
    }

/**
 * The events that put the address of a link in the add field and ask to add it, which brings up the terms, or null for a page opened
 * without one. Nothing is saved until the reader accepts the terms.
 */
public fun sourcesPrefillEvents(prefillRepoUrl: String?): List<SourcesHomeEvent>? =
    prefillRepoUrl
        ?.takeIf { it.isNotBlank() }
        ?.let { listOf(SourcesHomeEvent.AddRepoUrlChanged(it), SourcesHomeEvent.AddRepo) }

internal fun SourceContentRating.labelRes(): StringResource =
    when (this) {
        SourceContentRating.Safe -> Res.string.srcs_rating_safe
        SourceContentRating.Mature -> Res.string.srcs_rating_mature
        SourceContentRating.Restricted -> Res.string.srcs_rating_restricted
    }

/** The word of a choice of the rating row. Null is the declared rating; Restricted reads Unrestricted, as it lifts the source out. */
internal fun SourceContentRating?.overrideLabelRes(): StringResource =
    when (this) {
        null -> Res.string.srcs_override_default
        SourceContentRating.Safe -> Res.string.srcs_override_safe
        SourceContentRating.Mature -> Res.string.srcs_override_mature
        SourceContentRating.Restricted -> Res.string.srcs_override_unrestricted
    }

/** The choices of the rating row, in the order it shows them. */
internal val RatingChoices: List<SourceContentRating?> =
    listOf(null, SourceContentRating.Safe, SourceContentRating.Mature, SourceContentRating.Restricted)

internal fun MediumFilter.labelRes(): StringResource =
    when (this) {
        MediumFilter.All -> Res.string.srcs_filter_all
        MediumFilter.Comics -> Res.string.srcs_filter_comics
        MediumFilter.Novels -> Res.string.srcs_filter_novels
        MediumFilter.Video -> Res.string.srcs_medium_video
    }

/** What a listing says about its kind: a source that mixes both catalogs says so. */
internal fun SourceMedium.labelRes(): StringResource =
    when (this) {
        SourceMedium.Comics -> Res.string.srcs_medium_comic
        SourceMedium.Novel -> Res.string.srcs_medium_novel
        SourceMedium.Both -> Res.string.srcs_medium_both
        SourceMedium.Video -> Res.string.srcs_medium_video
    }

/** The All, Comics and Novels switch; [prefix] keeps the tags of two pages apart. */
@Composable
internal fun MediumFilterRow(
    selected: MediumFilter,
    prefix: String = SOURCES_FILTER,
    modifier: Modifier = Modifier,
    onSelect: (MediumFilter) -> Unit,
) {
    val words = MediumFilter.entries.associateWith { stringResource(it.labelRes()) }
    MintChoices(
        MediumFilter.entries,
        selected,
        { words.getValue(it) },
        onSelect,
        modifier.padding(vertical = 4.dp),
        optionModifier = { Modifier.testTag(SourcesTags.filter(prefix, it)) },
    )
}

internal const val SOURCES_FILTER: String = "sources"
internal const val CATALOG_FILTER: String = "catalog"

/** The hosts a source may reach, as one line. */
internal fun hostsLine(hosts: List<String>): String = hosts.joinToString(", ")

/** A source's icon [size] square with a small corner, drawn by the platform's cover loader. */
@Composable
internal fun SourceIcon(
    ref: ImageRef?,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    val cover = LocalCover.current
    cover(ref, false, modifier.size(size).clip(RoundedCornerShape(6.dp)))
}

/** The rating of a source as a small mono tag. */
@Composable
internal fun RatingTag(rating: SourceContentRating) {
    CoverTag(stringResource(rating.labelRes()))
}

/** The name of a part of a page in mono caps over a hairline, as the settings sections have. */
@Composable
internal fun SourcesHead(
    text: String,
    modifier: Modifier = Modifier,
) {
    Column(modifier.padding(top = 28.dp)) {
        MonoLabel(text, Modifier.padding(bottom = 6.dp))
        Hairline()
    }
}

/** A section of a source's settings: its name in mono caps over a hairline, then its rows. */
@Composable
internal fun SourcesSection(
    eyebrow: String,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier.fillMaxWidth().padding(top = 28.dp)) {
        MonoLabel(eyebrow, Modifier.padding(bottom = 6.dp))
        Hairline()
        content()
    }
}

/** Three small dots for a row's menu. */
@Composable
internal fun MoreDots(modifier: Modifier = Modifier) {
    Canvas(modifier.size(width = 18.dp, height = 18.dp)) {
        val r = 1.6.dp.toPx()
        val gap = 6.dp.toPx()
        val cy = size.height / 2f
        val cx = size.width / 2f
        for (i in -1..1) drawCircle(MintColors.Bone, r, Offset(cx + i * gap, cy))
    }
}

/** The dim small running words under a row. */
internal fun MintType.note(fonts: MintFonts): TextStyle = body(fonts).copy(color = MintColors.Dim, fontSize = 13.sp, lineHeight = 18.sp)
