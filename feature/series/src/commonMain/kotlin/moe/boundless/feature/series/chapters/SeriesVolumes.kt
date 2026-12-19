package moe.boundless.feature.series.chapters

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import moe.boundless.data.library.ReadMarks
import moe.boundless.data.sources.runtime.SourceRuntime
import kotlin.coroutines.CoroutineContext

/**
 * The volumes edition of a title: the list from `chapters(volumesId)` and the read marks under the volumes' own id. The edition is
 * a second series as far as the source is concerned, so this is the same call the chapters use, for that id, and it touches none of
 * the chapter state. It writes into the [page] and calls [publish], all on [lane].
 */
internal class SeriesVolumes(
    private val series: SeriesRef,
    private val runtime: SourceRuntime,
    private val readMarks: ReadMarks,
    private val page: SeriesPage,
    private val scope: CoroutineScope,
    private val lane: CoroutineContext,
    private val publish: () -> Unit,
) {
    private var loading: Job? = null
    private var reading: Job? = null
    private var watched: String? = null

    /** The series the volumes read under, or null before the details name them. */
    fun ref(): SeriesRef? = page.volumesId?.let { SeriesRef(series.sourceId, it) }

    /** The Chapters and Volumes switch. Choosing Volumes loads the list once. */
    fun show(on: Boolean) {
        if (!page.setShowVolumes(on)) return
        if (on) load(force = false)
        publish()
    }

    /** Loads the volumes. A list that is held stays unless [force]. */
    fun load(force: Boolean) {
        val id = page.volumesId ?: return
        if (loading?.isActive == true) return
        if (page.hasVolumes && !force) return
        page.volumesStarted()
        publish()
        loading =
            scope.launch(lane) {
                val outcome =
                    when (val client = runtime.clientFor(series.sourceId)) {
                        is Outcome.Failure -> client
                        is Outcome.Success -> client.value.chapters(id)
                    }
                // The title may have lost its volumes while the call ran.
                if (page.volumesId != id) return@launch
                when (outcome) {
                    is Outcome.Success -> page.volumesLoaded(outcome.value)
                    is Outcome.Failure -> page.volumesFailed()
                }
                publish()
            }
    }

    /** The chapter list was taken in: follow the read marks of the volumes, and refresh the list when it is the one on screen. */
    fun detailsChanged() {
        val ref = ref()
        if (ref == null) {
            reading?.cancel()
            reading = null
            watched = null
            return
        }
        if (watched != ref.mangaId) {
            watched = ref.mangaId
            reading?.cancel()
            reading =
                scope.launch(lane) {
                    readMarks.observe(ref).distinctUntilChanged().collect { next ->
                        page.updateVolumesRead(next)
                        publish()
                    }
                }
        }
    }

    /** A pull to refresh over the volumes list. */
    fun refreshIfShowing() {
        if (page.showVolumes) load(force = true)
    }
}
