package moe.boundless.data.tts

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import platform.Foundation.NSData
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSUUID
import platform.Foundation.create
import platform.Foundation.dataWithContentsOfFile
import platform.Foundation.writeToFile
import platform.posix.memcpy

/** Raw 32 bit float files, the way sound crosses to and from Swift. */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
internal object PcmFiles {
    fun tempPath(): String = NSTemporaryDirectory() + "pcm-" + NSUUID().UUIDString + ".f32"

    fun read(path: String): FloatArray {
        val data = NSData.dataWithContentsOfFile(path) ?: return FloatArray(0)
        val count = data.length.toInt() / 4
        val out = FloatArray(count)
        if (count > 0) out.usePinned { memcpy(it.addressOf(0), data.bytes, data.length) }
        return out
    }

    fun write(
        samples: FloatArray,
        path: String,
    ) {
        if (samples.isEmpty()) return
        samples.usePinned { pinned ->
            NSData.create(bytes = pinned.addressOf(0), length = (samples.size * 4).convert()).writeToFile(path, atomically = true)
        }
    }
}
