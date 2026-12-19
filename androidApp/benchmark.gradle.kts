import org.gradle.api.NamedDomainObjectContainer

// The build types the :benchmark module measures (ADR 0008, design section 15). Applied from build.gradle.kts, after the
// application plugin and the release type exist, so `initWith(release)` copies the real R8 rules and not an empty type.
//
// `benchmark` is what is measured: the release build with the same R8 rules, signed with the debug key so a device takes it
// without the upload key, and not debuggable, because a debuggable app does not run like the one users get. A build that is
// not debuggable can be measured only when it is profileable, which the manifest overlay in src/benchmark adds.
//
// `nonMinifiedRelease` is where the baseline profile is collected. R8 renames classes and the profile has to name the
// original ones, which R8 then renames itself, so the build is the same without shrinking and obfuscation.
//
// A script applied with apply(from = ...) is compiled without the Android types, which only the build script sees, and an
// API jar on this script's own classpath would be a second copy that the plugin's extension is not an instance of. So the
// extension is configured by name, and a property is written as the Groovy name of its getter: isDebuggable is `debuggable`.
@Suppress("UNCHECKED_CAST")
project.withGroovyBuilder {
    "android" {
        val debugKey = (getProperty("signingConfigs") as NamedDomainObjectContainer<Any>).getByName("debug")
        "buildTypes" {
            val release = "getByName"("release")
            "create"("benchmark") {
                "initWith"(release)
                setProperty("debuggable", false)
                setProperty("signingConfig", debugKey)
                (getProperty("matchingFallbacks") as MutableList<String>).add("release")
            }
            val benchmark = "getByName"("benchmark")
            "create"("nonMinifiedRelease") {
                "initWith"(benchmark)
                setProperty("minifyEnabled", false)
                setProperty("shrinkResources", false)
            }
        }
        // One overlay makes both profileable and gives both the loopback network config. A build type's own source set is src/<name>, so the
        // second one points at the manifest and the resources.
        val sourceSets = getProperty("sourceSets") as NamedDomainObjectContainer<Any>
        sourceSets.maybeCreate("nonMinifiedRelease").withGroovyBuilder {
            "manifest" { "srcFile"("src/benchmark/AndroidManifest.xml") }
            "res" { "srcDir"("src/benchmark/res") }
        }
    }
}
