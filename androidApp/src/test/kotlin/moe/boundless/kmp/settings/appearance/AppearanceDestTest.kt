package moe.boundless.kmp.settings.appearance

import androidx.lifecycle.SavedStateHandle
import androidx.navigation.toRoute
import kotlinx.serialization.json.Json
import moe.boundless.kmp.navigation.AppearanceDest
import moe.boundless.kmp.navigation.CategoriesDest
import moe.boundless.kmp.navigation.LibraryUpdatesDest
import moe.boundless.kmp.navigation.NavigationSettingsDest
import moe.boundless.kmp.navigation.TabsDest
import kotlin.test.Test
import kotlin.test.assertEquals

/** The Appearance route carries no argument, so it must survive the route round trip as the bare page. */
class AppearanceDestTest {
    @Test
    fun `the Appearance route has no arguments`() {
        assertEquals(0, AppearanceDest.serializer().descriptor.elementsCount)
    }

    @Test
    fun `the Appearance route has a name of its own`() {
        val names =
            listOf(
                TabsDest.serializer(),
                CategoriesDest.serializer(),
                LibraryUpdatesDest.serializer(),
                NavigationSettingsDest.serializer(),
                AppearanceDest.serializer(),
            ).map { it.descriptor.serialName }

        assertEquals(names.size, names.toSet().size)
    }

    @Test
    fun `the Appearance route decodes from an empty handle`() {
        assertEquals(AppearanceDest, SavedStateHandle().toRoute<AppearanceDest>())
    }

    @Test
    fun `the Appearance route survives a round trip through json`() {
        val json = Json.encodeToString(AppearanceDest.serializer(), AppearanceDest)

        assertEquals(AppearanceDest, Json.decodeFromString(AppearanceDest.serializer(), json))
    }
}
