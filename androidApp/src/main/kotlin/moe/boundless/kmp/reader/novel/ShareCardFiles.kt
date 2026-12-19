package moe.boundless.kmp.reader.novel

import moe.boundless.kmp.reader.common.ReaderShare

/** What writing a card does to the share directory: the file to write and the older cards to delete first. */
internal data class CardFilePlan(
    val directory: String,
    val name: String,
    val delete: List<String>,
)

/**
 * The files of the share cards (design 11.5). A card is a PNG under `cacheDir/reader_share/` and older cards are deleted before a new
 * one is written, so the cache holds one. The names are those of `ReaderShare` from the foundation; the provider that serves them is
 * declared by the wiring task. Pure, so the sweep never touches a file it did not make.
 */
internal object ShareCardFiles {
    /** The plan for a card made at [stamp] (a clock reading in milliseconds) when [existing] names are already in the directory. */
    fun plan(
        existing: List<String>,
        stamp: Long,
    ): CardFilePlan {
        val name = ReaderShare.cardFileName(stamp)
        return CardFilePlan(ReaderShare.DIRECTORY, name, existing.filter { it != name && ReaderShare.isCard(it) })
    }

    /** The name of the provider authority for an app whose application id is [applicationId]. */
    fun authority(applicationId: String): String = ReaderShare.authority(applicationId)

    /** What the send intent carries: the type, the stream's read grant and the chooser's title. */
    fun intentSpec(): ShareIntentSpec = ShareIntentSpec(ReaderShare.MIME_TYPE, grantRead = true)
}

/** The parts of the `ACTION_SEND` intent that do not need Android to decide. */
internal data class ShareIntentSpec(
    val mimeType: String,
    val grantRead: Boolean,
)
