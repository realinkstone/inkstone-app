package moe.boundless.ui.app.settings.storage

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.reader.PageTransfer
import moe.boundless.feature.settings.storage.StorageBucket
import moe.boundless.feature.settings.storage.StorageEvent
import moe.boundless.feature.settings.storage.StorageUiState
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.storage_breakdown
import moe.boundless.ui.app.resources.storage_breakdown_empty
import moe.boundless.ui.app.resources.storage_bucket_chapters
import moe.boundless.ui.app.resources.storage_bucket_downloads
import moe.boundless.ui.app.resources.storage_bucket_images
import moe.boundless.ui.app.resources.storage_bucket_imports
import moe.boundless.ui.app.resources.storage_bucket_other
import moe.boundless.ui.app.resources.storage_cache
import moe.boundless.ui.app.resources.storage_cache_empty
import moe.boundless.ui.app.resources.storage_cache_note
import moe.boundless.ui.app.resources.storage_cache_used
import moe.boundless.ui.app.resources.storage_catalogue
import moe.boundless.ui.app.resources.storage_catalogue_build
import moe.boundless.ui.app.resources.storage_catalogue_build_note
import moe.boundless.ui.app.resources.storage_catalogue_count
import moe.boundless.ui.app.resources.storage_catalogue_empty
import moe.boundless.ui.app.resources.storage_catalogue_held
import moe.boundless.ui.app.resources.storage_clear
import moe.boundless.ui.app.resources.storage_clear_note
import moe.boundless.ui.app.resources.storage_clearing
import moe.boundless.ui.app.resources.storage_limit
import moe.boundless.ui.app.resources.storage_title
import moe.boundless.ui.app.resources.storage_total
import moe.boundless.ui.app.settings.MintSettingsPage
import moe.boundless.ui.mint.MintBody
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintLineRow
import moe.boundless.ui.mint.MintOptionRow
import moe.boundless.ui.mint.MintSection
import moe.boundless.ui.mint.MintSpinner
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintToast
import moe.boundless.ui.mint.MintToggleRow
import moe.boundless.ui.mint.MintTone
import moe.boundless.ui.mint.MonoLabel
import org.jetbrains.compose.resources.stringResource

/** Test tags of the Storage page. */
public object StorageTags {
    public const val SCREEN: String = "storage_screen"
    public const val CLEAR: String = "storage_clear"
    public const val CLEAR_CATALOGUE: String = "storage_clear_catalogue"

    public fun limit(stored: String): String = "storage_limit_$stored"
}

/** The Storage page in Mint: the reading cache and its limit, the merged catalogue, and what each kind of file takes. [extra] adds rows at the end. */
@Composable
public fun StorageScreen(
    state: StorageUiState,
    onEvent: (StorageEvent) -> Unit,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
    extra: @Composable ColumnScope.() -> Unit = {},
) {
    Box(modifier.fillMaxSize().testTag(StorageTags.SCREEN)) {
        MintSettingsPage(stringResource(Res.string.storage_title), onBack, Modifier, contentPadding, animate) {
            if (!state.isLoaded) {
                Box(Modifier.fillMaxWidth().padding(top = 40.dp), contentAlignment = Alignment.Center) { MintSpinner() }
                return@MintSettingsPage
            }
            MintSection(stringResource(Res.string.storage_cache))
            MintBody(stringResource(Res.string.storage_cache_note), color = MintColors.Dim)
            MonoLabel(stringResource(Res.string.storage_limit), Modifier.padding(top = 10.dp, bottom = 2.dp), MintColors.Body)
            for (limit in state.limits) {
                MintOptionRow(
                    limit.label,
                    limit == state.limit,
                    { onEvent(StorageEvent.SetLimit(limit)) },
                    Modifier.testTag(StorageTags.limit(limit.stored)),
                )
            }
            MintLineRow(
                stringResource(Res.string.storage_cache_used),
                note =
                    if (state.readingCacheBytes == 0L) {
                        stringResource(Res.string.storage_cache_empty)
                    } else {
                        PageTransfer.size(state.readingCacheBytes)
                    },
            ) {
                if (state.isClearing) {
                    MintSpinner()
                } else {
                    MintTextAction(
                        stringResource(Res.string.storage_clear),
                        { onEvent(StorageEvent.ClearReadingCache) },
                        Modifier.testTag(StorageTags.CLEAR),
                        tone = MintTone.Error,
                        enabled = state.readingCacheBytes > 0,
                    )
                }
            }
            MintBody(stringResource(Res.string.storage_clear_note), color = MintColors.Dim)

            MintSection(stringResource(Res.string.storage_catalogue))
            MintToggleRow(
                stringResource(Res.string.storage_catalogue_build),
                state.buildWholeCatalogue,
                { onEvent(StorageEvent.SetBuildWholeCatalogue(it)) },
                note = stringResource(Res.string.storage_catalogue_build_note),
            )
            MintLineRow(
                stringResource(Res.string.storage_catalogue_held),
                note =
                    if (state.catalogueTitles == 0) {
                        stringResource(Res.string.storage_catalogue_empty)
                    } else {
                        stringResource(Res.string.storage_catalogue_count, state.catalogueTitles)
                    },
            ) {
                MintTextAction(
                    stringResource(Res.string.storage_clear),
                    { onEvent(StorageEvent.ClearCatalogue) },
                    Modifier.testTag(StorageTags.CLEAR_CATALOGUE),
                    tone = MintTone.Error,
                    enabled = state.catalogueTitles > 0,
                )
            }

            MintSection(stringResource(Res.string.storage_breakdown))
            if (state.rows.isEmpty()) {
                MintBody(stringResource(Res.string.storage_breakdown_empty), color = MintColors.Dim)
            } else {
                for (row in state.rows) {
                    MintLineRow(bucketLabel(row.bucket)) { MonoLabel(PageTransfer.size(row.bytes), color = MintColors.Body) }
                }
                MintLineRow(
                    stringResource(Res.string.storage_total),
                ) { MonoLabel(PageTransfer.size(state.totalBytes), color = MintColors.Bone) }
            }
            extra()
        }
        MintToast(
            state.message?.id,
            state.message?.text,
            { state.message?.let { onEvent(StorageEvent.MessageShown(it.id)) } },
            Modifier.align(Alignment.BottomCenter).padding(contentPadding),
            isError = state.message?.isError == true,
        )
    }
}

@Composable
private fun bucketLabel(bucket: StorageBucket): String =
    stringResource(
        when (bucket) {
            StorageBucket.Downloads -> Res.string.storage_bucket_downloads
            StorageBucket.Imports -> Res.string.storage_bucket_imports
            StorageBucket.Images -> Res.string.storage_bucket_images
            StorageBucket.Chapters -> Res.string.storage_bucket_chapters
            StorageBucket.Other -> Res.string.storage_bucket_other
        },
    )
