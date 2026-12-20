package moe.boundless.data.sources.manifest

import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SettingsField
import moe.boundless.core.model.SettingsOption
import moe.boundless.core.model.SourceContentRating
import moe.boundless.core.model.SourceListing
import moe.boundless.core.model.SourceMedium
import moe.boundless.data.sources.SourceLimits
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class RepoManifestParserTest {
    private fun parse(json: String): List<SourceListing> =
        assertIs<Outcome.Success<List<SourceListing>>>(RepoManifestParser.parse(json)).value

    private fun manifest(vararg sources: String) = """{"sources": [${sources.joinToString(",")}]}"""

    private fun source(
        id: String,
        medium: String? = null,
    ) = """{"id": "$id", "name": "$id", "version": "1.0.0"${medium?.let { ""","medium": "$it"""" }.orEmpty()}}"""

    @Test
    fun `keeps comics and novel and both and listings with no medium`() {
        val listings =
            parse(
                manifest(
                    source("a", "comics"),
                    source("b", "novel"),
                    source("c", "both"),
                    source("d"),
                ),
            )

        assertEquals(listOf("a", "b", "c", "d"), listings.map { it.id })
        assertEquals(
            listOf(SourceMedium.Comics, SourceMedium.Novel, SourceMedium.Both, SourceMedium.Comics),
            listings.map { it.medium },
        )
    }

    @Test
    fun `reads anime as video and skips any medium the app cannot open`() {
        val listings =
            parse(
                manifest(
                    source("manga", "comics"),
                    """{"id": "anizone", "medium": "anime", "capabilities": ["browse", "videos"]}""",
                    source("audio", "audio"),
                ),
            )

        assertEquals(listOf("manga", "anizone"), listings.map { it.id })
        assertEquals(SourceMedium.Video, listings.last().medium)
    }

    @Test
    fun `leaves out a source kept for another app and reads other tags as nothing`() {
        val listings =
            parse(
                manifest(
                    """{"id": "explicit", "medium": "comics", "tags": ["hentai", "sumizuri-exclusive"]}""",
                    """{"id": "shouty", "medium": "comics", "tags": [" Sumizuri-Exclusive "]}""",
                    """{"id": "ours", "medium": "comics", "tags": ["boundless-exclusive", "hentai"]}""",
                    source("plain", "comics"),
                ),
            )

        assertEquals(listOf("ours", "plain"), listings.map { it.id })
    }

    @Test
    fun `a manifest with no sources list is empty`() {
        assertEquals(emptyList(), parse("{}"))
        assertEquals(emptyList(), parse("""{"sources": "nope"}"""))
    }

    @Test
    fun `text that is not a JSON object is a parse failure`() {
        val failure = assertIs<Outcome.Failure>(RepoManifestParser.parse("<html>"))

        assertEquals(AppError.Parse("That repo's manifest is not valid JSON."), failure.error)
        assertIs<Outcome.Failure>(RepoManifestParser.parse("[1, 2]"))
    }

    @Test
    fun `one malformed entry does not take the others down`() {
        val listings = parse(manifest(source("good"), """{"name": "no id"}""", """"not an object"""", source("also-good")))

        assertEquals(listOf("good", "also-good"), listings.map { it.id })
    }

    @Test
    fun `fills the documented defaults`() {
        val listing = parse(manifest("""{"id": "bare"}""")).single()

        assertEquals("bare", listing.name)
        assertEquals("0.0.0", listing.version)
        assertEquals(SourceContentRating.Safe, listing.contentRating)
        assertEquals(emptyList(), listing.capabilities)
        assertEquals(emptyList(), listing.settingsSchema)
    }

    @Test
    fun `maps the content rating wording of the protocol`() {
        val ratings =
            parse(
                manifest(
                    """{"id": "a", "contentRating": "mature"}""",
                    """{"id": "b", "contentRating": "adult"}""",
                    """{"id": "c", "contentRating": "whatever"}""",
                ),
            ).map { it.contentRating }

        assertEquals(
            listOf(SourceContentRating.Mature, SourceContentRating.Restricted, SourceContentRating.Safe),
            ratings,
        )
    }

    @Test
    fun `reads every settings field type`() {
        val schema =
            parse(
                manifest(
                    """
                    {"id": "komga", "settingsSchema": [
                      {"type": "text", "key": "url", "label": "Server URL", "placeholder": "https://"},
                      {"type": "section", "label": "Account"},
                      {"type": "text", "key": "pass", "label": "Password", "secure": true},
                      {"type": "toggle", "key": "nsfw", "label": "Adult", "default": true},
                      {"type": "select", "key": "lang", "label": "Language", "default": 2,
                       "options": [{"value": "en", "label": "English"}, {"value": 2}]},
                      {"type": "multiSelect", "key": "tags", "label": "Tags", "default": ["a", 1],
                       "options": [{"value": "a"}]},
                      {"type": "unknown-kind", "key": "fallback", "label": "Fallback"}
                    ]}
                    """.trimIndent(),
                ),
            ).single().settingsSchema

        assertEquals(
            listOf(
                SettingsField.Text("url", "Server URL", placeholder = "https://"),
                SettingsField.Section("Account"),
                SettingsField.Text("pass", "Password", secure = true),
                SettingsField.Toggle("nsfw", "Adult", default = true),
                SettingsField.Select(
                    "lang",
                    "Language",
                    options = listOf(SettingsOption("en", "English"), SettingsOption("2", "2")),
                    default = "2",
                ),
                SettingsField.MultiSelect(
                    "tags",
                    "Tags",
                    options = listOf(SettingsOption("a", "a")),
                    default = listOf("a", "1"),
                ),
                SettingsField.Text("fallback", "Fallback"),
            ),
            schema,
        )
    }

    @Test
    fun `a value field with no key is dropped and a section needs none`() {
        val schema =
            parse(
                manifest(
                    """{"id": "x", "settingsSchema": [{"type": "text", "label": "No key"}, {"type": "section", "label": "S"}]}""",
                ),
            ).single().settingsSchema

        assertEquals(listOf<SettingsField>(SettingsField.Section("S")), schema)
    }

    @Test
    fun `a toggle default that is not a boolean is ignored`() {
        val field =
            parse(manifest("""{"id": "x", "settingsSchema": [{"type": "toggle", "key": "k", "label": "L", "default": "yes"}]}"""))
                .single()
                .settingsSchema
                .single()

        assertEquals(SettingsField.Toggle("k", "L", default = null), field)
    }

    @Test
    fun `no more listings than the cap are read`() {
        val many = (1..SourceLimits.MAX_LISTINGS + 50).map { source("s$it") }

        val listings = parse(manifest(*many.toTypedArray()))

        assertEquals(SourceLimits.MAX_LISTINGS, listings.size)
        assertEquals("s1", listings.first().id)
    }

    @Test
    fun `the lists of one listing are cut at their caps`() {
        val hosts = (1..SourceLimits.MAX_LISTING_HOSTS + 10).joinToString(",") { "\"h$it.example\"" }
        val capabilities = (1..SourceLimits.MAX_LISTING_CAPABILITIES + 10).joinToString(",") { "\"c$it\"" }
        val fields = (1..SourceLimits.MAX_LISTING_FIELDS + 10).joinToString(",") { """{"type":"text","key":"k$it","label":"L"}""" }
        val options = (1..SourceLimits.MAX_FIELD_OPTIONS + 10).joinToString(",") { """{"value":"v$it"}""" }
        val select = """{"type":"select","key":"s","label":"S","options":[$options]}"""

        val listing =
            parse(
                manifest(
                    """{"id":"a","hosts":[$hosts],"capabilities":[$capabilities],"settingsSchema":[$select,$fields]}""",
                ),
            ).single()

        assertEquals(SourceLimits.MAX_LISTING_HOSTS, listing.hosts.size)
        assertEquals(SourceLimits.MAX_LISTING_CAPABILITIES, listing.capabilities.size)
        assertEquals(SourceLimits.MAX_LISTING_FIELDS, listing.settingsSchema.size)
        assertEquals(SourceLimits.MAX_FIELD_OPTIONS, (listing.settingsSchema.first() as SettingsField.Select).options.size)
    }
}
