package moe.boundless.feature.downloads.export

import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.downloads.ComicExportFormat
import moe.boundless.core.model.downloads.ExportDirection
import moe.boundless.core.model.downloads.ExportOrder
import moe.boundless.core.model.downloads.NovelExportFormat
import moe.boundless.core.model.export.ExportProgress

/** The title an artifact sheet is for. [isNovel] picks the files of its text over the files of its saved pages. */
public data class ExportTarget(
    val series: SeriesRef,
    val title: String,
    val coverUrl: String?,
    val isNovel: Boolean,
)

/** Where the export sheet is. */
public enum class ExportPhase {
    /** Reading the chapters the title can export. */
    Loading,

    /** The reader picks a format and the chapters. */
    Choosing,

    /** Files are being written. */
    Running,

    /** The chapters could not be read or the export failed; [ExportUiState.error] says why. */
    Failed,

    /** The files are ready to be shared. */
    Done,
}

/** One chapter the sheet lists. [detail] is the page count of a saved chapter. */
public data class ExportChoice(
    val id: String,
    val label: String,
    val detail: Int?,
)

/** A finished file: its name, where it is and how big. */
public data class ExportedFile(
    val name: String,
    val path: String,
    val bytes: Long,
)

/** Everything the export sheet shows. */
public data class ExportUiState(
    val title: String,
    val isNovel: Boolean,
    val phase: ExportPhase = ExportPhase.Loading,
    val format: ComicExportFormat = ComicExportFormat.CbzSingle,
    val novelFormat: NovelExportFormat = NovelExportFormat.Epub,
    /** Which way the artifact is read; [ExportDirection.Auto] follows the title. */
    val direction: ExportDirection = ExportDirection.Auto,
    /** How the chapters are ordered in the file or files. */
    val order: ExportOrder = ExportOrder.ChapterNumber,
    /** True when the source did not answer, so a release or source order could not be told and chapter number order was used. */
    val orderUnavailable: Boolean = false,
    /** Whether each chosen chapter becomes a file of its own. Off by default and not remembered. */
    val filePerChapter: Boolean = false,
    val choices: List<ExportChoice> = emptyList(),
    val selected: Set<String> = emptySet(),
    val progress: ExportProgress? = null,
    val error: String? = null,
    /** True when [error] came from reading the chapters, so Try Again reads them again instead of going back to the choice. */
    val loadFailed: Boolean = false,
    val files: List<ExportedFile> = emptyList(),
    /** What the finished files could not have, one sentence each, such as pages that could not be read. */
    val notices: List<String> = emptyList(),
) {
    /** Whether the chosen format can record which way it is read: a zip of loose pictures and a plain text file cannot. */
    val directionApplies: Boolean get() = if (isNovel) novelFormat != NovelExportFormat.Text else format != ComicExportFormat.ImageZip

    /** Whether the one file per chapter switch is shown: the format "One CBZ per Chapter" already is one. */
    val perChapterApplies: Boolean get() = isNovel || format != ComicExportFormat.CbzPerChapter

    /** Whether to say that the chosen order fell back to chapter number order. */
    val showsOrderNote: Boolean get() = orderUnavailable && order != ExportOrder.ChapterNumber

    /** Whether Export can start: something is selected and nothing is running. */
    val canStart: Boolean get() = phase == ExportPhase.Choosing && selected.isNotEmpty()
}

/** What the reader can do on the export sheet. */
public sealed interface ExportEvent {
    public data class SelectFormat(
        val format: ComicExportFormat,
    ) : ExportEvent

    public data class SelectNovelFormat(
        val format: NovelExportFormat,
    ) : ExportEvent

    public data class SelectDirection(
        val direction: ExportDirection,
    ) : ExportEvent

    public data class SelectOrder(
        val order: ExportOrder,
    ) : ExportEvent

    public data class SetFilePerChapter(
        val enabled: Boolean,
    ) : ExportEvent

    public data class Toggle(
        val id: String,
    ) : ExportEvent

    /** Selects every chapter, or none when all are selected. */
    public data object ToggleAll : ExportEvent

    public data object Start : ExportEvent

    /** Stops a running export and goes back to the choice. */
    public data object Cancel : ExportEvent

    public data object Retry : ExportEvent

    /** The sheet is closing or the files were shared: deletes the finished files. */
    public data object Release : ExportEvent
}
