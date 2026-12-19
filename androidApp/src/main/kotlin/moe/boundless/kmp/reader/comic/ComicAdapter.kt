package moe.boundless.kmp.reader.comic

import android.annotation.SuppressLint
import android.content.Context
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import moe.boundless.core.model.reader.EndOfChapterAlignment
import moe.boundless.kmp.R

/** What the rows ask of the renderer when they bind: the look they take, and the loading of a page. */
internal interface RowHost {
    /** The ink drawn on the page background. */
    val ink: Int

    /** The side inset of a strip page, the inset of the divider and the end block, and the gap after a row, in pixels. */
    val sideInsetPx: Int
    val autoInsetPx: Int
    val gapPx: Int

    /** Half the page spacing of a paged cell on the left and right, and above and below, in pixels. */
    val cellInsetX: Int
    val cellInsetY: Int

    /** The alignment of the end block's contents. */
    val endAlignment: EndOfChapterAlignment

    /** Whether the end block says to pull. */
    val pullPrompt: Boolean

    /** Whether a paged layout reads right to left, which puts the first page of a spread on the right. */
    val reverse: Boolean

    /** A page row was bound: load [ref] into [view] and style it. [slot] says where in its cell the page sits. */
    fun bindPage(
        view: PageView,
        chapterId: String,
        page: Int,
        ref: moe.boundless.core.images.ImageRef,
        slot: PageSlot = PageSlot.Whole,
    )

    /** A page row was recycled: stop its load and free what it holds. */
    fun unbindPage(view: PageView)

    /** The restyle of a page that stays bound (a setting changed). */
    fun stylePage(view: PageView)

    /** The Next card was pressed. */
    fun nextChapter()
}

/** Where a page sits in its row: alone, one of the two pages of a spread (by the side of the screen it is on), or one half of a split page. */
internal enum class PageSlot {
    Whole,
    SpreadLeft,
    SpreadRight,
    HalfLeft,
    HalfRight,
    ;

    companion object {
        fun of(half: moe.boundless.core.model.reader.PageHalf): PageSlot =
            when (half) {
                moe.boundless.core.model.reader.PageHalf.Whole -> Whole
                moe.boundless.core.model.reader.PageHalf.Left -> HalfLeft
                moe.boundless.core.model.reader.PageHalf.Right -> HalfRight
            }
    }
}

/** The holders of the four kinds of row. */
internal sealed class ComicHolder(
    view: View,
) : RecyclerView.ViewHolder(view) {
    class Strip(
        val row: PageRowView,
    ) : ComicHolder(row)

    class Cell(
        val cell: PagedCellView,
    ) : ComicHolder(cell)

    class Divider(
        val row: DividerRowView,
    ) : ComicHolder(row)

    class End(
        val row: EndRowView,
    ) : ComicHolder(row)
}

/**
 * One adapter for the strip and the pager, keyed by chapter and page. A row is a page, a paged cell, a divider or the end block. The
 * list diff runs through the `ListAdapter`, so the next chapter of Infinite Scroll lands as an insertion below the rows that are
 * there and nothing above it is bound again.
 */
internal class ComicAdapter(
    private val context: Context,
    private val host: RowHost,
) : ListAdapter<ComicRow, ComicHolder>(Diff) {
    override fun getItemViewType(position: Int): Int =
        when (val row = getItem(position)) {
            is StripRow -> row.type
            else -> TYPE_CELL
        }

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ): ComicHolder {
        val params = RecyclerView.LayoutParams(RecyclerView.LayoutParams.MATCH_PARENT, RecyclerView.LayoutParams.WRAP_CONTENT)
        return when (viewType) {
            StripRow.TYPE_PAGE -> ComicHolder.Strip(PageRowView(context).also { it.layoutParams = params })
            StripRow.TYPE_DIVIDER -> ComicHolder.Divider(DividerRowView(context).also { it.layoutParams = params })
            StripRow.TYPE_END -> ComicHolder.End(EndRowView(context).also { it.layoutParams = params })
            else -> ComicHolder.Cell(PagedCellView(context).also { it.layoutParams = params })
        }
    }

    override fun onBindViewHolder(
        holder: ComicHolder,
        position: Int,
    ) {
        when (holder) {
            is ComicHolder.Strip -> {
                val row = getItem(position) as StripRow.Page
                holder.row.place(host.sideInsetPx, host.gapPx)
                host.bindPage(holder.row.page, row.chapterId, row.page, row.ref)
            }

            is ComicHolder.Cell -> {
                val cell = getItem(position) as PagedCell
                holder.cell.place(host.cellInsetX, host.cellInsetY)
                holder.cell.showSpread(cell.isSpread, host.reverse)
                if (cell.isSpread) {
                    // The first page is on the left, or on the right when the layout reads right to left; each is pushed to the spine.
                    val firstSlot = if (host.reverse) PageSlot.SpreadRight else PageSlot.SpreadLeft
                    val secondSlot = if (host.reverse) PageSlot.SpreadLeft else PageSlot.SpreadRight
                    host.bindPage(holder.cell.page, cell.chapterId, cell.pages[0], cell.refs[0], firstSlot)
                    host.bindPage(holder.cell.second, cell.chapterId, cell.pages[1], cell.refs[1], secondSlot)
                } else {
                    host.unbindPage(holder.cell.second)
                    host.bindPage(holder.cell.page, cell.chapterId, cell.firstPage, cell.refs.first(), PageSlot.of(cell.half))
                }
            }

            is ComicHolder.Divider -> {
                bindDivider(holder, getItem(position) as StripRow.Divider)
            }

            is ComicHolder.End -> {
                bindEnd(holder, getItem(position) as StripRow.End)
            }
        }
    }

    // A style change on a row that stays bound: no reload, only the look.
    override fun onBindViewHolder(
        holder: ComicHolder,
        position: Int,
        payloads: MutableList<Any>,
    ) {
        if (payloads.isEmpty()) {
            onBindViewHolder(holder, position)
            return
        }
        when (holder) {
            is ComicHolder.Strip -> {
                holder.row.place(host.sideInsetPx, host.gapPx)
                host.stylePage(holder.row.page)
            }

            is ComicHolder.Cell -> {
                holder.cell.place(host.cellInsetX, host.cellInsetY)
                host.stylePage(holder.cell.page)
                if (holder.cell.spread) host.stylePage(holder.cell.second)
            }

            is ComicHolder.Divider -> {
                bindDivider(holder, getItem(position) as StripRow.Divider)
            }

            is ComicHolder.End -> {
                bindEnd(holder, getItem(position) as StripRow.End)
            }
        }
    }

    override fun onViewRecycled(holder: ComicHolder) {
        when (holder) {
            is ComicHolder.Strip -> {
                host.unbindPage(holder.row.page)
            }

            is ComicHolder.Cell -> {
                host.unbindPage(holder.cell.page)
                host.unbindPage(holder.cell.second)
                holder.cell.resetZoom()
            }

            else -> {}
        }
    }

    // The title cards that have played their entrance.
    private val announced = HashSet<String>()

    private fun bindDivider(
        holder: ComicHolder.Divider,
        row: StripRow.Divider,
    ) {
        val sentence = context.getString(R.string.reader_comic_divider, row.ended, row.next)
        holder.row.bind(row, sentence, host.ink, host.autoInsetPx, host.gapPx, announced.add(row.key))
        holder.row.tagAs(ComicTags.DIVIDER)
    }

    private fun bindEnd(
        holder: ComicHolder.End,
        row: StripRow.End,
    ) {
        holder.row.bind(row, host.ink, host.pullPrompt, host.endAlignment, host.autoInsetPx, host.gapPx)
        holder.row.onNext = host::nextChapter
        holder.row.tagAs(ComicTags.END_BLOCK)
    }

    companion object {
        /** The view type of a paged cell. */
        const val TYPE_CELL: Int = 3

        /** The payload of a restyle: the rows keep their pictures. */
        const val PAYLOAD_STYLE: String = "style"

        private val Diff =
            object : DiffUtil.ItemCallback<ComicRow>() {
                override fun areItemsTheSame(
                    oldItem: ComicRow,
                    newItem: ComicRow,
                ): Boolean = oldItem.key == newItem.key

                // Every ComicRow is a data class, so equality compares what the row shows.
                @SuppressLint("DiffUtilEquals")
                override fun areContentsTheSame(
                    oldItem: ComicRow,
                    newItem: ComicRow,
                ): Boolean = oldItem == newItem
            }
    }
}
