package moe.boundless.kmp.ui

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Facts about the resolved dependency set that other tasks build on (design section 18, risks 1 and 12). Each is a build
 * time proof that fails on a version bump, so the next task does not find out on a device.
 */
class DependencyContractTest {
    @Serializable
    private data class Route(
        val sourceId: String,
        val mangaId: String,
    )

    @Test
    fun `the serialization plugin generates serializers under the Android Gradle plugin`() {
        val json = Json.encodeToString(Route.serializer(), Route("mangadex", "m42"))
        assertEquals("""{"sourceId":"mangadex","mangaId":"m42"}""", json)
        assertEquals(Route("mangadex", "m42"), Json.decodeFromString(Route.serializer(), json))
    }

    @Test
    fun `the tracing library still has the async sections the Android tracer is written against`() {
        val trace = Class.forName("androidx.tracing.Trace")
        val signature = listOf(String::class.java, Int::class.javaPrimitiveType)
        for (name in listOf("beginAsyncSection", "endAsyncSection")) {
            val found = trace.methods.any { it.name == name && it.parameterTypes.toList() == signature }
            assertTrue(found, "androidx.tracing.Trace.$name(String, int) is gone")
        }
    }
}
