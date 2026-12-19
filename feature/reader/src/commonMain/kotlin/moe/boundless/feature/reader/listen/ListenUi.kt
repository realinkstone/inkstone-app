package moe.boundless.feature.reader.listen

import moe.boundless.data.tts.ListenStatus

/** One voice in the hold menu of the Read Aloud button. */
public data class ListenVoice(
    val key: String,
    val name: String,
    /** High, Premium, Enhanced or Basic. */
    val tier: String,
    val narration: Boolean,
    val dialogue: Boolean,
)

/** Read Aloud as the reader shows it: whether it is offered, where it is and what went wrong. */
public data class ListenUi(
    val available: Boolean = false,
    val status: ListenStatus = ListenStatus.Idle,
    val index: Int = 0,
    val count: Int = 0,
    val error: String? = null,
    /** The paragraph being read, or -1, and the stretch of it (UTF-16 units) the voice is on. */
    val paragraph: Int = -1,
    val rangeStart: Int = 0,
    val rangeEnd: Int = 0,
    /** The auto scroll button reads aloud instead of scrolling. */
    val replacesAutoScroll: Boolean = false,
    /** The voices to switch between from the hold menu, the reader's language first. */
    val voices: List<ListenVoice> = emptyList(),
    val speed: Double = 1.0,
    /** A sleep timer is set. */
    val sleepOn: Boolean = false,
) {
    /** The voice is making or saying a sentence. */
    val active: Boolean get() = status == ListenStatus.Playing || status == ListenStatus.Buffering

    /** Nothing offered and nothing read. */
    public companion object {
        public val None: ListenUi = ListenUi()
    }
}
