import moe.boundless.buildlogic.GenerateJsBundlesTask
import moe.boundless.buildlogic.JsBundleSpec
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

/**
 * Ships JavaScript files inside a Kotlin module: each one becomes a generated Kotlin object in commonMain, so every
 * platform gets the same text with no resource wiring. Declare them in the module build file:
 *
 *     jsBundles {
 *         packageName.set("moe.boundless.core.js.bundles")
 *         bundle("Cheerio", "bundles/cheerio.slim.js")
 *     }
 */
plugins {
    id("org.jetbrains.kotlin.multiplatform")
}

abstract class JsBundlesExtension
    @Inject
    constructor(
        private val objects: ObjectFactory,
        private val layout: ProjectLayout,
    ) {
        abstract val packageName: Property<String>
        abstract val bundles: ListProperty<JsBundleSpec>

        /** Adds the file at [path], relative to the module, as `<objectName>Bundle`. */
        fun bundle(
            objectName: String,
            path: String,
        ) {
            val spec = objects.newInstance(JsBundleSpec::class.java)
            spec.objectName.set(objectName)
            spec.file.set(layout.projectDirectory.file(path))
            bundles.add(spec)
        }
    }

val jsBundles = extensions.create<JsBundlesExtension>("jsBundles")

val generateJsBundles =
    tasks.register<GenerateJsBundlesTask>("generateJsBundles") {
        group = "build"
        description = "Generates Kotlin sources that embed the declared JavaScript files."
        packageName.set(jsBundles.packageName)
        bundles.set(jsBundles.bundles)
        outputDirectory.set(layout.buildDirectory.dir("generated/jsBundles/commonMain/kotlin"))
    }

extensions.configure<KotlinMultiplatformExtension> {
    sourceSets.named("commonMain") {
        kotlin.srcDir(generateJsBundles.flatMap { it.outputDirectory })
    }
}
