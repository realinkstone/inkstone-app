package moe.boundless.data.tts

/**
 * What Swift supplies for the neural voices (sherpa-onnx has no Kotlin binding for Apple): files, synthesis and playback, per pack. Everything
 * is polled, so no callback has to cross the boundary: a download is started and asked about, and so is a spoken sentence.
 */
public interface NeuralVoiceDelegate {
    public fun isInstalled(pack: String): Boolean

    public fun startDownload(pack: String)

    public fun isDownloading(pack: String): Boolean

    /** 0 to 1 while a download of [pack] runs. */
    public fun downloadProgress(pack: String): Double

    /** The reason the last download of [pack] failed, or null. */
    public fun downloadError(pack: String): String?

    public fun remove(pack: String)

    /** Loads the engine of [pack] ahead of the first sentence. */
    public fun warmUp(pack: String)

    /** Starts saying [text] with speaker [speakerId] of [pack] at [speed] times and returns at once. */
    public fun speak(
        text: String,
        pack: String,
        speakerId: Int,
        voice: String,
        speed: Double,
    )

    public fun isSpeaking(): Boolean

    public fun stop()

    /**
     * Makes [text] and writes the sound as raw 32 bit floats to [path], so Kotlin can shape it. Blocks until done. Returns the sample
     * rate, or 0 when nothing was made.
     */
    public fun synthesize(
        text: String,
        pack: String,
        speakerId: Int,
        voice: String,
        speed: Double,
        path: String,
    ): Int

    /** Starts playing the raw floats in [path] and returns at once; [isPlayingFile] says when it ends. */
    public fun playFile(
        path: String,
        sampleRate: Int,
        volume: Double,
    )

    public fun isPlayingFile(): Boolean

    public fun stopFile()
}

/** Holds the Swift half once the app has handed it over. */
public class NeuralVoicePlatform {
    public var delegate: NeuralVoiceDelegate? = null
        private set

    /** Installs the Swift half. */
    public fun setDelegate(delegate: NeuralVoiceDelegate) {
        this.delegate = delegate
    }
}
