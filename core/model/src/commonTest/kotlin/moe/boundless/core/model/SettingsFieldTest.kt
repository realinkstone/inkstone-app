package moe.boundless.core.model

import kotlin.test.Test
import kotlin.test.assertEquals

class SettingsFieldTest {
    private val url = SettingsField.Text(key = "url", label = "Server URL")
    private val user = SettingsField.Text(key = "user", label = "Username")
    private val pass = SettingsField.Text(key = "pass", label = "Password", secure = true)

    @Test
    fun `fields before the first section form an untitled group`() {
        val groups = listOf(url, SettingsField.Section("Account"), user, pass).groupedBySection()

        assertEquals(listOf(null, "Account"), groups.map { it.title })
        assertEquals(listOf(url), groups[0].fields)
        assertEquals(listOf(user, pass), groups[1].fields)
    }

    @Test
    fun `a schema with no sections is one group`() {
        assertEquals(1, listOf(url, user).groupedBySection().size)
    }

    @Test
    fun `groups with no fields are dropped`() {
        val groups = listOf(SettingsField.Section("Empty"), url, SettingsField.Section("Trailing")).groupedBySection()

        assertEquals(listOf<String?>("Empty"), groups.map { it.title })
    }

    @Test
    fun `an empty schema has no groups`() {
        assertEquals(emptyList(), emptyList<SettingsField>().groupedBySection())
    }
}
