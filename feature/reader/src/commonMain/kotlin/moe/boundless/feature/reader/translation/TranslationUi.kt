package moe.boundless.feature.reader.translation

import moe.boundless.core.model.translation.NovelDisplay
import moe.boundless.data.translation.ChapterStatus

/** What the renderer is asked to show for Live Translation: which pages want a translation and which show their original. */
public data class TranslationUi(
    /** Whether the open reader can translate: a comic, on a device that has the translator. The button and the page actions show. */
    val available: Boolean = false,
    /** Every page of the chapter is translated. */
    val chapterOn: Boolean = false,
    /** The addresses of the pages asked for by hand, which jump the queue. */
    val pages: Set<String> = emptySet(),
    /** The addresses of the pages that show the original picture for now. */
    val original: Set<String> = emptySet(),
    /** Counts the times every page asks again: language packs arrived, or the target changed. */
    val retry: Int = 0,
    /** The title as the source id and title id joined with a colon, which the page language hints are kept under. */
    val seriesKey: String = "",
    /** The question or the progress of a language pack download, or null. */
    val prompt: TranslationPrompt? = null,
    /** The reader said no to downloading a language pack: nothing asks again until translation is asked for by hand. */
    val packsDeclined: Boolean = false,
    /** The open novel's translation. */
    val novel: NovelTranslationUi = NovelTranslationUi(),
    /** The language pages are translated into, as its code and its name; empty before the reader opened. */
    val target: String = "",
    val targetLabel: String = "",
    /** The languages of the quick menu, in the order it shows them, filled when the menu opens. */
    val languages: List<TranslationLanguageUi> = emptyList(),
    /** How far the translation of the pages that want one has come. */
    val progress: TranslationProgress = TranslationProgress(),
) {
    /** Whether the page at [url] is translated: the chapter is on, or the page was asked for. */
    public fun wants(url: String): Boolean = chapterOn || url in pages

    /** Whether the page at [url] was asked for by hand. */
    public fun isManual(url: String): Boolean = url in pages

    /** Whether the page at [url] shows its original. */
    public fun showsOriginal(url: String): Boolean = url in original

    /** Whether any page is translated. */
    public val hasAny: Boolean get() = chapterOn || pages.isNotEmpty()

    /** The state of a reader that translates nothing. */
    public companion object {
        /** Nothing translated and the feature not offered. */
        public val None: TranslationUi = TranslationUi()
    }
}

/** One language of the quick translation menu: whether its pack is on the device decides if choosing it downloads something. */
public data class TranslationLanguageUi(
    val code: String,
    val label: String,
    val installed: Boolean,
)

/**
 * How far the translation of the open chapter has come, counted over the pages that want one: the whole chapter while it is on, else
 * the pages asked for by hand. The chrome button draws a ring from it and the quick menu says it in words.
 */
public data class TranslationProgress(
    /** The pages that want a translation. */
    val total: Int = 0,
    /** The ones translated. */
    val done: Int = 0,
    /** The ones waiting or being worked on. */
    val active: Int = 0,
    /** The ones that could not be translated. */
    val failed: Int = 0,
) {
    /** Work is going on. */
    val running: Boolean get() = active > 0

    /** The share of the pages translated, 0 to 1. */
    val fraction: Double get() = if (total <= 0) 0.0 else (done.toDouble() / total).coerceIn(0.0, 1.0)

    /** Every page that wants a translation has its answer and nothing is waiting. */
    val finished: Boolean get() = total > 0 && active == 0 && done + failed >= total
}

/** What the open novel's translation is doing, for the chrome button, the status line and the translation sheet. */
public data class NovelTranslationUi(
    /** Translation is on: the chapter on screen and the ones opened from now on are translated. */
    val on: Boolean = false,
    /** The chapter on screen shows its original for now. */
    val showsOriginal: Boolean = false,
    /** The paragraphs on screen are a translation (or pairs with one), so the marks made on the original are not drawn on them. */
    val showingTranslation: Boolean = false,
    /** What the chapter on screen is doing, or null before it started. */
    val status: ChapterStatus? = null,
    /** How far along the translation of the chapter on screen is, 0 to 1. */
    val fraction: Double = 0.0,
    val source: String = "",
    val target: String = "",
    /** Why the chapter could not be translated, in plain English. */
    val message: String = "",
    /** The translation is finished and on hand, so the original can be peeked at. */
    val ready: Boolean = false,
    /** This title opens translated every time. */
    val autoTranslated: Boolean = false,
    val display: NovelDisplay = NovelDisplay.Translated,
    /** The target reads right to left, so a translation is always shown alone. */
    val targetRtl: Boolean = false,
    /** The names of the two languages, for the status line. */
    val sourceLabel: String = "",
    val targetLabel: String = "",
) {
    /** The same ring and pill numbers a comic gives, in percent: the chapter is the one thing being translated. */
    public val progress: TranslationProgress
        get() {
            val working = on && (status == ChapterStatus.Queued || status == ChapterStatus.Detecting || status == ChapterStatus.Working)
            val failed =
                on && (status == ChapterStatus.Failed || status == ChapterStatus.UnknownLanguage || status == ChapterStatus.NeedsPacks)
            if (!on || (!working && status != ChapterStatus.Ready && !failed)) return TranslationProgress()
            return TranslationProgress(
                total = PERCENT,
                done = if (status == ChapterStatus.Ready) PERCENT else (fraction * PERCENT).toInt(),
                active = if (working) 1 else 0,
                failed = if (failed) 1 else 0,
            )
        }

    /** What the translation sheet says about the chapter on screen (the Flutter `_status`). */
    public fun statusLine(): String =
        when (status) {
            null -> "Waiting for the chapter"
            ChapterStatus.Queued -> "Waiting to start"
            ChapterStatus.Detecting -> "Working out the language"
            ChapterStatus.Working -> "Translating into $targetLabel, ${(fraction * PERCENT).toInt()}%"
            ChapterStatus.Ready -> if (showsOriginal) "Showing the original" else "Translated from $sourceLabel into $targetLabel"
            ChapterStatus.SameLanguage -> "Already in $targetLabel, nothing to translate"
            ChapterStatus.NeedsPacks -> "Language packs are needed"
            ChapterStatus.UnknownLanguage -> "Could not tell what language this is"
            ChapterStatus.Failed -> message.ifEmpty { "Could not translate" }
        }

    private companion object {
        const val PERCENT = 100
    }
}

/** A language pack question or its progress, over the pages. */
public sealed interface TranslationPrompt {
    /** "Download language packs?": [names] are the packs the translation needs, [noun] is what is being translated. */
    public data class Download(
        val languages: List<String>,
        val names: List<String>,
        val noun: String,
    ) : TranslationPrompt

    /** The packs are on their way; [text] says which one. */
    public data class Downloading(
        val text: String,
    ) : TranslationPrompt
}
