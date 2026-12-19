package moe.boundless.data.sources.integration

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import moe.boundless.core.model.SettingsField
import moe.boundless.core.model.SourceSearchQuery
import moe.boundless.data.sources.SecretKeys
import moe.boundless.data.sources.runtime.SourceClient
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * `App.getSourceSetting` and `App.createSourceStateManager` of `js_extension_engine_test.dart` on the real stores: the
 * settings the reader types go through the installer into SQLite and the secret store, and a source's state goes to the
 * secret store, so what the Dart tests proved with a mock preferences file is proven across a real engine reload.
 */
class SourceStateAndSettingsTest {
    private val serverSchema =
        buildJsonArray {
            add(
                buildJsonObject {
                    put("type", "text")
                    put("key", "serverUrl")
                    put("label", "Server")
                },
            )
        }

    private suspend fun IntegrationEnv.installState(id: String): SourceClient {
        install(PublishedSource(id = id, code = DartSources.state, name = "State Source"))
        return client(id)
    }

    private suspend fun SourceClient.store(value: String) {
        search(SourceSearchQuery(title = "store", metadata = value)).ok()
    }

    private suspend fun SourceClient.retrieved(): JsonElement {
        val metadata = search(SourceSearchQuery(title = "retrieve")).ok().metadata
        return Json.parseToJsonElement(assertNotNull(metadata)).jsonObject.getValue("session")
    }

    @Test
    fun `a settings value the reader typed is read back by the source after the reload`() =
        integrationTest { env ->
            env.install(PublishedSource(id = "settings-source", code = DartSources.settings, settingsSchema = serverSchema))
            env.installer.setSetting("settings-source", "serverUrl", "https://my-komga.example").ok()

            val metadata =
                env
                    .client("settings-source")
                    .search(SourceSearchQuery())
                    .ok()
                    .metadata

            assertEquals("""{"serverUrl":"https://my-komga.example"}""", metadata)
        }

    @Test
    fun `a setting never set reads as null`() =
        integrationTest { env ->
            env.install(PublishedSource(id = "settings-source", code = DartSources.settings, settingsSchema = serverSchema))

            val metadata =
                env
                    .client("settings-source")
                    .search(SourceSearchQuery())
                    .ok()
                    .metadata

            assertEquals("""{"serverUrl":null}""", metadata)
        }

    @Test
    fun `the schema a source declares reaches the reader as typed fields`() =
        integrationTest { env ->
            val installed = env.install(PublishedSource(id = "settings-source", code = DartSources.settings, settingsSchema = serverSchema))

            assertEquals(listOf(SettingsField.Text("serverUrl", "Server")), installed.settingsSchema)
        }

    @Test
    fun `state a source never stored retrieves as undefined`() =
        integrationTest { env ->
            val client = env.installState("state-test-source")

            assertEquals(JsonNull, client.retrieved())
        }

    @Test
    fun `a value stored on one call is retrievable on a later call`() =
        integrationTest { env ->
            val client = env.installState("state-test-source-2")

            client.store("""{"token":"abc123","expiresAt":999}""")

            assertEquals(
                buildJsonObject {
                    put("token", "abc123")
                    put("expiresAt", 999)
                },
                client.retrieved(),
            )
        }

    @Test
    fun `state persists across a fresh engine load for the same source`() =
        integrationTest { env ->
            val first = env.installState("state-test-source-3")
            first.store("\"a-real-session-token\"")
            env.runtime.invalidate("state-test-source-3")

            val second = env.client("state-test-source-3")

            assertEquals(2, env.runtimes.runtimes.size)
            assertEquals(JsonPrimitive("a-real-session-token"), second.retrieved())
        }

    @Test
    fun `state for different sources never leaks into each other`() =
        integrationTest { env ->
            val a = env.installState("state-test-source-4a")
            val b = env.installState("state-test-source-4b")

            a.store("\"a\"")
            b.store("\"b\"")

            assertEquals(JsonPrimitive("a"), a.retrieved())
            assertEquals(JsonPrimitive("b"), b.retrieved())
        }

    @Test
    fun `state lives in the secret store as one object per source`() =
        integrationTest { env ->
            val client = env.installState("state-test-source-5")

            client.store("\"kept\"")

            assertEquals("""{"session":"kept"}""", env.secrets.get(SecretKeys.state("state-test-source-5")).ok())
            assertNull(env.secrets.get(SecretKeys.state("state-test-source-4a")).ok())
        }

    @Test
    fun `a state value over the cap is refused and the source sees a rejection`() =
        integrationTest { env ->
            val client = env.installState("state-test-source-6")
            client.store("\"small\"")

            val tooLarge = "\"" + "x".repeat(70 * 1024) + "\""
            val error = client.search(SourceSearchQuery(title = "store", metadata = tooLarge)).error()

            assertEquals("State Source failed: A source can keep at most 64 KB of state.", error.message)
            assertEquals(JsonPrimitive("small"), client.retrieved())
        }
}
