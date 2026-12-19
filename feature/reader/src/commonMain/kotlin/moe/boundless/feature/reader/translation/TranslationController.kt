package moe.boundless.feature.reader.translation

import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import moe.boundless.core.common.runDetached
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.reader.ComicReadingMode
import moe.boundless.data.translation.PageEntry
import moe.boundless.data.translation.PageStatus
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderToastIcon
import moe.boundless.feature.reader.rules.ReaderKind
import moe.boundless.feature.reader.session.ReaderController
import moe.boundless.feature.reader.session.ReaderHost
import moe.boundless.feature.reader.session.ReaderSession

/**
 * Which pages of the open chapter are shown translated, and the one place a problem reaches the reader (the Flutter
 * `PageTranslationController`). A page is translated when it was asked for from its Page Actions, or for every page while the chapter is
 * on. The renderers ask the page service themselves, because each holds the pictures; this part decides what they ask for, hears what went
 * wrong, offers the language packs that are missing and downloads them, and with the chapter on translates the next pages ahead.
 */
internal class TranslationController(
    private val host: ReaderHost,
) : ReaderController {
    private val owner = "reader-ahead"
    private val reported = HashSet<String>()
    private val ahead = HashSet<String>()
    private var lastCell = -1
    private var watcher: Job? = null

    private val translation get() = host.services.translation
    private val packs = PackPrompts(host)

    override suspend fun handle(event: ReaderEvent): Boolean {
        if (translation == null) return false
        return when (event) {
            is ReaderEvent.TranslatePage -> {
                answered { translatePage(event.chapterId, event.page) }
            }

            is ReaderEvent.StopTranslatingPage -> {
                answered { stopPage(event.chapterId, event.page) }
            }

            is ReaderEvent.ToggleOriginal -> {
                answered { toggleOriginal(event.chapterId, event.page) }
            }

            is ReaderEvent.SetChapterTranslation -> {
                answered { setChapter(event.on) }
            }

            is ReaderEvent.TranslationProblem -> {
                answered { problem(event) }
            }

            is ReaderEvent.TranslationNotice -> {
                answered { notice(event.url, event.message) }
            }

            is ReaderEvent.AnswerPackPrompt -> {
                answered { answer(event.download) }
            }

            ReaderEvent.OpenTranslationMenu -> {
                answered { openMenu() }
            }

            is ReaderEvent.SetTranslationTarget -> {
                answered { setTarget(event.code) }
            }

            ReaderEvent.TranslateChapterNow -> {
                answered { translateNow() }
            }

            is ReaderEvent.ComicViewport -> {
                if (event.cell != lastCell) {
                    lastCell = event.cell
                    translateAhead(event.chapterId, event.page)
                }
                false
            }

            else -> {
                false
            }
        }
    }

    override suspend fun onOpened(session: ReaderSession) {
        val t = translation ?: return
        val series = host.current.title?.series
        val comic = host.current.kind == ReaderKind.Comic
        reported.clear()
        lastCell = -1
        val target = t.preferences.current().resolvedTarget(t.catalog, t.device)
        host.update {
            it.copy(
                translation =
                    it.translation.copy(
                        available = t.platform.supported && comic,
                        seriesKey = series?.let { s -> "${s.sourceId}:${s.mangaId}" }.orEmpty(),
                        target = target,
                        targetLabel = t.catalog.label(target),
                    ),
            )
        }
        watcher?.cancel()
        watcher = host.scope.launch(host.lane) { t.pages.entries.collect { refreshProgress(it) } }
    }

    override suspend fun onClosing() {
        stopWatching()
        releaseAhead()
    }

    override suspend fun onDestroyed() {
        stopWatching()
        releaseAhead()
    }

    private fun stopWatching() {
        watcher?.cancel()
        watcher = null
    }

    // Counts the pages that want a translation and where each stands, and publishes it only when the numbers change.
    private fun refreshProgress(entries: Map<String, PageEntry>? = translation?.pages?.entries?.value) {
        val known = entries ?: return
        val ui = host.current.translation
        val body = host.current.body as? ReaderBody.Comic
        var total = 0
        var done = 0
        var active = 0
        var failed = 0
        if (body != null && ui.available) {
            for (chapter in body.book.chapters) {
                for (ref in chapter.pages) {
                    if (!ui.wants(ref.url)) continue
                    total += 1
                    val entry = known[ref.url]
                    when (entry?.status) {
                        PageStatus.Done -> done += 1

                        PageStatus.Queued, PageStatus.Working -> active += 1

                        // A page already in the language asked for needs nothing, so it is as done as a translated one.
                        PageStatus.Failed -> if (entry.error?.code == SAME_LANGUAGE) done += 1 else failed += 1

                        else -> Unit
                    }
                }
            }
        }
        val next = TranslationProgress(total, done, active, failed)
        if (ui.progress != next) edit { it.copy(progress = next) }
    }

    private inline fun answered(work: () -> Unit): Boolean {
        work()
        return true
    }

    private fun edit(change: (TranslationUi) -> TranslationUi) {
        host.update { it.copy(translation = change(it.translation)) }
    }

    private fun urlOf(
        chapterId: String,
        page: Int,
    ): String? {
        val body = host.current.body as? ReaderBody.Comic ?: return null
        return body.book.chapters
            .firstOrNull { it.chapterId == chapterId }
            ?.pages
            ?.getOrNull(page)
            ?.url
    }

    private fun translatePage(
        chapterId: String,
        page: Int,
    ) {
        val url = urlOf(chapterId, page) ?: return
        reported.remove(url)
        edit { it.copy(pages = it.pages + url, original = it.original - url, packsDeclined = false) }
        refreshProgress()
    }

    private fun stopPage(
        chapterId: String,
        page: Int,
    ) {
        val url = urlOf(chapterId, page) ?: return
        edit { it.copy(pages = it.pages - url, original = it.original - url) }
        refreshProgress()
    }

    private fun toggleOriginal(
        chapterId: String,
        page: Int,
    ) {
        val url = urlOf(chapterId, page) ?: return
        edit { it.copy(original = if (url in it.original) it.original - url else it.original + url) }
    }

    private fun setChapter(on: Boolean) {
        if (host.current.translation.chapterOn == on) return
        reported.clear()
        if (!on) releaseAhead()
        // Turning it off puts every page back to the original.
        edit {
            it.copy(
                chapterOn = on,
                original = if (on) it.original else emptySet(),
                packsDeclined = if (on) false else it.packsDeclined,
            )
        }
        refreshProgress()
        if (on) {
            val body = host.current.body as? ReaderBody.Comic
            val chapter = body?.book?.chapters?.firstOrNull()
            if (chapter != null) {
                translateAhead(
                    chapter.chapterId,
                    host.current.progress.page
                        .coerceAtLeast(0),
                )
            }
        }
    }

    private fun problem(event: ReaderEvent.TranslationProblem) {
        val ui = host.current.translation
        if (event.code == "model_missing" && ui.packsDeclined) return
        // A page asked for by hand says what went wrong with it. A chapter run says each kind of problem once, not once per page.
        val claimed = if (ui.isManual(event.url)) reported.add(event.url) else reported.add("chapter:${event.code}")
        if (!claimed) return
        when (event.code) {
            "model_missing" -> {
                packs.offer(event.languages, if (ui.isManual(event.url)) "page" else "chapter")
            }

            "needs_wifi" -> {
                host.toast(
                    "Connect to Wi-Fi to download the language pack, or allow mobile data in Settings > Live Translation.",
                    ReaderToastIcon.Translate,
                )
            }

            else -> {
                host.toast(event.message, ReaderToastIcon.Translate)
            }
        }
    }

    private fun notice(
        url: String,
        message: String,
    ) {
        if (host.current.translation.isManual(url) && reported.add(url)) host.toast(message, ReaderToastIcon.Translate)
    }

    private fun answer(download: Boolean) {
        val prompt = host.current.translation.prompt as? TranslationPrompt.Download ?: return
        if (!download) {
            packs.decline()
            return
        }
        host.scope.launch(host.lane) {
            packs.download(prompt)
            reported.clear()
        }
    }

    // With the chapter on, the next two pages are translated before the reader reaches them.
    private fun translateAhead(
        chapterId: String,
        page: Int,
    ) {
        val ui = host.current.translation
        if (!ui.chapterOn || !ui.available) return
        val body = host.current.body as? ReaderBody.Comic ?: return
        val pages =
            body.book.chapters
                .firstOrNull { it.chapterId == chapterId }
                ?.pages ?: return
        queue(pages.subList((page + 1).coerceAtMost(pages.size), (page + 1 + AHEAD).coerceAtMost(pages.size)))
    }

    // Asks the page service for [refs] in order, once each, and lets go of them when they are answered.
    private fun queue(refs: List<ImageRef>) {
        val t = translation ?: return
        val ui = host.current.translation
        val rtl = host.current.comicSettings.readingMode == ComicReadingMode.PagedRtl
        for (ref in refs) {
            if (!ahead.add(ref.url)) continue
            // On the lane, as the set is: the answer removes the url from it.
            host.scope.launch(host.lane) {
                try {
                    t.pages.request(ref, owner, seriesKey = ui.seriesKey.ifEmpty { null }, rtl = rtl, urgent = false)
                } finally {
                    t.pages.release(ref.url, owner)
                    ahead.remove(ref.url)
                }
            }
        }
    }

    // The quick menu: every language the translator offers, the ones the reader is likely to want first, with the packs on the device marked.
    private fun openMenu() {
        val t = translation ?: return
        host.scope.launch(host.lane) {
            val installed = t.translator.downloadedLanguages() + ENGLISH
            val target = host.current.translation.target
            val device = t.catalog.normalize(t.device.tag())
            val first = listOf(target, device, ENGLISH).distinct()
            val ordered =
                t.catalog.offered.sortedWith(
                    compareBy({
                        first.indexOf(it.code).let { i ->
                            if (i <
                                0
                            ) {
                                first.size
                            } else {
                                i
                            }
                        }
                    }, { if (it.code in installed) 0 else 1 }, { it.label }),
                )
            val languages = ordered.map { TranslationLanguageUi(it.code, it.label, it.code in installed) }
            edit { it.copy(languages = languages) }
        }
    }

    // Pages translate into the chosen language from now on, and each one that wanted a translation asks again.
    private fun setTarget(code: String) {
        val t = translation ?: return
        val language = t.catalog.languageFor(code) ?: return
        if (host.current.translation.target == code) return
        host.scope.launch(host.lane) {
            runDetached(onFailure = { host.message(TARGET_FAILED, isError = true) }) {
                t.preferences.update { it.copy(target = code) }
            }
            t.pages.forgetAll()
            reported.clear()
            edit {
                it.copy(
                    target = code,
                    targetLabel = language.label,
                    retry = it.retry + 1,
                    packsDeclined = false,
                )
            }
            refreshProgress()
            val now = host.current.translation.hasAny
            // The name without its own-script spelling in brackets, which is for the picker, not a sentence.
            val name = language.label.substringBefore(" (")
            host.toast(if (now) "Translating into $name" else "Pages will translate into $name", ReaderToastIcon.Translate)
        }
    }

    // The whole chapter now, from the page on screen onward and then the pages before it, instead of only the pages near the reader.
    private fun translateNow() {
        val ui = host.current.translation
        if (!ui.available) return
        if (!ui.chapterOn) setChapter(true)
        val body = host.current.body as? ReaderBody.Comic ?: return
        val pages =
            body.book.chapters
                .firstOrNull()
                ?.pages ?: return
        val from =
            host.current.progress.page
                .coerceIn(0, (pages.size - 1).coerceAtLeast(0))
        queue(pages.subList(from, pages.size) + pages.subList(0, from))
    }

    private fun releaseAhead() {
        val t = translation ?: return
        val urls = ahead.toList()
        ahead.clear()
        host.scope.launch(host.lane) { for (url in urls) t.pages.release(url, owner) }
    }

    private companion object {
        const val AHEAD = 2
        const val ENGLISH = "en"
        const val SAME_LANGUAGE = "same_language"
        const val TARGET_FAILED = "Could not save the language."
    }
}
