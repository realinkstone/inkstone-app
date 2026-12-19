package moe.boundless.ui.mint

import androidx.compose.ui.graphics.Color

/** One Mint accent. It only recolours where gold sits; text on its fill is always [MintColors.Ink]. */
public class MintAccent(
    public val id: String,
    public val name: String,
    public val color: Color,
)

/**
 * The ten Mint accents (boundless-web brand-assets/mint/accents/accents.json, 2026-12-04). Each is at least 4.5:1 against the page
 * and against ink. The ids are the ones the apps already store, so a saved choice carries over.
 */
public object MintAccents {
    public val Gold: MintAccent = MintAccent("boundless", "Seal", MintColors.Gold)

    public val all: List<MintAccent> =
        listOf(
            Gold,
            MintAccent("gold", "Gold", Color(0xFFD9B25A)),
            MintAccent("nova", "Copper", Color(0xFFD58A5E)),
            MintAccent("ember", "Ember", Color(0xFFE5714A)),
            MintAccent("blossom", "Rose", Color(0xFFE88AA6)),
            MintAccent("royal", "Violet", Color(0xFFAB8CF0)),
            MintAccent("reverse", "Cobalt", Color(0xFF8AA0F2)),
            MintAccent("ink", "Sky", Color(0xFF79C3E6)),
            MintAccent("mint", "Jade", Color(0xFF5FC49A)),
            MintAccent("mono", "Silver", Color(0xFFC3C7CC)),
            MintAccent("bone", "Bone", Color(0xFFECE7DB)),
        )

    /** The accent stored under [id]. Older ids map to their Mint names; an unknown or missing id is gold. */
    public fun byId(id: String?): MintAccent {
        val wanted =
            when (id) {
                "monochrome" -> "mono"
                "cosmicOrange" -> "nova"
                "void" -> "bone"
                else -> id
            }
        return all.firstOrNull { it.id == wanted } ?: Gold
    }
}
