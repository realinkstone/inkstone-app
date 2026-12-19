package moe.boundless.desktop.resilience

/** Run in a fresh JVM by [RenderModeTest]: Skiko reads its render API once, so the answer needs a process that has not asked yet. */
object RenderProbe {
    @JvmStatic
    fun main(args: Array<String>) {
        val compatibility = args.firstOrNull() == "compat"
        RenderMode.apply(RenderDecision(compatibility, if (compatibility) RenderReason.Flag else RenderReason.Off))
        println("API=" + org.jetbrains.skiko.SkikoProperties.renderApi.name)
    }
}

/** Skiko's own RenderException, which its module keeps internal, made by the public constructor it has for Java. */
fun skikoRenderException(): Throwable =
    Class
        .forName("org.jetbrains.skiko.RenderException")
        .getConstructor()
        .newInstance() as Throwable
