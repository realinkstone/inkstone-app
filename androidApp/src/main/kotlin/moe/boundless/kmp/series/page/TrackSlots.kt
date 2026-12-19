package moe.boundless.kmp.series.page

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import moe.boundless.data.tracking.TrackChapter
import moe.boundless.feature.series.TrackableChapter

/** The Info tab's tracking block. */
internal val LocalTrackingSlot = compositionLocalOf<@Composable () -> Unit> { {} }

/** The Info tab's friends block. */
internal val LocalFriendsSlot = compositionLocalOf<@Composable () -> Unit> { {} }

/** Every listed chapter as tracking reads it, whatever the filters hide. */
internal fun List<TrackableChapter>.asTrackChapters(): List<TrackChapter> = map { TrackChapter(it.id, it.number, it.isRead) }
