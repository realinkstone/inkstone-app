package moe.boundless.core.preferences.backup

import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import moe.boundless.core.model.navigation.AppTab
import moe.boundless.core.model.navigation.NavLayout
import moe.boundless.core.preferences.NavLayoutPreferences

/**
 * `nav_layout_store_v1` over [NavLayoutPreferences]: the tab order, the hidden tabs, the double tap pairs and the three switches. The More tab is
 * stored as `settings`, its Flutter name (`AppTab.storedName`). An order or a hidden list is repaired as the store repairs it.
 * The Flutter app knows five tabs, so `tabOrder` and `hiddenTabs` hold those; the extras of this app travel in `kmpTabOrder` and
 * `kmpHiddenTabs` (and `kmpTabPairs`, the pairs), which hold every tab and which a file of the Flutter app does not have, so it restores as the stock layout.
 */
internal class NavLayoutPreferencesBlob(
    private val preferences: NavLayoutPreferences,
    retained: RetainedBlobs,
) : MappedBlob(StoreKeys.NAV_LAYOUT, retained, FIELDS) {
    override suspend fun currentFields(): JsonObject {
        val layout = preferences.layout.first()
        return buildJsonObject {
            putJsonArray("tabOrder") { layout.storedOrder.filter(::isStock).forEach { add(JsonPrimitive(it)) } }
            putJsonArray("hiddenTabs") { layout.storedHidden.filter(::isStock).forEach { add(JsonPrimitive(it)) } }
            putJsonArray("kmpTabOrder") { layout.storedOrder.forEach { add(JsonPrimitive(it)) } }
            putJsonArray("kmpHiddenTabs") { layout.storedHidden.forEach { add(JsonPrimitive(it)) } }
            putJsonArray("kmpTabPairs") { layout.storedPairs.forEach { add(JsonPrimitive(it)) } }
            put("hideBarOnScroll", layout.hideBarOnScroll)
            put("continueButton", layout.continueButton)
            put("confirmExit", layout.confirmExit)
        }
    }

    override suspend fun apply(incoming: JsonObject) {
        val restored =
            NavLayout.ofStored(
                order = incoming.stringList("kmpTabOrder") ?: incoming.stringList("tabOrder"),
                hidden = incoming.stringList("kmpHiddenTabs") ?: incoming.stringList("hiddenTabs"),
                hideBarOnScroll = incoming.flag("hideBarOnScroll", false),
                continueButton = incoming.flag("continueButton", false),
                confirmExit = incoming.flag("confirmExit", false),
                pairs = incoming.stringList("kmpTabPairs"),
            )
        preferences.update { restored }
    }

    private companion object {
        val FIELDS =
            setOf(
                "tabOrder",
                "hiddenTabs",
                "kmpTabOrder",
                "kmpHiddenTabs",
                "kmpTabPairs",
                "hideBarOnScroll",
                "continueButton",
                "confirmExit",
            )

        fun isStock(name: String): Boolean = AppTab.ofStoredName(name)?.isOptional != true
    }
}
