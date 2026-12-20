package moe.boundless.buildlogic

import org.gradle.api.artifacts.transform.CacheableTransform
import org.gradle.api.artifacts.transform.InputArtifact
import org.gradle.api.artifacts.transform.TransformAction
import org.gradle.api.artifacts.transform.TransformOutputs
import org.gradle.api.artifacts.transform.TransformParameters
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.FileSystemLocation
import org.gradle.api.provider.Property
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.Classpath
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.jar.JarEntry
import java.util.jar.JarFile
import java.util.jar.JarOutputStream
import java.util.zip.Deflater

/**
 * Takes out of the jars of the runtime class path what the packaged system ([SlimTarget]: Windows x64, a Mac on Apple silicon or
 * Linux x64) can never use, so the installer carries less:
 *
 *  - the natives of every other operating system and processor in `sqlite-jdbc`, `jna` and `quickjs-jvm`;
 *  - the icons of `material-icons-extended` that no class of the app refers to by name. The jar is 36 MB for thousands of icons, and
 *    a few dozen are drawn. An icon is a class that is reached by a name in the constant pool of the class that draws it, so what the
 *    scan of the app's classes finds is what is kept.
 *
 * Every other jar passes through untouched. The jars keep their names, and a native that stays is copied byte for byte (the transform
 * compares its SHA-256 before and after). Gradle caches the result of each jar, so a jar is repacked only when it or the app changes.
 */
@CacheableTransform
abstract class SlimJar : TransformAction<SlimJar.Parameters> {
    interface Parameters : TransformParameters {
        /** The compiled classes of the app: the icons named in them are the icons that stay. */
        @get:InputFiles
        @get:Classpath
        val appClasses: ConfigurableFileCollection

        /** The [SlimTarget] name whose natives stay. */
        @get:Input
        val target: Property<String>
    }

    @get:InputArtifact
    @get:Classpath
    abstract val inputArtifact: Provider<FileSystemLocation>

    override fun transform(outputs: TransformOutputs) {
        val jar = inputArtifact.get().asFile
        val keep = SlimRules.forJar(jar.name, SlimTarget.valueOf(parameters.target.get())) { SlimRules.referencedIcons(parameters.appClasses.files) }
        if (keep == null) {
            outputs.file(jar)
        } else {
            SlimRules.repack(jar, outputs.file(jar.name), keep)
        }
    }
}

/** The system a package is made for, with the native folders of it in each jar that carries natives. */
enum class SlimTarget(
    val sqlite: String,
    val jna: String,
    val quickJs: String,
) {
    WindowsX64("org/sqlite/native/Windows/x86_64/", "win32-x86-64", "jni/windows_x64/"),
    MacArm64("org/sqlite/native/Mac/aarch64/", "darwin-aarch64", "jni/macos_aarch64/"),
    LinuxX64("org/sqlite/native/Linux/x86_64/", "linux-x86-64", "jni/linux_x64/"),
    ;

    companion object {
        /** The target of a package built on this machine: jpackage makes packages for the system it runs on. */
        fun ofHost(osName: String): SlimTarget =
            when {
                osName.startsWith("Mac") -> MacArm64
                osName.startsWith("Linux") -> LinuxX64
                else -> WindowsX64
            }
    }
}

/** Which entries of a jar stay, and the repacking that leaves only them. Public so the verification task shares the scan. */
object SlimRules {
    private const val ICONS = "androidx/compose/material/icons/"
    private val NATIVE_SUFFIXES = listOf(".dll", ".so", ".dylib", ".jnilib", ".a")
    private val JNA_NATIVE_FOLDER = Regex("(aix|android|darwin|dragonflybsd|freebsd|linux|openbsd|sunos|win32)(-.+)?")
    private val ICON_NAME = Regex("androidx/compose/material/icons/(?:automirrored/)?(?:filled|outlined|rounded|sharp|twotone)/[A-Za-z0-9_]+")

    /** The test of an entry name that decides whether it stays in the jar called [jarName], or null for a jar left as it is. */
    fun forJar(
        jarName: String,
        target: SlimTarget,
        icons: () -> Set<String>,
    ): ((String) -> Boolean)? =
        when {
            jarName.startsWith("sqlite-jdbc-") -> {
                { name -> !name.startsWith("org/sqlite/native/") || name.startsWith(target.sqlite) }
            }

            jarName.startsWith("jna-") && !jarName.startsWith("jna-platform") -> {
                { name -> !isOtherJnaNative(name, target) }
            }

            jarName.startsWith("quickjs-jvm") -> {
                { name -> !name.startsWith("jni/") || name.startsWith(target.quickJs) }
            }

            jarName.startsWith("material-icons-extended-") -> {
                val referenced = icons()
                val keepIcon: (String) -> Boolean = { name ->
                    !name.startsWith(ICONS) || !name.endsWith(".class") || isReferenced(name, referenced)
                }
                keepIcon
            }

            else -> {
                null
            }
        }

    // JNA keeps its natives in folders named for the system and the processor (`linux-arm`, `win32-x86-64`). `com/sun/jna/win32` with no
    // processor is a package of classes, so only a native library of another folder goes.
    private fun isOtherJnaNative(
        name: String,
        target: SlimTarget,
    ): Boolean {
        if (!name.startsWith("com/sun/jna/") || NATIVE_SUFFIXES.none { name.endsWith(it) }) return false
        val folder = name.removePrefix("com/sun/jna/").substringBefore('/')
        return JNA_NATIVE_FOLDER.matches(folder) && folder != target.jna
    }

    /** A file facade is `AddKt`, and what it holds in classes of its own is `AddKt$...`. */
    fun isReferenced(
        entry: String,
        referenced: Set<String>,
    ): Boolean {
        val type = entry.removeSuffix(".class")
        return referenced.any { type == it || type.startsWith("$it\$") }
    }

    /** The icon class names (`androidx/compose/material/icons/filled/AddKt`) that class files under [roots] mention. */
    fun referencedIcons(roots: Collection<File>): Set<String> {
        val found = mutableSetOf<String>()
        for (root in roots) {
            val files = if (root.isDirectory) root.walkTopDown().filter { it.isFile } else sequenceOf(root)
            for (file in files) {
                when {
                    file.extension == "class" -> scan(file.readBytes(), found)

                    file.extension == "jar" ->
                        JarFile(file).use { jar ->
                            for (entry in jar.entries()) {
                                if (entry.name.endsWith(".class")) scan(jar.getInputStream(entry).readAllBytes(), found)
                            }
                        }
                }
            }
        }
        return found
    }

    private fun scan(
        bytes: ByteArray,
        found: MutableSet<String>,
    ) {
        val text = String(bytes, Charsets.ISO_8859_1)
        if (!text.contains(ICONS)) return
        ICON_NAME.findAll(text).forEach { found += it.value }
    }

    /** Copies [jar] to [target] without the entries [keep] refuses, at the best compression, and checks the natives that stayed. */
    fun repack(
        jar: File,
        target: File,
        keep: (String) -> Boolean,
    ) {
        val digests = mutableMapOf<String, String>()
        JarFile(jar).use { source ->
            JarOutputStream(FileOutputStream(target)).use { out ->
                out.setLevel(Deflater.BEST_COMPRESSION)
                for (entry in source.entries()) {
                    if (!keep(entry.name)) continue
                    val bytes = source.getInputStream(entry).use { it.readAllBytes() }
                    if (NATIVE_SUFFIXES.any { entry.name.endsWith(it) }) digests[entry.name] = sha256(bytes)
                    val copy = JarEntry(entry.name)
                    copy.time = entry.time
                    out.putNextEntry(copy)
                    out.write(bytes)
                    out.closeEntry()
                }
            }
        }
        // The natives that stayed are the bytes that were in the original jar.
        JarFile(target).use { slim ->
            for ((name, digest) in digests) {
                val kept = slim.getInputStream(slim.getJarEntry(name)).use { sha256(it.readAllBytes()) }
                check(kept == digest) { "$name changed while ${jar.name} was repacked" }
            }
        }
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest
            .getInstance("SHA-256")
            .digest(bytes)
            .joinToString("") { "%02x".format(it) }
}

/**
 * Fails the build when a class of the app names an icon that the slimmed class path no longer holds. The transform keeps every icon
 * the scan finds, so this is the second look, made on the class path that is packaged and not on the one that was meant.
 */
abstract class VerifyIcons : org.gradle.api.DefaultTask() {
    /** The runtime class path as it is packaged: the jars after [SlimJar]. */
    @get:InputFiles
    @get:Classpath
    abstract val classpath: ConfigurableFileCollection

    /** The compiled classes of the app. */
    @get:InputFiles
    @get:Classpath
    abstract val appClasses: ConfigurableFileCollection

    @org.gradle.api.tasks.TaskAction
    fun verify() {
        val referenced = SlimRules.referencedIcons(appClasses.files)
        val present = mutableSetOf<String>()
        for (jar in classpath.files.filter { it.extension == "jar" }) {
            JarFile(jar).use { file ->
                for (entry in file.entries()) {
                    if (entry.name.startsWith("androidx/compose/material/icons/") && entry.name.endsWith(".class")) {
                        present += entry.name.removeSuffix(".class")
                    }
                }
            }
        }
        val missing = referenced.filter { it !in present }
        check(missing.isEmpty()) { "icon classes the app names are missing from the slimmed jars: ${missing.take(10)}" }
        logger.lifecycle("All ${referenced.size} icon classes the app names are in the slimmed class path.")
    }
}
