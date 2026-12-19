package moe.boundless.feature.reader.translation

import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.launch
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.translation.NovelDisplay
import moe.boundless.core.model.translation.TranslationLanguages
import moe.boundless.core.model.translation.TranslationSettings
import moe.boundless.data.translation.ChapterStatus
import moe.boundless.data.translation.ChapterTranslationJob
import moe.boundless.data.translation.ChapterTranslationState
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderLanding
import moe.boundless.feature.reader.ReaderSheet
import moe.boundless.feature.reader.ReaderToastIcon
import moe.boundless.feature.reader.rules.ReaderKind
import moe.boundless.feature.reader.session.ReaderController
import moe.boundless.feature.reader.session.ReaderHost
import moe.boundless.feature.reader.session.ReaderSession

/**
 * Live Translation of the open novel (the Flutter `NovelTranslationController` and the prose reader's translated views): with it on, the
 * paragraphs of the chapter on screen go to the chapter service, and when they come back they replace the text the renderer lays out, alone
 * or as pairs (the original above each translated paragraph). The renderer knows nothing of it: the body simply carries other paragraphs.
 * The place in the chapter is kept through the swap, marks are left off a translation (they were made on the original), and a problem is
 * said once per chapter.
 */
internal class NovelTranslationController(
    private val host: ReaderHost,
) : ReaderController {
    private val packs = PackPrompts(host)
    private val translation get() = host.services.translation

    // The paragraphs the opener built for the chapter on screen, and the marks that went with them.
    private var originals: List<String>? = null
    private var chapterId: String? = null

    // The list this part put on screen, so it can tell its own text from a new chapter's.
    private var published: List<String>? = null
    private var result: List<String>? = null

    // The chapter as far as it is translated, shown while the rest is still being made so the text changes a part at a time.
    private var partial: List<String>? = null
    private var job: ChapterTranslationJob? = null
    private var reportedFor: String? = null
    private var lastRetry = 0
    private var watching = false

    override suspend fun handle(event: ReaderEvent): Boolean {
        if (translation == null || host.current.kind != ReaderKind.Novel) return false
        sync()
        return when (event) {
            is ReaderEvent.SetNovelTranslation -> answered { setOn(event.on) }
            ReaderEvent.ToggleNovelOriginal -> answered { toggleOriginal() }
            is ReaderEvent.SetNovelDisplay -> answered { setDisplay(event.display) }
            is ReaderEvent.SetNovelAutoTranslate -> answered { setAuto(event.on) }
            ReaderEvent.OpenNovelTranslation -> answered { host.update { it.copy(sheet = ReaderSheet.NovelTranslation) } }
            else -> false
        }
    }

    override suspend fun onOpened(session: ReaderSession) {
        val t = translation ?: return
        if (session.ready.kind != ReaderKind.Novel) return
        val settings = t.preferences.current()
        val series = host.current.title?.series
        val key = series?.let { TranslationSettings.novelKey(it.sourceId, it.mangaId) }.orEmpty()
        val auto = key in settings.novelAutoTitles
        edit {
            it.copy(
                available = t.platform.supported,
                seriesKey = series?.let { s -> "${s.sourceId}:${s.mangaId}" }.orEmpty(),
                novel =
                    it.novel.copy(
                        autoTranslated = auto,
                        display = settings.novelDisplay,
                        targetRtl = TranslationLanguages.isRtl(settings.resolvedTarget(t.catalog, t.device)),
                    ),
            )
        }
        if (auto && t.platform.supported && !host.current.translation.novel.on) {
            edit { it.copy(novel = it.novel.copy(on = true)) }
        }
        watch()
        sync()
    }

    override suspend fun onClosing() {
        cancelJob()
    }

    override suspend fun onDestroyed() {
        cancelJob()
    }

    private inline fun answered(work: () -> Unit): Boolean {
        work()
        return true
    }

    private fun edit(change: (TranslationUi) -> TranslationUi) {
        host.update { it.copy(translation = change(it.translation)) }
    }

    private fun novel(change: (NovelTranslationUi) -> NovelTranslationUi) {
        edit { it.copy(novel = change(it.novel)) }
    }

    // The settings that change what a translation is: the target and the source start over, the display only lays the text out again.
    private fun watch() {
        if (watching) return
        watching = true
        val t = translation ?: return
        host.scope.launch(host.lane) {
            t.preferences.settings
                .map { Triple(it.resolvedTarget(t.catalog, t.device), it.novelSource, it.novelDisplay) }
                .distinctUntilChanged()
                .collect { (target, source, display) ->
                    val before = host.current.translation.novel
                    novel { it.copy(display = display, targetRtl = TranslationLanguages.isRtl(target)) }
                    if (before.target.isNotEmpty() && (before.target != target || sourceChanged(source))) {
                        invalidate()
                    } else {
                        publish()
                    }
                    lastSource = source
                }
        }
    }

    private var lastSource: String? = null

    private fun sourceChanged(source: String): Boolean = lastSource != null && lastSource != source

    // A body that is neither the one this part published nor the originals it keeps is a new chapter, a reload or text the replace rules
    // changed: its paragraphs are the originals now.
    private fun sync() {
        val body = host.current.body as? ReaderBody.Novel ?: return
        val retry = host.current.translation.retry
        val shown = body.text.paragraphs
        val ours = shown === published || (originals != null && shown === originals)
        if (!ours || body.text.chapterId != chapterId) {
            originals = body.text.paragraphs
            chapterId = body.text.chapterId
            published = null
            result = null
            partial = null
            cancelJob()
            novel { it.copy(status = null, fraction = 0.0, ready = false, showsOriginal = false, showingTranslation = false, message = "") }
            if (host.current.translation.novel.on) ensure()
        } else if (retry != lastRetry) {
            // Language packs arrived: the chapter asks again.
            if (host.current.translation.novel.on) invalidate()
        }
        lastRetry = retry
    }

    private fun setOn(on: Boolean) {
        if (host.current.translation.novel.on == on) return
        if (on) {
            edit { it.copy(packsDeclined = false) }
            novel { it.copy(on = true) }
            ensure()
        } else {
            // What finished stays on hand, so turning translation back on is instant.
            cancelJob()
            novel { it.copy(on = false, showsOriginal = false, status = null, fraction = 0.0) }
            publish()
            host.update { if (it.sheet is ReaderSheet.NovelTranslation) it.copy(sheet = null) else it }
        }
    }

    private fun toggleOriginal() {
        if (result == null) return
        novel { it.copy(showsOriginal = !it.showsOriginal) }
        publish()
    }

    private fun setDisplay(display: NovelDisplay) {
        val t = translation ?: return
        host.scope.launch(host.lane) { t.preferences.update { it.copy(novelDisplay = display) } }
    }

    private fun setAuto(on: Boolean) {
        val t = translation ?: return
        val series = host.current.title?.series ?: return
        val key = TranslationSettings.novelKey(series.sourceId, series.mangaId)
        novel { it.copy(autoTranslated = on) }
        host.scope.launch(host.lane) {
            t.preferences.update { settings ->
                settings.copy(
                    novelAutoTitles =
                        if (on) {
                            settings.novelAutoTitles + key
                        } else {
                            settings.novelAutoTitles -
                                key
                        },
                )
            }
        }
    }

    // Starts translating the chapter on screen when translation is on and there is text worth translating.
    private fun ensure() {
        val t = translation ?: return
        val paragraphs = originals ?: return
        if (!host.current.translation.novel.on || paragraphs.isEmpty()) return
        cancelJob()
        val started = t.text.translate(paragraphs, host.current.translation.seriesKey, urgent = true)
        job = started
        val mine = chapterId
        host.scope.launch(host.lane) {
            started.state
                .transformWhile { state ->
                    emit(state)
                    !state.isFinished
                }.collect { state -> onState(started, mine, state) }
        }
    }

    private fun invalidate() {
        result = null
        partial = null
        reportedFor = null
        published = null
        publish()
        if (host.current.translation.novel.on) ensure()
    }

    private fun cancelJob() {
        job?.cancel()
        job = null
    }

    private fun onState(
        started: ChapterTranslationJob,
        forChapter: String?,
        state: ChapterTranslationState,
    ) {
        val t = translation ?: return
        if (job !== started || chapterId != forChapter) return
        novel {
            it.copy(
                status = state.status,
                fraction = state.fraction,
                source = state.source,
                target = state.target.ifEmpty { it.target },
                sourceLabel = t.catalog.label(state.source),
                targetLabel = t.catalog.label(state.target.ifEmpty { it.target }),
                message = state.message,
                ready = state.status == ChapterStatus.Ready,
            )
        }
        if (state.status == ChapterStatus.Ready) {
            result = state.result
            partial = null
            publish()
        } else if (state.status == ChapterStatus.Working && state.partial != null && state.done > 0) {
            partial = state.partial
            publish()
        }
        if (state.isFinished) report(state)
    }

    // A problem with the chapter the reader is on, said once.
    private fun report(state: ChapterTranslationState) {
        val t = translation ?: return
        val id = chapterId ?: return
        if (reportedFor == id) return
        when (state.status) {
            ChapterStatus.NeedsPacks -> {
                if (host.current.translation.packsDeclined) return
                reportedFor = id
                packs.offer(state.missingPacks, "chapter")
            }

            ChapterStatus.SameLanguage -> {
                reportedFor = id
                host.toast("This chapter is already in ${t.catalog.label(state.target)}.", ReaderToastIcon.Translate)
            }

            ChapterStatus.UnknownLanguage -> {
                reportedFor = id
                host.toast(
                    "Could not tell what language this chapter is in. Choose one in Live Translation settings.",
                    ReaderToastIcon.Translate,
                )
            }

            ChapterStatus.Failed -> {
                reportedFor = id
                host.toast(state.message.ifEmpty { "Could not translate this chapter." }, ReaderToastIcon.Translate)
            }

            else -> {}
        }
    }

    // Puts the right paragraphs on screen for what is on: the original, the translation, or the two as pairs. The place in the chapter is
    // kept through the swap.
    private fun publish() {
        val body = host.current.body as? ReaderBody.Novel ?: return
        val source = originals ?: return
        val ui = host.current.translation.novel
        val translated = result ?: partial
        val shown: List<String> =
            when {
                !ui.on || ui.showsOriginal || translated == null || translated.size != source.size -> source
                ui.display == NovelDisplay.Bilingual && !ui.targetRtl -> pairs(source, translated)
                else -> translated
            }
        val showingOriginal = shown === source
        val current = body.text.paragraphs
        if (current === shown) return
        published = if (showingOriginal) null else shown
        val landing = ReaderLanding(host.ids.next(), body.text.chapterId, page = null, fraction = host.current.progress.fraction)
        host.update { state ->
            val now = state.body as? ReaderBody.Novel
            if (now == null || now.text.chapterId != body.text.chapterId) {
                state
            } else {
                state.copy(
                    body =
                        ReaderBody.Novel(
                            now.text.copy(
                                paragraphs = shown,
                                // Marks sit on the original's paragraphs: none on a translation, the stored ones again on the original.
                                marks = emptyList(),
                                landing = landing,
                            ),
                        ),
                    translation = state.translation.copy(novel = state.translation.novel.copy(showingTranslation = !showingOriginal)),
                )
            }
        }
        if (showingOriginal) restoreMarks(body.text.chapterId, source)
    }

    // The marks come from the store, not from what the chapter opened with: one made, edited or removed meanwhile is right here.
    private fun restoreMarks(
        chapterId: String,
        source: List<String>,
    ) {
        val chapter = ChapterRef(host.chapter.series, chapterId)
        host.scope.launch(host.lane) {
            val marks =
                host.services.marks
                    .observeChapter(chapter)
                    .first()
            host.update { state ->
                val now = state.body as? ReaderBody.Novel
                if (now != null && now.text.chapterId == chapterId && now.text.paragraphs === source && now.text.marks != marks) {
                    state.copy(body = ReaderBody.Novel(now.text.copy(marks = marks)))
                } else {
                    state
                }
            }
        }
    }

    private fun pairs(
        original: List<String>,
        translated: List<String>,
    ): List<String> =
        buildList {
            for (i in original.indices) {
                add(original[i])
                if (translated[i].isNotBlank() && translated[i] != original[i]) add(translated[i])
            }
        }
}
