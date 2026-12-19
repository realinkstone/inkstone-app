package moe.boundless.kmp.series.page

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.design.TextRole
import moe.boundless.data.metadata.MetaPerson
import moe.boundless.data.metadata.RelatedSeries
import moe.boundless.data.metadata.SeriesMetadata
import moe.boundless.feature.series.SeriesHeader
import moe.boundless.feature.series.metadata.CharacterGroup
import moe.boundless.feature.series.metadata.MetadataEvent
import moe.boundless.feature.series.metadata.MetadataUiState
import moe.boundless.feature.series.metadata.MetadataViewModel
import moe.boundless.feature.shell.AppLinkRequests
import moe.boundless.kmp.R
import moe.boundless.kmp.ui.components.AppSpinner
import moe.boundless.kmp.ui.images.ImagePlaceholderBox
import moe.boundless.kmp.ui.images.rememberImagePlaceholder
import moe.boundless.kmp.ui.panel.SecondaryTextButton
import moe.boundless.kmp.ui.tag
import moe.boundless.kmp.ui.theme.Dimens
import moe.boundless.kmp.ui.theme.ink
import moe.boundless.kmp.ui.theme.panel
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import java.net.URLEncoder

private const val MAX_RELATED = 8
private const val MAX_PEOPLE = 8

private const val CHIP_ALPHA = 0.14f
private const val PORTRAIT_WIDTH_DP = 92
private const val PORTRAIT_HEIGHT_DP = 138
private const val ROUND_WIDTH_DP = 80
private const val ROUND_PHOTO_DP = 72
private const val COVER_WIDTH_DP = 104
private const val COVER_HEIGHT_DP = 156
private const val PHOTO_RADIUS_DP = 12

/** The link that opens the Search tab on [title] and asks every installed source for it. */
internal fun searchLink(title: String): String = "boundless://search?q=" + URLEncoder.encode(title, "UTF-8").replace("+", "%20")

// Story and art names from the database, with the photo and role AniList has for the same person where it has one.
private fun staffOf(record: SeriesMetadata): List<MetaPerson> {
    val known = record.staff.associateBy { it.name.lowercase() }
    val named =
        record.authors.map { MetaPerson(it, "Story", known[it.lowercase()]?.imageUrl) } +
            record.artists.map { MetaPerson(it, "Art", known[it.lowercase()]?.imageUrl) }
    val seen = named.map { it.name.lowercase() }.toSet()
    return named + record.staff.filter { it.name.lowercase() !in seen }
}

/**
 * What the databases know about this title: scores from MangaBaka and the sites it relays, type, status, years, counts, genres,
 * tags, staff, publishers and where to read or buy it. It looks the title up by name on its own, apart from the page, and stays out
 * of the way when no database has the title.
 */
@Composable
internal fun MetadataCard(
    header: SeriesHeader,
    tapToExpand: Boolean,
    modifier: Modifier = Modifier,
) {
    val viewModel = koinViewModel<MetadataViewModel>(key = "metadata_${header.sourceName}_${header.title}")
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(header.title, header.medium) {
        viewModel.onEvent(MetadataEvent.Load(listOf(header.title), header.medium == SourceMedium.Novel))
    }
    val record = state.record
    when {
        record != null -> {
            MetadataContent(record, state, tapToExpand, viewModel::onEvent, modifier)
        }

        state.isLoading -> {
            MetadataLoading(modifier)
        }

        state.error != null -> {
            SecondaryTextButton(
                label = stringResource(R.string.metadata_retry),
                onClick = { viewModel.onEvent(MetadataEvent.Retry) },
                modifier = modifier.tag("series_metadata_retry"),
            )
        }
    }
}

@Composable
private fun MetadataLoading(modifier: Modifier) {
    val theme = MaterialTheme.panel
    Row(
        modifier = modifier.fillMaxWidth().padding(vertical = Dimens.spaceM),
        horizontalArrangement = Arrangement.spacedBy(Dimens.spaceM),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppSpinner(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
        Text(stringResource(R.string.metadata_loading), style = theme.ink(TextRole.Body))
    }
}

// The Info page: a card for each part, in the Flutter order. Scores, details, alternate titles, tags, then the rails, then where to
// find it elsewhere and the credits line.
@Composable
private fun MetadataContent(
    record: SeriesMetadata,
    state: MetadataUiState,
    tapToExpand: Boolean,
    onEvent: (MetadataEvent) -> Unit,
    modifier: Modifier,
) {
    val theme = MaterialTheme.panel
    val uri = LocalUriHandler.current
    val links = koinInject<AppLinkRequests>()
    val find = remember(links) { { title: String -> links.offer(searchLink(title)) } }
    val sections = state.sections
    Column(modifier = modifier.fillMaxWidth().tag("series_metadata"), verticalArrangement = Arrangement.spacedBy(Dimens.spaceM)) {
        if (sections != null) {
            if (sections.scores.isNotEmpty() || sections.ranks.isNotEmpty()) ScoresCard(sections)
            if (sections.details.isNotEmpty()) DetailsCard(sections, state, tapToExpand, onEvent)
            if (sections.altTitles.isNotEmpty()) AltTitlesCard(sections, state, tapToExpand, onEvent)
            if (sections.tags.isNotEmpty()) TagsCard(sections, state, tapToExpand, onEvent)
        }
        val people = staffOf(record)
        if (people.isNotEmpty()) {
            SectionCard(stringResource(R.string.metadata_staff_title)) { People(people.take(MAX_PEOPLE), portrait = false) }
        }
        for (group in sections?.characters.orEmpty()) CharacterCard(group, tapToExpand)
        if (record.relations.isNotEmpty()) {
            SectionCard(stringResource(R.string.metadata_related)) { Related(record.relations.take(MAX_RELATED), find) }
        }
        if (record.alsoLike.isNotEmpty()) {
            SectionCard(stringResource(R.string.metadata_also_like)) { Related(record.alsoLike.take(MAX_RELATED), find) }
        }
        if (sections != null) {
            LinksCard(sections) { uri.openUri(it) }
            if (sections.credits.isNotEmpty()) {
                Text(
                    stringResource(R.string.metadata_credits, sections.credits),
                    style = theme.ink(TextRole.Meta),
                    modifier = Modifier.padding(horizontal = Dimens.spaceXs),
                )
            }
        }
    }
}

// A role's characters: a rail of the first few, and See all opens every one of them in a wrapping grid. A tap anywhere on the card
// does the same when the setting is on, and only when there are more than the rail shows.
@Composable
private fun CharacterCard(
    group: CharacterGroup,
    tapToExpand: Boolean,
) {
    var all by rememberSaveable(group.title) { mutableStateOf(false) }
    val more = group.people.size > MAX_PEOPLE
    val label = stringResource(if (all) R.string.metadata_show_less else R.string.metadata_show_more)
    SectionCard(
        title = group.title,
        modifier = Modifier.animateContentSize(),
        onClick = if (tapToExpand && more) ({ all = !all }) else null,
        onClickLabel = label,
    ) {
        CharacterRail(group.people, all) { all = !all }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CharacterRail(
    people: List<MetaPerson>,
    all: Boolean,
    onToggle: () -> Unit,
) {
    val theme = MaterialTheme.panel
    Column(verticalArrangement = Arrangement.spacedBy(Dimens.spaceS)) {
        if (all) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(Dimens.spaceM),
                verticalArrangement = Arrangement.spacedBy(Dimens.spaceM),
            ) {
                for (person in people) PersonCell(person, portrait = true)
            }
        } else {
            People(people.take(MAX_PEOPLE), portrait = true)
        }
        if (people.size > MAX_PEOPLE) {
            Text(
                if (all) stringResource(R.string.metadata_less) else stringResource(R.string.metadata_see_all_characters, people.size),
                style = theme.ink(TextRole.Meta).copy(color = theme.accentInk, fontWeight = FontWeight.SemiBold),
                modifier =
                    Modifier
                        .clip(
                            RoundedCornerShape(8.dp),
                        ).clickable(role = Role.Button, onClick = onToggle)
                        .padding(vertical = 4.dp),
            )
        }
    }
}

// Staff and characters as a rail of photo cards; a person with no photo gets an accent disc with their initial.
@Composable
private fun People(
    people: List<MetaPerson>,
    portrait: Boolean,
) {
    val theme = MaterialTheme.panel
    Column(verticalArrangement = Arrangement.spacedBy(Dimens.spaceS)) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(Dimens.spaceM)) {
            items(people) { person -> PersonCell(person, portrait) }
        }
    }
}

@Composable
private fun PersonCell(
    person: MetaPerson,
    portrait: Boolean,
) {
    val theme = MaterialTheme.panel
    Column(
        modifier = Modifier.width(if (portrait) PORTRAIT_WIDTH_DP.dp else ROUND_WIDTH_DP.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Dimens.spaceXs),
    ) {
        Photo(person, portrait)
        Text(
            person.name,
            style = theme.ink(TextRole.Meta).copy(fontWeight = FontWeight.SemiBold),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
        if (person.role.isNotEmpty()) {
            Text(person.role, style = theme.ink(TextRole.Meta), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun Photo(
    person: MetaPerson,
    portrait: Boolean,
) {
    val theme = MaterialTheme.panel
    val shape = if (portrait) RoundedCornerShape(PHOTO_RADIUS_DP.dp) else CircleShape
    val size = if (portrait) Modifier.size(PORTRAIT_WIDTH_DP.dp, PORTRAIT_HEIGHT_DP.dp) else Modifier.size(ROUND_PHOTO_DP.dp)
    val frame = size.clip(shape)
    if (person.imageUrl == null || LocalInspectionMode.current) {
        Box(frame.background(theme.accentInk.copy(alpha = CHIP_ALPHA)), contentAlignment = Alignment.Center) {
            Text(person.name.take(1).uppercase(), style = theme.ink(TextRole.Title).copy(color = theme.text))
        }
    } else {
        val placeholder = rememberImagePlaceholder()
        AsyncImage(
            model = person.imageUrl,
            contentDescription = person.name,
            modifier = frame,
            placeholder = placeholder,
            error = placeholder,
            fallback = placeholder,
            contentScale = ContentScale.Crop,
        )
    }
}

// Each related title is a cover card. Tapping it looks the title up in every installed source.
@Composable
private fun Related(
    entries: List<RelatedSeries>,
    find: (String) -> Unit,
) {
    val theme = MaterialTheme.panel
    Column(verticalArrangement = Arrangement.spacedBy(Dimens.spaceS)) {
        Text(stringResource(R.string.metadata_find_hint), style = theme.ink(TextRole.Meta))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(Dimens.spaceM)) {
            items(entries) { entry ->
                Column(
                    modifier =
                        Modifier
                            .width(COVER_WIDTH_DP.dp)
                            .clip(RoundedCornerShape(PHOTO_RADIUS_DP.dp))
                            .clickable(role = Role.Button) { find(entry.title) },
                    verticalArrangement = Arrangement.spacedBy(Dimens.spaceXs),
                ) {
                    Box {
                        val frame = Modifier.size(COVER_WIDTH_DP.dp, COVER_HEIGHT_DP.dp).clip(RoundedCornerShape(PHOTO_RADIUS_DP.dp))
                        if (entry.coverUrl == null || LocalInspectionMode.current) {
                            ImagePlaceholderBox(frame)
                        } else {
                            val placeholder = rememberImagePlaceholder()
                            AsyncImage(
                                model = entry.coverUrl,
                                contentDescription = null,
                                modifier = frame,
                                placeholder = placeholder,
                                error = placeholder,
                                fallback = placeholder,
                                contentScale = ContentScale.Crop,
                            )
                        }
                        val badge = entry.relation ?: entry.sharedReaders?.let { stringResource(R.string.metadata_shared_readers, it) }
                        if (badge != null) {
                            Text(
                                badge,
                                style = theme.ink(TextRole.Badge).copy(color = theme.accent.onAccent),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier =
                                    Modifier
                                        .align(Alignment.TopStart)
                                        .padding(Dimens.spaceXs)
                                        .background(theme.accentInk, theme.shapes.pill)
                                        .padding(horizontal = Dimens.spaceS, vertical = 2.dp),
                            )
                        }
                    }
                    Text(
                        entry.title,
                        style = theme.ink(TextRole.Meta).copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val sub = listOfNotNull(entry.type, entry.year).joinToString(" · ")
                    if (sub.isNotEmpty()) Text(sub, style = theme.ink(TextRole.Meta), maxLines = 1)
                }
            }
        }
    }
}
