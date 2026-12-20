package app.web.inkstone

import app.web.inkstone.desktop.video.VideoSmoke
import kotlin.system.exitProcess

/** Inkstone's entry point on the desktop. The app itself starts in the engine's desktop package. */
fun main(args: Array<String>) {
    // The video check runs before anything else starts: no window, no data folder.
    if (args.firstOrNull() == VideoSmoke.FLAG) exitProcess(VideoSmoke.run(args.drop(1)))
    moe.boundless.desktop.main(args)
}
