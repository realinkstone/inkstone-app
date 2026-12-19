package moe.boundless.kmp.reader.platform

/** A window that writes down what it is told, in order. */
internal class RecordingWindowSurface : ReaderWindowSurface {
    val calls = mutableListOf<String>()

    override fun applyBars(
        hide: Boolean,
        behavior: Int,
    ) {
        calls += "bars hide=$hide behavior=$behavior"
    }

    override fun applyCutout(mode: Int?) {
        calls += "cutout $mode"
    }

    override fun applyKeepScreenOn(on: Boolean) {
        calls += "keepOn $on"
    }

    override fun applyOrientation(orientation: Int) {
        calls += "orientation $orientation"
    }

    override fun restore() {
        calls += "restore"
    }
}
